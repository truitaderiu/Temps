package cat.temps.app.ui.radar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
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
import cat.temps.app.R
import cat.temps.app.domain.model.CitySearchResult
import cat.temps.app.domain.model.PinLocationInspection
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.ui.icons.WeatherConditionIcon
import cat.temps.app.ui.theme.TempsColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

private val PickerCatalanLocale: Locale = Locale.forLanguageTag("ca-ES")
private val AppleBlueAccent = Color(0xFF0A84FF)

/**
 * Full-screen dark-glass Apple-style map pin-drop location picker (`z = 3..17`).
 *
 * Uses the high-resolution Esri World Imagery (Dark Satellite) & Esri World Topo Map tile engine
 * with Esri World Boundaries & Places reference labels, smooth focal-point pinch-to-zoom up to
 * street/chalet level (`z = 17`), and pan gestures. When the user pans and releases the map,
 * an animated centered floating pin settles onto the exact crosshair target and triggers a
 * debounced (~340 ms) [onInspectPin] call displaying the suggested Catalan place name, exact
 * Copernicus DEM elevation (`1.622 m`), coordinates, live temperature + polychrome WMO icon,
 * and nearby tappable place suggestions.
 */
@Composable
fun MapLocationPickerSheet(
    initialLatitude: Double,
    initialLongitude: Double,
    onInspectPin: suspend (latitude: Double, longitude: Double) -> Result<PinLocationInspection>,
    onConfirmCity: (SavedCity) -> Unit,
    onDismiss: () -> Unit,
) {
    var centerLat by remember(initialLatitude, initialLongitude) { mutableDoubleStateOf(initialLatitude) }
    var centerLon by remember(initialLatitude, initialLongitude) { mutableDoubleStateOf(initialLongitude) }
    var zoom by remember(initialLatitude, initialLongitude) { mutableFloatStateOf(10.0f) }
    var basemapStyle by remember { mutableStateOf(BasemapStyle.DARK_SATELLITE) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var isDragging by remember { mutableStateOf(false) }

    var inspection by remember { mutableStateOf<PinLocationInspection?>(null) }
    var isInspecting by remember { mutableStateOf(true) }
    var inspectionFailed by remember { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }

    val density = LocalDensity.current
    val pickerTileSizeDp = 128f
    val baseTileSizePx = with(density) { pickerTileSizeDp.dp.toPx() }

    // Debounced pin inspection after user finishes dragging / zooming
    LaunchedEffect(centerLat, centerLon, isDragging, retryNonce) {
        if (isDragging) return@LaunchedEffect
        isInspecting = true
        inspectionFailed = false
        delay(340L)
        val result = onInspectPin(centerLat, centerLon)
        result.onSuccess { data ->
            inspection = data
            inspectionFailed = false
        }.onFailure {
            inspectionFailed = true
        }
        isInspecting = false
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
            // Interactive High-Res Dark Satellite / Topo map canvas (z = 3..17)
            PickerEsriMapCanvas(
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                basemapStyle = basemapStyle,
                baseTileSizeDp = pickerTileSizeDp,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(baseTileSizePx) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var moved = false
                            do {
                                val event = awaitPointerEvent()
                                val anyPressed = event.changes.any { it.pressed }
                                val zoomChange = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)

                                val hasTransform = zoomChange != 1f || pan != Offset.Zero
                                if (hasTransform && canvasSize.width > 0 && canvasSize.height > 0) {
                                    if (!moved) {
                                        moved = true
                                        isDragging = true
                                    }

                                    val w = canvasSize.width.toFloat()
                                    val h = canvasSize.height.toFloat()
                                    val oldZoom = zoom
                                    val zoomDelta = if (zoomChange > 0f && zoomChange != 1f) {
                                        (ln(zoomChange.toDouble()) / ln(2.0)).toFloat()
                                    } else {
                                        0f
                                    }
                                    val newZoom = (oldZoom + zoomDelta).coerceIn(
                                        RadarProjection.MIN_ZOOM,
                                        RadarProjection.PICKER_MAX_ZOOM,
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

                                    event.changes.forEach { change ->
                                        if (change.positionChanged()) change.consume()
                                    }
                                }
                            } while (anyPressed)

                            if (moved) {
                                isDragging = false
                            }
                        }
                    },
            )

            // Fixed centered Apple-style floating animated pin + crosshair dot
            AnimatedFloatingMapPin(
                isLifted = isDragging,
                modifier = Modifier.align(Alignment.Center),
            )

            // Top floating glass header bar + compact Dark Satellite / Topographic toggle pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(18.dp))
                            .background(RadarGlassBg)
                            .border(1.dp, RadarGlassBorder, RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = "Tria al mapa",
                            style = MaterialTheme.typography.titleMedium,
                            color = TempsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Mou el mapa per situar el marcador",
                            style = MaterialTheme.typography.labelSmall,
                            color = TempsColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Quick recenter button back to initial city
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(RadarGlassBg)
                                .border(1.dp, RadarGlassBorder, CircleShape)
                                .clickable {
                                    centerLat = initialLatitude
                                    centerLon = initialLongitude
                                    zoom = 10.0f
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = "Centrar a la ubicació inicial",
                                tint = TempsColors.AccentCyan,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        // Close button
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

                // Compact dark-glass basemap toggle pill (Satèl·lit fosc / Topogràfic)
                PickerBasemapTogglePill(
                    basemapStyle = basemapStyle,
                    onSelectStyle = { basemapStyle = it },
                )
            }

            // Right-edge compact glass +/- zoom controls (z = 3..17)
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
                            zoom = (zoom + 1.0f).coerceAtMost(RadarProjection.PICKER_MAX_ZOOM)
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

            // Bottom floating glass inspection card
            PinInspectionBottomCard(
                centerLat = centerLat,
                centerLon = centerLon,
                inspection = inspection,
                isDragging = isDragging,
                isInspecting = isInspecting,
                inspectionFailed = inspectionFailed,
                onRetry = { retryNonce++ },
                onConfirmPin = { data ->
                    onConfirmCity(data.toSavedCity())
                },
                onSelectNearbySuggestion = { suggestion ->
                    onConfirmCity(suggestion.toSavedCity())
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun AnimatedFloatingMapPin(
    isLifted: Boolean,
    modifier: Modifier = Modifier,
) {
    val liftOffset by animateDpAsState(
        targetValue = if (isLifted) (-14).dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pinLift",
    )
    val shadowScale by animateFloatAsState(
        targetValue = if (isLifted) 0.65f else 1.0f,
        animationSpec = tween(180),
        label = "pinShadowScale",
    )
    val ringAlpha by animateFloatAsState(
        targetValue = if (isLifted) 0.85f else 0.30f,
        animationSpec = tween(180),
        label = "pinRingAlpha",
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // Exact target ground crosshair + soft shadow anchored precisely at center (0, 0)
        Canvas(modifier = Modifier.size(34.dp)) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f

            // Ground shadow oval
            drawOval(
                color = Color(0x99000000),
                topLeft = Offset(
                    cx - (7.dp.toPx() * shadowScale),
                    cy - (3.dp.toPx() * shadowScale),
                ),
                size = Size(
                    14.dp.toPx() * shadowScale,
                    6.dp.toPx() * shadowScale,
                ),
            )

            // Crisp target crosshair ring while panning
            drawCircle(
                color = TempsColors.AccentCyan.copy(alpha = ringAlpha),
                radius = 9.5.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.4.dp.toPx()),
            )
            drawCircle(
                color = Color.White,
                radius = 2.6.dp.toPx(),
                center = Offset(cx, cy),
            )
        }

        // Apple-style glossy teardrop pin anchored so its tip touches exact screen center
        Canvas(
            modifier = Modifier
                .offset(y = (-22).dp + liftOffset)
                .size(width = 36.dp, height = 46.dp),
        ) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val headR = 14.dp.toPx()
            val headCy = headR + 2.dp.toPx()

            // Pin stem pointer
            val pointerPath = Path().apply {
                moveTo(cx - headR * 0.56f, headCy + headR * 0.65f)
                lineTo(cx, h - 1.dp.toPx())
                lineTo(cx + headR * 0.56f, headCy + headR * 0.65f)
                close()
            }
            drawPath(
                path = pointerPath,
                color = Color.White,
            )
            val innerPointer = Path().apply {
                moveTo(cx - headR * 0.42f, headCy + headR * 0.60f)
                lineTo(cx, h - 3.dp.toPx())
                lineTo(cx + headR * 0.42f, headCy + headR * 0.60f)
                close()
            }
            drawPath(
                path = innerPointer,
                color = AppleBlueAccent,
            )

            // Outer white rim of pin head
            drawCircle(
                color = Color.White,
                radius = headR,
                center = Offset(cx, headCy),
            )
            // Inner Apple blue glossy fill
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF47B5FF), AppleBlueAccent),
                ),
                radius = headR - 2.4.dp.toPx(),
                center = Offset(cx, headCy),
            )
            // Center crisp white dot
            drawCircle(
                color = Color.White,
                radius = 4.2.dp.toPx(),
                center = Offset(cx, headCy),
            )
        }
    }
}

@Composable
private fun PinInspectionBottomCard(
    centerLat: Double,
    centerLon: Double,
    inspection: PinLocationInspection?,
    isDragging: Boolean,
    isInspecting: Boolean,
    inspectionFailed: Boolean,
    onRetry: () -> Unit,
    onConfirmPin: (PinLocationInspection) -> Unit,
    onSelectNearbySuggestion: (CitySearchResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val coordsLabel = remember(centerLat, centerLon) {
        formatCoordinatesCatalan(centerLat, centerLon)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(RadarGlassMenuBg)
            .border(1.dp, RadarGlassBorder, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header row: place name, region, elevation + coords | live temp + WMO icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = when {
                            isDragging -> "Situant el punt…"
                            inspection != null -> inspection.suggestedName
                            isInspecting -> "Inspeccionant ubicació…"
                            else -> coordsLabel
                        },
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = TempsColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isInspecting && !isDragging) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 1.8.dp,
                            color = TempsColors.AccentCyan,
                        )
                    }
                }

                val regionSubtitle = remember(inspection) {
                    inspection?.let { formatRegionCountry(it.region, it.country) }.orEmpty()
                }
                if (regionSubtitle.isNotEmpty() && !isDragging) {
                    Text(
                        text = regionSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TempsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Elevation badge (e.g. 1.622 m) + exact coordinates pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    val elevation = inspection?.elevationMeters
                    if (elevation != null && !isDragging) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(TempsColors.AccentCyan.copy(alpha = 0.16f))
                                .border(
                                    0.75.dp,
                                    TempsColors.AccentCyan.copy(alpha = 0.35f),
                                    RoundedCornerShape(8.dp),
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terrain,
                                contentDescription = "Altitud",
                                tint = TempsColors.AccentCyan,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = formatElevationCatalan(elevation),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = TempsColors.AccentCyan,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = TempsColors.TextTertiary,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = coordsLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = TempsColors.TextSecondary,
                        )
                    }
                }
            }

            // Right side: Live temperature + polychrome WMO weather icon
            val liveTemp = inspection?.currentTemp
            val liveWmo = inspection?.weatherCode
            if (!isDragging && (liveTemp != null || liveWmo != null)) {
                Spacer(modifier = Modifier.width(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    if (liveWmo != null) {
                        WeatherConditionIcon(
                            wmoCode = liveWmo,
                            isDay = inspection.isDay,
                            size = 28.dp,
                        )
                    }
                    if (liveTemp != null) {
                        Text(
                            text = "${liveTemp.roundToInt()}°",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Light,
                                fontSize = 26.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = TempsColors.TextPrimary,
                        )
                    }
                }
            }
        }

        // Inline retry banner if inspection failed
        AnimatedVisibility(
            visible = inspectionFailed && !isInspecting && !isDragging,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x33FF453A))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "No s'ha pogut consultar el punt seleccionat.",
                    style = MaterialTheme.typography.labelMedium,
                    color = TempsColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                Row(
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
                        style = MaterialTheme.typography.labelMedium,
                        color = TempsColors.AccentCyan,
                    )
                }
            }
        }

        // Primary Apple blue CTA: "Afegeix aquesta ubicació"
        val canConfirm = inspection != null && !isDragging
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (canConfirm) AppleBlueAccent else Color.White.copy(alpha = 0.14f),
                )
                .clickable(enabled = canConfirm) {
                    inspection?.let(onConfirmPin)
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Afegeix aquesta ubicació",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                ),
                color = if (canConfirm) Color.White else TempsColors.TextTertiary,
            )
        }

        // Nearby suggested places from Nominatim + Open-Meteo Geocoding + XEMA municipalities
        val suggestions = inspection?.nearbySuggestions.orEmpty()
        if (suggestions.isNotEmpty() && !isDragging) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = "LLOCS PROPERS SUGGERITS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 0.7.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.5.sp,
                    ),
                    color = TempsColors.TextTertiary,
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp),
                ) {
                    items(suggestions, key = { it.id }) { suggestion ->
                        NearbySuggestionPill(
                            suggestion = suggestion,
                            onClick = { onSelectNearbySuggestion(suggestion) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbySuggestionPill(
    suggestion: CitySearchResult,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(0.75.dp, RadarGlassBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column {
            Text(
                text = suggestion.name,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                ),
                color = TempsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = suggestion.admin1?.takeIf { it.isNotBlank() } ?: suggestion.country
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = TempsColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = "Afegeix ${suggestion.name}",
            tint = TempsColors.AccentCyan,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun PickerBasemapTogglePill(
    basemapStyle: BasemapStyle,
    onSelectStyle: (BasemapStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(RadarGlassBg)
            .border(1.dp, RadarGlassBorder, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PickerBasemapOption(
            label = "Satèl·lit fosc",
            icon = Icons.Rounded.SatelliteAlt,
            selected = basemapStyle == BasemapStyle.DARK_SATELLITE,
            onClick = { onSelectStyle(BasemapStyle.DARK_SATELLITE) },
        )
        PickerBasemapOption(
            label = "Topogràfic",
            icon = Icons.Rounded.Terrain,
            selected = basemapStyle == BasemapStyle.TOPOGRAPHIC,
            onClick = { onSelectStyle(BasemapStyle.TOPOGRAPHIC) },
        )
    }
}

@Composable
private fun PickerBasemapOption(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) AppleBlueAccent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color.White else TempsColors.TextSecondary,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) Color.White else TempsColors.TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PickerEsriMapCanvas(
    centerLat: Double,
    centerLon: Double,
    zoom: Float,
    basemapStyle: BasemapStyle,
    baseTileSizeDp: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tileCache = remember(context) { RadarTileCache.getInstance(context) }
    val density = LocalDensity.current
    val baseTileSizePx = with(density) { baseTileSizeDp.dp.toPx() }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var tileRevision by remember { mutableIntStateOf(0) }

    val viewport = remember(centerLat, centerLon, zoom, canvasSize, baseTileSizePx) {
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
                paddingTiles = 1,
                maxZoom = RadarProjection.PICKER_MAX_ZOOM,
            )
        }
    }

    val tileSetKey = remember(viewport) {
        viewport?.tiles?.map { Triple(it.z, it.x, it.y) }
    }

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

    val baseColorFilter = remember(basemapStyle) { BasemapColorFilters.forStyle(basemapStyle) }
    val refAlpha = if (basemapStyle == BasemapStyle.TOPOGRAPHIC) 0.72f else 1.0f

    Canvas(
        modifier = modifier.onSizeChanged { canvasSize = it },
    ) {
        val rev = tileRevision
        if (rev < 0) return@Canvas

        drawRect(color = RadarDarkCanvasColor)
        val currentViewport = viewport ?: return@Canvas

        // High-res Esri World Imagery / World Topo base (with multi-level ancestor fallback up to z=17)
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

        // Esri World Boundaries and Places labels ON TOP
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
                alpha = refAlpha,
                filterQuality = FilterQuality.High,
            )
        }
    }
}

private fun PinLocationInspection.toSavedCity(): SavedCity {
    val stableId = String.format(Locale.US, "pin_%.4f_%.4f", latitude, longitude)
    return SavedCity(
        id = stableId,
        name = suggestedName.ifBlank { formatCoordinatesCatalan(latitude, longitude) },
        region = region,
        country = country,
        latitude = latitude,
        longitude = longitude,
        timezone = timezone.ifBlank { "Europe/Madrid" },
        isCurrentLocation = false,
        sortOrder = 0,
    )
}

private fun formatElevationCatalan(meters: Int): String {
    val formatted = NumberFormat.getIntegerInstance(PickerCatalanLocale).format(meters)
    return "$formatted m"
}

private fun formatCoordinatesCatalan(latitude: Double, longitude: Double): String {
    val latDir = if (latitude >= 0.0) "N" else "S"
    val lonDir = if (longitude >= 0.0) "E" else "O"
    val latStr = String.format(PickerCatalanLocale, "%.2f", abs(latitude))
    val lonStr = String.format(PickerCatalanLocale, "%.2f", abs(longitude))
    return "$latStr° $latDir, $lonStr° $lonDir"
}

private fun formatRegionCountry(region: String, country: String): String {
    val r = region.trim()
    val c = country.trim()
    return when {
        r.isNotEmpty() && c.isNotEmpty() && !r.equals(c, ignoreCase = true) -> "$r · $c"
        r.isNotEmpty() -> r
        c.isNotEmpty() -> c
        else -> ""
    }
}
