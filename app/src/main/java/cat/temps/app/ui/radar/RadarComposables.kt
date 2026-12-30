package cat.temps.app.ui.radar

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.res.ResourcesCompat
import cat.temps.app.R
import cat.temps.app.data.remote.XemaMapDisplayMode
import cat.temps.app.data.remote.XemaMapStation
import cat.temps.app.data.remote.XemaStationHistory
import cat.temps.app.data.repository.XemaMapRepository
import cat.temps.app.domain.model.RadarFrame
import cat.temps.app.domain.model.RadarTimeline
import cat.temps.app.domain.model.SpatialGridData
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.domain.repository.MapGridRepository
import cat.temps.app.ui.theme.TempsColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

internal val RadarDarkCanvasColor = Color(0xFF141820)
internal val RadarGlassBg = Color(0xDC0D1729)
internal val RadarGlassMenuBg = Color(0xEB101B2E)
internal val RadarGlassBorder = Color(0x33FFFFFF)
internal val RadarPinCoreColor = Color(0xFF0A84FF)

private val PrecipRadarLegendColors = listOf(
    Color(0xFF88DDEE),
    Color(0xFF38B6FF),
    Color(0xFF1A6CE8),
    Color(0xFFFFEE00),
    Color(0xFFFF8800),
    Color(0xFFE51937),
    Color(0xFFD946EF),
)

private val PrecipLegendColors = listOf(
    Color(0xFF64D2FF),
    Color(0xFF38B6FF),
    Color(0xFF1A6CE8),
    Color(0xFFF5C400),
    Color(0xFFFF6B00),
    Color(0xFFE51937),
)

private val TempLegendColors = listOf(
    Color(0xFF5E2A9E),
    Color(0xFF3B4CCA),
    Color(0xFF2E86DE),
    Color(0xFF29C7E8),
    Color(0xFF4CD964),
    Color(0xFFFFD60A),
    Color(0xFFFF8C1A),
    Color(0xFFE52538),
)

private val WindLegendColors = listOf(
    Color(0xFF1A3A52),
    Color(0xFF1B5E7A),
    Color(0xFF22B8CF),
    Color(0xFF38D9A9),
    Color(0xFFFFB020),
    Color(0xFFE63599),
)

private val AqiLegendColors = listOf(
    Color(0xFF4CE6C8),
    Color(0xFFA3E635),
    Color(0xFFFACC15),
    Color(0xFFFB923C),
    Color(0xFFEF4444),
    Color(0xFF9333EA),
)

private val CatalanLocale: Locale = Locale.forLanguageTag("ca-ES")
private val TimeFormatterHm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", CatalanLocale)
private val ShortDayTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE HH:mm", CatalanLocale)

private sealed interface MapTimelineStep {
    val epochSeconds: Long
    val isLiveRadar: Boolean

    data class RadarStep(
        val frame: RadarFrame,
        override val epochSeconds: Long = frame.timeEpochSeconds,
    ) : MapTimelineStep {
        override val isLiveRadar: Boolean = !frame.isNowcast
    }

    data class GridStep(
        val sliceIndex: Int,
        override val epochSeconds: Long,
    ) : MapTimelineStep {
        override val isLiveRadar: Boolean = false
    }
}

/**
 * Non-interactive compact dark satellite radar preview for the main Bento card.
 *
 * Renders the 3-layer native Compose Canvas pipeline:
 * 1. Esri World Imagery graded into Apple Weather Dark Satellite relief (`/{z}/{y}/{x}`)
 * 2. Latest RainViewer precipitation frame at `z=7` (`alpha = 0.78f`, `FilterQuality.High`)
 * 3. Esri World Boundaries and Places reference labels (`/{z}/{y}/{x}`) ABOVE precipitation
 * 4. Pulsing Apple-style location marker centered on `(latitude, longitude)`
 *
 * Deliberately attaches zero click/gesture interceptors so tapping the parent Bento card works cleanly.
 */
@Composable
fun MiniRadarPreview(
    latitude: Double,
    longitude: Double,
    radarTimeline: RadarTimeline?,
    modifier: Modifier = Modifier,
) {
    val latestFrame = remember(radarTimeline) {
        radarTimeline?.pastFrames?.lastOrNull() ?: radarTimeline?.allFrames?.lastOrNull()
    }

    Box(
        modifier = modifier.background(RadarDarkCanvasColor),
    ) {
        MultiLayerMapCanvas(
            centerLat = latitude,
            centerLon = longitude,
            pinLat = latitude,
            pinLon = longitude,
            zoom = 7.4f,
            basemapStyle = BasemapStyle.DARK_SATELLITE,
            activeLayer = WeatherMapLayer.PRECIPITATION,
            radarHost = radarTimeline?.host,
            activeRadarFrame = latestFrame,
            preloadRadarFrames = emptyList(),
            spatialGrid = null,
            activeGridSliceIndex = null,
            packedGridTexture = null,
            temperaturePills = emptyList(),
            cityTempOverlay = null,
            baseTileSizeDp = 116f,
            paddingTiles = 0,
            animateWindStreamlines = false,
            modifier = Modifier.fillMaxSize(),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0x880B1322)),
                    ),
                ),
        )

        Text(
            text = "Esri · RainViewer",
            color = Color.White.copy(alpha = 0.76f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x990B1322))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/**
 * Full-screen interactive Apple Weather-style multi-layer forecast map modal (`z = 3..17`).
 *
 * Supports all 4 weather map layers (`PRECIPITATION`, `TEMPERATURE`, `WIND`, `AIR_QUALITY`)
 * over selectable Dark Satellite (`Esri World Imagery`) or Topographic (`Esri World Topo`)
 * basemaps:
 * - **Precipitació**: Continuous stitched timeline combining RainViewer real radar (`-2 h` → `Ara`,
 *   with AGSL bicubic smoothing past `z = 7`) and Open-Meteo `8×8` spatial grid precipitation
 *   forecast rendered at native display resolution (`Ara` → `+24 h`).
 * - **Temperatura**: Native-resolution AGSL bicubic thermal overlay + dark-backed pills (`Ara` → `+24 h`).
 * - **Vent**: Native AGSL wind speed heatmap + zoom-scaled 120 fps wind streamlines (`Ara` → `+24 h`).
 * - **Qualitat de l'aire**: Native AGSL European EAQI spatial heatmap (`Ara` → `+24 h`).
 *
 * Strict rendering order preserved at all times:
 * Dark Satellite / Topo Base → Active Weather Layer → Esri Boundaries & Places Labels ON TOP → Pills / Pin!
 */
@Composable
fun InteractiveRadarSheet(
    cityName: String,
    latitude: Double,
    longitude: Double,
    radarTimeline: RadarTimeline?,
    mapGridRepository: MapGridRepository,
    xemaMapRepository: XemaMapRepository? = null,
    windUnit: WindUnit = WindUnit.KMH,
    initialLayer: WeatherMapLayer = WeatherMapLayer.PRECIPITATION,
    isLoading: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    var activeLayer by remember(initialLayer) { mutableStateOf(initialLayer) }
    var basemapStyle by remember { mutableStateOf(BasemapStyle.DARK_SATELLITE) }
    var isLayerMenuOpen by remember { mutableStateOf(false) }

    var xemaMode by remember { mutableStateOf(XemaMapDisplayMode.OFF) }
    var xemaStations by remember { mutableStateOf<List<XemaMapStation>>(emptyList()) }
    var isXemaLoading by remember { mutableStateOf(false) }
    var xemaRefreshNonce by remember { mutableIntStateOf(0) }
    var selectedXemaStation by remember { mutableStateOf<XemaMapStation?>(null) }
    var selectedStationHistory by remember { mutableStateOf<XemaStationHistory?>(null) }
    var isHistoryLoading by remember { mutableStateOf(false) }

    var centerLat by remember(latitude, longitude) { mutableDoubleStateOf(latitude) }
    var centerLon by remember(latitude, longitude) { mutableDoubleStateOf(longitude) }
    var zoom by remember(latitude, longitude) { mutableFloatStateOf(7.6f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val loadedGrids = remember { mutableStateMapOf<WeatherMapLayer, SpatialGridData>() }
    var isGridLoading by remember { mutableStateOf(false) }
    var gridErrorLayer by remember { mutableStateOf<WeatherMapLayer?>(null) }
    var gridRetryNonce by remember { mutableIntStateOf(0) }

    val gridTextureCache = remember { SpatialGridTextureCache(maxEntries = 64) }

    val density = LocalDensity.current
    // Crisp high-DPI tile sizing (128 dp) so 256×256 satellite/topo/label tiles stay razor sharp
    val interactiveTileSizeDp = 128f
    val baseTileSizePx = with(density) { interactiveTileSizeDp.dp.toPx() }
    val tapHitRadiusPx = with(density) { 28.dp.toPx() }

    // Fetch all 188 active XEMA stations in ONE bulk request whenever overlay is enabled
    LaunchedEffect(xemaMode, xemaRefreshNonce) {
        val repo = xemaMapRepository ?: return@LaunchedEffect
        if (xemaMode == XemaMapDisplayMode.OFF) return@LaunchedEffect
        if (xemaStations.isNotEmpty() && xemaRefreshNonce == 0) return@LaunchedEffect
        isXemaLoading = true
        repo.getLiveMapStations(forceRefresh = xemaRefreshNonce > 0)
            .onSuccess { list -> xemaStations = list }
        isXemaLoading = false
    }

    // Fetch 24h history lazily when a station is selected on the map
    LaunchedEffect(selectedXemaStation?.station?.code) {
        val code = selectedXemaStation?.station?.code
        val repo = xemaMapRepository
        if (code == null || repo == null) {
            selectedStationHistory = null
            isHistoryLoading = false
            return@LaunchedEffect
        }
        isHistoryLoading = true
        selectedStationHistory = null
        repo.getStationHistory24h(code)
            .onSuccess { hist ->
                if (selectedXemaStation?.station?.code == code) {
                    selectedStationHistory = hist
                }
            }
        if (selectedXemaStation?.station?.code == code) {
            isHistoryLoading = false
        }
    }

    val latestXemaMode by rememberUpdatedState(xemaMode)
    val latestXemaStations by rememberUpdatedState(xemaStations)
    val latestCenterLat by rememberUpdatedState(centerLat)
    val latestCenterLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestCanvasSize by rememberUpdatedState(canvasSize)

    val visibleGeoBounds = remember(centerLat, centerLon, zoom, canvasSize, baseTileSizePx) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) {
            null
        } else {
            val vp = RadarProjection.computeVisibleTiles(
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                widthPx = canvasSize.width.toFloat(),
                heightPx = canvasSize.height.toFloat(),
                baseTileSizePx = baseTileSizePx,
                paddingTiles = 0,
            )
            RadarProjection.computeVisibleGeoBounds(
                viewport = vp,
                canvasWidthPx = canvasSize.width.toFloat(),
                canvasHeightPx = canvasSize.height.toFloat(),
            )
        }
    }

    // Smart debounced 6×6 spatial grid fetching whenever layer switches or viewport exits cached bounds
    LaunchedEffect(activeLayer, visibleGeoBounds, gridRetryNonce) {
        val visible = visibleGeoBounds ?: return@LaunchedEffect
        val existing = loadedGrids[activeLayer]
        val needsFetch = existing == null ||
            !RadarProjection.cachedBoundsCoversViewport(existing.bounds, visible)
        if (!needsFetch) {
            gridErrorLayer = null
            return@LaunchedEffect
        }

        // Immediate fetch on initial layer entry; debounced 350ms while panning/zooming
        delay(if (existing == null) 60L else 350L)

        isGridLoading = true
        gridErrorLayer = null
        val padded = RadarProjection.padGeoBounds(visible, padFraction = 0.45)
        val result = mapGridRepository.getSpatialGrid(activeLayer, padded)
        result.onSuccess { grid ->
            loadedGrids[activeLayer] = grid
            gridErrorLayer = null
        }.onFailure {
            if (loadedGrids[activeLayer] == null) {
                gridErrorLayer = activeLayer
            }
        }
        isGridLoading = false
    }

    val activeGrid = loadedGrids[activeLayer]

    // Build unified continuous timeline for the active layer
    val timelineSteps = remember(activeLayer, radarTimeline, activeGrid) {
        buildTimelineSteps(
            layer = activeLayer,
            radarTimeline = radarTimeline,
            grid = activeGrid,
        )
    }

    // Anchor initial step cleanly at "Ara" (last real radar frame for PRECIPITATION, or step 0 for forecast layers)
    val defaultStepIndex = remember(activeLayer, timelineSteps) {
        if (activeLayer == WeatherMapLayer.PRECIPITATION) {
            val lastReal = timelineSteps.indexOfLast { it.isLiveRadar }
            if (lastReal >= 0) lastReal else 0
        } else {
            0
        }
    }

    var stepIndex by remember(activeLayer) { mutableIntStateOf(defaultStepIndex) }
    var hasUserScrubbed by remember(activeLayer) { mutableStateOf(false) }
    var isPlaying by remember(activeLayer) { mutableStateOf(false) }

    // Keep stepIndex synced to default anchor until user manually scrubs (e.g. when grid arrives asynchronously)
    LaunchedEffect(defaultStepIndex, timelineSteps.size) {
        if (!hasUserScrubbed && !isPlaying && timelineSteps.isNotEmpty()) {
            stepIndex = defaultStepIndex.coerceIn(0, timelineSteps.lastIndex)
        } else if (timelineSteps.isNotEmpty()) {
            stepIndex = stepIndex.coerceIn(0, timelineSteps.lastIndex)
        }
    }

    val safeStepIndex = if (timelineSteps.isEmpty()) 0 else stepIndex.coerceIn(0, timelineSteps.lastIndex)
    val activeStep = timelineSteps.getOrNull(safeStepIndex)

    val activeRadarFrame = (activeStep as? MapTimelineStep.RadarStep)?.frame
    val activeGridSliceIndex = (activeStep as? MapTimelineStep.GridStep)?.sliceIndex

    // Preload next 1-2 RainViewer radar frames when on radar segment
    val preloadRadarFrames = remember(timelineSteps, safeStepIndex) {
        if (timelineSteps.size <= 1) {
            emptyList()
        } else {
            (1..2).mapNotNull { offset ->
                val step = timelineSteps[(safeStepIndex + offset) % timelineSteps.size]
                (step as? MapTimelineStep.RadarStep)?.frame
            }.distinct()
        }
    }

    // Pack tiny 8×8 16-bit data texture synchronously (<0.01ms, cached) for native-res AGSL shader
    val activePackedGridTexture = remember(activeGrid, activeGridSliceIndex) {
        val grid = activeGrid
        val sliceIdx = activeGridSliceIndex
        if (grid != null && sliceIdx != null) {
            gridTextureCache.getOrPack(grid, sliceIdx)
        } else {
            null
        }
    }

    val temperaturePills = remember(activeGrid, activeGridSliceIndex, activeLayer) {
        if (activeLayer == WeatherMapLayer.TEMPERATURE && activeGrid != null && activeGridSliceIndex != null) {
            SpatialGridRenderer.extractTemperaturePills(activeGrid, activeGridSliceIndex)
        } else {
            emptyList()
        }
    }

    // Sample live layer metric at the active city for crisp header readout & city temp badge
    val citySampledValue = remember(activeGrid, activeGridSliceIndex, latitude, longitude) {
        val grid = activeGrid
        val sliceIdx = activeGridSliceIndex
        if (grid != null && sliceIdx != null) {
            SpatialGridRenderer.sampleScalarAt(grid, sliceIdx, latitude, longitude)
        } else {
            null
        }
    }

    val cityTempOverlay = remember(activeLayer, citySampledValue) {
        if (activeLayer == WeatherMapLayer.TEMPERATURE) citySampledValue else null
    }

    // Smooth timeline playback loop
    LaunchedEffect(isPlaying, timelineSteps) {
        if (!isPlaying || timelineSteps.size <= 1) return@LaunchedEffect
        while (true) {
            val idx = stepIndex.coerceIn(0, timelineSteps.lastIndex)
            val isLast = idx >= timelineSteps.lastIndex
            val currentIsRadar = timelineSteps[idx] is MapTimelineStep.RadarStep
            val stepDelay = when {
                isLast -> 1_250L
                currentIsRadar -> 560L
                else -> 680L
            }
            delay(stepDelay)
            stepIndex = if (idx >= timelineSteps.lastIndex) 0 else idx + 1
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RadarDarkCanvasColor),
        ) {
            // Interactive pan + focal-point pinch-to-zoom multi-layer canvas (z = 3..17)
            MultiLayerMapCanvas(
                centerLat = centerLat,
                centerLon = centerLon,
                pinLat = latitude,
                pinLon = longitude,
                zoom = zoom,
                basemapStyle = basemapStyle,
                activeLayer = activeLayer,
                radarHost = radarTimeline?.host,
                activeRadarFrame = activeRadarFrame,
                preloadRadarFrames = preloadRadarFrames,
                spatialGrid = activeGrid,
                activeGridSliceIndex = activeGridSliceIndex,
                packedGridTexture = activePackedGridTexture,
                temperaturePills = temperaturePills,
                cityTempOverlay = cityTempOverlay,
                xemaStations = xemaStations,
                xemaMode = xemaMode,
                selectedXemaCode = selectedXemaStation?.station?.code,
                windUnit = windUnit,
                baseTileSizeDp = interactiveTileSizeDp,
                paddingTiles = 0,
                animateWindStreamlines = activeLayer == WeatherMapLayer.WIND &&
                    activeGrid != null &&
                    activeGridSliceIndex != null,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(baseTileSizePx) {
                        detectTapGestures { tap ->
                            isLayerMenuOpen = false
                            if (latestXemaMode == XemaMapDisplayMode.OFF || latestCanvasSize.width <= 0 || latestCanvasSize.height <= 0) {
                                return@detectTapGestures
                            }
                            val vp = RadarProjection.computeVisibleTiles(
                                centerLat = latestCenterLat,
                                centerLon = latestCenterLon,
                                zoom = latestZoom,
                                widthPx = latestCanvasSize.width.toFloat(),
                                heightPx = latestCanvasSize.height.toFloat(),
                                baseTileSizePx = baseTileSizePx,
                                paddingTiles = 0,
                            )
                            val hit = hitTestXemaStation(
                                tapOffset = tap,
                                stations = latestXemaStations,
                                mode = latestXemaMode,
                                viewport = vp,
                                canvasWidthPx = latestCanvasSize.width.toFloat(),
                                canvasHeightPx = latestCanvasSize.height.toFloat(),
                                maxRadiusPx = tapHitRadiusPx,
                            )
                            selectedXemaStation = hit
                        }
                    }
                    .pointerInput(baseTileSizePx) {
                        detectTransformGestures { centroid, pan, zoomChange, _ ->
                            isLayerMenuOpen = false
                            val w = canvasSize.width.toFloat()
                            val h = canvasSize.height.toFloat()
                            if (w <= 0f || h <= 0f) return@detectTransformGestures

                            val oldZoom = zoom
                            val zoomDelta = if (zoomChange > 0f && zoomChange != 1f) {
                                (ln(zoomChange.toDouble()) / ln(2.0)).toFloat()
                            } else {
                                0f
                            }
                            val newZoom = (oldZoom + zoomDelta).coerceIn(
                                RadarProjection.MIN_ZOOM,
                                RadarProjection.MAX_ZOOM,
                            )

                            val oldWorldPx = baseTileSizePx * 2.0.pow(oldZoom.toDouble())
                            val newWorldPx = baseTileSizePx * 2.0.pow(newZoom.toDouble())

                            val (cx, cy) = RadarProjection.latLonToTileXY(centerLat, centerLon, 0.0)
                            val dxCentroid = centroid.x - w * 0.5f
                            val dyCentroid = centroid.y - h * 0.5f

                            val anchorWorldX = cx + dxCentroid / oldWorldPx
                            val anchorWorldY = cy + dyCentroid / oldWorldPx

                            val nextCx = anchorWorldX - (dxCentroid + pan.x) / newWorldPx
                            val nextCy = (anchorWorldY - (dyCentroid + pan.y) / newWorldPx)
                                .coerceIn(0.02, 0.98)

                            val (nextLat, nextLon) = RadarProjection.tileXYToLatLon(nextCx, nextCy, 0.0)
                            centerLat = nextLat
                            centerLon = nextLon
                            zoom = newZoom
                        }
                    },
            )

            // Top floating glass header bar + Apple-style layer stack switcher
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // City name + active layer subtitle + live value readout
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(18.dp))
                            .background(RadarGlassBg)
                            .border(1.dp, RadarGlassBorder, RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = cityName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TempsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val cityReadout = formatCityLayerReadout(
                            layer = activeLayer,
                            value = citySampledValue,
                            windUnit = windUnit,
                        )
                        val subtitle = if (cityReadout != null) {
                            "${layerTitleCatalan(activeLayer)} · $cityReadout"
                        } else {
                            layerTitleCatalan(activeLayer)
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = TempsColors.AccentCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // XEMA live station overlay toggle button
                        if (xemaMapRepository != null) {
                            val xemaOn = xemaMode != XemaMapDisplayMode.OFF
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (xemaOn) Color(0xFF34C759).copy(alpha = 0.28f) else RadarGlassBg,
                                    )
                                    .border(
                                        1.dp,
                                        if (xemaOn) Color(0xFF5AE880) else RadarGlassBorder,
                                        CircleShape,
                                    )
                                    .clickable {
                                        isLayerMenuOpen = false
                                        if (xemaOn) {
                                            xemaMode = XemaMapDisplayMode.OFF
                                            selectedXemaStation = null
                                        } else {
                                            xemaMode = when (activeLayer) {
                                                WeatherMapLayer.TEMPERATURE -> XemaMapDisplayMode.TEMPERATURE
                                                WeatherMapLayer.WIND -> XemaMapDisplayMode.WIND
                                                else -> XemaMapDisplayMode.DOTS
                                            }
                                        }
                                    }
                                    .padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sensors,
                                    contentDescription = "Estacions XEMA",
                                    tint = if (xemaOn) Color(0xFF5AE880) else Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "XEMA",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = Color.White,
                                )
                            }
                        }

                        // Recenter icon pill
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(RadarGlassBg)
                                .border(1.dp, RadarGlassBorder, CircleShape)
                                .clickable {
                                    isLayerMenuOpen = false
                                    centerLat = latitude
                                    centerLon = longitude
                                    zoom = 7.6f
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = "Centrar a $cityName",
                                tint = TempsColors.AccentCyan,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        // Apple Weather-style floating layer switcher stack button
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isLayerMenuOpen) Color(0xFF0A84FF) else RadarGlassBg,
                                )
                                .border(
                                    1.dp,
                                    if (isLayerMenuOpen) Color.White.copy(alpha = 0.45f) else RadarGlassBorder,
                                    CircleShape,
                                )
                                .clickable { isLayerMenuOpen = !isLayerMenuOpen },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = "Capes del mapa",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        // Dismiss button
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(RadarGlassBg)
                                .border(1.dp, RadarGlassBorder, CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.sheet_close),
                                tint = TempsColors.TextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Floating Apple Weather dark glass layer menu
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isLayerMenuOpen,
                        enter = fadeIn(tween(150)) + scaleIn(
                            initialScale = 0.92f,
                            transformOrigin = TransformOrigin(1f, 0f),
                            animationSpec = tween(170),
                        ),
                        exit = fadeOut(tween(120)) + scaleOut(
                            targetScale = 0.94f,
                            transformOrigin = TransformOrigin(1f, 0f),
                            animationSpec = tween(120),
                        ),
                    ) {
                        AppleLayerSwitcherMenu(
                            activeLayer = activeLayer,
                            basemapStyle = basemapStyle,
                            onSelectLayer = { chosen ->
                                activeLayer = chosen
                                isLayerMenuOpen = false
                            },
                            onSelectBasemap = { style ->
                                basemapStyle = style
                            },
                        )
                    }
                }

                // XEMA display mode selector bar when live stations overlay is active
                AnimatedVisibility(
                    visible = xemaMode != XemaMapDisplayMode.OFF && !isLayerMenuOpen,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(120)),
                ) {
                    XemaModeChipBar(
                        activeMode = xemaMode,
                        isLoading = isXemaLoading,
                        stationCount = xemaStations.size,
                        onSelectMode = { chosen -> xemaMode = chosen },
                        onRefresh = { xemaRefreshNonce++ },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                // Subtle non-blocking loading chip when fetching 6×6 spatial grid
                AnimatedVisibility(
                    visible = isGridLoading && !isLayerMenuOpen,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                ) {
                    Row(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clip(CircleShape)
                            .background(RadarGlassBg)
                            .border(1.dp, RadarGlassBorder, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 1.8.dp,
                            color = TempsColors.AccentCyan,
                        )
                        Text(
                            text = "Actualitzant ${layerTitleCatalan(activeLayer).lowercase(CatalanLocale)}…",
                            style = MaterialTheme.typography.labelSmall,
                            color = TempsColors.TextSecondary,
                        )
                    }
                }
            }

            // Right-edge compact glass +/- zoom controls
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(RadarGlassBg)
                    .border(1.dp, RadarGlassBorder, RoundedCornerShape(20.dp)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable {
                            zoom = (zoom + 1.0f).coerceAtMost(RadarProjection.MAX_ZOOM)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Apropa",
                        tint = TempsColors.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(1.dp)
                        .background(RadarGlassBorder),
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable {
                            zoom = (zoom - 1.0f).coerceAtLeast(RadarProjection.MIN_ZOOM)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Allunya",
                        tint = TempsColors.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Center non-blocking loading or retry state ONLY if active layer has zero timeline frames
            val showCenterLoading = timelineSteps.isEmpty() && (isLoading || isGridLoading)
            val showCenterError = timelineSteps.isEmpty() && !isLoading && !isGridLoading &&
                (gridErrorLayer == activeLayer || activeLayer == WeatherMapLayer.PRECIPITATION)

            if (showCenterLoading) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .background(RadarGlassBg)
                        .border(1.dp, RadarGlassBorder, RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = TempsColors.AccentCyan,
                    )
                    Text(
                        text = stringResource(R.string.loading_weather),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TempsColors.TextPrimary,
                    )
                }
            } else if (showCenterError) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .background(RadarGlassBg)
                        .border(1.dp, RadarGlassBorder, RoundedCornerShape(20.dp))
                        .clickable {
                            if (activeLayer == WeatherMapLayer.PRECIPITATION) onRetry()
                            gridRetryNonce++
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (activeLayer == WeatherMapLayer.PRECIPITATION) {
                            stringResource(R.string.radar_unavailable)
                        } else {
                            "Capa no disponible ara mateix"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TempsColors.TextSecondary,
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(TempsColors.AccentCyan.copy(alpha = 0.22f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = TempsColors.AccentCyan,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.action_retry),
                            style = MaterialTheme.typography.labelLarge,
                            color = TempsColors.AccentCyan,
                        )
                    }
                }
            }

            // Bottom floating glass timeline + dynamic layer legend panel (or selected XEMA station card)
            val currentSelectedXema = selectedXemaStation
            if (currentSelectedXema != null) {
                XemaStationDetailCard(
                    entry = currentSelectedXema,
                    history = selectedStationHistory,
                    isLoadingHistory = isHistoryLoading,
                    windUnit = windUnit,
                    onDismiss = { selectedXemaStation = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = buildString {
                        append("Esri")
                        if (activeLayer == WeatherMapLayer.PRECIPITATION) append(" · RainViewer")
                        append(" · Open-Meteo")
                        if (xemaMode != XemaMapDisplayMode.OFF) append(" · Meteocat XEMA")
                    },
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(end = 6.dp, bottom = 6.dp),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(RadarGlassBg)
                        .border(1.dp, RadarGlassBorder, RoundedCornerShape(22.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Play/Pause + Slider + Local Catalan timestamp + Radar real / Previsió badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val canPlay = timelineSteps.size > 1
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (canPlay) Color.White.copy(alpha = 0.16f)
                                    else Color.White.copy(alpha = 0.06f),
                                )
                                .border(1.dp, RadarGlassBorder, CircleShape)
                                .clickable(enabled = canPlay) {
                                    val nextPlaying = !isPlaying
                                    if (nextPlaying) hasUserScrubbed = true
                                    isPlaying = nextPlaying
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isPlaying && canPlay) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying && canPlay) R.string.radar_pause else R.string.radar_play,
                                ),
                                tint = if (canPlay) TempsColors.TextPrimary else TempsColors.TextTertiary,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        if (timelineSteps.size > 1) {
                            Slider(
                                value = safeStepIndex.toFloat(),
                                onValueChange = { rawValue ->
                                    isPlaying = false
                                    hasUserScrubbed = true
                                    stepIndex = rawValue.roundToInt().coerceIn(0, timelineSteps.lastIndex)
                                },
                                valueRange = 0f..timelineSteps.lastIndex.toFloat(),
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = TempsColors.AccentCyan,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                                    activeTickColor = Color.Transparent,
                                    inactiveTickColor = Color.Transparent,
                                ),
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        // Catalan local timestamp + Radar real / Previsió badge
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = activeStep?.let { formatCatalanMapTime(it.epochSeconds) } ?: "--:--",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = TempsColors.TextPrimary,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val isLiveRadar = activeStep?.isLiveRadar == true
                            val badgeBg = if (isLiveRadar) {
                                Color(0xFF34C759).copy(alpha = 0.20f)
                            } else {
                                TempsColors.AccentCyan.copy(alpha = 0.20f)
                            }
                            val badgeTint = if (isLiveRadar) {
                                Color(0xFF5AE880)
                            } else {
                                TempsColors.AccentCyan
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badgeBg)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (isLiveRadar) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(badgeTint),
                                    )
                                }
                                Text(
                                    text = if (isLiveRadar) "Radar real" else "Previsió",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeTint,
                                )
                            }
                        }
                    }

                    // Dynamic Layer Legend Bar (distinct scale for past RainViewer radar vs forecast)
                    LayerLegendBar(
                        layer = activeLayer,
                        windUnit = windUnit,
                        isLiveRadar = activeStep?.isLiveRadar == true,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppleLayerSwitcherMenu(
    activeLayer: WeatherMapLayer,
    basemapStyle: BasemapStyle,
    onSelectLayer: (WeatherMapLayer) -> Unit,
    onSelectBasemap: (BasemapStyle) -> Unit,
) {
    val items = remember {
        listOf(
            LayerMenuItem(WeatherMapLayer.PRECIPITATION, "Precipitació", Icons.Rounded.WaterDrop, Color(0xFF5AC8FA)),
            LayerMenuItem(WeatherMapLayer.TEMPERATURE, "Temperatura", Icons.Rounded.Thermostat, Color(0xFFFF9F0A)),
            LayerMenuItem(WeatherMapLayer.WIND, "Vent", Icons.Rounded.Air, Color(0xFF38D9A9)),
            LayerMenuItem(WeatherMapLayer.AIR_QUALITY, "Qualitat de l'aire", Icons.Rounded.Grain, Color(0xFFA3E635)),
        )
    }

    Column(
        modifier = Modifier
            .widthIn(min = 228.dp, max = 264.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(RadarGlassMenuBg)
            .border(1.dp, RadarGlassBorder, RoundedCornerShape(18.dp))
            .padding(vertical = 6.dp),
    ) {
        items.forEachIndexed { index, item ->
            val selected = item.layer == activeLayer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onSelectLayer(item.layer) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = if (selected) item.accentColor else TempsColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (selected) Color.White else TempsColors.TextSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = TempsColors.AccentCyan,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            if (index < items.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(0.5.dp)
                        .background(Color.White.copy(alpha = 0.10f)),
                )
            }
        }

        // Section separator + compact Basemap Style segmented toggle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp)
                .height(0.75.dp)
                .background(Color.White.copy(alpha = 0.14f)),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "MAPA DE FONS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    letterSpacing = 0.7.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextTertiary,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BasemapSegmentChip(
                    label = "Satèl·lit fosc",
                    icon = Icons.Rounded.SatelliteAlt,
                    selected = basemapStyle == BasemapStyle.DARK_SATELLITE,
                    onClick = { onSelectBasemap(BasemapStyle.DARK_SATELLITE) },
                    modifier = Modifier.weight(1f),
                )
                BasemapSegmentChip(
                    label = "Topogràfic",
                    icon = Icons.Rounded.Terrain,
                    selected = basemapStyle == BasemapStyle.TOPOGRAPHIC,
                    onClick = { onSelectBasemap(BasemapStyle.TOPOGRAPHIC) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BasemapSegmentChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) Color(0xFF0A84FF) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color.White else TempsColors.TextSecondary,
            modifier = Modifier.size(13.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) Color.White else TempsColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private data class LayerMenuItem(
    val layer: WeatherMapLayer,
    val label: String,
    val icon: ImageVector,
    val accentColor: Color,
)

@Composable
private fun LayerLegendBar(
    layer: WeatherMapLayer,
    windUnit: WindUnit,
    isLiveRadar: Boolean = false,
) {
    val (subtitle, colors, labels) = remember(layer, windUnit, isLiveRadar) {
        when (layer) {
            WeatherMapLayer.PRECIPITATION -> {
                if (isLiveRadar) {
                    Triple(
                        "Reflectivitat radar · mm/h",
                        PrecipRadarLegendColors,
                        listOf("Feble · 0,2", "Mod. · 2", "Forta · 8", "Torr. · 25", "Calamarsa"),
                    )
                } else {
                    Triple(
                        "Intensitat prevista · mm/h",
                        PrecipLegendColors,
                        listOf("0,1", "1", "5", "15", "30+ mm/h"),
                    )
                }
            }

            WeatherMapLayer.TEMPERATURE -> {
                Triple(
                    "Temperatura (°C)",
                    TempLegendColors,
                    listOf("-10°", "0°", "10°", "20°", "30°+"),
                )
            }

            WeatherMapLayer.WIND -> {
                val unitTag = when (windUnit) {
                    WindUnit.KMH -> "km/h"
                    WindUnit.MS -> "m/s"
                    WindUnit.KT -> "kt"
                }
                val kmhTicks = listOf(0.0, 20.0, 40.0, 60.0, 80.0)
                val formattedTicks = kmhTicks.mapIndexed { idx, kmh ->
                    val converted = windUnit.convertFromKmh(kmh).roundToInt()
                    if (idx == kmhTicks.lastIndex) "$converted+ $unitTag" else "$converted"
                }
                Triple("Velocitat del vent ($unitTag)", WindLegendColors, formattedTicks)
            }

            WeatherMapLayer.AIR_QUALITY -> {
                Triple(
                    "Índex europeu (EAQI)",
                    AqiLegendColors,
                    listOf("Bona", "Acceptable", "Moderada", "Dolenta", "Molt dolenta"),
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = TempsColors.TextSecondary.copy(alpha = 0.80f),
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.horizontalGradient(colors)),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            labels.forEach { tick ->
                Text(
                    text = tick,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum",
                        fontSize = 10.sp,
                    ),
                    color = TempsColors.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MultiLayerMapCanvas(
    centerLat: Double,
    centerLon: Double,
    pinLat: Double,
    pinLon: Double,
    zoom: Float,
    basemapStyle: BasemapStyle,
    activeLayer: WeatherMapLayer,
    radarHost: String?,
    activeRadarFrame: RadarFrame?,
    preloadRadarFrames: List<RadarFrame>,
    spatialGrid: SpatialGridData?,
    activeGridSliceIndex: Int?,
    packedGridTexture: PackedGridTexture?,
    temperaturePills: List<GridTemperaturePill>,
    cityTempOverlay: Float?,
    xemaStations: List<XemaMapStation> = emptyList(),
    xemaMode: XemaMapDisplayMode = XemaMapDisplayMode.OFF,
    selectedXemaCode: String? = null,
    windUnit: WindUnit = WindUnit.KMH,
    baseTileSizeDp: Float,
    paddingTiles: Int,
    animateWindStreamlines: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tileCache = remember(context) { RadarTileCache.getInstance(context) }
    val density = LocalDensity.current
    val baseTileSizePx = with(density) { baseTileSizeDp.dp.toPx() }

    val spatialAgslRenderer = remember { NativeAgslSpatialGridRenderer() }
    val rainViewerSmoothingRenderer = remember { RainViewerAgslSmoothingRenderer() }

    val pillTypeface = remember(context) {
        runCatching { ResourcesCompat.getFont(context, R.font.font_semibold) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var tileRevision by remember { mutableIntStateOf(0) }

    val pulseTransition = rememberInfiniteTransition(label = "radarPinPulse")
    val pulseProgress by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseProgress",
    )

    val viewport = remember(centerLat, centerLon, zoom, canvasSize, baseTileSizePx, paddingTiles) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) {
            null
        } else {
            RadarProjection.computeVisibleTiles(
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                widthPx = canvasSize.width.toFloat(),
                heightPx = canvasSize.height.toFloat(),
                baseTileSizePx = baseTileSizePx,
                paddingTiles = paddingTiles,
            )
        }
    }

    // Wind streamline particle engine driven by withFrameNanos (0 recompositions/frame, zoom-scaled!)
    val windStreamlines = remember { WindStreamlineState(maxParticleCount = 210, maxTrailLength = 12) }
    val windFrameTick = remember { mutableLongStateOf(0L) }

    LaunchedEffect(animateWindStreamlines, spatialGrid, activeGridSliceIndex, viewport, canvasSize, zoom) {
        if (!animateWindStreamlines) return@LaunchedEffect
        val grid = spatialGrid ?: return@LaunchedEffect
        val sliceIdx = activeGridSliceIndex ?: return@LaunchedEffect
        val vp = viewport ?: return@LaunchedEffect
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        if (w <= 0f || h <= 0f) return@LaunchedEffect

        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    windStreamlines.step(
                        dtSeconds = dt,
                        grid = grid,
                        sliceIndex = sliceIdx,
                        viewport = vp,
                        widthPx = w,
                        heightPx = h,
                        zoom = zoom,
                    )
                    windFrameTick.longValue = frameNanos
                }
                lastNanos = frameNanos
            }
        }
    }

    // Stable coordinate key for slippy tile loading
    val tileSetKey = remember(viewport) {
        viewport?.tiles?.map { Triple(it.z, it.x, it.y) }
    }

    // Load Esri World Imagery / World Topo base tiles + World Boundaries & Places reference tiles
    LaunchedEffect(tileSetKey, basemapStyle) {
        val slots = viewport?.tiles ?: return@LaunchedEffect
        for (slot in slots) {
            if (tileCache.peekBaseTile(basemapStyle, slot.z, slot.x, slot.y) == null) {
                launch {
                    if (tileCache.getBaseTile(basemapStyle, slot.z, slot.x, slot.y) != null) {
                        tileRevision++
                    }
                }
            }
            if (tileCache.peekReferenceTile(slot.z, slot.x, slot.y) == null) {
                launch {
                    if (tileCache.getReferenceTile(slot.z, slot.x, slot.y) != null) {
                        tileRevision++
                    }
                }
            }
        }
    }

    // Load active RainViewer radar tiles (or deduplicated z=7 parent 512×512 Bitmaps when z > 7)
    val activeFramePath = activeRadarFrame?.path
    LaunchedEffect(tileSetKey, radarHost, activeFramePath) {
        val host = radarHost ?: return@LaunchedEffect
        val framePath = activeFramePath ?: return@LaunchedEffect
        val vp = viewport ?: return@LaunchedEffect
        val slots = vp.tiles
        if (slots.isEmpty()) return@LaunchedEffect

        if (vp.tileZoom > RadarProjection.MAX_RADAR_TILE_ZOOM) {
            val deltaZ = vp.tileZoom - RadarProjection.MAX_RADAR_TILE_ZOOM
            val seenParents = HashSet<Long>(8)
            for (slot in slots) {
                val px = slot.x shr deltaZ
                val py = slot.y shr deltaZ
                val packed = (px.toLong() shl 32) or (py.toLong() and 0xFFFF_FFFFL)
                if (seenParents.add(packed) && tileCache.peekRadarParentBitmap(framePath, px, py) == null) {
                    launch {
                        if (tileCache.getRadarParentBitmap(host, framePath, px, py) != null) {
                            tileRevision++
                        }
                    }
                }
            }
        } else {
            for (slot in slots) {
                if (tileCache.peekRadarTile(framePath, slot.z, slot.x, slot.y) == null) {
                    launch {
                        if (tileCache.getRadarTile(host, framePath, slot.z, slot.x, slot.y) != null) {
                            tileRevision++
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(tileSetKey, radarHost, preloadRadarFrames) {
        val host = radarHost ?: return@LaunchedEffect
        val slots = viewport?.tiles ?: return@LaunchedEffect
        if (preloadRadarFrames.isEmpty()) return@LaunchedEffect
        for (frame in preloadRadarFrames) {
            launch {
                tileCache.preloadRadarFrame(host = host, framePath = frame.path, tiles = slots)
            }
        }
    }

    // Reusable Paint & scratch arrays for temperature grid pills (zero draw-pass allocation)
    val pillBgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(214, 14, 23, 40)
            style = Paint.Style.FILL
        }
    }
    val pillBorderPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(72, 255, 255, 255)
            style = Paint.Style.STROKE
        }
    }
    val pillDotPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }
    val pillTextPaint = remember(pillTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = pillTypeface
            textAlign = Paint.Align.LEFT
        }
    }
    val pillRect = remember { RectF() }
    val drawnPillX = remember { FloatArray(32) }
    val drawnPillY = remember { FloatArray(32) }
    val xemaPaints = remember(pillTypeface) { XemaCanvasPaints(pillTypeface) }

    val baseColorFilter = remember(basemapStyle) { BasemapColorFilters.forStyle(basemapStyle) }

    Canvas(
        modifier = modifier.onSizeChanged { canvasSize = it },
    ) {
        // Subscribe draw pass cleanly to tile loads and wind animation ticks
        val currentRevision = tileRevision
        if (currentRevision < 0) return@Canvas
        val activeWindTick = if (animateWindStreamlines) windFrameTick.longValue else 0L
        if (activeWindTick < 0L) return@Canvas

        drawRect(color = RadarDarkCanvasColor)

        val currentViewport = viewport ?: return@Canvas
        val framePath = activeRadarFrame?.path

        // LAYER 1 (Bottom): High-Res Esri World Imagery / World Topo with GPU ColorFilter & multi-level fallback
        for (slot in currentViewport.tiles) {
            val dstOffset = IntOffset(floor(slot.leftPx).toInt(), floor(slot.topPx).toInt())
            val dstSize = IntSize(ceil(slot.sizePx).toInt() + 1, ceil(slot.sizePx).toInt() + 1)
            val resolved = tileCache.peekBaseTileWithFallback(
                style = basemapStyle,
                z = slot.z,
                x = slot.x,
                y = slot.y,
                maxLevelsUp = 4,
            ) ?: continue
            drawImage(
                image = resolved.image,
                srcOffset = resolved.srcOffset,
                srcSize = resolved.srcSize,
                dstOffset = dstOffset,
                dstSize = dstSize,
                filterQuality = FilterQuality.High,
                colorFilter = baseColorFilter,
            )
        }

        // LAYER 2 (Middle): Active Weather Layer (RainViewer Radar OR Native AGSL Spatial Grid + Wind Streamlines)
        if (!framePath.isNullOrBlank()) {
            if (currentViewport.tileZoom > RadarProjection.MAX_RADAR_TILE_ZOOM) {
                // Overzoomed past z=7: draw each visible 512×512 z=7 parent tile via native AGSL bicubic smoother
                val parentZoom = RadarProjection.MAX_RADAR_TILE_ZOOM
                val scale = (1 shl (currentViewport.tileZoom - parentZoom)).toFloat()
                val parentDrawSizePx = currentViewport.tileDrawSizePx * scale
                val parentCenterX = currentViewport.centerTileX / scale
                val parentCenterY = currentViewport.centerTileY / scale
                val halfParentX = (size.width * 0.5f) / parentDrawSizePx
                val halfParentY = (size.height * 0.5f) / parentDrawSizePx
                val minPX = floor(parentCenterX - halfParentX).toInt()
                val maxPX = floor(parentCenterX + halfParentX).toInt()
                val maxValidP = (1 shl parentZoom) - 1
                val minPY = floor(parentCenterY - halfParentY).toInt().coerceIn(0, maxValidP)
                val maxPY = floor(parentCenterY + halfParentY).toInt().coerceIn(0, maxValidP)
                val overzoomFactor = ((zoom - parentZoom.toFloat()) / 4f).coerceIn(0f, 1f)

                for (py in minPY..maxPY) {
                    for (px in minPX..maxPX) {
                        val wrappedPX = RadarProjection.wrapTileX(px, parentZoom)
                        val parentBmp = tileCache.peekRadarParentBitmap(framePath, wrappedPX, py) ?: continue
                        val leftPx = (size.width * 0.5f) + ((px - parentCenterX).toFloat() * parentDrawSizePx)
                        val topPx = (size.height * 0.5f) + ((py - parentCenterY).toFloat() * parentDrawSizePx)
                        rainViewerSmoothingRenderer.drawSmoothedParentTile(
                            scope = this,
                            parentBitmap = parentBmp,
                            tileLeft = leftPx,
                            tileTop = topPx,
                            tileSizePx = parentDrawSizePx,
                            alpha = 0.78f,
                            overzoomFactor = overzoomFactor,
                        )
                    }
                }
            } else {
                for (slot in currentViewport.tiles) {
                    val radarImg = tileCache.peekRadarTile(framePath, slot.z, slot.x, slot.y) ?: continue
                    drawImage(
                        image = radarImg,
                        dstOffset = IntOffset(floor(slot.leftPx).toInt(), floor(slot.topPx).toInt()),
                        dstSize = IntSize(ceil(slot.sizePx).toInt() + 1, ceil(slot.sizePx).toInt() + 1),
                        alpha = 0.78f,
                        filterQuality = FilterQuality.High,
                    )
                }
            }
        } else if (packedGridTexture != null && spatialGrid != null) {
            val rect = RadarProjection.geoBoundsToScreenRect(
                bounds = spatialGrid.bounds,
                viewport = currentViewport,
                canvasWidthPx = size.width,
                canvasHeightPx = size.height,
            )
            spatialAgslRenderer.drawInto(
                scope = this,
                texture = packedGridTexture,
                rect = rect,
            )
        }

        // Animated 120 fps wind flow streamlines (under Reference Labels so city names stay crisp!)
        if (animateWindStreamlines) {
            windStreamlines.drawInto(this, density.density, zoom)
        }

        // LAYER 3 (Top Map Layer): Esri World Boundaries & Places Labels ALWAYS ON TOP of every weather layer!
        for (slot in currentViewport.tiles) {
            val resolvedRef = tileCache.peekReferenceTileWithFallback(
                z = slot.z,
                x = slot.x,
                y = slot.y,
                maxLevelsUp = 3,
            ) ?: continue
            drawImage(
                image = resolvedRef.image,
                srcOffset = resolvedRef.srcOffset,
                srcSize = resolvedRef.srcSize,
                dstOffset = IntOffset(floor(slot.leftPx).toInt(), floor(slot.topPx).toInt()),
                dstSize = IntSize(ceil(slot.sizePx).toInt() + 1, ceil(slot.sizePx).toInt() + 1),
                filterQuality = FilterQuality.High,
            )
        }

        // LAYER 4A: Crisp dark-backed temperature pills on sampled 8×8 grid points (with overlap pruning)
        val (pinX, pinY) = RadarProjection.latLonToScreenPx(
            latitude = pinLat,
            longitude = pinLon,
            viewport = currentViewport,
            canvasWidthPx = size.width,
            canvasHeightPx = size.height,
        )

        if (activeLayer == WeatherMapLayer.TEMPERATURE &&
            temperaturePills.isNotEmpty() &&
            xemaMode != XemaMapDisplayMode.TEMPERATURE
        ) {
            val minPinClearancePx = 44.dp.toPx()
            val minPillSpacingPx = 56.dp.toPx()
            val edgeMarginPx = 28.dp.toPx()
            var drawnCount = 0
            for (pill in temperaturePills) {
                if (drawnCount >= drawnPillX.size) break
                val (px, py) = RadarProjection.latLonToScreenPx(
                    latitude = pill.latitude,
                    longitude = pill.longitude,
                    viewport = currentViewport,
                    canvasWidthPx = size.width,
                    canvasHeightPx = size.height,
                )
                if (px < edgeMarginPx || px > size.width - edgeMarginPx ||
                    py < edgeMarginPx || py > size.height - edgeMarginPx
                ) continue
                // Keep clean spacing around active city marker
                if (abs(px - pinX) < minPinClearancePx && abs(py - pinY) < minPinClearancePx) continue

                // Prevent adjacent 8×8 grid pills from overlapping at any zoom level
                var overlaps = false
                for (k in 0 until drawnCount) {
                    if (abs(px - drawnPillX[k]) < minPillSpacingPx &&
                        abs(py - drawnPillY[k]) < (minPillSpacingPx * 0.62f)
                    ) {
                        overlaps = true
                        break
                    }
                }
                if (overlaps) continue

                drawnPillX[drawnCount] = px
                drawnPillY[drawnCount] = py
                drawnCount++

                drawTemperaturePill(
                    centerX = px,
                    centerY = py,
                    tempCelsius = pill.tempCelsius,
                    accentColor = pill.accentColor,
                    isHighlighted = false,
                    bgPaint = pillBgPaint,
                    borderPaint = pillBorderPaint,
                    dotPaint = pillDotPaint,
                    textPaint = pillTextPaint,
                    rectF = pillRect,
                )
            }
        }

        // LAYER 4A+: Live Meteocat XEMA stations overlay
        if (xemaMode != XemaMapDisplayMode.OFF && xemaStations.isNotEmpty()) {
            drawXemaStationsLayer(
                stations = xemaStations,
                mode = xemaMode,
                selectedCode = selectedXemaCode,
                viewport = currentViewport,
                canvasWidthPx = size.width,
                canvasHeightPx = size.height,
                windUnit = windUnit,
                paints = xemaPaints,
            )
        }

        // LAYER 4B: Active City Location Pin (or highlighted temperature badge on TEMPERATURE layer)
        if (activeLayer == WeatherMapLayer.TEMPERATURE && cityTempOverlay != null) {
            drawLocationMarker(
                center = Offset(pinX, pinY),
                pulseProgress = pulseProgress,
            )
            drawTemperaturePill(
                centerX = pinX,
                centerY = pinY - 22.dp.toPx(),
                tempCelsius = cityTempOverlay,
                accentColor = SpatialGridRenderer.temperatureAccentColor(cityTempOverlay),
                isHighlighted = true,
                bgPaint = pillBgPaint,
                borderPaint = pillBorderPaint,
                dotPaint = pillDotPaint,
                textPaint = pillTextPaint,
                rectF = pillRect,
            )
        } else {
            drawLocationMarker(
                center = Offset(pinX, pinY),
                pulseProgress = pulseProgress,
            )
        }
    }
}

private fun DrawScope.drawTemperaturePill(
    centerX: Float,
    centerY: Float,
    tempCelsius: Float,
    accentColor: Color,
    isHighlighted: Boolean,
    bgPaint: Paint,
    borderPaint: Paint,
    dotPaint: Paint,
    textPaint: Paint,
    rectF: RectF,
) {
    val label = "${tempCelsius.roundToInt()}°"
    textPaint.textSize = (if (isHighlighted) 13.sp else 11.5.sp).toPx()
    val textWidth = textPaint.measureText(label)
    val fm = textPaint.fontMetrics
    val textHeight = fm.descent - fm.ascent

    val dotRadius = (if (isHighlighted) 3.4.dp else 2.8.dp).toPx()
    val dotGap = 4.5.dp.toPx()
    val padH = (if (isHighlighted) 8.dp else 6.5.dp).toPx()
    val padV = (if (isHighlighted) 4.5.dp else 3.5.dp).toPx()

    val pillW = padH * 2f + dotRadius * 2f + dotGap + textWidth
    val pillH = padV * 2f + textHeight
    val radius = pillH * 0.5f

    rectF.set(
        centerX - pillW * 0.5f,
        centerY - pillH * 0.5f,
        centerX + pillW * 0.5f,
        centerY + pillH * 0.5f,
    )

    bgPaint.color = if (isHighlighted) {
        android.graphics.Color.argb(238, 12, 22, 42)
    } else {
        android.graphics.Color.argb(208, 14, 23, 40)
    }
    borderPaint.strokeWidth = (if (isHighlighted) 1.3.dp else 0.85.dp).toPx()
    borderPaint.color = if (isHighlighted) {
        android.graphics.Color.argb(160, 255, 255, 255)
    } else {
        android.graphics.Color.argb(72, 255, 255, 255)
    }
    dotPaint.color = accentColor.toArgb()

    val canvas = drawContext.canvas.nativeCanvas
    canvas.drawRoundRect(rectF, radius, radius, bgPaint)
    canvas.drawRoundRect(rectF, radius, radius, borderPaint)

    val dotCx = rectF.left + padH + dotRadius
    canvas.drawCircle(dotCx, centerY, dotRadius, dotPaint)

    val textX = dotCx + dotRadius + dotGap
    val baselineY = centerY - (fm.ascent + fm.descent) * 0.5f
    canvas.drawText(label, textX, baselineY, textPaint)
}

internal fun DrawScope.drawLocationMarker(
    center: Offset,
    pulseProgress: Float,
) {
    val pulseRadius = (8.dp.toPx() + 18.dp.toPx() * pulseProgress)
    val pulseAlpha = (1f - pulseProgress) * 0.42f

    drawCircle(
        color = TempsColors.AccentCyan.copy(alpha = pulseAlpha),
        radius = pulseRadius,
        center = center,
    )
    drawCircle(
        color = TempsColors.AccentCyan.copy(alpha = pulseAlpha * 0.9f),
        radius = pulseRadius,
        center = center,
        style = Stroke(width = 1.2.dp.toPx()),
    )
    drawCircle(
        color = Color(0x66000000),
        radius = 8.5.dp.toPx(),
        center = center,
    )
    drawCircle(
        color = Color.White,
        radius = 7.dp.toPx(),
        center = center,
    )
    drawCircle(
        color = RadarPinCoreColor,
        radius = 4.6.dp.toPx(),
        center = center,
    )
}

private fun buildTimelineSteps(
    layer: WeatherMapLayer,
    radarTimeline: RadarTimeline?,
    grid: SpatialGridData?,
): List<MapTimelineStep> {
    val nowEpoch = System.currentTimeMillis() / 1000L

    if (layer == WeatherMapLayer.PRECIPITATION) {
        val steps = ArrayList<MapTimelineStep>(40)
        val pastRadar = radarTimeline?.pastFrames.orEmpty()
        for (frame in pastRadar) {
            steps.add(MapTimelineStep.RadarStep(frame))
        }
        val lastRadarEpoch = pastRadar.lastOrNull()?.timeEpochSeconds ?: (nowEpoch - 1_800L)

        if (grid != null && grid.timestampsEpochSeconds.isNotEmpty()) {
            // Stitch hourly Open-Meteo precipitation forecast directly after the latest real radar frame (+24 h)
            var addedForecast = 0
            for (idx in grid.timestampsEpochSeconds.indices) {
                val ts = grid.timestampsEpochSeconds[idx]
                if (ts > lastRadarEpoch + 600L) {
                    steps.add(MapTimelineStep.GridStep(sliceIndex = idx, epochSeconds = ts))
                    addedForecast++
                    if (addedForecast >= 24) break
                }
            }
        } else if (radarTimeline != null) {
            // While 6×6 forecast grid is still loading, show RainViewer short-range nowcast frames seamlessly
            for (frame in radarTimeline.nowcastFrames) {
                steps.add(MapTimelineStep.RadarStep(frame))
            }
        }
        return steps
    }

    // TEMPERATURE, WIND, AIR_QUALITY: Ara -> +24 h hourly steps from spatial grid
    if (grid == null || grid.timestampsEpochSeconds.isEmpty()) return emptyList()
    val startIdx = grid.timestampsEpochSeconds.indexOfFirst { it >= nowEpoch - 1_800L }
        .takeIf { it >= 0 } ?: 0
    val endExclusive = (startIdx + 25).coerceAtMost(grid.timestampsEpochSeconds.size)
    return (startIdx until endExclusive).map { idx ->
        MapTimelineStep.GridStep(
            sliceIndex = idx,
            epochSeconds = grid.timestampsEpochSeconds[idx],
        )
    }
}

private fun layerTitleCatalan(layer: WeatherMapLayer): String = when (layer) {
    WeatherMapLayer.PRECIPITATION -> "Precipitació"
    WeatherMapLayer.TEMPERATURE -> "Temperatura"
    WeatherMapLayer.WIND -> "Vent"
    WeatherMapLayer.AIR_QUALITY -> "Qualitat de l'aire"
}

private fun formatCityLayerReadout(
    layer: WeatherMapLayer,
    value: Float?,
    windUnit: WindUnit,
): String? {
    val v = value ?: return null
    return when (layer) {
        WeatherMapLayer.PRECIPITATION -> {
            if (v < 0.1f) "Sense pluja"
            else "${String.format(CatalanLocale, "%.1f", v)} mm/h"
        }

        WeatherMapLayer.TEMPERATURE -> "${v.roundToInt()}°"

        WeatherMapLayer.WIND -> {
            val converted = windUnit.convertFromKmh(v.toDouble())
            val unitLabel = when (windUnit) {
                WindUnit.KMH -> "km/h"
                WindUnit.MS -> "m/s"
                WindUnit.KT -> "kt"
            }
            val num = if (windUnit == WindUnit.MS) {
                String.format(CatalanLocale, "%.1f", converted)
            } else {
                converted.roundToInt().toString()
            }
            "$num $unitLabel"
        }

        WeatherMapLayer.AIR_QUALITY -> {
            val eaqi = v.roundToInt().coerceAtLeast(0)
            val cat = when {
                eaqi <= 20 -> "Bona"
                eaqi <= 40 -> "Acceptable"
                eaqi <= 60 -> "Moderada"
                eaqi <= 80 -> "Dolenta"
                else -> "Molt dolenta"
            }
            "EAQI $eaqi · $cat"
        }
    }
}

private fun formatCatalanMapTime(epochSeconds: Long): String {
    return runCatching {
        val zone = ZoneId.systemDefault()
        val now = Instant.now().atZone(zone)
        val target = Instant.ofEpochSecond(epochSeconds).atZone(zone)
        val today = now.toLocalDate()
        val targetDate = target.toLocalDate()
        val hm = target.format(TimeFormatterHm)

        when {
            abs(epochSeconds - now.toEpochSecond()) <= 1_500L && targetDate == today -> "Ara · $hm"
            targetDate == today -> hm
            targetDate == today.plusDays(1) -> "Demà $hm"
            targetDate == today.minusDays(1) -> "Ahir $hm"
            else -> target.format(ShortDayTimeFormatter)
                .replaceFirstChar { it.titlecase(CatalanLocale) }
        }
    }.getOrDefault("--:--")
}
