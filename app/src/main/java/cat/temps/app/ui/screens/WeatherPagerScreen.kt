package cat.temps.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.RadarTimeline
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.data.repository.XemaMapRepository
import cat.temps.app.domain.repository.MapGridRepository
import cat.temps.app.ui.components.BentoGridSection
import cat.temps.app.ui.components.DailyForecastCard
import cat.temps.app.ui.components.GlassCard
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.HeroHeader
import cat.temps.app.ui.components.HourlyForecastCard
import cat.temps.app.ui.components.LocalGlassPalette
import cat.temps.app.ui.components.ProvideGlassPalette
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.icons.WeatherVisualCondition
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.radar.InteractiveRadarSheet
import cat.temps.app.ui.shaders.WeatherSkyBackground
import cat.temps.app.ui.shaders.computeSolarElevationNormalized
import cat.temps.app.ui.sheets.AppleDetailSheet
import cat.temps.app.ui.sheets.WeatherDetailSheetHost
import cat.temps.app.ui.sheets.XemaTelemetrySheet
import cat.temps.app.ui.theme.TempsColors
import cat.temps.app.ui.viewmodel.WeatherUiState
import cat.temps.app.ui.viewmodel.WeatherViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.math.roundToInt

@Composable
fun WeatherPagerScreen(
    uiState: WeatherUiState,
    viewModel: WeatherViewModel,
    mapGridRepository: MapGridRepository,
    onNavigateToCityList: () -> Unit,
    modifier: Modifier = Modifier,
    xemaMapRepository: XemaMapRepository? = null,
) {
    val cities = uiState.savedCities
    val pagerState = rememberPagerState(
        initialPage = uiState.activeCityIndex.coerceIn(0, (cities.size - 1).coerceAtLeast(0)),
        pageCount = { cities.size },
    )
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    val latestCities by rememberUpdatedState(cities)
    val latestSelectedCityId by rememberUpdatedState(uiState.selectedCityId)

    // Keep pager aligned when user selects or adds a city from CityListScreen or MapLocationPickerSheet
    LaunchedEffect(uiState.selectedCityId, cities) {
        val targetId = uiState.selectedCityId ?: return@LaunchedEffect
        val targetIndex = cities.indexOfFirst { it.id == targetId }
        if (targetIndex >= 0 && pagerState.currentPage != targetIndex) {
            isProgrammaticScroll = true
            try {
                pagerState.scrollToPage(targetIndex)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    // Keep ViewModel synced ONLY when a user swipe gesture settles (never clobbering programmatic selection)
    LaunchedEffect(pagerState) {
        var userSwipeStarted = false
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .distinctUntilChanged()
            .collect { (inProgress, settledPage) ->
                if (inProgress && !isProgrammaticScroll) {
                    userSwipeStarted = true
                } else if (!inProgress && userSwipeStarted) {
                    userSwipeStarted = false
                    if (!isProgrammaticScroll) {
                        val settledCity = latestCities.getOrNull(settledPage)
                        if (settledCity != null && settledCity.id != latestSelectedCityId) {
                            viewModel.selectCity(settledCity.id)
                        }
                    }
                }
            }
    }

    val activeCity = cities.getOrNull(pagerState.currentPage) ?: cities.firstOrNull()
    val activeBundle = activeCity?.let { uiState.weatherByCityId[it.id] }

    val activeCondition = remember(activeBundle) {
        if (activeBundle != null) {
            WmoWeatherMapper.visualConditionFor(
                wmoCode = activeBundle.current.conditionWmoCode,
                isDay = activeBundle.current.isDay,
            )
        } else {
            WeatherVisualCondition.CLEAR_NIGHT
        }
    }

    val targetSolarElevation = remember(activeBundle) {
        if (activeBundle != null) {
            computeSolarElevationNormalized(
                nowEpochSeconds = Instant.now().epochSecond,
                sunriseEpochSeconds = activeBundle.current.sunriseEpochSeconds,
                sunsetEpochSeconds = activeBundle.current.sunsetEpochSeconds,
            )
        } else {
            -0.5f
        }
    }

    val animatedSolarElevation by animateFloatAsState(
        targetValue = targetSolarElevation,
        animationSpec = tween(durationMillis = 550),
        label = "solar_elevation_transition",
    )

    ProvideGlassPalette(
        condition = activeCondition,
        solarElevationNormalized = animatedSolarElevation,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            // Full-bleed edge-to-edge AGSL live sky background
            WeatherSkyBackground(
                condition = activeCondition,
                solarElevationNormalized = animatedSolarElevation,
                modifier = Modifier.fillMaxSize(),
                animate = true,
            )

            if (cities.isEmpty()) {
                EmptyOrBootstrappingOverlay(
                    isLoading = uiState.isInitialLoading,
                    onOpenCityList = onNavigateToCityList,
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val city = cities[page]
                    val bundle = uiState.weatherByCityId[city.id]
                    val isCityLoading = city.id in uiState.loadingCityIds
                    val hasCityError = city.id in uiState.errorCityIds

                    CityWeatherPage(
                        city = city,
                        bundle = bundle,
                        windUnit = uiState.settings.windUnit,
                        radarTimeline = uiState.radarTimeline,
                        isRefreshing = uiState.isRefreshing,
                        isLoading = isCityLoading,
                        hasError = hasCityError,
                        onRefresh = { viewModel.refreshActiveCity(city) },
                        onRetry = { viewModel.retryCity(city) },
                        onOpenXemaTelemetry = { viewModel.openXemaTelemetry(city.id) },
                        onOpenRadar = { layer -> viewModel.openRadarSheet(city.id, layer) },
                        onOpenDetailSheet = { sheet, dayIndex, hourEpoch ->
                            viewModel.openDetailSheet(
                                cityId = city.id,
                                sheet = sheet,
                                dayIndex = dayIndex,
                                hourEpoch = hourEpoch,
                            )
                        },
                    )
                }
            }

            // 1:1 Apple Weather Bottom Glass Navigation Bar
            AppleWeatherBottomBar(
                cities = cities,
                currentPage = pagerState.currentPage,
                onOpenRadar = {
                    activeCity?.let {
                        viewModel.openRadarSheet(it.id, WeatherMapLayer.PRECIPITATION)
                    }
                },
                onOpenCityList = onNavigateToCityList,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Dedicated 1:1 Apple Weather iOS 18 Detail Sheets (12 dedicated views)
        uiState.activeDetailSheet?.let { request ->
            val targetBundle = uiState.weatherByCityId[request.cityId]
            if (targetBundle != null) {
                WeatherDetailSheetHost(
                    sheet = request.sheet,
                    bundle = targetBundle,
                    windUnit = uiState.settings.windUnit,
                    initialDayIndex = request.initialDayIndex,
                    initialHourEpoch = request.initialHourEpoch,
                    onSwitchSheet = viewModel::switchDetailSheet,
                    onOpenMapLayer = { layer ->
                        viewModel.dismissDetailSheet()
                        viewModel.openRadarSheet(request.cityId, layer)
                    },
                    onDismiss = viewModel::dismissDetailSheet,
                )
            }
        }

        // XEMA Telemetry & Multi-Model Consensus Sheet
        uiState.activeXemaCityId?.let { cityId ->
            val targetBundle = uiState.weatherByCityId[cityId]
            if (targetBundle != null) {
                XemaTelemetrySheet(
                    bundle = targetBundle,
                    windUnit = uiState.settings.windUnit,
                    onDismiss = viewModel::dismissXemaTelemetry,
                )
            }
        }

        // Native Multi-Layer Interactive Radar & Forecast Map Sheet
        uiState.activeRadarRequest?.let { request ->
            val targetCity = cities.find { it.id == request.cityId } ?: activeCity
            if (targetCity != null) {
                InteractiveRadarSheet(
                    cityName = targetCity.name,
                    latitude = targetCity.latitude,
                    longitude = targetCity.longitude,
                    radarTimeline = uiState.radarTimeline,
                    mapGridRepository = mapGridRepository,
                    xemaMapRepository = xemaMapRepository,
                    windUnit = uiState.settings.windUnit,
                    initialLayer = request.initialLayer,
                    isLoading = uiState.isRadarLoading,
                    onRetry = { viewModel.loadRadarTimeline(forceRefresh = true) },
                    onDismiss = viewModel::dismissRadarSheet,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CityWeatherPage(
    city: SavedCity,
    bundle: WeatherBundle?,
    windUnit: WindUnit,
    radarTimeline: RadarTimeline?,
    isRefreshing: Boolean,
    isLoading: Boolean,
    hasError: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onOpenXemaTelemetry: () -> Unit,
    onOpenRadar: (WeatherMapLayer) -> Unit,
    onOpenDetailSheet: (AppleDetailSheet, Int, Long?) -> Unit,
) {
    val pullState = rememberPullToRefreshState()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = isRefreshing,
                containerColor = Color(0xFF13264A),
                color = TempsColors.AccentCyan,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topInset + 8.dp),
            )
        },
    ) {
        when {
            bundle != null -> {
                val listState = rememberLazyListState()
                val coroutineScope = rememberCoroutineScope()
                val density = LocalDensity.current
                val palette = LocalGlassPalette.current
                val collapseRangePx = remember(density) { with(density) { 160.dp.toPx() } }

                val collapseProgress by remember(collapseRangePx) {
                    derivedStateOf {
                        if (listState.firstVisibleItemIndex > 0) {
                            1f
                        } else {
                            (listState.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
                        }
                    }
                }
                val compactHeaderAlpha = ((collapseProgress - 0.45f) / 0.45f).coerceIn(0f, 1f)
                val todayDaily = bundle.daily.firstOrNull()
                val conditionText = stringResource(
                    WmoWeatherMapper.descriptionResFor(bundle.current.conditionWmoCode)
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = topInset + 8.dp,
                            bottom = navInset + 84.dp,
                            start = 16.dp,
                            end = 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // #1 — Hero Header (tap temp -> TEMPERATURE, tap unified pill -> XemaTelemetrySheet)
                        item(key = "hero_${city.id}") {
                            HeroHeader(
                                bundle = bundle,
                                hasRefreshError = hasError,
                                collapseProgress = collapseProgress,
                                onOpenTemperatureDetail = {
                                    onOpenDetailSheet(AppleDetailSheet.TEMPERATURE, 0, null)
                                },
                                onOpenXemaTelemetry = onOpenXemaTelemetry,
                                onRetryRefresh = onRetry,
                            )
                        }

                        // #2 — Full-Width Hourly Forecast Card (00:00–23:59 + magnetic "Ara" + Temp/Precip/Wind)
                        item(key = "hourly_${city.id}") {
                            HourlyForecastCard(
                                cityId = city.id,
                                hourly = bundle.hourly,
                                daily = bundle.daily,
                                todayDateIso = todayDaily?.dateIso,
                                timezone = bundle.city.timezone,
                                windUnit = windUnit,
                                currentConditionWmoCode = bundle.current.conditionWmoCode,
                                todayWindGustsMaxKmh = todayDaily?.windGustsMaxKmh,
                                onHourClick = { hour ->
                                    val dayIdx = WeatherFormatting.dayIndexForEpoch(
                                        daily = bundle.daily,
                                        epochSeconds = hour.epochSeconds,
                                        timezone = bundle.city.timezone,
                                    )
                                    onOpenDetailSheet(
                                        AppleDetailSheet.TEMPERATURE,
                                        dayIdx,
                                        hour.epochSeconds,
                                    )
                                },
                                onHeaderClick = {
                                    onOpenDetailSheet(AppleDetailSheet.TEMPERATURE, 0, null)
                                },
                                onSunEventClick = {
                                    onOpenDetailSheet(AppleDetailSheet.SUN, 0, null)
                                },
                            )
                        }

                        // #3 — Full-Width 10-Day Forecast Card
                        item(key = "daily_${city.id}") {
                            DailyForecastCard(
                                daily = bundle.daily,
                                currentTemp = bundle.current.temperature,
                                onDayClick = { dayIndex ->
                                    onOpenDetailSheet(AppleDetailSheet.TEMPERATURE, dayIndex, null)
                                },
                            )
                        }

                        // #4 through #11 — Exact 1:1 iOS 18 Bento Cards
                        item(key = "bento_${city.id}") {
                            BentoGridSection(
                                bundle = bundle,
                                windUnit = windUnit,
                                radarTimeline = radarTimeline,
                                onOpenRadar = { onOpenRadar(WeatherMapLayer.PRECIPITATION) },
                                onOpenSheet = { sheet ->
                                    onOpenDetailSheet(sheet, 0, null)
                                },
                            )
                        }

                        // #12 — Subtle Data Attribution Footer
                        item(key = "footer_${city.id}") {
                            AttributionFooter(bundle = bundle)
                        }
                    }

                    // Sky-matched translucent vertical mask + pinned compact Hero header (1:1 Apple Weather)
                    val maskHeight = topInset + 24.dp + (58.dp * collapseProgress)
                    val maskStrength = collapseProgress.coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(maskHeight)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to palette.navBarFill.copy(alpha = 0.68f * maskStrength),
                                    0.55f to palette.navBarFill.copy(alpha = 0.44f * maskStrength),
                                    0.85f to palette.navBarFill.copy(alpha = 0.14f * maskStrength),
                                    1.0f to Color.Transparent,
                                )
                            ),
                    )

                    if (compactHeaderAlpha > 0.01f) {
                        val compactShadow = remember {
                            Shadow(
                                color = Color(0x48000000),
                                offset = Offset(0f, 1.5f),
                                blurRadius = 8f,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(top = 4.dp, bottom = 6.dp, start = 24.dp, end = 24.dp)
                                .graphicsLayer {
                                    alpha = compactHeaderAlpha
                                    translationY = (1f - compactHeaderAlpha) * 6.dp.toPx()
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    coroutineScope.launch { listState.animateScrollToItem(0) }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = bundle.city.name,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 22.sp,
                                    lineHeight = 25.sp,
                                    fontWeight = FontWeight.Medium,
                                    shadow = compactShadow,
                                ),
                                color = TempsColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${bundle.current.temperature.roundToInt()}° | $conditionText",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                    shadow = compactShadow,
                                ),
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            hasError && !isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = city.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = TempsColors.TextPrimary,
                            )
                            Text(
                                text = stringResource(R.string.error_generic),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TempsColors.TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                    .clickable(onClick = onRetry)
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = TempsColors.TextPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_retry),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TempsColors.TextPrimary,
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = city.name,
                            style = MaterialTheme.typography.headlineLarge,
                            color = TempsColors.TextPrimary,
                        )
                        CircularProgressIndicator(
                            color = TempsColors.AccentCyan,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = stringResource(R.string.loading_weather),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TempsColors.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttributionFooter(bundle: WeatherBundle) {
    val updatedTime = WeatherFormatting.formatTime(
        epochSeconds = bundle.fetchedAtEpochSeconds,
        timezone = bundle.city.timezone,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.updated_at, updatedTime),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White.copy(alpha = 0.56f),
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.attribution_footer),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = Color.White.copy(alpha = 0.45f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AppleWeatherBottomBar(
    cities: List<SavedCity>,
    currentPage: Int,
    onOpenRadar: () -> Unit,
    onOpenCityList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val pageIndicatorDesc = if (cities.isNotEmpty()) {
        stringResource(R.string.nav_page_indicator, currentPage + 1, cities.size)
    } else {
        ""
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.navBarFill)
            .navigationBarsPadding(),
    ) {
        GlassDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onOpenRadar) {
                Icon(
                    imageVector = Icons.Outlined.Map,
                    contentDescription = stringResource(R.string.nav_open_radar),
                    tint = TempsColors.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }

            // Center Pager Dots (Navigation arrow for GPS page + crisp dots for saved cities)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = pageIndicatorDesc },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                cities.take(12).forEachIndexed { index, city ->
                    val isActive = index == currentPage
                    val tint = if (isActive) Color.White else Color.White.copy(alpha = 0.36f)
                    if (index > 0) Spacer(modifier = Modifier.width(7.dp))
                    if (city.isCurrentLocation) {
                        Icon(
                            imageVector = Icons.Rounded.NearMe,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(12.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(if (isActive) 7.dp else 6.dp)
                                .clip(CircleShape)
                                .background(tint),
                        )
                    }
                }
            }

            IconButton(onClick = onOpenCityList) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                    contentDescription = stringResource(R.string.nav_open_cities),
                    tint = TempsColors.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyOrBootstrappingOverlay(
    isLoading: Boolean,
    onOpenCityList: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    color = TempsColors.AccentCyan,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    text = stringResource(R.string.loading_weather),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TempsColors.TextSecondary,
                )
            }
        } else {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenCityList,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.empty_cities_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TempsColors.TextPrimary,
                    )
                    Text(
                        text = stringResource(R.string.empty_cities_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TempsColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
