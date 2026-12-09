package cat.temps.app.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.icons.WeatherConditionIcon
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

internal data class HourlyChartPoint(
    val epochSeconds: Long,
    val hourLabel: String, // e.g. "00", "06", "14"
    val fullTimeLabel: String, // e.g. "14:00"
    val primaryValue: Double,
    val secondaryValue: Double? = null,
    val ghostValue: Double? = null,
    val bandMin: Double? = null,
    val bandMax: Double? = null,
    val aromeValue: Double? = null,
    val ecmwfValue: Double? = null,
    val iconValue: Double? = null,
    val isPastHour: Boolean = false,
    val isCurrentHour: Boolean = false,
    val weatherCode: Int? = null,
    val isDay: Boolean = true,
    val windDirectionDeg: Int? = null,
    val barColor: Color? = null,
)

internal enum class AppleChartVisualMode {
    THERMAL_CURVE,
    DUAL_CURVE,
    UV_SPECTRAL_CURVE,
    EAQI_BARS,
    PRECIP_BARS_WITH_PROB,
    SINGLE_AREA_CURVE,
}

internal data class AppleChartConfig(
    val mode: AppleChartVisualMode,
    val primaryColor: Color,
    val secondaryColor: Color = Color.White.copy(alpha = 0.55f),
    val ghostColor: Color = Color.White.copy(alpha = 0.28f),
    val yAxisFormatter: (Double) -> String = { "${it.roundToInt()}" },
    val fixedMinY: Double? = null,
    val fixedMaxY: Double? = null,
    val minYSpan: Double = 4.0,
    val yPadding: Double = 1.5,
    val referenceLineValue: Double? = null,
    val referenceLineLabel: String? = null,
    val showHighLowCallouts: Boolean = false,
    val showWeatherIconsStrip: Boolean = false,
    val showWindArrowsStrip: Boolean = false,
    val showUncertaintyBand: Boolean = false,
    val showArome: Boolean = false,
    val showEcmwf: Boolean = false,
    val showIcon: Boolean = false,
    val handoffLabel: String = "48 h · ECMWF",
    val emptyMessage: String = "No hi ha dades horàries disponibles per a aquest dia.",
    val scrubHint: String = "Arrossega el dit pel gràfic per inspeccionar cada hora",
)

/**
 * Unified, gesture-hardened Apple Weather iOS 18 interactive hourly chart card.
 *
 * Uses ONE single [pointerInput] with [awaitEachGesture] and [rememberUpdatedState] so:
 * - Taps immediately snap the vertical cursor to the tapped hour.
 * - Horizontal scrubs aggressively lock & call `change.consume()` on `PointerEventPass.Main`,
 *   notifying [onScrubActiveChanged] so parent `verticalScroll` / `ModalBottomSheet` can NEVER
 *   steal or freeze the scrub gesture.
 * - Vertical swipes outside the horizontal lock pass cleanly to parent `verticalScroll`.
 */
@Composable
internal fun AppleWeatherChartCard(
    points: List<HourlyChartPoint>,
    selectedIndex: Int,
    config: AppleChartConfig,
    onIndexSelected: (Int) -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 232.dp,
    headerLegend: (@Composable () -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val latestPoints by rememberUpdatedState(points)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)
    val latestOnIndexSelected by rememberUpdatedState(onIndexSelected)
    val latestOnScrubActiveChanged by rememberUpdatedState(onScrubActiveChanged)

    val leftPadDp = 12.dp
    val rightPadDp = 44.dp
    val leftPadPx = with(density) { leftPadDp.toPx() }
    val rightPadPx = with(density) { rightPadDp.toPx() }

    val (minY, maxY) = remember(
        points,
        config.fixedMinY,
        config.fixedMaxY,
        config.minYSpan,
        config.yPadding,
        config.mode,
        config.showUncertaintyBand,
        config.showArome,
        config.showEcmwf,
        config.showIcon,
    ) {
        if (config.fixedMinY != null && config.fixedMaxY != null) {
            config.fixedMinY to config.fixedMaxY
        } else {
            val values = buildList {
                points.forEach { p ->
                    add(p.primaryValue)
                    if (config.mode == AppleChartVisualMode.DUAL_CURVE) {
                        p.secondaryValue?.let { add(it) }
                    }
                    p.ghostValue?.let { add(it) }
                    if (config.showUncertaintyBand) {
                        p.bandMin?.let { add(it) }
                        p.bandMax?.let { add(it) }
                    }
                    if (config.showArome) p.aromeValue?.let { add(it) }
                    if (config.showEcmwf) p.ecmwfValue?.let { add(it) }
                    if (config.showIcon) p.iconValue?.let { add(it) }
                }
            }
            val rawMin = values.minOrNull() ?: 0.0
            val rawMax = values.maxOrNull() ?: 10.0
            val lo = config.fixedMinY ?: floor(rawMin - config.yPadding)
            val hiCandidate = config.fixedMaxY ?: ceil(rawMax + config.yPadding)
            val hi = max(lo + config.minYSpan, hiCandidate)
            lo to hi
        }
    }
    val ySpan = max(0.5, maxY - minY)

    val nowIndex = remember(points) { points.indexOfFirst { it.isCurrentHour } }
    val handoffIndex = remember(points, config.showArome, config.showEcmwf) {
        if (!config.showArome && !config.showEcmwf) {
            -1
        } else {
            val lastArome = points.indexOfLast { it.aromeValue != null }
            if (lastArome in 0 until points.lastIndex) lastArome else -1
        }
    }

    val axisStyle = remember {
        TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.54f),
            fontFeatureSettings = "tnum",
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppleSheetCardBg)
                .border(0.5.dp, AppleSheetCardBorder, RoundedCornerShape(18.dp))
                .padding(top = 10.dp, bottom = 10.dp, start = 6.dp, end = 6.dp),
        ) {
            if (headerLegend != null) {
                Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                    headerLegend()
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            if (points.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = config.emptyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TempsColors.TextSecondary,
                    )
                }
            } else {
                // Optional top weather icon strip (every 3h on Temperature sheet, 1:1 iOS 18)
                if (config.showWeatherIconsStrip) {
                    ChartTopWeatherIconsRow(
                        points = points,
                        leftPadDp = leftPadDp,
                        rightPadDp = rightPadDp,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Optional top wind direction arrows strip (every 3h on Wind sheet, 1:1 iOS 18)
                if (config.showWindArrowsStrip) {
                    ChartTopWindArrowsRow(
                        points = points,
                        leftPadDp = leftPadDp,
                        rightPadDp = rightPadDp,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                val scrubModifier = Modifier
                    .fillMaxWidth()
                    .height(chartHeight)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            try {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val pts = latestPoints
                                if (pts.isEmpty()) return@awaitEachGesture

                                fun indexForX(x: Float): Int {
                                    if (pts.size <= 1) return 0
                                    val plotW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                                    val frac = ((x - leftPadPx) / plotW).coerceIn(0f, 1f)
                                    return (frac * pts.lastIndex).roundToInt().coerceIn(0, pts.lastIndex)
                                }

                                var lastEmitted = latestSelectedIndex
                                fun emitIndex(idx: Int) {
                                    if (idx != lastEmitted) {
                                        lastEmitted = idx
                                        latestOnIndexSelected(idx)
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }

                                // Immediate response on touch-down!
                                emitIndex(indexForX(down.position.x))

                                var lockedHorizontal = false
                                var lockedVertical = false
                                var totalDx = 0f
                                var totalDy = 0f
                                val touchSlop = viewConfiguration.touchSlop
                                val horizontalLockPx = (touchSlop * 0.28f).coerceAtLeast(4f)

                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (lockedHorizontal) change.consume()
                                        break
                                    }

                                    val delta = change.positionChange()
                                    totalDx += delta.x
                                    totalDy += delta.y

                                    if (!lockedHorizontal && !lockedVertical) {
                                        val absDx = abs(totalDx)
                                        val absDy = abs(totalDy)
                                        if (absDx >= horizontalLockPx && absDx >= absDy * 0.55f) {
                                            lockedHorizontal = true
                                            latestOnScrubActiveChanged(true)
                                        } else if (absDy > touchSlop * 1.25f && absDy > absDx * 1.65f) {
                                            lockedVertical = true
                                        }
                                    }

                                    if (lockedHorizontal) {
                                        change.consume()
                                        emitIndex(indexForX(change.position.x))
                                    } else if (lockedVertical) {
                                        break
                                    } else if (abs(delta.x) > 0.75f && abs(delta.x) >= abs(delta.y) * 0.6f) {
                                        lockedHorizontal = true
                                        latestOnScrubActiveChanged(true)
                                        change.consume()
                                        emitIndex(indexForX(change.position.x))
                                    }
                                }
                            } finally {
                                latestOnScrubActiveChanged(false)
                            }
                        }
                    }

                Canvas(modifier = scrubModifier) {
                    val leftPad = leftPadDp.toPx()
                    val rightPad = rightPadDp.toPx()
                    val topPad = 24.dp.toPx()
                    val bottomPad = 24.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                    val baselineY = topPad + plotH

                    fun xFor(index: Int): Float = if (points.size <= 1) {
                        leftPad + plotW / 2f
                    } else {
                        leftPad + (index.toFloat() / points.lastIndex) * plotW
                    }

                    fun yFor(value: Double): Float {
                        val frac = ((value - minY) / ySpan).toFloat().coerceIn(0f, 1f)
                        return topPad + plotH * (1f - frac)
                    }

                    val dashGrid = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

                    // 1. Horizontal Y-axis grid lines & right-side labels
                    val gridSteps = 4
                    for (i in 0..gridSteps) {
                        val frac = i.toFloat() / gridSteps
                        val y = topPad + plotH * frac
                        val v = maxY - ySpan * frac
                        drawLine(
                            color = Color.White.copy(alpha = if (i == gridSteps) 0.20f else 0.10f),
                            start = Offset(leftPad, y),
                            end = Offset(leftPad + plotW, y),
                            strokeWidth = 0.9.dp.toPx(),
                        )
                        val label = config.yAxisFormatter(v)
                        val measured = textMeasurer.measure(label, style = axisStyle)
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(
                                x = leftPad + plotW + 6.dp.toPx(),
                                y = (y - measured.size.height / 2f).coerceIn(0f, size.height - measured.size.height),
                            ),
                        )
                    }

                    // 2. Vertical X-axis dashed grid lines at 00, 06, 12, 18 (or evenly spaced)
                    val xTickIndices = resolveXAxisTicks(points)
                    xTickIndices.forEach { idx ->
                        val tx = xFor(idx)
                        drawLine(
                            color = Color.White.copy(alpha = 0.11f),
                            start = Offset(tx, topPad),
                            end = Offset(tx, baselineY),
                            strokeWidth = 0.9.dp.toPx(),
                            pathEffect = dashGrid,
                        )
                        val label = points[idx].hourLabel.take(2) + "h"
                        val measured = textMeasurer.measure(label, style = axisStyle)
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(
                                x = (tx - measured.size.width / 2f).coerceIn(
                                    leftPad - 4.dp.toPx(),
                                    leftPad + plotW - measured.size.width + 4.dp.toPx(),
                                ),
                                y = baselineY + 6.dp.toPx(),
                            ),
                        )
                    }

                    // 3. Optional reference line (e.g. 1.013 hPa standard atmosphere)
                    val refVal = config.referenceLineValue
                    if (refVal != null && refVal in minY..maxY) {
                        val ry = yFor(refVal)
                        drawLine(
                            color = Color.White.copy(alpha = 0.34f),
                            start = Offset(leftPad, ry),
                            end = Offset(leftPad + plotW, ry),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f),
                        )
                        val refLabel = config.referenceLineLabel
                        if (!refLabel.isNullOrBlank()) {
                            val measured = textMeasurer.measure(
                                text = refLabel,
                                style = axisStyle.copy(
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontSize = 9.sp,
                                ),
                            )
                            drawText(
                                textLayoutResult = measured,
                                topLeft = Offset(
                                    x = leftPad + 4.dp.toPx(),
                                    y = (ry - measured.size.height - 2.dp.toPx()).coerceAtLeast(topPad),
                                ),
                            )
                        }
                    }

                    // 4. Optional subtle past-hours backdrop tint on Today
                    val nowX = if (nowIndex >= 0) xFor(nowIndex) else null
                    if (nowX != null && nowX > leftPad) {
                        drawRect(
                            color = Color.Black.copy(alpha = 0.14f),
                            topLeft = Offset(leftPad, topPad),
                            size = Size(nowX - leftPad, plotH),
                        )
                    }

                    // 5. Optional AROME HD -> ECMWF 48h handoff marker
                    if (handoffIndex >= 0) {
                        val hx = xFor(handoffIndex)
                        drawLine(
                            color = EcmwfModelColor.copy(alpha = 0.55f),
                            start = Offset(hx, topPad),
                            end = Offset(hx, baselineY),
                            strokeWidth = 1.1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                        )
                        val measured = textMeasurer.measure(
                            text = config.handoffLabel,
                            style = axisStyle.copy(color = EcmwfModelColor.copy(alpha = 0.90f), fontSize = 9.sp),
                        )
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(
                                x = (hx + 4.dp.toPx()).coerceAtMost(leftPad + plotW - measured.size.width),
                                y = topPad + 2.dp.toPx(),
                            ),
                        )
                    }

                    // 6. Multi-model uncertainty band
                    if (config.showUncertaintyBand && points.size >= 2) {
                        val validIndices = points.indices.filter {
                            points[it].bandMin != null && points[it].bandMax != null
                        }
                        if (validIndices.size >= 2) {
                            val bandPath = Path()
                            validIndices.forEachIndexed { pos, idx ->
                                val x = xFor(idx)
                                val y = yFor(points[idx].bandMax!!)
                                if (pos == 0) bandPath.moveTo(x, y) else bandPath.lineTo(x, y)
                            }
                            validIndices.reversed().forEach { idx ->
                                bandPath.lineTo(xFor(idx), yFor(points[idx].bandMin!!))
                            }
                            bandPath.close()
                            drawPath(
                                path = bandPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        AromeModelColor.copy(alpha = 0.24f),
                                        AromeModelColor.copy(alpha = 0.07f),
                                    ),
                                    startY = topPad,
                                    endY = baselineY,
                                ),
                            )
                        }
                    }

                    // 7. Optional yesterday ghost curve (e.g. Temperature Avui vs Ahir)
                    val ghostOffsets = points.mapIndexedNotNull { idx, pt ->
                        pt.ghostValue?.let { Offset(xFor(idx), yFor(it)) }
                    }
                    if (ghostOffsets.size >= 2) {
                        drawSmoothCurve(
                            offsets = ghostOffsets,
                            strokeColor = config.ghostColor,
                            strokeWidthPx = 1.4.dp.toPx(),
                            dashed = true,
                        )
                    }

                    // 8. Primary data layer (with past-hours dimming on Today!)
                    when (config.mode) {
                        AppleChartVisualMode.PRECIP_BARS_WITH_PROB -> {
                            drawBarSeriesWithPastDimming(
                                points = points,
                                xFor = ::xFor,
                                yFor = ::yFor,
                                baselineY = baselineY,
                                plotW = plotW,
                                colorForPoint = { pt ->
                                    when {
                                        pt.primaryValue >= 7.6 -> Color(0xFF5E5CE6)
                                        pt.primaryValue >= 2.5 -> AppleBlue
                                        else -> TempsColors.AccentCyan
                                    }
                                },
                            )
                            // Probability % dashed overlay scaled 0..100 across plotH
                            val probOffsets = points.mapIndexedNotNull { idx, pt ->
                                val prob = pt.secondaryValue ?: return@mapIndexedNotNull null
                                val y = topPad + plotH * (1f - (prob / 100.0).toFloat().coerceIn(0f, 1f))
                                Offset(xFor(idx), y)
                            }
                            if (probOffsets.size >= 2) {
                                drawSmoothCurve(
                                    offsets = probOffsets,
                                    strokeColor = Color(0xFF7DD3FC).copy(alpha = 0.58f),
                                    strokeWidthPx = 1.5.dp.toPx(),
                                    dashed = true,
                                )
                            }
                        }

                        AppleChartVisualMode.EAQI_BARS -> {
                            drawBarSeriesWithPastDimming(
                                points = points,
                                xFor = ::xFor,
                                yFor = ::yFor,
                                baselineY = baselineY,
                                plotW = plotW,
                                colorForPoint = { pt ->
                                    pt.barColor ?: WeatherFormatting.aqiAccentColor(pt.primaryValue.roundToInt())
                                },
                            )
                        }

                        AppleChartVisualMode.THERMAL_CURVE -> {
                            val offsets = points.mapIndexed { idx, pt -> Offset(xFor(idx), yFor(pt.primaryValue)) }
                            val strokeBrush = buildThermalVerticalBrush(minY, maxY, topPad, baselineY, alpha = 1f)
                            val fillBrush = buildThermalVerticalBrush(minY, maxY, topPad, baselineY, alpha = 0.28f)
                            drawDimmedSplitCurve(
                                offsets = offsets,
                                baselineY = baselineY,
                                nowX = nowX,
                                strokeBrush = strokeBrush,
                                fillBrush = fillBrush,
                                pastStrokeBrush = buildThermalVerticalBrush(minY, maxY, topPad, baselineY, alpha = 0.42f),
                                pastFillBrush = buildThermalVerticalBrush(minY, maxY, topPad, baselineY, alpha = 0.11f),
                                strokeWidthPx = 2.8.dp.toPx(),
                            )
                        }

                        AppleChartVisualMode.UV_SPECTRAL_CURVE -> {
                            val offsets = points.mapIndexed { idx, pt -> Offset(xFor(idx), yFor(pt.primaryValue)) }
                            val strokeBrush = buildUvVerticalBrush(minY, maxY, topPad, baselineY, alpha = 1f)
                            val fillBrush = buildUvVerticalBrush(minY, maxY, topPad, baselineY, alpha = 0.34f)
                            drawDimmedSplitCurve(
                                offsets = offsets,
                                baselineY = baselineY,
                                nowX = nowX,
                                strokeBrush = strokeBrush,
                                fillBrush = fillBrush,
                                pastStrokeBrush = buildUvVerticalBrush(minY, maxY, topPad, baselineY, alpha = 0.42f),
                                pastFillBrush = buildUvVerticalBrush(minY, maxY, topPad, baselineY, alpha = 0.12f),
                                strokeWidthPx = 2.8.dp.toPx(),
                            )
                        }

                        AppleChartVisualMode.DUAL_CURVE,
                        AppleChartVisualMode.SINGLE_AREA_CURVE,
                        -> {
                            val primaryOffsets = points.mapIndexed { idx, pt -> Offset(xFor(idx), yFor(pt.primaryValue)) }
                            val strokeBrush = Brush.verticalGradient(
                                colors = listOf(config.primaryColor, config.primaryColor),
                                startY = topPad,
                                endY = baselineY,
                            )
                            val fillBrush = Brush.verticalGradient(
                                colors = listOf(
                                    config.primaryColor.copy(alpha = 0.30f),
                                    config.primaryColor.copy(alpha = 0.02f),
                                ),
                                startY = topPad,
                                endY = baselineY,
                            )
                            val pastStrokeBrush = Brush.verticalGradient(
                                colors = listOf(
                                    config.primaryColor.copy(alpha = 0.42f),
                                    config.primaryColor.copy(alpha = 0.42f),
                                ),
                                startY = topPad,
                                endY = baselineY,
                            )
                            val pastFillBrush = Brush.verticalGradient(
                                colors = listOf(
                                    config.primaryColor.copy(alpha = 0.12f),
                                    config.primaryColor.copy(alpha = 0.01f),
                                ),
                                startY = topPad,
                                endY = baselineY,
                            )
                            drawDimmedSplitCurve(
                                offsets = primaryOffsets,
                                baselineY = baselineY,
                                nowX = nowX,
                                strokeBrush = strokeBrush,
                                fillBrush = fillBrush,
                                pastStrokeBrush = pastStrokeBrush,
                                pastFillBrush = pastFillBrush,
                                strokeWidthPx = 2.6.dp.toPx(),
                            )

                            if (config.mode == AppleChartVisualMode.DUAL_CURVE) {
                                val secOffsets = points.mapIndexedNotNull { idx, pt ->
                                    pt.secondaryValue?.let { Offset(xFor(idx), yFor(it)) }
                                }
                                if (secOffsets.size >= 2) {
                                    drawSmoothCurve(
                                        offsets = secOffsets,
                                        strokeColor = config.secondaryColor,
                                        strokeWidthPx = 1.6.dp.toPx(),
                                        dashed = true,
                                    )
                                }
                            }
                        }
                    }

                    // 9. Multi-model overlay curves (Mode Meteoròleg)
                    if (config.showArome) {
                        drawSparseSeries(points, { it.aromeValue }, ::xFor, ::yFor, AromeModelColor, 1.9.dp.toPx())
                    }
                    if (config.showEcmwf) {
                        drawSparseSeries(points, { it.ecmwfValue }, ::xFor, ::yFor, EcmwfModelColor, 1.8.dp.toPx())
                    }
                    if (config.showIcon) {
                        drawSparseSeries(points, { it.iconValue }, ::xFor, ::yFor, IconEuModelColor, 1.7.dp.toPx())
                    }

                    // 10. Optional High 'M' & Low 'm' extrema callouts (Temperature sheet)
                    if (config.showHighLowCallouts && points.size >= 3) {
                        val maxIdx = points.indices.maxByOrNull { points[it].primaryValue } ?: 0
                        val minIdx = points.indices.minByOrNull { points[it].primaryValue } ?: 0
                        drawExtremaCallout(
                            textMeasurer = textMeasurer,
                            label = "M",
                            anchor = Offset(xFor(maxIdx), yFor(points[maxIdx].primaryValue)),
                            above = true,
                            minTopY = topPad,
                            maxBottomY = baselineY,
                        )
                        if (minIdx != maxIdx) {
                            drawExtremaCallout(
                                textMeasurer = textMeasurer,
                                label = "m",
                                anchor = Offset(xFor(minIdx), yFor(points[minIdx].primaryValue)),
                                above = false,
                                minTopY = topPad,
                                maxBottomY = baselineY,
                            )
                        }
                    }

                    // 11. Crisp dotted vertical "Ara" line + glowing white dot on current hour
                    if (nowIndex >= 0 && nowX != null) {
                        val nowY = yFor(points[nowIndex].primaryValue)
                        drawLine(
                            color = Color.White.copy(alpha = 0.50f),
                            start = Offset(nowX, topPad),
                            end = Offset(nowX, baselineY),
                            strokeWidth = 1.1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f), 0f),
                        )
                        val araMeasured = textMeasurer.measure(
                            text = "Ara",
                            style = axisStyle.copy(
                                color = Color.White.copy(alpha = 0.86f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        drawText(
                            textLayoutResult = araMeasured,
                            topLeft = Offset(
                                x = (nowX - araMeasured.size.width / 2f).coerceIn(
                                    leftPad,
                                    leftPad + plotW - araMeasured.size.width,
                                ),
                                y = 4.dp.toPx(),
                            ),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.28f),
                            radius = 7.dp.toPx(),
                            center = Offset(nowX, nowY),
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 3.5.dp.toPx(),
                            center = Offset(nowX, nowY),
                        )
                    }

                    // 12. Active Interactive Scrubbing Cursor + Floating Time Pill
                    val safeIdx = selectedIndex.coerceIn(0, points.lastIndex)
                    val activePt = points[safeIdx]
                    val selX = xFor(safeIdx)
                    val selY = yFor(activePt.primaryValue)
                    val dotAccent = activePt.barColor
                        ?: when (config.mode) {
                            AppleChartVisualMode.THERMAL_CURVE -> WeatherFormatting.tempToThermalColor(activePt.primaryValue)
                            AppleChartVisualMode.UV_SPECTRAL_CURVE -> WeatherFormatting.uvAccentColor(activePt.primaryValue)
                            else -> config.primaryColor
                        }

                    drawLine(
                        color = Color.White.copy(alpha = 0.82f),
                        start = Offset(selX, topPad),
                        end = Offset(selX, baselineY),
                        strokeWidth = 1.4.dp.toPx(),
                    )

                    // Floating time badge at top of scrub line (hides overlap with "Ara" neatly)
                    val timeBadgeText = if (activePt.isCurrentHour) "Ara · ${activePt.fullTimeLabel}" else activePt.fullTimeLabel
                    val badgeMeasured = textMeasurer.measure(
                        text = timeBadgeText,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0E1420),
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    val pillW = badgeMeasured.size.width + 12.dp.toPx()
                    val pillH = badgeMeasured.size.height + 4.dp.toPx()
                    val pillX = (selX - pillW / 2f).coerceIn(leftPad, leftPad + plotW - pillW)
                    val pillY = 2.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.94f),
                        topLeft = Offset(pillX, pillY),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
                    )
                    drawText(
                        textLayoutResult = badgeMeasured,
                        topLeft = Offset(pillX + 6.dp.toPx(), pillY + 2.dp.toPx()),
                    )

                    // Glowing ring dot on curve/bar top
                    drawCircle(
                        color = dotAccent.copy(alpha = 0.38f),
                        radius = 10.dp.toPx(),
                        center = Offset(selX, selY),
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 5.dp.toPx(),
                        center = Offset(selX, selY),
                    )
                    drawCircle(
                        color = dotAccent,
                        radius = 2.6.dp.toPx(),
                        center = Offset(selX, selY),
                    )
                }
            }
        }

        if (points.isNotEmpty() && config.scrubHint.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = config.scrubHint,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color.White.copy(alpha = 0.48f),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun ChartTopWeatherIconsRow(
    points: List<HourlyChartPoint>,
    leftPadDp: Dp,
    rightPadDp: Dp,
) {
    val sampled = remember(points) {
        if (points.size <= 8) {
            points
        } else {
            val step = max(1, (points.size / 8))
            points.indices.filter { it % step == 0 }.take(8).map { points[it] }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = leftPadDp, end = rightPadDp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sampled.forEach { pt ->
            val code = pt.weatherCode ?: 0
            WeatherConditionIcon(
                wmoCode = code,
                isDay = pt.isDay,
                size = 18.dp,
            )
        }
    }
}

@Composable
private fun ChartTopWindArrowsRow(
    points: List<HourlyChartPoint>,
    leftPadDp: Dp,
    rightPadDp: Dp,
) {
    val sampled = remember(points) {
        if (points.size <= 8) {
            points
        } else {
            val step = max(1, (points.size / 8))
            points.indices.filter { it % step == 0 }.take(8).map { points[it] }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = leftPadDp, end = rightPadDp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sampled.forEach { pt ->
            val deg = ((pt.windDirectionDeg ?: 0) + 180) % 360
            val tint = if (pt.isPastHour) Color.White.copy(alpha = 0.36f) else Color.White.copy(alpha = 0.80f)
            Canvas(modifier = Modifier.size(16.dp)) {
                rotate(degrees = deg.toFloat()) {
                    val cx = size.width / 2f
                    val arrowPath = Path().apply {
                        moveTo(cx, 1.5.dp.toPx())
                        lineTo(cx + 4.dp.toPx(), size.height - 2.dp.toPx())
                        lineTo(cx, size.height - 4.8.dp.toPx())
                        lineTo(cx - 4.dp.toPx(), size.height - 2.dp.toPx())
                        close()
                    }
                    drawPath(path = arrowPath, color = tint)
                }
            }
        }
    }
}

private fun resolveXAxisTicks(points: List<HourlyChartPoint>): List<Int> {
    if (points.size <= 1) return points.indices.toList()
    val preferred = points.indices.filter { idx ->
        val h = points[idx].hourLabel.take(2).toIntOrNull()
        h != null && h % 6 == 0
    }
    if (preferred.size >= 3) return preferred
    val tickCount = minOf(4, points.size)
    return (0 until tickCount).map { k ->
        ((k.toFloat() / max(1, tickCount - 1)) * points.lastIndex).roundToInt()
    }.distinct()
}

private fun DrawScope.drawBarSeriesWithPastDimming(
    points: List<HourlyChartPoint>,
    xFor: (Int) -> Float,
    yFor: (Double) -> Float,
    baselineY: Float,
    plotW: Float,
    colorForPoint: (HourlyChartPoint) -> Color,
) {
    val barWidth = ((plotW / max(1, points.size)) * 0.58f).coerceIn(4.dp.toPx(), 15.dp.toPx())
    points.forEachIndexed { idx, pt ->
        val x = xFor(idx)
        val topY = yFor(pt.primaryValue)
        val barH = (baselineY - topY).coerceAtLeast(if (pt.primaryValue > 0.01) 3.dp.toPx() else 0f)
        if (barH > 0f) {
            val baseColor = colorForPoint(pt)
            val alphaMult = if (pt.isPastHour) 0.42f else 1f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        baseColor.copy(alpha = 0.95f * alphaMult),
                        baseColor.copy(alpha = 0.55f * alphaMult),
                    ),
                    startY = baselineY - barH,
                    endY = baselineY,
                ),
                topLeft = Offset(x - barWidth / 2f, baselineY - barH),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            )
        }
    }
}

private fun DrawScope.drawDimmedSplitCurve(
    offsets: List<Offset>,
    baselineY: Float,
    nowX: Float?,
    strokeBrush: Brush,
    fillBrush: Brush,
    pastStrokeBrush: Brush,
    pastFillBrush: Brush,
    strokeWidthPx: Float,
) {
    if (offsets.isEmpty()) return
    if (offsets.size == 1) {
        drawCircle(brush = strokeBrush, radius = 4.dp.toPx(), center = offsets.first())
        return
    }
    val curvePath = buildCubicPath(offsets)
    val fillPath = Path().apply {
        addPath(curvePath)
        lineTo(offsets.last().x, baselineY)
        lineTo(offsets.first().x, baselineY)
        close()
    }
    val strokeStyle = Stroke(
        width = strokeWidthPx,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )

    if (nowX != null && nowX > offsets.first().x && nowX < offsets.last().x) {
        // Past portion (dimmed alpha ~0.42f)
        clipRect(left = 0f, top = 0f, right = nowX, bottom = size.height) {
            drawPath(path = fillPath, brush = pastFillBrush)
            drawPath(path = curvePath, brush = pastStrokeBrush, style = strokeStyle)
        }
        // Present & Future portion (full brightness)
        clipRect(left = nowX, top = 0f, right = size.width, bottom = size.height) {
            drawPath(path = fillPath, brush = fillBrush)
            drawPath(path = curvePath, brush = strokeBrush, style = strokeStyle)
        }
    } else {
        drawPath(path = fillPath, brush = fillBrush)
        drawPath(path = curvePath, brush = strokeBrush, style = strokeStyle)
    }
}

private fun DrawScope.drawSmoothCurve(
    offsets: List<Offset>,
    strokeColor: Color,
    strokeWidthPx: Float,
    dashed: Boolean = false,
) {
    if (offsets.size < 2) return
    val path = buildCubicPath(offsets)
    drawPath(
        path = path,
        color = strokeColor,
        style = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) else null,
        ),
    )
}

private fun DrawScope.drawSparseSeries(
    points: List<HourlyChartPoint>,
    selector: (HourlyChartPoint) -> Double?,
    xFor: (Int) -> Float,
    yFor: (Double) -> Float,
    color: Color,
    strokeWidthPx: Float,
) {
    val seg = mutableListOf<Offset>()
    fun flush() {
        if (seg.size >= 2) {
            drawSmoothCurve(seg, color, strokeWidthPx, dashed = false)
        } else if (seg.size == 1) {
            drawCircle(color = color, radius = 3.dp.toPx(), center = seg.first())
        }
        seg.clear()
    }
    points.forEachIndexed { idx, pt ->
        val v = selector(pt)
        if (v != null) {
            seg.add(Offset(xFor(idx), yFor(v)))
        } else {
            flush()
        }
    }
    flush()
}

private fun buildCubicPath(offsets: List<Offset>): Path = Path().apply {
    moveTo(offsets.first().x, offsets.first().y)
    for (i in 0 until offsets.lastIndex) {
        val p0 = offsets[i]
        val p1 = offsets[i + 1]
        val midX = (p0.x + p1.x) / 2f
        cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
    }
}

private fun buildThermalVerticalBrush(
    minY: Double,
    maxY: Double,
    topPad: Float,
    baselineY: Float,
    alpha: Float,
): Brush {
    val topColor = WeatherFormatting.tempToThermalColor(maxY).copy(alpha = alpha)
    val midColor = WeatherFormatting.tempToThermalColor((maxY + minY) / 2.0).copy(alpha = alpha)
    val lowColor = WeatherFormatting.tempToThermalColor(minY).copy(alpha = alpha * 0.65f)
    return Brush.verticalGradient(
        colors = listOf(topColor, midColor, lowColor),
        startY = topPad,
        endY = baselineY,
    )
}

private fun buildUvVerticalBrush(
    minY: Double,
    maxY: Double,
    topPad: Float,
    baselineY: Float,
    alpha: Float,
): Brush {
    val span = max(1.0, maxY - minY)
    fun fracFromTop(uv: Double): Float = (1.0 - (uv - minY) / span).toFloat().coerceIn(0f, 1f)
    fun uvColorAt(uv: Double): Color = when {
        uv >= 11.0 -> Color(0xFFAF52DE)
        uv >= 8.0 -> Color(0xFFFF453A)
        uv >= 6.0 -> Color(0xFFFF9500)
        uv >= 3.0 -> Color(0xFFFFD60A)
        else -> Color(0xFF34C759)
    }

    val stops = mutableListOf<Pair<Float, Color>>()
    stops.add(0f to uvColorAt(maxY).copy(alpha = alpha))
    listOf(11.0, 8.0, 6.0, 3.0).forEach { threshold ->
        if (threshold > minY + 0.1 && threshold < maxY - 0.1) {
            stops.add(fracFromTop(threshold) to uvColorAt(threshold).copy(alpha = alpha))
        }
    }
    stops.add(1f to uvColorAt(minY).copy(alpha = alpha * 0.72f))

    return Brush.verticalGradient(
        colorStops = stops.sortedBy { it.first }.toTypedArray(),
        startY = topPad,
        endY = baselineY,
    )
}

private fun DrawScope.drawExtremaCallout(
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    label: String,
    anchor: Offset,
    above: Boolean,
    minTopY: Float,
    maxBottomY: Float,
) {
    val measured = textMeasurer.measure(
        text = label,
        style = TextStyle(
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.85f),
        ),
    )
    val radius = 7.5.dp.toPx()
    val cy = if (above) {
        (anchor.y - 14.dp.toPx()).coerceAtLeast(minTopY + radius)
    } else {
        (anchor.y + 14.dp.toPx()).coerceAtMost(maxBottomY - radius)
    }
    drawCircle(
        color = Color(0xFF1F2B42),
        radius = radius,
        center = Offset(anchor.x, cy),
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.32f),
        radius = radius,
        center = Offset(anchor.x, cy),
        style = Stroke(width = 1.dp.toPx()),
    )
    drawText(
        textLayoutResult = measured,
        topLeft = Offset(
            x = anchor.x - measured.size.width / 2f,
            y = cy - measured.size.height / 2f,
        ),
    )
}
