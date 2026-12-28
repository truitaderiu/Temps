package cat.temps.app.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.DailyForecast
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.icons.TempsMetricIcon
import cat.temps.app.ui.icons.WeatherConditionIcon
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.theme.TempsColors
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

private val HourlyColumnWidth = 62.dp
private val HourlyColumnSpacing = 2.dp

@Composable
fun HourlyForecastCard(
    cityId: String,
    hourly: List<HourlyForecast>,
    todayDateIso: String?,
    timezone: String,
    windUnit: WindUnit,
    currentConditionWmoCode: Int,
    todayWindGustsMaxKmh: Double?,
    onHourClick: (HourlyForecast) -> Unit,
    onHeaderClick: () -> Unit,
    modifier: Modifier = Modifier,
    daily: List<DailyForecast> = emptyList(),
    onSunEventClick: () -> Unit = onHeaderClick,
) {
    val slots = remember(hourly, daily, todayDateIso, timezone) {
        WeatherFormatting.buildHourlyStripSlots(
            hourly = hourly,
            daily = daily,
            todayDateIso = todayDateIso,
            timezone = timezone,
            futureHours = 24,
        )
    }
    if (slots.isEmpty()) return

    val stripHours = remember(slots) {
        slots.mapNotNull { (it as? HourlyStripSlot.Hour)?.forecast }
    }
    val nowSlotIndex = remember(slots) {
        slots.indexOfFirst { it is HourlyStripSlot.Hour && it.isNow }.coerceAtLeast(0)
    }
    val nowHourIndex = remember(stripHours) {
        stripHours.indexOfFirst { it.isCurrentHour }.coerceAtLeast(0)
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val itemPitchPx = remember(density) {
        with(density) { (HourlyColumnWidth + HourlyColumnSpacing).toPx().coerceAtLeast(1f) }
    }
    // Peek a small slice of the previous slot so "Ara" leads cleanly while signaling left scroll
    val peekFromPrevPx = remember(density) {
        with(density) { 18.dp.toPx() }
    }
    val anchorIndex = (nowSlotIndex - 1).coerceAtLeast(0)
    val anchorScrollOffset = remember(nowSlotIndex, itemPitchPx, peekFromPrevPx) {
        if (nowSlotIndex > 0) {
            (itemPitchPx - peekFromPrevPx).roundToInt().coerceAtLeast(0)
        } else {
            0
        }
    }
    val anchorTotalPx = remember(nowSlotIndex, anchorIndex, itemPitchPx, anchorScrollOffset) {
        if (nowSlotIndex > 0) anchorIndex * itemPitchPx + anchorScrollOffset else 0f
    }

    // Initial auto-scroll to "Ara" keyed per city + nowSlotIndex
    var lastScrolledKey by remember { mutableStateOf<String?>(null) }
    val scrollKey = "${cityId}_${nowSlotIndex}_${slots.size}"
    LaunchedEffect(scrollKey) {
        if (lastScrolledKey != scrollKey) {
            lastScrolledKey = scrollKey
            listState.scrollToItem(
                index = anchorIndex,
                scrollOffset = anchorScrollOffset,
            )
        }
    }

    // Magnetic fling behavior that gently catches moderate flings near "Ara"
    val defaultFling = ScrollableDefaults.flingBehavior()
    val latestNowIndex by rememberUpdatedState(nowSlotIndex)
    val latestAnchorTotalPx by rememberUpdatedState(anchorTotalPx)
    val latestItemPitchPx by rememberUpdatedState(itemPitchPx)

    val magneticFlingBehavior = remember(listState, defaultFling, haptics) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val anchorPx = latestAnchorTotalPx
                val pitch = latestItemPitchPx
                val curPx = listState.firstVisibleItemIndex * pitch + listState.firstVisibleItemScrollOffset
                val distPx = anchorPx - curPx
                val isModerateFling = abs(initialVelocity) < 2200f
                val headingTowardAnchor =
                    (distPx > 0f && initialVelocity >= -150f) ||
                        (distPx < 0f && initialVelocity <= 150f)
                val withinCaptureRange = abs(distPx) in 3f..(pitch * 2.4f)
                val allowFromStart = !(latestNowIndex == 1 && curPx <= pitch * 0.22f && initialVelocity <= 0f)

                return if (isModerateFling && headingTowardAnchor && withinCaptureRange && allowFromStart) {
                    var prev = 0f
                    animate(
                        initialValue = 0f,
                        targetValue = distPx,
                        initialVelocity = initialVelocity,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                    ) { value, _ ->
                        val delta = value - prev
                        prev = value
                        scrollBy(delta)
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    0f
                } else {
                    with(defaultFling) {
                        performFling(initialVelocity)
                    }
                }
            }
        }
    }

    // Gentle settle magnet when user drags and releases near "Ara"
    LaunchedEffect(listState, nowSlotIndex, itemPitchPx, anchorTotalPx) {
        var sawUserDrag = false
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                if (inProgress) {
                    sawUserDrag = true
                } else if (sawUserDrag) {
                    sawUserDrag = false
                    val currentScrollPx = listState.firstVisibleItemIndex * itemPitchPx +
                        listState.firstVisibleItemScrollOffset
                    val deltaPx = anchorTotalPx - currentScrollPx
                    val allowFromStart = !(nowSlotIndex == 1 && currentScrollPx <= itemPitchPx * 0.22f)
                    if (allowFromStart && abs(deltaPx) in 3f..(itemPitchPx * 1.35f)) {
                        listState.animateScrollBy(
                            value = deltaPx,
                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                        )
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
    }

    // Consume leftover horizontal scroll deltas so outer HorizontalPager never steals hourly drags
    val preventPagerSteal = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = Offset(x = available.x, y = 0f)

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity = Velocity(x = available.x, y = 0f)
        }
    }

    val unitLabel = stringResource(WmoWeatherMapper.windUnitLabelRes(windUnit))
    val summaryText = buildHourlySummaryText(
        stripHours = stripHours,
        nowIndex = nowHourIndex,
        currentConditionWmoCode = currentConditionWmoCode,
        todayWindGustsMaxKmh = todayWindGustsMaxKmh,
        windUnit = windUnit,
        unitLabel = unitLabel,
        timezone = timezone,
    )

    // IMPORTANT: Outer GlassCard MUST NOT be clickable so horizontal gestures inside LazyRow are never intercepted
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = 12.dp),
        onClick = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onHeaderClick)
                .padding(horizontal = 14.dp),
        ) {
            GlassCardHeader(
                title = stringResource(R.string.hourly_forecast_title),
                vectorIcon = Icons.Rounded.Schedule,
                trailing = {
                    Text(
                        text = "Vent en $unitLabel",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color.White.copy(alpha = 0.54f),
                        maxLines = 1,
                    )
                },
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Normal,
                ),
                color = TempsColors.TextPrimary.copy(alpha = 0.92f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        GlassDivider(modifier = Modifier.padding(horizontal = 14.dp))
        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .nestedScroll(preventPagerSteal),
        ) {
            LazyRow(
                state = listState,
                flingBehavior = magneticFlingBehavior,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(HourlyColumnSpacing),
            ) {
                itemsIndexed(
                    items = slots,
                    key = { index, slot ->
                        when (slot) {
                            is HourlyStripSlot.Hour -> "h_${slot.epochSeconds}_$index"
                            is HourlyStripSlot.SunEvent -> "s_${slot.isSunrise}_${slot.epochSeconds}_$index"
                        }
                    },
                ) { _, slot ->
                    when (slot) {
                        is HourlyStripSlot.Hour -> {
                            HourlyColumnItem(
                                hour = slot.forecast,
                                timezone = timezone,
                                windUnit = windUnit,
                                isNow = slot.isNow,
                                isPast = slot.isPast,
                                isDayBoundary = slot.isDayBoundary,
                                onClick = { onHourClick(slot.forecast) },
                            )
                        }
                        is HourlyStripSlot.SunEvent -> {
                            SunEventColumnItem(
                                event = slot,
                                timezone = timezone,
                                onClick = onSunEventClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun buildHourlySummaryText(
    stripHours: List<HourlyForecast>,
    nowIndex: Int,
    currentConditionWmoCode: Int,
    todayWindGustsMaxKmh: Double?,
    windUnit: WindUnit,
    unitLabel: String,
    timezone: String,
): String {
    val conditionText = stringResource(WmoWeatherMapper.descriptionResFor(currentConditionWmoCode))
    val upcoming = remember(stripHours, nowIndex) {
        stripHours.drop(nowIndex.coerceAtLeast(0)).take(24)
    }
    val nextRainHour = remember(upcoming) {
        upcoming.drop(1).firstOrNull { it.precipProbability >= 45 || it.precipMm >= 0.4 }
    }
    val peakGustsKmh = todayWindGustsMaxKmh ?: upcoming.maxOfOrNull { it.windGustsKmh } ?: 0.0

    return when {
        nextRainHour != null -> stringResource(
            R.string.hourly_summary_rain_expected,
            conditionText,
            WeatherFormatting.formatTime(nextRainHour.epochSeconds, timezone),
        )
        peakGustsKmh >= 25.0 -> stringResource(
            R.string.hourly_summary_with_gusts,
            conditionText,
            WeatherFormatting.formatWindWithUnit(peakGustsKmh, windUnit, unitLabel),
        )
        else -> stringResource(R.string.hourly_summary_simple, conditionText)
    }
}

@Composable
private fun HourlyColumnItem(
    hour: HourlyForecast,
    timezone: String,
    windUnit: WindUnit,
    isNow: Boolean,
    isPast: Boolean,
    isDayBoundary: Boolean,
    onClick: () -> Unit,
) {
    val label = if (isNow) {
        stringResource(R.string.now)
    } else {
        hour.localHourLabel
            .takeIf { it.isNotBlank() && !it.equals("Ara", ignoreCase = true) }
            ?: WeatherFormatting.formatHour(hour.epochSeconds, timezone)
    }

    val windSpeedText = WeatherFormatting.formatWindSpeedValue(hour.windSpeedKmh, windUnit)
    val windBlowTowardDeg = ((hour.windDirectionDegrees + 180) % 360).toFloat()
    val windTint = if (hour.windSpeedKmh >= 30.0) {
        Color(0xFF93D5FF).copy(alpha = 0.88f)
    } else {
        Color.White.copy(alpha = 0.62f)
    }

    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .width(HourlyColumnWidth)
            .drawBehind {
                if (isDayBoundary) {
                    val topY = size.height * 0.16f
                    val botY = size.height * 0.84f
                    drawLine(
                        color = Color.White.copy(alpha = 0.18f),
                        start = Offset(0f, topY),
                        end = Offset(0f, botY),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }
            .clip(shape)
            .then(
                if (isNow) {
                    Modifier
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .alpha(if (isPast) 0.52f else 1f)
            .padding(vertical = 7.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = if (isNow) FontWeight.Bold else FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
        )

        Spacer(modifier = Modifier.height(8.dp))

        WeatherConditionIcon(
            wmoCode = hour.weatherCode,
            isDay = hour.isDay,
            size = 26.dp,
        )

        // Fixed-height precipitation slot so every temperature stays horizontally aligned
        Box(
            modifier = Modifier.height(15.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                hour.precipProbability >= 15 -> {
                    Text(
                        text = stringResource(R.string.precip_prob_format, hour.precipProbability),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.AccentCyan,
                        maxLines = 1,
                    )
                }
                hour.precipMm >= 0.2 -> {
                    Text(
                        text = WeatherFormatting.formatPrecipMm(hour.precipMm),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.AccentCyan,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "${hour.temperature.roundToInt()}°",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Compact wind row: rotated directional arrow (blowing toward) + speed value (unit lives in header)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Navigation,
                contentDescription = null,
                tint = windTint,
                modifier = Modifier
                    .size(9.5.dp)
                    .rotate(windBlowTowardDeg),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = windSpeedText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White.copy(alpha = 0.84f),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun SunEventColumnItem(
    event: HourlyStripSlot.SunEvent,
    timezone: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val label = if (event.isSunrise) "Sortida" else "Posta"
    val icon = if (event.isSunrise) TempsMetricIcon.SUNRISE else TempsMetricIcon.SUNSET

    Column(
        modifier = Modifier
            .width(HourlyColumnWidth)
            .clip(shape)
            .clickable(onClick = onClick)
            .alpha(if (event.isPast) 0.52f else 1f)
            .padding(vertical = 7.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = WeatherFormatting.formatTime(event.epochSeconds, timezone),
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Icon(
            painter = painterResource(id = icon.drawableRes),
            contentDescription = label,
            tint = Color(0xFFFFD60A),
            modifier = Modifier.size(26.dp),
        )

        Spacer(modifier = Modifier.height(15.dp))
        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier.height(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextPrimary,
                maxLines = 1,
                softWrap = false,
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}
