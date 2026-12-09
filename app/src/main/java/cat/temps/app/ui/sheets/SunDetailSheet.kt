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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.data.astronomy.SolarAstronomyEngine
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class SolarCurveSample(
    val epochSeconds: Long,
    val minutesOfDay: Int,
    val altitudeDeg: Double,
)

@Composable
internal fun SunDetailContent(
    bundle: WeatherBundle,
    selectedDayIndex: Int,
    metricSwitcher: @Composable () -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val zoneId = remember(bundle.city.timezone) { WeatherFormatting.safeZoneId(bundle.city.timezone) }
    val selectedDay = bundle.daily.getOrNull(selectedDayIndex)
    val targetDate = remember(selectedDay?.dateIso, bundle.fetchedAtEpochSeconds, zoneId) {
        selectedDay?.dateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: Instant.ofEpochSecond(bundle.fetchedAtEpochSeconds).atZone(zoneId).toLocalDate()
    }

    val twilight = remember(
        selectedDayIndex,
        bundle.solarTwilight,
        targetDate,
        bundle.city.latitude,
        bundle.city.longitude,
        zoneId,
    ) {
        if (selectedDayIndex == 0 && bundle.solarTwilight != null) {
            bundle.solarTwilight
        } else {
            SolarAstronomyEngine.computeTwilight(
                latitude = bundle.city.latitude,
                longitude = bundle.city.longitude,
                date = targetDate,
                zoneId = zoneId,
            )
        }
    }

    // 97 samples = every 15 minutes across 00:00..24:00
    val samples = remember(targetDate, bundle.city.latitude, bundle.city.longitude, zoneId) {
        val dayStart = targetDate.atStartOfDay(zoneId).toEpochSecond()
        List(97) { idx ->
            val mins = idx * 15
            val ep = dayStart + mins * 60L
            SolarCurveSample(
                epochSeconds = ep,
                minutesOfDay = mins,
                altitudeDeg = SolarAstronomyEngine.computeSolarAltitudeDeg(
                    epochSeconds = ep,
                    latitude = bundle.city.latitude,
                    longitude = bundle.city.longitude,
                ),
            )
        }
    }

    val nowMinutesOfDay = remember(bundle.fetchedAtEpochSeconds, zoneId) {
        val zdt = Instant.ofEpochSecond(bundle.fetchedAtEpochSeconds).atZone(zoneId)
        zdt.hour * 60 + zdt.minute
    }
    val nowSampleIndex = remember(selectedDayIndex, nowMinutesOfDay, samples.size) {
        if (selectedDayIndex == 0) {
            (nowMinutesOfDay / 15f).roundToInt().coerceIn(0, samples.lastIndex)
        } else {
            -1
        }
    }

    var scrubbedIdx by remember(selectedDayIndex, nowSampleIndex) {
        mutableIntStateOf(if (nowSampleIndex >= 0) nowSampleIndex else 48)
    }

    val safeIdx = scrubbedIdx.coerceIn(0, samples.lastIndex)
    val activeSample = samples[safeIdx]
    val nowEpoch = bundle.fetchedAtEpochSeconds
    val nextEventLabelAndTime = remember(selectedDayIndex, nowEpoch, twilight, bundle.city.timezone) {
        if (selectedDayIndex == 0 && nowEpoch < twilight.sunriseEpochSeconds) {
            "Sortida del sol" to WeatherFormatting.formatTime(twilight.sunriseEpochSeconds, bundle.city.timezone)
        } else if (selectedDayIndex == 0 && nowEpoch < twilight.sunsetEpochSeconds) {
            "Posta del sol" to WeatherFormatting.formatTime(twilight.sunsetEpochSeconds, bundle.city.timezone)
        } else {
            "Sortida del sol" to WeatherFormatting.formatTime(twilight.sunriseEpochSeconds, bundle.city.timezone)
        }
    }

    // 1. Headline Readout + Separated Metric Switcher
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val phaseStatus = when {
                activeSample.altitudeDeg >= 0.0 -> "Llum diürna"
                activeSample.altitudeDeg >= -6.0 -> "Crepuscle civil"
                else -> "Nit astronòmica"
            }
            val activeTimeLabel = WeatherFormatting.formatTime(activeSample.epochSeconds, bundle.city.timezone)
            Text(
                text = if (selectedDayIndex == 0 && safeIdx == nowSampleIndex) {
                    "Ara · $activeTimeLabel · $phaseStatus"
                } else {
                    "$activeTimeLabel · $phaseStatus"
                },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = when {
                    activeSample.altitudeDeg >= 0.0 -> TempsColors.AccentGold
                    activeSample.altitudeDeg >= -6.0 -> Color(0xFFA78BFA)
                    else -> TempsColors.AccentCyan
                },
            )

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = nextEventLabelAndTime.second,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.padding(bottom = 5.dp)) {
                    Text(
                        text = nextEventLabelAndTime.first,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = TempsColors.TextSecondary,
                    )
                    Text(
                        text = "Llum diürna: ${SheetFormatters.formatDaylightDuration(twilight.daylightDurationMinutes)}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color.White.copy(alpha = 0.60f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.padding(top = 6.dp)) {
            metricSwitcher()
        }
    }

    // 2. Large 1:1 Apple Weather Sinusoidal Solar Horizon Canvas (Interactive Scrubbable!)
    SolarHorizonCanvasCard(
        samples = samples,
        selectedIndex = safeIdx,
        nowIndex = nowSampleIndex,
        timezone = bundle.city.timezone,
        onIndexSelected = { scrubbedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
    )

    // 3. Exact Solar Milestones Table (Primera llum, Sortida, Migdia, Posta, Última llum, Durada & Delta)
    SheetSectionCard(title = "Fites solars") {
        SheetInfoRow(
            label = "Primera llum (alba civil)",
            value = twilight.firstLightEpochSeconds?.let {
                WeatherFormatting.formatTime(it, bundle.city.timezone)
            } ?: "–",
            valueColor = Color(0xFFA78BFA),
        )
        GlassDivider()
        SheetInfoRow(
            label = "Sortida del sol",
            value = WeatherFormatting.formatTime(twilight.sunriseEpochSeconds, bundle.city.timezone),
            valueColor = TempsColors.AccentGold,
        )
        GlassDivider()
        SheetInfoRow(
            label = "Migdia solar",
            value = WeatherFormatting.formatTime(twilight.solarNoonEpochSeconds, bundle.city.timezone),
        )
        GlassDivider()
        SheetInfoRow(
            label = "Posta del sol",
            value = WeatherFormatting.formatTime(twilight.sunsetEpochSeconds, bundle.city.timezone),
            valueColor = TempsColors.AccentOrange,
        )
        GlassDivider()
        SheetInfoRow(
            label = "Última llum (crepuscle civil)",
            value = twilight.lastLightEpochSeconds?.let {
                WeatherFormatting.formatTime(it, bundle.city.timezone)
            } ?: "–",
            valueColor = Color(0xFFA78BFA),
        )
        GlassDivider()
        SheetInfoRow(
            label = "Total de llum diürna",
            value = SheetFormatters.formatDaylightDuration(twilight.daylightDurationMinutes),
        )
        twilight.daylightDeltaSecondsFromYesterday?.let { deltaSec ->
            GlassDivider()
            SheetInfoRow(
                label = "Variació diària",
                value = SheetFormatters.formatDaylightDelta(deltaSec),
                valueColor = when {
                    deltaSec > 30L -> TempsColors.AccentGold
                    deltaSec < -30L -> TempsColors.AccentCyan
                    else -> TempsColors.TextSecondary
                },
            )
        }
    }

    // 4. Sobre el crepuscle civil
    SheetSectionCard(title = "Sobre el crepuscle civil") {
        Text(
            text = "La primera llum i l'última llum corresponen al crepuscle civil, quan el sol es troba 6° per sota de l'horitzó. En aquest interval hi ha prou claror natural per a la majoria d'activitats exteriors sense il·luminació artificial.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
    }
}

@Composable
private fun SolarHorizonCanvasCard(
    samples: List<SolarCurveSample>,
    selectedIndex: Int,
    nowIndex: Int,
    timezone: String,
    onIndexSelected: (Int) -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val latestCount by rememberUpdatedState(samples.size)
    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onIndexSelected)
    val latestOnScrub by rememberUpdatedState(onScrubActiveChanged)

    val padPx = with(density) { 12.dp.toPx() }
    val minAlt = remember(samples) { min(-30.0, (samples.minOfOrNull { it.altitudeDeg } ?: -40.0) - 6.0) }
    val maxAlt = remember(samples) { max(30.0, (samples.maxOfOrNull { it.altitudeDeg } ?: 45.0) + 10.0) }
    val altSpan = max(20.0, maxAlt - minAlt)

    val axisStyle = remember {
        TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.56f),
            fontFeatureSettings = "tnum",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppleSheetCardBg)
                .border(0.5.dp, AppleSheetCardBorder, RoundedCornerShape(18.dp))
                .padding(vertical = 10.dp, horizontal = 6.dp),
        ) {
            val scrubModifier = Modifier
                .fillMaxWidth()
                .height(228.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        try {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val count = latestCount
                            if (count <= 1) return@awaitEachGesture

                            fun idxForX(x: Float): Int {
                                val w = (size.width - padPx * 2).coerceAtLeast(1f)
                                val frac = ((x - padPx) / w).coerceIn(0f, 1f)
                                return (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
                            }

                            var last = latestSelected
                            fun emit(i: Int) {
                                if (i != last) {
                                    last = i
                                    latestOnSelect(i)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }

                            emit(idxForX(down.position.x))
                            var lockedH = false
                            var lockedV = false
                            var dx = 0f
                            var dy = 0f
                            val slop = viewConfiguration.touchSlop

                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) {
                                    if (lockedH) ch.consume()
                                    break
                                }
                                val delta = ch.positionChange()
                                dx += delta.x
                                dy += delta.y
                                if (!lockedH && !lockedV) {
                                    if (abs(dx) >= 4f && abs(dx) >= abs(dy) * 0.55f) {
                                        lockedH = true
                                        latestOnScrub(true)
                                    } else if (abs(dy) > slop * 1.25f && abs(dy) > abs(dx) * 1.65f) {
                                        lockedV = true
                                    }
                                }
                                if (lockedH) {
                                    ch.consume()
                                    emit(idxForX(ch.position.x))
                                } else if (lockedV) {
                                    break
                                }
                            }
                        } finally {
                            latestOnScrub(false)
                        }
                    }
                }

            Canvas(modifier = scrubModifier) {
                val leftPad = 12.dp.toPx()
                val rightPad = 12.dp.toPx()
                val topPad = 24.dp.toPx()
                val bottomPad = 24.dp.toPx()
                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val baselineY = topPad + plotH

                fun xFor(idx: Int): Float = leftPad + (idx.toFloat() / max(1, samples.lastIndex)) * plotW
                fun yFor(altDeg: Double): Float {
                    val frac = ((altDeg - minAlt) / altSpan).toFloat().coerceIn(0f, 1f)
                    return topPad + plotH * (1f - frac)
                }

                val horizonY = yFor(0.0)
                val twilightY = yFor(-6.0)

                // Atmospheric vertical bands: Daylight (gold) / Civil Twilight (violet) / Night (deep navy)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFD60A).copy(alpha = 0.22f),
                            Color(0xFFFF9F0A).copy(alpha = 0.08f),
                        ),
                        startY = topPad,
                        endY = horizonY,
                    ),
                    topLeft = Offset(leftPad, topPad),
                    size = Size(plotW, (horizonY - topPad).coerceAtLeast(0f)),
                )
                drawRect(
                    color = Color(0xFF5E5CE6).copy(alpha = 0.22f),
                    topLeft = Offset(leftPad, horizonY),
                    size = Size(plotW, (twilightY - horizonY).coerceAtLeast(0f)),
                )
                drawRect(
                    color = Color(0xFF0A1126).copy(alpha = 0.55f),
                    topLeft = Offset(leftPad, twilightY),
                    size = Size(plotW, (baselineY - twilightY).coerceAtLeast(0f)),
                )

                // Vertical hour guides (00, 06, 12, 18, 24)
                val dashGrid = PathEffect.dashPathEffect(floatArrayOf(5f, 6f), 0f)
                listOf(0 to "00h", 24 to "06h", 48 to "12h", 72 to "18h", 96 to "24h").forEach { (idx, label) ->
                    val tx = xFor(idx)
                    drawLine(
                        color = Color.White.copy(alpha = 0.12f),
                        start = Offset(tx, topPad),
                        end = Offset(tx, baselineY),
                        strokeWidth = 0.9.dp.toPx(),
                        pathEffect = dashGrid,
                    )
                    val m = textMeasurer.measure(label, style = axisStyle)
                    drawText(
                        textLayoutResult = m,
                        topLeft = Offset(
                            x = (tx - m.size.width / 2f).coerceIn(leftPad, leftPad + plotW - m.size.width),
                            y = baselineY + 6.dp.toPx(),
                        ),
                    )
                }

                // Horizon (0°) & Civil Twilight (-6°) reference lines
                drawLine(
                    color = Color.White.copy(alpha = 0.52f),
                    start = Offset(leftPad, horizonY),
                    end = Offset(leftPad + plotW, horizonY),
                    strokeWidth = 1.2.dp.toPx(),
                )
                val horizonLabel = textMeasurer.measure(
                    text = "Horitzó",
                    style = axisStyle.copy(color = Color.White.copy(alpha = 0.72f), fontSize = 9.sp),
                )
                drawText(
                    textLayoutResult = horizonLabel,
                    topLeft = Offset(leftPad + 4.dp.toPx(), (horizonY - horizonLabel.size.height - 2.dp.toPx()).coerceAtLeast(topPad)),
                )

                // Full sinusoidal curve path
                val curvePath = Path().apply {
                    samples.forEachIndexed { idx, s ->
                        val x = xFor(idx)
                        val y = yFor(s.altitudeDeg)
                        if (idx == 0) moveTo(x, y) else lineTo(x, y)
                    }
                }

                // Golden daylight arc above horizon
                clipRect(left = leftPad, top = topPad, right = leftPad + plotW, bottom = horizonY) {
                    val fillPath = Path().apply {
                        addPath(curvePath)
                        lineTo(leftPad + plotW, horizonY)
                        lineTo(leftPad, horizonY)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFFD60A).copy(alpha = 0.42f),
                                Color(0xFFFF9F0A).copy(alpha = 0.06f),
                            ),
                            startY = topPad,
                            endY = horizonY,
                        ),
                    )
                    drawPath(
                        path = curvePath,
                        color = Color(0xFFFFD60A),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // Twilight & night arc below horizon
                clipRect(left = leftPad, top = horizonY, right = leftPad + plotW, bottom = baselineY) {
                    drawPath(
                        path = curvePath,
                        color = Color(0xFF7C8CE0).copy(alpha = 0.65f),
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // Dotted "Ara" vertical marker on today
                if (nowIndex in samples.indices) {
                    val nx = xFor(nowIndex)
                    val ny = yFor(samples[nowIndex].altitudeDeg)
                    drawLine(
                        color = Color.White.copy(alpha = 0.42f),
                        start = Offset(nx, topPad),
                        end = Offset(nx, baselineY),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 5f), 0f),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.35f),
                        radius = 5.dp.toPx(),
                        center = Offset(nx, ny),
                    )
                }

                // Active scrubbed Sun orb + floating time/altitude pill
                val active = samples[selectedIndex.coerceIn(0, samples.lastIndex)]
                val sx = xFor(selectedIndex.coerceIn(0, samples.lastIndex))
                val sy = yFor(active.altitudeDeg)
                val isAbove = active.altitudeDeg >= 0.0
                val orbColor = when {
                    isAbove -> Color(0xFFFFD60A)
                    active.altitudeDeg >= -6.0 -> Color(0xFFA78BFA)
                    else -> Color(0xFF94A3B8)
                }

                drawLine(
                    color = Color.White.copy(alpha = 0.78f),
                    start = Offset(sx, topPad),
                    end = Offset(sx, baselineY),
                    strokeWidth = 1.3.dp.toPx(),
                )

                val altLabel = "${SheetFormatters.formatDecimal1(active.altitudeDeg)}°"
                val pillText = "${WeatherFormatting.formatTime(active.epochSeconds, timezone)} · $altLabel"
                val pillMeasured = textMeasurer.measure(
                    text = pillText,
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF0E1420),
                        fontFeatureSettings = "tnum",
                    ),
                )
                val pillW = pillMeasured.size.width + 12.dp.toPx()
                val pillH = pillMeasured.size.height + 4.dp.toPx()
                val pillX = (sx - pillW / 2f).coerceIn(leftPad, leftPad + plotW - pillW)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.94f),
                    topLeft = Offset(pillX, 2.dp.toPx()),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
                )
                drawText(
                    textLayoutResult = pillMeasured,
                    topLeft = Offset(pillX + 6.dp.toPx(), 4.dp.toPx()),
                )

                // Sun glow + core
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(orbColor.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(sx, sy),
                        radius = 16.dp.toPx(),
                    ),
                    radius = 16.dp.toPx(),
                    center = Offset(sx, sy),
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.5.dp.toPx(),
                    center = Offset(sx, sy),
                )
                drawCircle(
                    color = orbColor,
                    radius = 3.5.dp.toPx(),
                    center = Offset(sx, sy),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Arrossega el dit per seguir l'altura del sol al llarg del dia",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = Color.White.copy(alpha = 0.48f),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
