package cat.temps.app.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.data.astronomy.MoonAstronomyEngine
import cat.temps.app.domain.model.MoonDayPoint
import cat.temps.app.domain.model.MoonPhaseType
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.shaders.RealisticMoonView
import cat.temps.app.ui.theme.TempsColors
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun MoonDetailContent(
    bundle: WeatherBundle,
    metricSwitcher: @Composable () -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val zoneId = remember(bundle.city.timezone) { WeatherFormatting.safeZoneId(bundle.city.timezone) }
    val todayDate = remember(bundle.fetchedAtEpochSeconds, zoneId) {
        Instant.ofEpochSecond(bundle.fetchedAtEpochSeconds).atZone(zoneId).toLocalDate()
    }

    val moonData = remember(bundle.moonData, bundle.city.latitude, bundle.city.longitude, bundle.fetchedAtEpochSeconds, zoneId) {
        bundle.moonData ?: MoonAstronomyEngine.computeMoonData(
            latitude = bundle.city.latitude,
            longitude = bundle.city.longitude,
            nowEpochSeconds = bundle.fetchedAtEpochSeconds,
            zoneId = zoneId,
        )
    }

    val upcoming = moonData.upcomingDays
    var selectedDate by remember(todayDate) { mutableStateOf(todayDate) }
    var displayedMonth by remember(todayDate) { mutableStateOf(YearMonth.from(todayDate)) }

    // Look up selectedDate inside upcomingDays first; if user picks another day in monthly calendar,
    // compute exact Jean Meeus state & moonrise/moonset on the fly!
    val selectedUpcomingIdx = remember(upcoming, selectedDate) {
        upcoming.indexOfFirst { it.dateIso == selectedDate.toString() }
    }

    val activeMoonPoint = remember(selectedDate, selectedUpcomingIdx, upcoming, bundle.city.latitude, bundle.city.longitude, zoneId) {
        if (selectedUpcomingIdx >= 0) {
            upcoming[selectedUpcomingIdx]
        } else {
            val noonEpoch = selectedDate.atTime(12, 0).atZone(zoneId).toEpochSecond()
            val state = MoonAstronomyEngine.computeMoonState(noonEpoch)
            val (rise, set) = MoonAstronomyEngine.computeMoonriseAndMoonset(
                latitude = bundle.city.latitude,
                longitude = bundle.city.longitude,
                date = selectedDate,
                zoneId = zoneId,
            )
            MoonDayPoint(
                dateIso = selectedDate.toString(),
                epochSeconds = noonEpoch,
                phaseType = state.phaseType,
                phaseFraction = state.phaseFraction,
                illuminationPercent = state.illuminationPercent,
                moonriseEpochSeconds = rise,
                moonsetEpochSeconds = set,
            )
        }
    }

    val activeAgeDays = remember(activeMoonPoint.phaseFraction, selectedDate, todayDate, moonData.ageDays) {
        if (selectedDate == todayDate) {
            moonData.ageDays
        } else {
            ((activeMoonPoint.phaseFraction * 29.530588861) * 10.0).roundToInt() / 10.0
        }
    }

    val activeDistanceKm = remember(selectedDate, todayDate, moonData.distanceKm, activeMoonPoint.epochSeconds) {
        if (selectedDate == todayDate) {
            moonData.distanceKm
        } else {
            MoonAstronomyEngine.computeMoonState(activeMoonPoint.epochSeconds).distanceKm.roundToInt()
        }
    }

    // 1. Summary Readout Row + Separated Metric Switcher (far right, generously below top close button)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = SheetFormatters.moonPhaseCatalanName(activeMoonPoint.phaseType),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextPrimary,
            )
            Text(
                text = "${SheetFormatters.formatFullCatalanDate(selectedDate).replaceFirstChar { it.uppercase() }} · Il·luminació ${activeMoonPoint.illuminationPercent}%",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.TextSecondary,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        metricSwitcher()
    }

    // 2. Hero Starry Moon Visual Card — photographic 3D NASA Moon floating cleanly in deep space
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF070A12),
                        Color(0xFF0C111E),
                        Color(0xFF111726),
                    ),
                ),
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .padding(vertical = 24.dp, horizontal = 16.dp),
    ) {
        // Subtle deterministic starfield behind lunar sphere
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(188.dp),
        ) {
            val starCoords = listOf(
                0.08f to 0.14f, 0.18f to 0.32f, 0.12f to 0.72f, 0.24f to 0.85f,
                0.86f to 0.18f, 0.92f to 0.42f, 0.80f to 0.78f, 0.74f to 0.12f,
                0.30f to 0.10f, 0.68f to 0.88f, 0.06f to 0.50f, 0.94f to 0.68f,
            )
            starCoords.forEachIndexed { idx, (fx, fy) ->
                val radius = if (idx % 3 == 0) 1.2.dp.toPx() else 0.8.dp.toPx()
                val alpha = if (idx % 2 == 0) 0.42f else 0.22f
                drawCircle(
                    color = Color(0xFFE6EEFF).copy(alpha = alpha),
                    radius = radius,
                    center = Offset(size.width * fx, size.height * fy),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RealisticMoonView(
                phaseFraction = activeMoonPoint.phaseFraction,
                modifier = Modifier.size(156.dp),
                showAtmosphericGlow = true,
                oscillate = true,
            )

            Text(
                text = "Dia ${SheetFormatters.formatDecimal1(activeAgeDays)} del cicle lunar · ${SheetFormatters.formatThousandsInt(activeDistanceKm)} km",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White.copy(alpha = 0.60f),
                textAlign = TextAlign.Center,
            )

            if (selectedDate != todayDate) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable {
                            selectedDate = todayDate
                            displayedMonth = YearMonth.from(todayDate)
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "Torna a avui",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = TempsColors.TextPrimary,
                    )
                }
            }
        }
    }

    // 2. Interactive 30-Day Horizontal Lunar Scrubber
    if (upcoming.isNotEmpty()) {
        MoonTimelineScrubberCard(
            upcomingDays = upcoming,
            selectedIndex = selectedUpcomingIdx.coerceAtLeast(0),
            onDaySelected = { idx ->
                val target = upcoming.getOrNull(idx) ?: return@MoonTimelineScrubberCard
                runCatching { LocalDate.parse(target.dateIso) }.getOrNull()?.let { d ->
                    selectedDate = d
                    displayedMonth = YearMonth.from(d)
                }
            },
            onScrubActiveChanged = onScrubActiveChanged,
        )
    }

    // 3. Key Lunar Telemetry Rows (1:1 Apple Weather)
    SheetSectionCard(title = "Dades lunars") {
        SheetInfoRow(
            label = "Il·luminació",
            value = "${activeMoonPoint.illuminationPercent}%",
        )
        GlassDivider()
        SheetInfoRow(
            label = "Sortida de la lluna",
            value = activeMoonPoint.moonriseEpochSeconds?.let {
                WeatherFormatting.formatTime(it, bundle.city.timezone)
            } ?: "Sense sortida",
        )
        GlassDivider()
        SheetInfoRow(
            label = "Posta de la lluna",
            value = activeMoonPoint.moonsetEpochSeconds?.let {
                WeatherFormatting.formatTime(it, bundle.city.timezone)
            } ?: "Sense posta",
        )
        GlassDivider()
        val fullMoonLabel = when (moonData.daysUntilFullMoon) {
            0 -> "Avui (${SheetFormatters.formatShortCatalanDate(moonData.nextFullMoonEpochSeconds, bundle.city.timezone)})"
            1 -> "Demà (${SheetFormatters.formatShortCatalanDate(moonData.nextFullMoonEpochSeconds, bundle.city.timezone)})"
            else -> "d'aquí a ${moonData.daysUntilFullMoon} dies (${SheetFormatters.formatShortCatalanDate(moonData.nextFullMoonEpochSeconds, bundle.city.timezone)})"
        }
        SheetInfoRow(
            label = "Pròxima lluna plena",
            value = fullMoonLabel,
        )
        GlassDivider()
        val newMoonLabel = when (moonData.daysUntilNewMoon) {
            0 -> "Avui (${SheetFormatters.formatShortCatalanDate(moonData.nextNewMoonEpochSeconds, bundle.city.timezone)})"
            1 -> "Demà (${SheetFormatters.formatShortCatalanDate(moonData.nextNewMoonEpochSeconds, bundle.city.timezone)})"
            else -> "d'aquí a ${moonData.daysUntilNewMoon} dies (${SheetFormatters.formatShortCatalanDate(moonData.nextNewMoonEpochSeconds, bundle.city.timezone)})"
        }
        SheetInfoRow(
            label = "Pròxima lluna nova",
            value = newMoonLabel,
        )
        GlassDivider()
        SheetInfoRow(
            label = "Distància",
            value = "${SheetFormatters.formatThousandsInt(activeDistanceKm)} km",
        )
        GlassDivider()
        SheetInfoRow(
            label = "Edat lunar",
            value = "${SheetFormatters.formatDecimal1(activeAgeDays)} dies",
        )
    }

    // 4. Interactive Monthly Lunar Calendar (Monday-first Catalan grid with mini Canvas moons)
    MonthlyMoonCalendarCard(
        month = displayedMonth,
        todayDate = todayDate,
        selectedDate = selectedDate,
        upcomingByIso = remember(upcoming) { upcoming.associateBy { it.dateIso } },
        zoneId = zoneId,
        onPrevMonth = { displayedMonth = displayedMonth.minusMonths(1) },
        onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
        onSelectDate = { selectedDate = it },
    )
}

@Composable
private fun MoonTimelineScrubberCard(
    upcomingDays: List<MoonDayPoint>,
    selectedIndex: Int,
    onDaySelected: (Int) -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val latestCount by rememberUpdatedState(upcomingDays.size)
    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onDaySelected)
    val latestOnScrub by rememberUpdatedState(onScrubActiveChanged)

    SheetSectionCard(
        title = "Cronologia lunar (30 dies)",
        trailing = {
            Text(
                text = "Arrossega",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = TempsColors.AccentCyan,
            )
        },
    ) {
        val scrubModifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    try {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val count = latestCount
                        if (count <= 1) return@awaitEachGesture

                        fun idxForX(x: Float): Int {
                            val pad = 10.dp.toPx()
                            val w = (size.width - pad * 2).coerceAtLeast(1f)
                            val frac = ((x - pad) / w).coerceIn(0f, 1f)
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
            val pad = 10.dp.toPx()
            val trackW = (size.width - pad * 2).coerceAtLeast(1f)
            val centerY = size.height * 0.56f
            val count = upcomingDays.size

            // Horizontal hairline track
            drawLine(
                color = Color.White.copy(alpha = 0.16f),
                start = Offset(pad, centerY),
                end = Offset(pad + trackW, centerY),
                strokeWidth = 1.5.dp.toPx(),
            )

            upcomingDays.forEachIndexed { idx, pt ->
                val x = if (count <= 1) pad + trackW / 2f else pad + (idx.toFloat() / (count - 1)) * trackW
                val isMajor = pt.phaseType == MoonPhaseType.FULL_MOON ||
                    pt.phaseType == MoonPhaseType.NEW_MOON ||
                    pt.phaseType == MoonPhaseType.FIRST_QUARTER ||
                    pt.phaseType == MoonPhaseType.LAST_QUARTER ||
                    idx == 0
                val tickH = if (isMajor) 14.dp.toPx() else 7.dp.toPx()
                drawLine(
                    color = if (isMajor) Color.White.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.24f),
                    start = Offset(x, centerY - tickH / 2f),
                    end = Offset(x, centerY + tickH / 2f),
                    strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                )
                if (pt.phaseType == MoonPhaseType.FULL_MOON) {
                    drawCircle(
                        color = Color(0xFFFFF3C4),
                        radius = 4.dp.toPx(),
                        center = Offset(x, 10.dp.toPx()),
                    )
                } else if (pt.phaseType == MoonPhaseType.NEW_MOON) {
                    drawCircle(
                        color = Color(0xFF28344E),
                        radius = 4.dp.toPx(),
                        center = Offset(x, 10.dp.toPx()),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.55f),
                        radius = 4.dp.toPx(),
                        center = Offset(x, 10.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }

            // Active scrubber thumb
            val safeIdx = selectedIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
            val activeX = if (count <= 1) pad + trackW / 2f else pad + (safeIdx.toFloat() / (count - 1)) * trackW
            drawLine(
                color = AppleBlue,
                start = Offset(activeX, 16.dp.toPx()),
                end = Offset(activeX, size.height - 6.dp.toPx()),
                strokeWidth = 2.4.dp.toPx(),
            )
            drawCircle(
                color = AppleBlue.copy(alpha = 0.35f),
                radius = 10.dp.toPx(),
                center = Offset(activeX, centerY),
            )
            drawCircle(
                color = Color.White,
                radius = 5.5.dp.toPx(),
                center = Offset(activeX, centerY),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val firstDate = upcomingDays.firstOrNull()?.let { runCatching { LocalDate.parse(it.dateIso) }.getOrNull() }
            val midDate = upcomingDays.getOrNull(upcomingDays.size / 2)?.let { runCatching { LocalDate.parse(it.dateIso) }.getOrNull() }
            val lastDate = upcomingDays.lastOrNull()?.let { runCatching { LocalDate.parse(it.dateIso) }.getOrNull() }
            Text(
                text = firstDate?.let { "Avui" } ?: "",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color.White.copy(alpha = 0.56f),
            )
            Text(
                text = midDate?.let { SheetFormatters.formatShortCatalanDate(it) } ?: "",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color.White.copy(alpha = 0.56f),
            )
            Text(
                text = lastDate?.let { SheetFormatters.formatShortCatalanDate(it) } ?: "",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color.White.copy(alpha = 0.56f),
            )
        }
    }
}

@Composable
private fun MonthlyMoonCalendarCard(
    month: YearMonth,
    todayDate: LocalDate,
    selectedDate: LocalDate,
    upcomingByIso: Map<String, MoonDayPoint>,
    zoneId: java.time.ZoneId,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
) {
    val dayPhases = remember(month, upcomingByIso, zoneId) {
        (1..month.lengthOfMonth()).map { dom ->
            val date = month.atDay(dom)
            val cached = upcomingByIso[date.toString()]
            if (cached != null) {
                date to (cached.phaseFraction to cached.illuminationPercent)
            } else {
                val noonEpoch = date.atTime(12, 0).atZone(zoneId).toEpochSecond()
                val st = MoonAstronomyEngine.computeMoonState(noonEpoch)
                date to (st.phaseFraction to st.illuminationPercent)
            }
        }
    }

    val firstDayOffset = month.atDay(1).dayOfWeek.value - 1 // Monday = 0 .. Sunday = 6
    val totalSlots = firstDayOffset + dayPhases.size
    val rows = (totalSlots + 6) / 7

    SheetSectionCard(
        title = "Calendari lunar",
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onPrevMonth),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Mes anterior",
                        tint = TempsColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = SheetFormatters.formatMonthYearCatalan(month.year, month.monthValue),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = TempsColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onNextMonth),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Mes següent",
                        tint = TempsColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
    ) {
        // Monday-first Catalan weekdays
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("Dl", "Dt", "Dc", "Dj", "Dv", "Ds", "Dg").forEach { wd ->
                Text(
                    text = wd,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White.copy(alpha = 0.50f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        for (r in 0 until rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (c in 0 until 7) {
                    val slot = r * 7 + c
                    val dayIdx = slot - firstDayOffset
                    if (dayIdx in dayPhases.indices) {
                        val (date, pair) = dayPhases[dayIdx]
                        val (phaseFrac, _) = pair
                        val isSelected = date == selectedDate
                        val isToday = date == todayDate
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isSelected -> Color.White.copy(alpha = 0.14f)
                                        isToday -> Color.White.copy(alpha = 0.06f)
                                        else -> Color.Transparent
                                    },
                                )
                                .border(
                                    width = if (isSelected) 0.5.dp else 0.dp,
                                    color = if (isSelected) Color.White.copy(alpha = 0.24f) else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable { onSelectDate(date) }
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            RealisticMoonView(
                                phaseFraction = phaseFrac,
                                modifier = Modifier.size(26.dp),
                                showAtmosphericGlow = false,
                            )
                            Text(
                                text = date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = when {
                                    isSelected -> Color.White
                                    isToday -> TempsColors.AccentCyan
                                    else -> TempsColors.TextSecondary
                                },
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
