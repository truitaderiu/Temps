package cat.temps.app.data.repository

import android.content.Context
import android.content.Intent
import android.location.Address
import android.location.Geocoder
import cat.temps.app.data.climate.ClimateNormalsCachePayload
import cat.temps.app.data.climate.ClimateNormalsCalculator
import cat.temps.app.data.fusion.WeatherFusionEngine
import cat.temps.app.data.local.dao.ClimateNormalsDao
import cat.temps.app.data.local.dao.SavedCityDao
import cat.temps.app.data.local.dao.WeatherCacheDao
import cat.temps.app.data.local.dao.XemaStationDao
import cat.temps.app.data.local.entity.ClimateNormalsEntity
import cat.temps.app.data.local.entity.WeatherCacheEntity
import cat.temps.app.data.local.entity.toDomain
import cat.temps.app.data.local.entity.toEntity
import cat.temps.app.data.remote.HttpClientFactory
import cat.temps.app.data.remote.MeteocatXemaApi
import cat.temps.app.data.remote.OpenMeteoAirQualityApi
import cat.temps.app.data.remote.OpenMeteoClimateApi
import cat.temps.app.data.remote.OpenMeteoForecastApi
import cat.temps.app.data.remote.OpenMeteoGeocodingApi
import cat.temps.app.data.remote.ReverseGeocodedPlace
import cat.temps.app.data.remote.ReverseGeocodingApi
import cat.temps.app.data.remote.XemaMatch
import cat.temps.app.data.remote.XemaParser
import cat.temps.app.data.remote.XemaStation
import cat.temps.app.domain.model.CitySearchResult
import cat.temps.app.domain.model.ClimateAverages
import cat.temps.app.domain.model.PinLocationInspection
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.repository.SettingsRepository
import cat.temps.app.domain.repository.WeatherRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

class WeatherRepositoryImpl(
    private val context: Context,
    private val forecastApi: OpenMeteoForecastApi,
    private val airQualityApi: OpenMeteoAirQualityApi,
    private val geocodingApi: OpenMeteoGeocodingApi,
    private val xemaApi: MeteocatXemaApi,
    private val savedCityDao: SavedCityDao,
    private val weatherCacheDao: WeatherCacheDao,
    private val xemaStationDao: XemaStationDao,
    private val settingsRepository: SettingsRepository,
    private val fusionEngine: WeatherFusionEngine,
    private val json: Json = HttpClientFactory.json,
    private val clock: () -> Long = { Instant.now().epochSecond },
    private val climateApi: OpenMeteoClimateApi? = null,
    private val climateNormalsDao: ClimateNormalsDao? = null,
    private val reverseGeocodingApi: ReverseGeocodingApi? = null,
) : WeatherRepository {

    private val seedMutex = Mutex()
    private val xemaStationsMutex = Mutex()
    private val climateFetchMutex = Mutex()
    private var inMemoryXemaStations: List<XemaStation> = emptyList()
    private var inMemoryXemaStationsCachedAt: Long = 0L
    private val inMemoryClimateCache = mutableMapOf<String, Pair<ClimateNormalsCachePayload, Long>>()

    override fun observeSavedCities(): Flow<List<SavedCity>> =
        savedCityDao.observeAll()
            .onStart { ensureDefaultCityIfEmpty() }
            .map { entities -> entities.map { it.toDomain() } }

    override fun observeWeather(cityId: String): Flow<WeatherBundle?> =
        combine(
            weatherCacheDao.observeByCityId(cityId),
            settingsRepository.observeSettings(),
        ) { entity, settings ->
            val cached = entity?.let { decodeBundle(it.bundleJson) } ?: return@combine null
            fusionEngine.reconcileXemaSetting(cached, settings.xemaOverrideEnabled)
        }

    override suspend fun getWeather(
        city: SavedCity,
        forceRefresh: Boolean,
    ): Result<WeatherBundle> = withContext(Dispatchers.IO) {
        val nowEpoch = clock()
        val settings = settingsRepository.getSettings()
        val cachedEntity = weatherCacheDao.getByCityId(city.id)
        val cachedBundle = cachedEntity?.let { decodeBundle(it.bundleJson) }

        if (!forceRefresh && cachedBundle != null &&
            isCacheFreshForCity(cachedBundle, city, nowEpoch)
        ) {
            return@withContext Result.success(
                fusionEngine.reconcileXemaSetting(cachedBundle, settings.xemaOverrideEnabled),
            )
        }

        try {
            val bundle = coroutineScope {
                val forecastDeferred = async {
                    forecastApi.fetchForecast(city.latitude, city.longitude)
                }
                val airQualityDeferred = async {
                    runCatching {
                        airQualityApi.fetchAirQuality(city.latitude, city.longitude)
                    }.getOrNull()
                }
                val xemaStationsDeferred = async {
                    if (isInsideCataloniaBoundingBox(city.latitude, city.longitude)) {
                        runCatching { getActiveXemaStations(nowEpoch) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                }
                val climateAveragesDeferred = async {
                    runCatching {
                        fetchClimateAverages(
                            latitude = city.latitude,
                            longitude = city.longitude,
                            timezone = city.timezone,
                            nowEpochSeconds = nowEpoch,
                        )
                    }.getOrNull()
                }

                val forecast = forecastDeferred.await()
                val locationElevationMeters = forecast.elevation?.roundToInt()

                // 3D altitude-aware XEMA station selection using Copernicus 90m DEM elevation
                val xemaMatch = runCatching {
                    fetchNearestXemaMatchFromStations(
                        latitude = city.latitude,
                        longitude = city.longitude,
                        stations = xemaStationsDeferred.await(),
                        locationElevationMeters = locationElevationMeters,
                        nowEpochSeconds = nowEpoch,
                    )
                }.getOrNull()

                val airQuality = airQualityDeferred.await()
                val climateAverages = climateAveragesDeferred.await()

                fusionEngine.fuse(
                    city = city,
                    forecast = forecast,
                    airQuality = airQuality,
                    xemaMatch = xemaMatch,
                    xemaOverrideEnabled = settings.xemaOverrideEnabled,
                    nowEpochSeconds = nowEpoch,
                    climateAverages = climateAverages,
                )
            }

            persistBundle(bundle)

            // Sync resolved timezone back to saved city row if it changed.
            val storedCity = savedCityDao.getById(city.id)
            if (storedCity != null && storedCity.timezone != bundle.city.timezone) {
                savedCityDao.upsert(storedCity.copy(timezone = bundle.city.timezone))
            }

            if (isPrimaryCity(city.id)) {
                sendWeatherUpdatedBroadcast()
            }

            Result.success(bundle)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (!forceRefresh && cachedBundle != null) {
                Result.success(
                    fusionEngine.reconcileXemaSetting(cachedBundle, settings.xemaOverrideEnabled),
                )
            } else {
                Result.failure(t)
            }
        }
    }

    override suspend fun refreshAllSavedCities(): Result<Unit> = withContext(Dispatchers.IO) {
        ensureDefaultCityIfEmpty()
        val cities = savedCityDao.getAll().map { it.toDomain() }
        if (cities.isEmpty()) return@withContext Result.success(Unit)

        val results = coroutineScope {
            cities.map { city ->
                async { getWeather(city = city, forceRefresh = true) }
            }.awaitAll()
        }

        val anySucceeded = results.any { it.isSuccess }
        if (anySucceeded) {
            sendWeatherUpdatedBroadcast()
            Result.success(Unit)
        } else {
            val firstError = results.firstNotNullOfOrNull { it.exceptionOrNull() }
                ?: IllegalStateException("Failed to refresh saved cities")
            Result.failure(firstError)
        }
    }

    override suspend fun searchCities(query: String): Result<List<CitySearchResult>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.length < MIN_SEARCH_QUERY_LENGTH) {
                return@withContext Result.success(emptyList())
            }

            try {
                val response = geocodingApi.searchCities(
                    query = trimmed,
                    count = OpenMeteoGeocodingApi.DEFAULT_COUNT,
                )
                val mapped = response.results.map { dto ->
                    CitySearchResult(
                        id = "om_${dto.id}",
                        name = dto.name,
                        admin1 = dto.admin1 ?: dto.admin2,
                        country = dto.country.orEmpty(),
                        countryCode = dto.countryCode.orEmpty(),
                        latitude = dto.latitude,
                        longitude = dto.longitude,
                        timezone = dto.timezone ?: "UTC",
                    )
                }
                Result.success(mapped)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    override suspend fun saveCity(city: SavedCity) = withContext(Dispatchers.IO) {
        val existing = savedCityDao.getById(city.id)
        val toPersist = if (existing != null) {
            city.copy(sortOrder = existing.sortOrder)
        } else if (city.isCurrentLocation) {
            city.copy(sortOrder = CURRENT_LOCATION_SORT_ORDER)
        } else {
            val nextOrder = (savedCityDao.maxRegularSortOrder() ?: -1) + 1
            val resolvedOrder = if (city.sortOrder > 0) city.sortOrder else nextOrder
            city.copy(sortOrder = resolvedOrder)
        }
        savedCityDao.upsert(toPersist.toEntity())
    }

    override suspend fun deleteCity(cityId: String) = withContext(Dispatchers.IO) {
        val total = savedCityDao.count()
        if (total <= 1) return@withContext
        savedCityDao.deleteById(cityId)
        weatherCacheDao.deleteByCityId(cityId)
        ensureDefaultCityIfEmpty()
    }

    override suspend fun reorderCities(orderedCityIds: List<String>) = withContext(Dispatchers.IO) {
        savedCityDao.reorderCities(orderedCityIds)
    }

    override suspend fun upsertCurrentLocationCity(
        latitude: Double,
        longitude: Double,
    ): Result<SavedCity> = withContext(Dispatchers.IO) {
        try {
            val existing = savedCityDao.getById(CURRENT_LOCATION_ID)
            val resolvedPlace = resolvePlaceName(latitude, longitude)
            val preserveExistingPlaceName = existing != null &&
                resolvedPlace.name == FALLBACK_CURRENT_LOCATION_NAME &&
                existing.name != FALLBACK_CURRENT_LOCATION_NAME &&
                XemaParser.haversineDistanceKm(
                    existing.latitude,
                    existing.longitude,
                    latitude,
                    longitude,
                ) < PLACE_NAME_PRESERVE_DISTANCE_KM

            val city = SavedCity(
                id = CURRENT_LOCATION_ID,
                name = if (preserveExistingPlaceName) existing.name else resolvedPlace.name,
                region = if (preserveExistingPlaceName) existing.region else resolvedPlace.region,
                country = if (preserveExistingPlaceName) existing.country else resolvedPlace.country,
                latitude = latitude,
                longitude = longitude,
                timezone = existing?.timezone?.takeIf { it.isNotBlank() }
                    ?: ZoneId.systemDefault().id,
                isCurrentLocation = true,
                sortOrder = CURRENT_LOCATION_SORT_ORDER,
            )
            savedCityDao.upsert(city.toEntity())
            Result.success(city)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun inspectMapPin(
        latitude: Double,
        longitude: Double,
    ): Result<PinLocationInspection> = withContext(Dispatchers.IO) {
        val nowEpoch = clock()
        try {
            val inspection = coroutineScope {
                val previewDeferred = async {
                    runCatching { forecastApi.fetchPinPreview(latitude, longitude) }.getOrNull()
                }
                val remoteReverseDeferred = async {
                    runCatching { reverseGeocodingApi?.reverseGeocode(latitude, longitude) }.getOrNull()
                }
                val xemaStationsDeferred = async {
                    if (isInsideCataloniaBoundingBox(latitude, longitude)) {
                        runCatching { getActiveXemaStations(nowEpoch) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                }

                val preview = previewDeferred.await()
                val remotePlace = remoteReverseDeferred.await()
                val xemaStations = xemaStationsDeferred.await()

                val resolvedPlace: ReverseGeocodedPlace = remotePlace
                    ?: reverseGeocodeCatalan(latitude, longitude)?.let {
                        ReverseGeocodedPlace(
                            suggestedName = it.name,
                            region = it.region,
                            country = it.country,
                        )
                    }
                    ?: XemaParser.findNearestStation(
                        latitude = latitude,
                        longitude = longitude,
                        stations = xemaStations,
                        maxDistanceKm = MeteocatXemaApi.DEFAULT_MAX_DISTANCE_KM,
                    )?.let { (station, _) ->
                        ReverseGeocodedPlace(
                            suggestedName = station.municipality,
                            region = "Catalunya",
                            country = "Espanya",
                            countryCode = "ES",
                        )
                    }
                    ?: ReverseGeocodedPlace(
                        suggestedName = formatCoordinatesCatalan(latitude, longitude),
                        region = "",
                        country = "",
                    )

                val resolvedTimezone = preview?.timezone?.takeIf { it.isNotBlank() }
                    ?: ZoneId.systemDefault().id

                val nearbySuggestions = buildNearbySuggestions(
                    latitude = latitude,
                    longitude = longitude,
                    suggestedName = resolvedPlace.suggestedName,
                    siblingCandidates = resolvedPlace.siblingCandidateNames,
                    xemaStations = xemaStations,
                    defaultTimezone = resolvedTimezone,
                )

                PinLocationInspection(
                    latitude = latitude,
                    longitude = longitude,
                    elevationMeters = preview?.elevation?.roundToInt(),
                    currentTemp = preview?.current?.temperature2m,
                    weatherCode = preview?.current?.weatherCode,
                    isDay = (preview?.current?.isDay ?: 1) == 1,
                    suggestedName = resolvedPlace.suggestedName,
                    region = resolvedPlace.region,
                    country = resolvedPlace.country,
                    timezone = resolvedTimezone,
                    nearbySuggestions = nearbySuggestions,
                )
            }
            Result.success(inspection)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun buildNearbySuggestions(
        latitude: Double,
        longitude: Double,
        suggestedName: String,
        siblingCandidates: List<String>,
        xemaStations: List<XemaStation>,
        defaultTimezone: String,
    ): List<CitySearchResult> = coroutineScope {
        val candidates = mutableListOf<Pair<CitySearchResult, Double>>()

        // 1. Enrich up to 2 Nominatim sibling/parent place names via Open-Meteo Geocoding (<= 25 km filter)
        val geocodedLists = siblingCandidates
            .take(2)
            .map { query ->
                async {
                    runCatching {
                        geocodingApi.searchCities(query = query, count = 4).results
                    }.getOrDefault(emptyList())
                }
            }
            .awaitAll()
            .flatten()

        for (dto in geocodedLists) {
            val distKm = XemaParser.haversineDistanceKm(latitude, longitude, dto.latitude, dto.longitude)
            if (distKm <= PIN_NEARBY_GEOCODING_MAX_KM) {
                candidates += CitySearchResult(
                    id = "om_${dto.id}",
                    name = dto.name,
                    admin1 = dto.admin1 ?: dto.admin2,
                    country = dto.country.orEmpty(),
                    countryCode = dto.countryCode.orEmpty(),
                    latitude = dto.latitude,
                    longitude = dto.longitude,
                    timezone = dto.timezone ?: defaultTimezone,
                ) to distKm
            }
        }

        // 2. Append nearby Meteocat XEMA municipalities (<= 15 km in Catalonia, zero extra network calls)
        val nearbyStations = XemaParser.findNearbyStations(
            latitude = latitude,
            longitude = longitude,
            stations = xemaStations,
            maxDistanceKm = MeteocatXemaApi.DEFAULT_MAX_DISTANCE_KM,
            limit = 6,
        )
        for ((station, distKm) in nearbyStations) {
            candidates += CitySearchResult(
                id = "xema_muni_${station.code.lowercase(Locale.US)}",
                name = station.municipality,
                admin1 = "Catalunya",
                country = "Espanya",
                countryCode = "ES",
                latitude = station.latitude,
                longitude = station.longitude,
                timezone = "Europe/Madrid",
            ) to distKm
        }

        val seenNames = mutableSetOf(suggestedName.trim().lowercase(Locale.ROOT))
        candidates
            .sortedBy { it.second }
            .mapNotNull { (result, _) ->
                val normalized = result.name.trim().lowercase(Locale.ROOT)
                if (normalized.isEmpty() || !seenNames.add(normalized)) {
                    null
                } else {
                    result
                }
            }
            .take(PIN_MAX_NEARBY_SUGGESTIONS)
    }

    private suspend fun fetchClimateAverages(
        latitude: Double,
        longitude: Double,
        timezone: String,
        nowEpochSeconds: Long,
    ): ClimateAverages? {
        val api = climateApi ?: return null
        val zoneId = safeZoneId(timezone)
        val todayDate = Instant.ofEpochSecond(nowEpochSeconds).atZone(zoneId).toLocalDate()
        val gridKey = ClimateNormalsCalculator.gridKey(latitude, longitude)

        return coroutineScope {
            val mtdPrecipDeferred = async {
                runCatching {
                    val mtd = forecastApi.fetchMonthToDatePrecip(latitude, longitude)
                    ClimateNormalsCalculator.sumMonthToDatePrecipMm(mtd, todayDate)
                }.getOrNull()
            }

            val payload = getOrFetchClimatePayload(
                api = api,
                gridKey = gridKey,
                latitude = latitude,
                longitude = longitude,
                todayDate = todayDate,
                nowEpochSeconds = nowEpochSeconds,
            ) ?: return@coroutineScope null

            ClimateNormalsCalculator.toClimateAverages(
                payload = payload,
                todayDate = todayDate,
                currentMonthObservedPrecipMm = mtdPrecipDeferred.await(),
            )
        }
    }

    private suspend fun getOrFetchClimatePayload(
        api: OpenMeteoClimateApi,
        gridKey: String,
        latitude: Double,
        longitude: Double,
        todayDate: java.time.LocalDate,
        nowEpochSeconds: Long,
    ): ClimateNormalsCachePayload? = climateFetchMutex.withLock {
        val memEntry = inMemoryClimateCache[gridKey]
        if (memEntry != null && (nowEpochSeconds - memEntry.second) < CLIMATE_CACHE_TTL_SECONDS) {
            return@withLock memEntry.first
        }

        val dao = climateNormalsDao
        val roomEntity = dao?.getByGridKey(gridKey)
        val roomPayload = roomEntity?.let { decodeClimatePayload(it.payloadJson) }
        if (roomEntity != null && roomPayload != null &&
            (nowEpochSeconds - roomEntity.fetchedAtEpochSeconds) < CLIMATE_CACHE_TTL_SECONDS
        ) {
            inMemoryClimateCache[gridKey] = roomPayload to roomEntity.fetchedAtEpochSeconds
            return@withLock roomPayload
        }

        val (startYear, endYear) = OpenMeteoClimateApi.defaultYearRange(todayDate)
        val fetchedPayload = runCatching {
            val response = api.fetchHistoricalDaily(
                latitude = latitude,
                longitude = longitude,
                startYear = startYear,
                endYear = endYear,
            )
            ClimateNormalsCalculator.buildCachePayload(
                response = response,
                startYear = startYear,
                endYear = endYear,
            )
        }.getOrNull()

        if (fetchedPayload != null) {
            inMemoryClimateCache[gridKey] = fetchedPayload to nowEpochSeconds
            if (dao != null) {
                runCatching {
                    dao.upsert(
                        ClimateNormalsEntity(
                            gridKey = gridKey,
                            payloadJson = json.encodeToString(fetchedPayload),
                            fetchedAtEpochSeconds = nowEpochSeconds,
                        ),
                    )
                }
            }
            return@withLock fetchedPayload
        }

        // Offline graceful fallback to stale cached climate normals if available
        roomPayload
    }

    private suspend fun ensureDefaultCityIfEmpty() {
        seedMutex.withLock {
            if (savedCityDao.count() == 0) {
                savedCityDao.upsert(DEFAULT_BARCELONA.toEntity())
            }
        }
    }

    private suspend fun fetchNearestXemaMatchFromStations(
        latitude: Double,
        longitude: Double,
        stations: List<XemaStation>,
        locationElevationMeters: Int?,
        nowEpochSeconds: Long,
    ): XemaMatch? {
        if (stations.isEmpty()) return null

        val (nearestStation, distanceKm) = XemaParser.findNearestStation(
            latitude = latitude,
            longitude = longitude,
            stations = stations,
            maxDistanceKm = MeteocatXemaApi.DEFAULT_MAX_DISTANCE_KM,
            locationElevationMeters = locationElevationMeters,
        ) ?: return null

        val observation = xemaApi.fetchLatestObservation(
            stationCode = nearestStation.code,
            nowUtc = Instant.ofEpochSecond(nowEpochSeconds),
        ) ?: return null

        return XemaMatch(
            station = nearestStation,
            distanceKm = distanceKm,
            observation = observation,
        )
    }

    private suspend fun getActiveXemaStations(nowEpochSeconds: Long): List<XemaStation> =
        xemaStationsMutex.withLock {
            if (inMemoryXemaStations.isNotEmpty() &&
                (nowEpochSeconds - inMemoryXemaStationsCachedAt) < XEMA_STATIONS_CACHE_TTL_SECONDS
            ) {
                return@withLock inMemoryXemaStations
            }

            val latestRoomCachedAt = xemaStationDao.getLatestCachedAt()
            if (latestRoomCachedAt != null &&
                (nowEpochSeconds - latestRoomCachedAt) < XEMA_STATIONS_CACHE_TTL_SECONDS
            ) {
                val roomStations = xemaStationDao.getAll().map { it.toDomain() }
                if (roomStations.isNotEmpty()) {
                    val (normalized, changed) = XemaParser.normalizeCachedStations(roomStations)
                    if (changed) {
                        xemaStationDao.replaceAll(normalized.map { it.toEntity(latestRoomCachedAt) })
                    }
                    inMemoryXemaStations = normalized
                    inMemoryXemaStationsCachedAt = latestRoomCachedAt
                    return@withLock normalized
                }
            }

            val fetched = runCatching { xemaApi.fetchActiveStations() }.getOrNull()
            if (!fetched.isNullOrEmpty()) {
                xemaStationDao.replaceAll(fetched.map { it.toEntity(nowEpochSeconds) })
                inMemoryXemaStations = fetched
                inMemoryXemaStationsCachedAt = nowEpochSeconds
                return@withLock fetched
            }

            // Fallback to stale cached stations if network is unavailable.
            val stale = xemaStationDao.getAll().map { it.toDomain() }
            if (stale.isNotEmpty()) {
                val (normalized, changed) = XemaParser.normalizeCachedStations(stale)
                if (changed) {
                    xemaStationDao.replaceAll(normalized.map { it.toEntity(latestRoomCachedAt ?: nowEpochSeconds) })
                }
                inMemoryXemaStations = normalized
                inMemoryXemaStationsCachedAt = latestRoomCachedAt ?: 0L
                return@withLock normalized
            }
            stale
        }

    private suspend fun resolvePlaceName(
        latitude: Double,
        longitude: Double,
    ): ResolvedPlace {
        // 1. Android Geocoder with Catalan locale
        reverseGeocodeCatalan(latitude, longitude)?.let { return it }

        // 2. Remote reverse geocoding fallback (Nominatim -> BigDataCloud)
        runCatching { reverseGeocodingApi?.reverseGeocode(latitude, longitude) }
            .getOrNull()
            ?.let {
                return ResolvedPlace(
                    name = it.suggestedName,
                    region = it.region,
                    country = it.country,
                )
            }

        // 3. Fallback to nearest XEMA station municipality (within 15 km in Catalonia)
        if (isInsideCataloniaBoundingBox(latitude, longitude)) {
            val stations = runCatching { getActiveXemaStations(clock()) }.getOrDefault(emptyList())
            val nearest = XemaParser.findNearestStation(
                latitude = latitude,
                longitude = longitude,
                stations = stations,
                maxDistanceKm = MeteocatXemaApi.DEFAULT_MAX_DISTANCE_KM,
            )
            if (nearest != null) {
                return ResolvedPlace(
                    name = nearest.first.municipality,
                    region = "Catalunya",
                    country = "Espanya",
                )
            }
        }

        // 4. Final fallback
        return ResolvedPlace(
            name = FALLBACK_CURRENT_LOCATION_NAME,
            region = "",
            country = "",
        )
    }

    private suspend fun reverseGeocodeCatalan(
        latitude: Double,
        longitude: Double,
    ): ResolvedPlace? {
        if (!Geocoder.isPresent()) return null
        val address: Address? = withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
            runCatching {
                val geocoder = Geocoder(context, Locale.Builder().setLanguage("ca").setRegion("ES").build())
                suspendCancellableCoroutine<Address?> { cont ->
                    geocoder.getFromLocation(
                        latitude,
                        longitude,
                        1,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (cont.isActive) cont.resume(addresses.firstOrNull())
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                }
            }.getOrNull()
        }

        val resolvedAddress = address ?: return null
        val name = resolvedAddress.locality
            ?.takeIf { it.isNotBlank() }
            ?: resolvedAddress.subAdminArea?.takeIf { it.isNotBlank() }
            ?: resolvedAddress.adminArea?.takeIf { it.isNotBlank() }
            ?: return null

        return ResolvedPlace(
            name = name,
            region = resolvedAddress.adminArea.orEmpty(),
            country = resolvedAddress.countryName.orEmpty(),
        )
    }

    private suspend fun persistBundle(bundle: WeatherBundle) {
        val serialized = json.encodeToString(bundle)
        weatherCacheDao.upsert(
            WeatherCacheEntity(
                cityId = bundle.city.id,
                bundleJson = serialized,
                fetchedAtEpochSeconds = bundle.fetchedAtEpochSeconds,
            ),
        )
    }

    private fun decodeBundle(rawJson: String): WeatherBundle? =
        runCatching { json.decodeFromString<WeatherBundle>(rawJson) }.getOrNull()

    private fun decodeClimatePayload(rawJson: String): ClimateNormalsCachePayload? =
        runCatching { json.decodeFromString<ClimateNormalsCachePayload>(rawJson) }.getOrNull()

    private suspend fun isPrimaryCity(cityId: String): Boolean {
        if (cityId == CURRENT_LOCATION_ID) return true
        val firstCity = savedCityDao.getAll().firstOrNull() ?: return true
        return firstCity.id == cityId
    }

    private fun sendWeatherUpdatedBroadcast() {
        runCatching {
            val intent = Intent(ACTION_WEATHER_UPDATED).setPackage(context.packageName)
            context.sendBroadcast(intent)
        }
    }

    private fun isInsideCataloniaBoundingBox(latitude: Double, longitude: Double): Boolean =
        latitude in CATALONIA_MIN_LAT..CATALONIA_MAX_LAT &&
            longitude in CATALONIA_MIN_LON..CATALONIA_MAX_LON

    private fun safeZoneId(timezone: String?): ZoneId =
        runCatching { if (!timezone.isNullOrBlank()) ZoneId.of(timezone) else ZoneId.of("Europe/Madrid") }
            .getOrDefault(ZoneOffset.UTC)

    private fun formatCoordinatesCatalan(latitude: Double, longitude: Double): String {
        val caLocale = Locale.Builder().setLanguage("ca").setRegion("ES").build()
        val latDir = if (latitude >= 0.0) "N" else "S"
        val lonDir = if (longitude >= 0.0) "E" else "O"
        val latStr = String.format(caLocale, "%.2f", abs(latitude))
        val lonStr = String.format(caLocale, "%.2f", abs(longitude))
        return "$latStr° $latDir, $lonStr° $lonDir"
    }

    private data class ResolvedPlace(
        val name: String,
        val region: String,
        val country: String,
    )

    companion object {
        const val ACTION_WEATHER_UPDATED = "cat.temps.app.ACTION_WEATHER_UPDATED"
        const val DEFAULT_BARCELONA_ID = "default_barcelona"
        const val CURRENT_LOCATION_ID = "current_location"
        const val CURRENT_LOCATION_SORT_ORDER = -1
        private const val FALLBACK_CURRENT_LOCATION_NAME = "Ubicació actual"
        private const val MIN_SEARCH_QUERY_LENGTH = 2
        private const val WEATHER_CACHE_TTL_SECONDS = 15 * 60L
        private const val LOCATION_CACHE_INVALIDATION_KM = 1.0
        private const val PLACE_NAME_PRESERVE_DISTANCE_KM = 1.5
        private const val XEMA_STATIONS_CACHE_TTL_SECONDS = 24 * 3600L

        internal fun isCacheFreshForCity(
            cachedBundle: WeatherBundle,
            city: SavedCity,
            nowEpochSeconds: Long,
        ): Boolean {
            if ((nowEpochSeconds - cachedBundle.fetchedAtEpochSeconds) >= WEATHER_CACHE_TTL_SECONDS) {
                return false
            }
            if (cachedBundle.city.name != city.name) {
                return false
            }
            if ((cachedBundle.xemaTelemetry?.altitudeMeters ?: 0) > MeteocatXemaApi.MAX_VALID_CATALONIA_ALTITUDE_METERS) {
                return false
            }
            val distanceKm = XemaParser.haversineDistanceKm(
                cachedBundle.city.latitude,
                cachedBundle.city.longitude,
                city.latitude,
                city.longitude,
            )
            return distanceKm < LOCATION_CACHE_INVALIDATION_KM
        }
        private const val CLIMATE_CACHE_TTL_SECONDS = 30L * 86_400L
        private const val GEOCODER_TIMEOUT_MS = 3_000L
        private const val PIN_NEARBY_GEOCODING_MAX_KM = 25.0
        private const val PIN_MAX_NEARBY_SUGGESTIONS = 6

        // Catalonia envelope with ~25 km safety buffer around all borders
        private const val CATALONIA_MIN_LAT = 40.2
        private const val CATALONIA_MAX_LAT = 43.2
        private const val CATALONIA_MIN_LON = -0.2
        private const val CATALONIA_MAX_LON = 3.7

        val DEFAULT_BARCELONA = SavedCity(
            id = DEFAULT_BARCELONA_ID,
            name = "Barcelona",
            region = "Catalunya",
            country = "Espanya",
            latitude = 41.3874,
            longitude = 2.1686,
            timezone = "Europe/Madrid",
            isCurrentLocation = false,
            sortOrder = 0,
        )
    }
}
