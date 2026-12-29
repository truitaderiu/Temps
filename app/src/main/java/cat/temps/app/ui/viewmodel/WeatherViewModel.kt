package cat.temps.app.ui.viewmodel

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cat.temps.app.data.remote.XemaParser
import cat.temps.app.data.update.AppReleaseInfo
import cat.temps.app.data.update.AppUpdateCheckResult
import cat.temps.app.data.update.AppUpdateManager
import cat.temps.app.di.AppContainer
import java.io.File
import cat.temps.app.domain.model.CitySearchResult
import cat.temps.app.domain.model.PinLocationInspection
import cat.temps.app.domain.model.RadarTimeline
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.UserSettings
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.domain.repository.LocationProvider
import cat.temps.app.domain.repository.RadarRepository
import cat.temps.app.domain.repository.SettingsRepository
import cat.temps.app.domain.repository.WeatherRepository
import cat.temps.app.ui.sheets.AppleDetailSheet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

@Immutable
data class DetailSheetRequest(
    val cityId: String,
    val sheet: AppleDetailSheet,
    val initialDayIndex: Int = 0,
    val initialHourEpoch: Long? = null,
)

@Immutable
data class RadarSheetRequest(
    val cityId: String,
    val initialLayer: WeatherMapLayer = WeatherMapLayer.PRECIPITATION,
)

@Immutable
sealed interface AppUpdateUiState {
    data object Hidden : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val currentVersion: String, val latestVersion: String?) : AppUpdateUiState
    data class Available(val release: AppReleaseInfo) : AppUpdateUiState
    data class Downloading(
        val release: AppReleaseInfo,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : AppUpdateUiState
    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val apkFile: File,
        val needsPermission: Boolean,
    ) : AppUpdateUiState
    data class Error(
        val message: String,
        val retryRelease: AppReleaseInfo? = null,
    ) : AppUpdateUiState
}

@Immutable
data class WeatherUiState(
    val savedCities: List<SavedCity> = emptyList(),
    val weatherByCityId: Map<String, WeatherBundle> = emptyMap(),
    val loadingCityIds: Set<String> = emptySet(),
    val errorCityIds: Set<String> = emptySet(),
    val isRefreshing: Boolean = false,
    val isInitialLoading: Boolean = true,
    val settings: UserSettings = UserSettings(),
    val radarTimeline: RadarTimeline? = null,
    val isRadarLoading: Boolean = false,
    val radarError: Boolean = false,
    val selectedCityId: String? = null,
    val hasLocationPermission: Boolean = false,
    val hasBackgroundLocationPermission: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<CitySearchResult> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: Boolean = false,
    val activeDetailSheet: DetailSheetRequest? = null,
    val activeXemaCityId: String? = null,
    val activeRadarRequest: RadarSheetRequest? = null,
    val showMapPicker: Boolean = false,
    val appUpdateState: AppUpdateUiState = AppUpdateUiState.Hidden,
) {
    val activeCityIndex: Int
        get() {
            if (savedCities.isEmpty()) return 0
            val targetId = selectedCityId ?: return 0
            val idx = savedCities.indexOfFirst { it.id == targetId }
            return if (idx >= 0) idx else 0
        }
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class WeatherViewModel(
    private val weatherRepository: WeatherRepository,
    private val radarRepository: RadarRepository,
    private val settingsRepository: SettingsRepository,
    private val locationProvider: LocationProvider,
    private val appUpdateManager: AppUpdateManager? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        WeatherUiState(
            hasLocationPermission = locationProvider.hasLocationPermission(),
            hasBackgroundLocationPermission = locationProvider.hasBackgroundLocationPermission(),
        )
    )
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private val searchQueryFlow = MutableStateFlow("")
    private val autoFetchedCityIds = mutableSetOf<String>()
    private var pendingSelectedCityId: String? = null
    private var lastLocationRefreshEpochSeconds: Long = 0L
    private var locationJob: Job? = null
    private var radarJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null

    init {
        observeSettings()
        observeCitiesAndWeather()
        observeSearchQueries()
        loadRadarTimeline(forceRefresh = false)
        bootstrapInitialData()
    }

    private fun bootstrapInitialData() {
        viewModelScope.launch {
            if (locationProvider.hasLocationPermission()) {
                resolveCurrentLocationAndRefresh(selectGpsPage = true)
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.observeSettings().collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
    }

    private fun observeCitiesAndWeather() {
        viewModelScope.launch {
            weatherRepository.observeSavedCities()
                .flatMapLatest { cities ->
                    if (cities.isEmpty()) {
                        flowOf(cities to emptyMap())
                    } else {
                        val weatherFlows = cities.map { city ->
                            weatherRepository.observeWeather(city.id).map { bundle ->
                                city.id to bundle
                            }
                        }
                        combine(weatherFlows) { pairs ->
                            val map = buildMap<String, WeatherBundle> {
                                pairs.forEach { (id, bundle) ->
                                    if (bundle != null) put(id, bundle)
                                }
                            }
                            cities to map
                        }
                    }
                }
                .collect { (cities, weatherMap) ->
                    _uiState.update { current ->
                        val pendingId = pendingSelectedCityId
                        val nextSelectedId = when {
                            cities.isEmpty() -> pendingId
                            pendingId != null && cities.any { it.id == pendingId } -> {
                                pendingSelectedCityId = null
                                pendingId
                            }
                            pendingId != null -> pendingId
                            current.selectedCityId != null && cities.any { it.id == current.selectedCityId } ->
                                current.selectedCityId
                            else -> cities.first().id
                        }
                        current.copy(
                            savedCities = cities,
                            weatherByCityId = weatherMap,
                            selectedCityId = nextSelectedId,
                            isInitialLoading = cities.isEmpty() && current.isInitialLoading,
                        )
                    }
                    triggerAutomaticFetchIfStale(cities, weatherMap)
                }
        }
    }

    private fun triggerAutomaticFetchIfStale(
        cities: List<SavedCity>,
        weatherMap: Map<String, WeatherBundle>,
    ) {
        val now = Instant.now().epochSecond
        cities.forEach { city ->
            val cached = weatherMap[city.id]
            val isStale = cached == null || (now - cached.fetchedAtEpochSeconds) > STALE_THRESHOLD_SECONDS
            if (isStale && autoFetchedCityIds.add(city.id)) {
                fetchCityWeather(city, forceRefresh = cached == null)
            }
        }
    }

    private fun observeSearchQueries() {
        viewModelScope.launch {
            searchQueryFlow
                .debounce(280L)
                .distinctUntilChanged()
                .collect { query ->
                    val trimmed = query.trim()
                    if (trimmed.length < 2) {
                        _uiState.update {
                            it.copy(
                                searchResults = emptyList(),
                                isSearching = false,
                                searchError = false,
                            )
                        }
                        return@collect
                    }
                    _uiState.update { it.copy(isSearching = true, searchError = false) }
                    val result = weatherRepository.searchCities(trimmed)
                    if (searchQueryFlow.value.trim() == trimmed) {
                        result
                            .onSuccess { results ->
                                _uiState.update {
                                    it.copy(
                                        searchResults = results,
                                        isSearching = false,
                                        searchError = false,
                                    )
                                }
                            }
                            .onFailure {
                                _uiState.update {
                                    it.copy(
                                        searchResults = emptyList(),
                                        isSearching = false,
                                        searchError = true,
                                    )
                                }
                            }
                    }
                }
        }
    }

    fun onAppResumed() {
        val hasLocation = locationProvider.hasLocationPermission()
        val hasBackground = locationProvider.hasBackgroundLocationPermission()
        _uiState.update {
            it.copy(
                hasLocationPermission = hasLocation,
                hasBackgroundLocationPermission = hasBackground,
            )
        }

        val now = Instant.now().epochSecond
        val state = _uiState.value
        // Allow stale cities to be refreshed again when returning to the app
        state.savedCities.forEach { city ->
            val cached = state.weatherByCityId[city.id]
            if (cached == null || (now - cached.fetchedAtEpochSeconds) > STALE_THRESHOLD_SECONDS) {
                autoFetchedCityIds.remove(city.id)
            }
        }
        triggerAutomaticFetchIfStale(state.savedCities, state.weatherByCityId)

        if (hasLocation) {
            val hasGpsCity = state.savedCities.any { it.isCurrentLocation }
            val locationStale = (now - lastLocationRefreshEpochSeconds) >= FOREGROUND_LOCATION_REFRESH_MIN_SECONDS
            if (!hasGpsCity || locationStale) {
                resolveCurrentLocationAndRefresh(selectGpsPage = false)
            }
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _uiState.update {
            it.copy(
                hasLocationPermission = granted,
                hasBackgroundLocationPermission = locationProvider.hasBackgroundLocationPermission(),
            )
        }
        if (granted) {
            resolveCurrentLocationAndRefresh(selectGpsPage = true, forceFreshFix = true)
        } else {
            viewModelScope.launch {
                if (_uiState.value.savedCities.isEmpty()) {
                    weatherRepository.refreshAllSavedCities()
                }
            }
        }
    }

    fun onBackgroundLocationPermissionResult(granted: Boolean) {
        _uiState.update {
            it.copy(
                hasBackgroundLocationPermission = granted || locationProvider.hasBackgroundLocationPermission(),
            )
        }
    }

    fun resolveCurrentLocationAndRefresh(
        selectGpsPage: Boolean = false,
        forceFreshFix: Boolean = false,
    ) {
        if (!locationProvider.hasLocationPermission()) return
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            val previousGpsCity = _uiState.value.savedCities.firstOrNull { it.isCurrentLocation }
            val coords = locationProvider.getCurrentCoordinates(
                highAccuracy = true,
                maxAgeMs = if (forceFreshFix) {
                    LocationProvider.FORCE_FRESH_MAX_AGE_MS
                } else {
                    LocationProvider.DEFAULT_MAX_AGE_MS
                },
                maxLastKnownAgeMs = if (previousGpsCity != null) {
                    LocationProvider.DEFAULT_MAX_LAST_KNOWN_AGE_MS
                } else {
                    Long.MAX_VALUE
                },
            ).getOrNull() ?: return@launch

            lastLocationRefreshEpochSeconds = Instant.now().epochSecond

            val gpsCity = weatherRepository.upsertCurrentLocationCity(
                latitude = coords.latitude,
                longitude = coords.longitude,
            ).getOrNull() ?: return@launch

            if (selectGpsPage) {
                _uiState.update { it.copy(selectedCityId = gpsCity.id) }
            }

            val cached = _uiState.value.weatherByCityId[gpsCity.id]
            val now = Instant.now().epochSecond
            val movedKm = if (previousGpsCity != null) {
                XemaParser.haversineDistanceKm(
                    previousGpsCity.latitude,
                    previousGpsCity.longitude,
                    gpsCity.latitude,
                    gpsCity.longitude,
                )
            } else {
                Double.MAX_VALUE
            }
            val shouldRefreshWeather = forceFreshFix ||
                selectGpsPage ||
                previousGpsCity == null ||
                previousGpsCity.name != gpsCity.name ||
                movedKm >= LOCATION_MOVE_REFRESH_KM ||
                cached == null ||
                (now - cached.fetchedAtEpochSeconds) > STALE_THRESHOLD_SECONDS

            if (shouldRefreshWeather) {
                fetchCityWeather(gpsCity, forceRefresh = true)
            }
        }
    }

    fun refreshActiveCity(city: SavedCity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            if (city.isCurrentLocation && locationProvider.hasLocationPermission()) {
                val coords = locationProvider.getCurrentCoordinates(
                    highAccuracy = true,
                    maxAgeMs = LocationProvider.FORCE_FRESH_MAX_AGE_MS,
                    maxLastKnownAgeMs = LocationProvider.DEFAULT_MAX_LAST_KNOWN_AGE_MS,
                ).getOrNull()
                if (coords != null) {
                    lastLocationRefreshEpochSeconds = Instant.now().epochSecond
                    val updatedCity = weatherRepository.upsertCurrentLocationCity(
                        latitude = coords.latitude,
                        longitude = coords.longitude,
                    ).getOrNull() ?: city
                    fetchCityWeatherSuspend(updatedCity, forceRefresh = true)
                } else {
                    fetchCityWeatherSuspend(city, forceRefresh = true)
                }
            } else {
                fetchCityWeatherSuspend(city, forceRefresh = true)
            }
            loadRadarTimeline(forceRefresh = true)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    fun retryCity(city: SavedCity) {
        fetchCityWeather(city, forceRefresh = true)
    }

    private fun fetchCityWeather(city: SavedCity, forceRefresh: Boolean) {
        viewModelScope.launch {
            fetchCityWeatherSuspend(city, forceRefresh)
        }
    }

    private suspend fun fetchCityWeatherSuspend(city: SavedCity, forceRefresh: Boolean) {
        _uiState.update {
            it.copy(
                loadingCityIds = it.loadingCityIds + city.id,
                errorCityIds = it.errorCityIds - city.id,
            )
        }
        val result = weatherRepository.getWeather(city, forceRefresh = forceRefresh)
        _uiState.update { current ->
            current.copy(
                loadingCityIds = current.loadingCityIds - city.id,
                errorCityIds = if (result.isFailure) {
                    current.errorCityIds + city.id
                } else {
                    current.errorCityIds - city.id
                },
                isInitialLoading = false,
            )
        }
    }

    fun loadRadarTimeline(forceRefresh: Boolean = false) {
        radarJob?.cancel()
        radarJob = viewModelScope.launch {
            _uiState.update { it.copy(isRadarLoading = true, radarError = false) }
            radarRepository.getRadarTimeline(forceRefresh = forceRefresh)
                .onSuccess { timeline ->
                    _uiState.update {
                        it.copy(
                            radarTimeline = timeline,
                            isRadarLoading = false,
                            radarError = false,
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isRadarLoading = false,
                            radarError = it.radarTimeline == null,
                        )
                    }
                }
        }
    }

    fun selectCity(cityId: String) {
        pendingSelectedCityId = null
        _uiState.update { it.copy(selectedCityId = cityId) }
        val city = _uiState.value.savedCities.find { it.id == cityId } ?: return
        val cached = _uiState.value.weatherByCityId[cityId]
        val now = Instant.now().epochSecond
        if (city.isCurrentLocation &&
            locationProvider.hasLocationPermission() &&
            (now - lastLocationRefreshEpochSeconds) >= FOREGROUND_LOCATION_REFRESH_MIN_SECONDS
        ) {
            resolveCurrentLocationAndRefresh(selectGpsPage = false)
            return
        }
        if (cached == null || (now - cached.fetchedAtEpochSeconds) > STALE_THRESHOLD_SECONDS) {
            fetchCityWeather(city, forceRefresh = cached == null)
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchQueryFlow.value = query
    }

    fun clearSearch() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchResults = emptyList(),
                isSearching = false,
                searchError = false,
            )
        }
        searchQueryFlow.value = ""
    }

    fun retrySearch() {
        val current = _uiState.value.searchQuery.trim()
        if (current.length < 2) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, searchError = false) }
            weatherRepository.searchCities(current)
                .onSuccess { results ->
                    _uiState.update {
                        it.copy(
                            searchResults = results,
                            isSearching = false,
                            searchError = false,
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            searchError = true,
                        )
                    }
                }
        }
    }

    fun addCityAndSelect(result: CitySearchResult, onReadyToNavigate: () -> Unit) {
        val nextOrder = (_uiState.value.savedCities.maxOfOrNull { it.sortOrder } ?: 0) + 1
        addSavedCity(
            city = result.toSavedCity(sortOrder = nextOrder),
            onReadyToNavigate = onReadyToNavigate,
        )
    }

    /**
     * Inspects any map coordinate (reverse geocoding + elevation + live preview) for the pin picker.
     */
    suspend fun inspectMapPin(latitude: Double, longitude: Double): Result<PinLocationInspection> =
        weatherRepository.inspectMapPin(latitude, longitude)

    /**
     * Saves a custom or pin-picked [SavedCity] cleanly with [pendingSelectedCityId] race protection,
     * selects it immediately, and triggers a fresh weather fetch.
     */
    fun addSavedCity(city: SavedCity, onReadyToNavigate: () -> Unit = {}) {
        viewModelScope.launch {
            val existing = _uiState.value.savedCities.find { it.id == city.id }
            val targetCity = if (existing != null) {
                pendingSelectedCityId = existing.id
                existing
            } else {
                val nextOrder = (_uiState.value.savedCities.maxOfOrNull { it.sortOrder } ?: 0) + 1
                val normalizedCity = city.copy(
                    isCurrentLocation = false,
                    sortOrder = if (city.sortOrder > 0) city.sortOrder else nextOrder,
                )
                pendingSelectedCityId = normalizedCity.id
                weatherRepository.saveCity(normalizedCity)
                normalizedCity
            }
            clearSearch()
            _uiState.update {
                it.copy(
                    selectedCityId = targetCity.id,
                    showMapPicker = false,
                )
            }
            onReadyToNavigate()
            fetchCityWeather(targetCity, forceRefresh = true)
        }
    }

    fun addCustomCity(city: SavedCity, onReadyToNavigate: () -> Unit = {}) {
        addSavedCity(city = city, onReadyToNavigate = onReadyToNavigate)
    }

    fun deleteCity(cityId: String) {
        val cities = _uiState.value.savedCities
        val target = cities.find { it.id == cityId } ?: return
        if (target.isCurrentLocation || cities.size <= 1) return
        viewModelScope.launch {
            weatherRepository.deleteCity(cityId)
        }
    }

    fun reorderCities(orderedCityIds: List<String>) {
        val currentCities = _uiState.value.savedCities
        if (currentCities.size <= 1) return
        val byId = currentCities.associateBy { it.id }
        val gpsCities = currentCities.filter { it.isCurrentLocation }
        val reorderedRegular = orderedCityIds
            .mapNotNull { byId[it] }
            .filter { !it.isCurrentLocation }
            .distinctBy { it.id }
        val remainingRegular = currentCities
            .filter { !it.isCurrentLocation && reorderedRegular.none { r -> r.id == it.id } }
        val nextList = gpsCities + (reorderedRegular + remainingRegular).mapIndexed { index, city ->
            city.copy(sortOrder = index)
        }
        _uiState.update { it.copy(savedCities = nextList) }
        viewModelScope.launch {
            weatherRepository.reorderCities(orderedCityIds)
        }
    }

    fun restoreCity(city: SavedCity, previousOrderedIds: List<String>) {
        viewModelScope.launch {
            weatherRepository.saveCity(city)
            if (previousOrderedIds.isNotEmpty()) {
                weatherRepository.reorderCities(previousOrderedIds)
            }
            fetchCityWeather(city, forceRefresh = false)
        }
    }

    fun setWindUnit(unit: WindUnit) {
        viewModelScope.launch {
            settingsRepository.setWindUnit(unit)
        }
    }

    fun setXemaOverrideEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setXemaOverrideEnabled(enabled)
            val cities = _uiState.value.savedCities
            val activeId = _uiState.value.selectedCityId
            val activeCity = cities.find { it.id == activeId }
            if (activeCity != null) {
                fetchCityWeatherSuspend(activeCity, forceRefresh = true)
            }
            cities.filter { it.id != activeId }.forEach { city ->
                fetchCityWeather(city, forceRefresh = true)
            }
        }
    }

    fun openDetailSheet(
        cityId: String,
        sheet: AppleDetailSheet,
        dayIndex: Int = 0,
        hourEpoch: Long? = null,
    ) {
        _uiState.update {
            it.copy(
                activeDetailSheet = DetailSheetRequest(
                    cityId = cityId,
                    sheet = sheet,
                    initialDayIndex = dayIndex,
                    initialHourEpoch = hourEpoch,
                )
            )
        }
    }

    fun switchDetailSheet(sheet: AppleDetailSheet) {
        _uiState.update { current ->
            val active = current.activeDetailSheet ?: return@update current
            current.copy(
                activeDetailSheet = active.copy(sheet = sheet)
            )
        }
    }

    fun dismissDetailSheet() {
        _uiState.update { it.copy(activeDetailSheet = null) }
    }

    fun openXemaTelemetry(cityId: String) {
        _uiState.update { it.copy(activeXemaCityId = cityId) }
    }

    fun dismissXemaTelemetry() {
        _uiState.update { it.copy(activeXemaCityId = null) }
    }

    fun openRadarSheet(
        cityId: String,
        initialLayer: WeatherMapLayer = WeatherMapLayer.PRECIPITATION,
    ) {
        _uiState.update {
            it.copy(
                activeRadarRequest = RadarSheetRequest(
                    cityId = cityId,
                    initialLayer = initialLayer,
                )
            )
        }
        val timeline = _uiState.value.radarTimeline
        val now = Instant.now().epochSecond
        if (timeline == null || (now - timeline.generatedAtEpochSeconds) > RADAR_STALE_SECONDS) {
            loadRadarTimeline(forceRefresh = true)
        }
    }

    fun dismissRadarSheet() {
        _uiState.update { it.copy(activeRadarRequest = null) }
    }

    fun openMapPicker() {
        _uiState.update { it.copy(showMapPicker = true) }
    }

    fun dismissMapPicker() {
        _uiState.update { it.copy(showMapPicker = false) }
    }

    fun checkForAppUpdate() {
        val manager = appUpdateManager ?: return
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        _uiState.update { it.copy(appUpdateState = AppUpdateUiState.Checking) }
        updateCheckJob = viewModelScope.launch {
            val nextState = when (val result = manager.checkLatestRelease()) {
                is AppUpdateCheckResult.UpdateAvailable -> AppUpdateUiState.Available(result.release)
                is AppUpdateCheckResult.UpToDate -> AppUpdateUiState.UpToDate(
                    currentVersion = result.currentVersion,
                    latestVersion = result.latestVersion,
                )
                is AppUpdateCheckResult.Error -> AppUpdateUiState.Error(message = result.message)
            }
            _uiState.update { it.copy(appUpdateState = nextState) }
        }
    }

    fun downloadAppUpdate(release: AppReleaseInfo) {
        val manager = appUpdateManager ?: return
        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                appUpdateState = AppUpdateUiState.Downloading(
                    release = release,
                    bytesRead = 0L,
                    totalBytes = release.apkSizeBytes,
                )
            )
        }
        updateDownloadJob = viewModelScope.launch {
            val result = manager.downloadApk(release) { bytesRead, totalBytes ->
                _uiState.update { current ->
                    if (current.appUpdateState is AppUpdateUiState.Downloading) {
                        current.copy(
                            appUpdateState = AppUpdateUiState.Downloading(
                                release = release,
                                bytesRead = bytesRead,
                                totalBytes = totalBytes,
                            )
                        )
                    } else {
                        current
                    }
                }
            }
            result.fold(
                onSuccess = { apkFile ->
                    _uiState.update {
                        it.copy(
                            appUpdateState = AppUpdateUiState.ReadyToInstall(
                                release = release,
                                apkFile = apkFile,
                                needsPermission = !manager.canInstallPackages(),
                            )
                        )
                    }
                },
                onFailure = { error ->
                    val msg = error.message?.takeIf { it.isNotBlank() }
                        ?: "No s'ha pogut descarregar l'actualització."
                    _uiState.update {
                        it.copy(
                            appUpdateState = AppUpdateUiState.Error(
                                message = msg,
                                retryRelease = release,
                            )
                        )
                    }
                },
            )
        }
    }

    fun cancelAppUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update { current ->
            val dl = current.appUpdateState as? AppUpdateUiState.Downloading ?: return@update current
            current.copy(appUpdateState = AppUpdateUiState.Available(dl.release))
        }
    }

    fun refreshInstallPermissionState() {
        val manager = appUpdateManager ?: return
        _uiState.update { current ->
            val ready = current.appUpdateState as? AppUpdateUiState.ReadyToInstall ?: return@update current
            current.copy(
                appUpdateState = ready.copy(needsPermission = !manager.canInstallPackages())
            )
        }
    }

    fun dismissAppUpdate() {
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        _uiState.update { it.copy(appUpdateState = AppUpdateUiState.Hidden) }
    }

    fun buildInstallPermissionIntent(): Intent? =
        appUpdateManager?.buildInstallPermissionIntent()

    fun buildInstallApkIntent(apkFile: File): Intent? =
        appUpdateManager?.buildInstallApkIntent(apkFile)

    companion object {
        private const val STALE_THRESHOLD_SECONDS = 15L * 60L
        private const val RADAR_STALE_SECONDS = 10L * 60L
        private const val FOREGROUND_LOCATION_REFRESH_MIN_SECONDS = 2L * 60L
        private const val LOCATION_MOVE_REFRESH_KM = 0.5
    }
}

class WeatherViewModelFactory(
    private val appContainer: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(WeatherViewModel::class.java)) {
            return WeatherViewModel(
                weatherRepository = appContainer.weatherRepository,
                radarRepository = appContainer.radarRepository,
                settingsRepository = appContainer.settingsRepository,
                locationProvider = appContainer.locationProvider,
                appUpdateManager = appContainer.appUpdateManager,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
