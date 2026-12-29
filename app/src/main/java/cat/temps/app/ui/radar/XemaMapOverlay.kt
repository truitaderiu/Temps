package cat.temps.app.ui.radar

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.data.remote.XemaMapDisplayMode
import cat.temps.app.data.remote.XemaMapStation
import cat.temps.app.data.remote.XemaStationHistory
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.theme.TempsColors
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private val XemaCatalanLocale: Locale = Locale.forLanguageTag("ca-ES")
private val XemaGlassBg = Color(0xE00D1729)
private val XemaGlassBorder = Color(0x2EFFFFFF)

class XemaCanvasPaints(typeface: Typeface) {
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        this.typeface = typeface
        textAlign = Paint.Align.LEFT
    }
    val rectF = RectF()
    val placedX = FloatArray(220)
    val placedY = FloatArray(220)
}

fun DrawScope.drawXemaStationsLayer(
    stations: List<XemaMapStation>,
    mode: XemaMapDisplayMode,
    selectedCode: String?,
    viewport: VisibleTileViewport,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    windUnit: WindUnit,
    paints: XemaCanvasPaints,
) {
    if (mode == XemaMapDisplayMode.OFF || stations.isEmpty()) return

    val marginPx = 32.dp.toPx()
    val minSpacingX = 56.dp.toPx()
    val minSpacingY = 30.dp.toPx()

    val ordered = sortStationsForDisplay(stations, mode, selectedCode)
    val canvas = drawContext.canvas.nativeCanvas
    var placedCount = 0
    var selectedToDraw: Triple<XemaMapStation, Float, Float>? = null

    val minorDots = ArrayList<Triple<Float, Float, Color>>(stations.size)

    for (entry in ordered) {
        val (px, py) = RadarProjection.latLonToScreenPx(
            latitude = entry.station.latitude,
            longitude = entry.station.longitude,
            viewport = viewport,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
        )
        if (px < -marginPx || px > canvasWidthPx + marginPx || py < -marginPx || py > canvasHeightPx + marginPx) {
            continue
        }

        val isSelected = entry.station.code == selectedCode
        if (isSelected) {
            selectedToDraw = Triple(entry, px, py)
            continue
        }

        val dotColor = xemaAccentColor(entry, mode)
        if (mode == XemaMapDisplayMode.DOTS) {
            drawXemaDot(px, py, dotColor, isSelected = false, isActiveValue = hasActiveModeValue(entry, mode))
            continue
        }

        val label = formatXemaPillLabel(entry, mode, windUnit)
        val shouldPromotePill = label != null && !isZeroInactiveRainOrSnow(entry, mode)
        if (!shouldPromotePill) {
            minorDots.add(Triple(px, py, dotColor))
            continue
        }

        var overlaps = false
        for (i in 0 until placedCount) {
            if (abs(px - paints.placedX[i]) < minSpacingX && abs(py - paints.placedY[i]) < minSpacingY) {
                overlaps = true
                break
            }
        }
        if (overlaps || placedCount >= paints.placedX.size) {
            minorDots.add(Triple(px, py, dotColor))
            continue
        }

        paints.placedX[placedCount] = px
        paints.placedY[placedCount] = py
        placedCount++

        drawXemaPill(canvas, px, py, label!!, dotColor, isSelected = false, paints = paints)
    }

    // Draw subtle tappable dots for pruned / zero-value stations underneath labels
    for ((dx, dy, color) in minorDots) {
        drawXemaDot(dx, dy, color, isSelected = false, isActiveValue = false)
    }

    // Draw selected station always on top
    if (selectedToDraw != null) {
        val (entry, sx, sy) = selectedToDraw
        val color = xemaAccentColor(entry, mode)
        val label = if (mode == XemaMapDisplayMode.DOTS) {
            entry.observation.temperatureC?.let { "${formatTempShort(it)}°" }
        } else {
            formatXemaPillLabel(entry, mode, windUnit)
        }
        drawXemaDot(sx, sy, color, isSelected = true, isActiveValue = true)
        if (label != null) {
            drawXemaPill(canvas, sx, sy - 21.dp.toPx(), label, color, isSelected = true, paints = paints)
        }
    }
}

private fun DrawScope.drawXemaDot(
    x: Float,
    y: Float,
    color: Color,
    isSelected: Boolean,
    isActiveValue: Boolean,
) {
    val outerR = (if (isSelected) 9.5.dp else if (isActiveValue) 5.8.dp else 4.0.dp).toPx()
    val innerR = (if (isSelected) 6.5.dp else if (isActiveValue) 4.2.dp else 2.8.dp).toPx()
    drawCircle(
        color = if (isSelected) Color.White.copy(alpha = 0.96f) else Color(0xAA050A14),
        radius = outerR,
        center = Offset(x, y),
    )
    drawCircle(
        color = color.copy(alpha = if (isSelected || isActiveValue) 0.98f else 0.72f),
        radius = innerR,
        center = Offset(x, y),
    )
    if (isSelected) {
        drawCircle(
            color = TempsColors.AccentCyan,
            radius = outerR + 3.dp.toPx(),
            center = Offset(x, y),
            style = Stroke(width = 1.6.dp.toPx()),
        )
    }
}

private fun DrawScope.drawXemaPill(
    canvas: android.graphics.Canvas,
    centerX: Float,
    centerY: Float,
    label: String,
    accent: Color,
    isSelected: Boolean,
    paints: XemaCanvasPaints,
) {
    paints.textPaint.textSize = (if (isSelected) 12.sp else 10.5.sp).toPx()
    val textW = paints.textPaint.measureText(label)
    val fm = paints.textPaint.fontMetrics
    val textH = fm.descent - fm.ascent

    val dotR = (if (isSelected) 3.2.dp else 2.5.dp).toPx()
    val dotGap = 4.dp.toPx()
    val padH = (if (isSelected) 7.5.dp else 6.dp).toPx()
    val padV = (if (isSelected) 4.dp else 3.dp).toPx()

    val pillW = padH * 2f + dotR * 2f + dotGap + textW
    val pillH = padV * 2f + textH
    val radius = pillH * 0.5f

    paints.rectF.set(
        centerX - pillW * 0.5f,
        centerY - pillH * 0.5f,
        centerX + pillW * 0.5f,
        centerY + pillH * 0.5f,
    )
    paints.bgPaint.color = if (isSelected) {
        android.graphics.Color.argb(245, 10, 26, 48)
    } else {
        android.graphics.Color.argb(216, 12, 20, 36)
    }
    paints.borderPaint.strokeWidth = (if (isSelected) 1.5.dp else 0.9.dp).toPx()
    paints.borderPaint.color = if (isSelected) {
        TempsColors.AccentCyan.toArgb()
    } else {
        android.graphics.Color.argb(95, 255, 255, 255)
    }
    paints.dotPaint.color = accent.toArgb()

    canvas.drawRoundRect(paints.rectF, radius, radius, paints.bgPaint)
    canvas.drawRoundRect(paints.rectF, radius, radius, paints.borderPaint)

    val dotCx = paints.rectF.left + padH + dotR
    canvas.drawCircle(dotCx, centerY, dotR, paints.dotPaint)
    canvas.drawText(label, dotCx + dotR + dotGap, centerY - (fm.ascent + fm.descent) * 0.5f, paints.textPaint)
}

fun hitTestXemaStation(
    tapOffset: Offset,
    stations: List<XemaMapStation>,
    mode: XemaMapDisplayMode,
    viewport: VisibleTileViewport,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    maxRadiusPx: Float,
): XemaMapStation? {
    if (mode == XemaMapDisplayMode.OFF || stations.isEmpty()) return null
    var best: XemaMapStation? = null
    var bestScore = maxRadiusPx
    for (entry in stations) {
        val (px, py) = RadarProjection.latLonToScreenPx(
            latitude = entry.station.latitude,
            longitude = entry.station.longitude,
            viewport = viewport,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
        )
        val dist = hypot(tapOffset.x - px, tapOffset.y - py)
        if (dist > maxRadiusPx) continue
        val score = if (hasActiveModeValue(entry, mode)) dist * 0.85f else dist
        if (score < bestScore) {
            bestScore = score
            best = entry
        }
    }
    return best
}

private fun sortStationsForDisplay(
    stations: List<XemaMapStation>,
    mode: XemaMapDisplayMode,
    selectedCode: String?,
): List<XemaMapStation> = when (mode) {
    XemaMapDisplayMode.PRECIPITATION -> stations.sortedByDescending {
        if (it.station.code == selectedCode) 1e6 else (it.observation.precipitationMm ?: -1.0)
    }
    XemaMapDisplayMode.SNOW -> stations.sortedByDescending {
        if (it.station.code == selectedCode) 1e6 else (it.observation.snowDepthCm ?: -1.0)
    }
    XemaMapDisplayMode.WIND -> stations.sortedByDescending {
        if (it.station.code == selectedCode) 1e6 else (it.observation.windSpeedKmh ?: -1.0)
    }
    XemaMapDisplayMode.HUMIDITY -> stations.sortedByDescending {
        if (it.station.code == selectedCode) 1e6 else (it.observation.humidityPercent?.toDouble() ?: -1.0)
    }
    else -> stations.sortedByDescending { if (it.station.code == selectedCode) 1 else 0 }
}

private fun hasActiveModeValue(entry: XemaMapStation, mode: XemaMapDisplayMode): Boolean {
    val obs = entry.observation
    return when (mode) {
        XemaMapDisplayMode.OFF -> false
        XemaMapDisplayMode.DOTS -> obs.temperatureC != null || (obs.precipitationMm ?: 0.0) > 0.0
        XemaMapDisplayMode.TEMPERATURE -> obs.temperatureC != null
        XemaMapDisplayMode.PRECIPITATION -> (obs.precipitationMm ?: 0.0) > 0.0
        XemaMapDisplayMode.WIND -> obs.windSpeedKmh != null
        XemaMapDisplayMode.HUMIDITY -> obs.humidityPercent != null
        XemaMapDisplayMode.SNOW -> (obs.snowDepthCm ?: 0.0) > 0.0
    }
}

private fun isZeroInactiveRainOrSnow(entry: XemaMapStation, mode: XemaMapDisplayMode): Boolean = when (mode) {
    XemaMapDisplayMode.PRECIPITATION -> (entry.observation.precipitationMm ?: 0.0) <= 0.0
    XemaMapDisplayMode.SNOW -> (entry.observation.snowDepthCm ?: 0.0) <= 0.0
    else -> false
}

private fun xemaAccentColor(entry: XemaMapStation, mode: XemaMapDisplayMode): Color {
    val obs = entry.observation
    return when (mode) {
        XemaMapDisplayMode.OFF -> Color.White
        XemaMapDisplayMode.DOTS -> {
            if ((obs.precipitationMm ?: 0.0) > 0.0) Color(0xFF38B6FF)
            else obs.temperatureC?.let { SpatialGridRenderer.temperatureAccentColor(it.toFloat()) }
                ?: Color(0xFF34C759)
        }
        XemaMapDisplayMode.TEMPERATURE -> obs.temperatureC?.let {
            SpatialGridRenderer.temperatureAccentColor(it.toFloat())
        } ?: Color(0xFF94A3B8)
        XemaMapDisplayMode.PRECIPITATION -> {
            val p = obs.precipitationMm ?: 0.0
            when {
                p <= 0.0 -> Color(0xFF64748B)
                p < 1.0 -> Color(0xFF64D2FF)
                p < 5.0 -> Color(0xFF2563EB)
                p < 15.0 -> Color(0xFFFACC15)
                else -> Color(0xFFEF4444)
            }
        }
        XemaMapDisplayMode.WIND -> {
            val w = obs.windSpeedKmh ?: 0.0
            when {
                w < 15.0 -> Color(0xFF38BDF8)
                w < 30.0 -> Color(0xFF34D399)
                w < 50.0 -> Color(0xFFFBBF24)
                else -> Color(0xFFF43F5E)
            }
        }
        XemaMapDisplayMode.HUMIDITY -> {
            val h = obs.humidityPercent ?: 50
            when {
                h >= 90 -> Color(0xFF38BDF8)
                h >= 70 -> Color(0xFF2DD4BF)
                h >= 40 -> Color(0xFF94A3B8)
                else -> Color(0xFFF59E0B)
            }
        }
        XemaMapDisplayMode.SNOW -> {
            val s = obs.snowDepthCm ?: 0.0
            when {
                s <= 0.0 -> Color(0xFF64748B)
                s < 20.0 -> Color(0xFFBAE6FD)
                s < 60.0 -> Color(0xFF60A5FA)
                else -> Color(0xFFC084FC)
            }
        }
    }
}

private fun formatXemaPillLabel(
    entry: XemaMapStation,
    mode: XemaMapDisplayMode,
    windUnit: WindUnit,
): String? {
    val obs = entry.observation
    return when (mode) {
        XemaMapDisplayMode.OFF, XemaMapDisplayMode.DOTS -> null
        XemaMapDisplayMode.TEMPERATURE -> obs.temperatureC?.let { "${formatTempShort(it)}°" }
        XemaMapDisplayMode.PRECIPITATION -> obs.precipitationMm?.let { "${String.format(XemaCatalanLocale, "%.1f", it)}" }
        XemaMapDisplayMode.WIND -> obs.windSpeedKmh?.let {
            val arrow = windArrowGlyph(obs.windDirectionDeg)
            "${WeatherFormatting.formatWindSpeedValue(it, windUnit)}$arrow"
        }
        XemaMapDisplayMode.HUMIDITY -> obs.humidityPercent?.let { "$it%" }
        XemaMapDisplayMode.SNOW -> obs.snowDepthCm?.let { "${it.roundToInt()} cm" }
    }
}

private fun formatTempShort(temp: Double): String =
    if (abs(temp) < 10.0) String.format(XemaCatalanLocale, "%.1f", temp)
    else temp.roundToInt().toString()

private fun windArrowGlyph(dirDeg: Int?): String {
    if (dirDeg == null) return ""
    // Arrow points where wind is blowing TO
    val toDeg = ((dirDeg + 180) % 360 + 360) % 360
    val arrows = listOf("↑", "↗", "→", "↘", "↓", "↙", "←", "↖")
    val idx = ((toDeg + 22.5) / 45.0).toInt() % 8
    return " ${arrows[idx]}"
}

@Composable
fun XemaModeChipBar(
    activeMode: XemaMapDisplayMode,
    isLoading: Boolean,
    stationCount: Int,
    onSelectMode: (XemaMapDisplayMode) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        XemaMapDisplayMode.DOTS to "Punts",
        XemaMapDisplayMode.TEMPERATURE to "Temp.",
        XemaMapDisplayMode.PRECIPITATION to "Pluja",
        XemaMapDisplayMode.WIND to "Vent",
        XemaMapDisplayMode.HUMIDITY to "Humitat",
        XemaMapDisplayMode.SNOW to "Neu",
    )

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .clip(CircleShape)
            .background(XemaGlassBg)
            .border(1.dp, XemaGlassBorder, CircleShape)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (mode, label) ->
            val selected = activeMode == mode
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) Color(0xFF34C759).copy(alpha = 0.28f) else Color.Transparent)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) Color(0xFF5AE880) else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable(role = Role.Button) { onSelectMode(mode) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(16.dp)
                .background(Color.White.copy(alpha = 0.14f)),
        )

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, enabled = !isLoading, onClick = onRefresh)
                .padding(horizontal = 7.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.6.dp,
                    color = Color(0xFF5AE880),
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "$stationCount",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color(0xFF5AE880),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Actualitza XEMA",
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun XemaStationDetailCard(
    entry: XemaMapStation,
    history: XemaStationHistory?,
    isLoadingHistory: Boolean,
    windUnit: WindUnit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val st = entry.station
    val obs = entry.observation
    val unitLabel = stringResource(WmoWeatherMapper.windUnitLabelRes(windUnit))
    val ageMin = max(0L, (Instant.now().epochSecond - obs.observationEpochSeconds) / 60L)
    val obsTime = WeatherFormatting.formatTime(obs.observationEpochSeconds, "Europe/Madrid")
    val ageLabel = if (ageMin <= 1L) "ara mateix · $obsTime" else "fa $ageMin min · $obsTime"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF00F1827))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header row with unclipped circular close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = st.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = TempsColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF5AC8FA).copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = st.code,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color(0xFF5AC8FA),
                        )
                    }
                }
                Text(
                    text = "${st.municipality} · ${st.altitudeMeters} m · $ageLabel",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.sheet_close),
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        // Dynamic 2-column sensor grid covering all available XEMA variables
        val metrics = buildList<XemaMetricCell> {
            obs.temperatureC?.let { t ->
                val sub = if (obs.tempMin30mC != null && obs.tempMax30mC != null) {
                    "30 min: ${fmt1(obs.tempMin30mC)}° / ${fmt1(obs.tempMax30mC)}°"
                } else null
                add(XemaMetricCell("Temperatura", "${fmt1(t)}°", sub, Icons.Rounded.Thermostat, SpatialGridRenderer.temperatureAccentColor(t.toFloat())))
            }
            obs.humidityPercent?.let { h ->
                add(XemaMetricCell("Humitat", "$h%", null, Icons.Rounded.WaterDrop, Color(0xFF38BDF8)))
            }
            obs.precipitationMm?.let { p ->
                val sub = obs.precipMax1MinMm?.takeIf { it > 0.0 }?.let { "Màx. 1 min: ${fmt1(it)} mm" }
                add(XemaMetricCell("Precipitació (30 min)", "${fmt1(p)} mm", sub, Icons.Rounded.WaterDrop, if (p > 0) Color(0xFF5AC8FA) else Color.White.copy(alpha = 0.65f)))
            }
            obs.windSpeedKmh?.let { w ->
                val dir = obs.windDirectionDeg?.let { " ${stringResource(WmoWeatherMapper.compassDirectionRes(it))}" }.orEmpty()
                val sub = obs.windMastMeters?.let { "Torre a $it m" }
                add(XemaMetricCell("Vent mitjà", "${WeatherFormatting.formatWindWithUnit(w, windUnit, unitLabel)}$dir", sub, Icons.Rounded.Air, Color(0xFF34D399)))
            }
            obs.windGustsKmh?.let { g ->
                add(XemaMetricCell("Ratxa màxima", WeatherFormatting.formatWindWithUnit(g, windUnit, unitLabel), null, Icons.Rounded.Air, Color(0xFFFBBF24)))
            }
            obs.seaLevelPressureQnhHpa?.let { qnh ->
                val sub = obs.stationPressureQfeHpa?.let { "Estació (QFE): ${fmt1(it)} hPa" }
                add(XemaMetricCell("Pressió (QNH)", "${fmt1(qnh)} hPa", sub, Icons.Rounded.Speed, Color(0xFFA78BFA)))
            }
            obs.snowDepthCm?.let { s ->
                add(XemaMetricCell("Gruix de neu", "${s.roundToInt()} cm", null, Icons.Rounded.AcUnit, Color(0xFFBAE6FD)))
            }
            obs.solarIrradianceWm2?.let { r ->
                add(XemaMetricCell("Irradiància", "${r.roundToInt()} W/m²", null, Icons.Rounded.WbSunny, Color(0xFFFFD60A)))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            metrics.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    pair.forEach { cell ->
                        XemaMetricTile(cell, modifier = Modifier.weight(1f))
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 24h station sparkline (temperature line + precipitation bars)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (isLoadingHistory && history == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.6.dp,
                        color = TempsColors.AccentCyan,
                    )
                    Text(
                        text = "Carregant últimes 24 h…",
                        style = MaterialTheme.typography.labelSmall,
                        color = TempsColors.TextSecondary,
                    )
                }
            } else if (history != null && history.points.size >= 2) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "ÚLTIMES 24 H",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp,
                            ),
                            color = Color.White.copy(alpha = 0.56f),
                        )
                        val stats = buildList {
                            if (history.tempMinC != null && history.tempMaxC != null) {
                                add("${fmt1(history.tempMinC)}° / ${fmt1(history.tempMaxC)}°")
                            }
                            if (history.totalPrecipMm > 0.0) {
                                add("${fmt1(history.totalPrecipMm)} mm")
                            }
                        }.joinToString(" · ")
                        Text(
                            text = stats,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White.copy(alpha = 0.84f),
                        )
                    }
                    XemaHistorySparkline(
                        history = history,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                    )
                }
            } else {
                Text(
                    text = "Històric 24 h no disponible ara mateix.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.52f),
                )
            }
        }
    }
}

@Composable
private fun XemaMetricTile(cell: XemaMetricCell, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = cell.icon,
                contentDescription = null,
                tint = cell.tint,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = cell.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = Color.White.copy(alpha = 0.58f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = cell.value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (cell.subtitle != null) {
            Text(
                text = cell.subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White.copy(alpha = 0.48f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun XemaHistorySparkline(
    history: XemaStationHistory,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val pts = history.points
        if (pts.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val maxP = max(1.0, pts.maxOfOrNull { it.precipitationMm ?: 0.0 } ?: 1.0)
        val barW = max(2f, w / pts.size * 0.65f)

        // Precip bars behind line
        pts.forEachIndexed { idx, p ->
            val mm = p.precipitationMm ?: 0.0
            if (mm > 0.0) {
                val x = (idx.toFloat() / (pts.size - 1).coerceAtLeast(1)) * w
                val bh = ((mm / maxP) * (h * 0.72f)).toFloat().coerceAtLeast(3f)
                drawRoundRect(
                    color = Color(0xAA38B6FF),
                    topLeft = Offset(x - barW * 0.5f, h - bh),
                    size = Size(barW, bh),
                    cornerRadius = CornerRadius(2f, 2f),
                )
            }
        }

        val temps = pts.mapNotNull { it.temperatureC }
        if (temps.size >= 2) {
            val minT = temps.minOrNull() ?: 0.0
            val maxT = temps.maxOrNull() ?: 1.0
            val span = (maxT - minT).coerceAtLeast(1.0)
            val path = Path()
            var started = false
            pts.forEachIndexed { idx, p ->
                val t = p.temperatureC ?: return@forEachIndexed
                val x = (idx.toFloat() / (pts.size - 1).coerceAtLeast(1)) * w
                val y = h * 0.14f + ((maxT - t) / span).toFloat() * (h * 0.68f)
                if (!started) {
                    path.moveTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                }
            }
            drawPath(
                path = path,
                color = Color(0xFFFF9F0A),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private data class XemaMetricCell(
    val label: String,
    val value: String,
    val subtitle: String?,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: Color,
)

private fun fmt1(value: Double): String = String.format(XemaCatalanLocale, "%.1f", value)
