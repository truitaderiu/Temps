package cat.temps.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.WindUnit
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
) {
    val todayHours = remember(hourly, todayDateIso, timezone) {
        WeatherFormatting.todayHours(
            hourly = hourly,
            todayDateIso = todayDateIso,
            timezone = timezone,
        )
    }
    if (todayHours.isEmpty()) return

    val nowIndex = remember(todayHours) {
        val explicit = todayHours.indexOfFirst { it.isCurrentHour }
        if (explicit >= 0) {
            explicit
        } else {
            val nowSec = Instant.now().epochSecond
            todayHours.indexOfFirst { it.epochSeconds >= nowSec - 1800L }.coerceAtLeast(0)
        }
    }

    val hasExplicitCurrentFlag = remember(todayHours) { todayHours.any { it.isCurrentHour } }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val itemPitchPx = remember(density) {
        with(density) { (HourlyColumnWidth + HourlyColumnSpacing).toPx().coerceAtLeast(1f) }
    }
    // Small peek of the previous hour so the user sees they can scroll left into earlier hours of today
    val peekOffsetPx = remember(density) {
        with(density) { 34.dp.toPx().roundToInt() }
    }

    // Initial auto-scroll to "Ara" keyed per city + nowIndex
    var lastScrolledKey by remember { mutableStateOf<String?>(null) }
    val scrollKey = "${cityId}_${nowIndex}_${todayHours.size}"
    LaunchedEffect(scrollKey) {
        if (lastScrolledKey != scrollKey) {
            lastScrolledKey = scrollKey
            if (nowIndex > 0) {
                listState.scrollToItem(
                    index = (nowIndex - 1).coerceAtLeast(0),
                    scrollOffset = peekOffsetPx,
                )
            } else {
                listState.scrollToItem(0, 0)
            }
        }
    }

    // Subtle magnetic snap to "Ara" when user releases near it without fighting deliberate scrolling
    LaunchedEffect(listState, nowIndex, itemPitchPx, peekOffsetPx) {
        var sawUserDrag = false
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                if (inProgress) {
                    sawUserDrag = true
                } else if (sawUserDrag) {
                    sawUserDrag = false
                    if (nowIndex == 0) {
                        val firstIdx = listState.firstVisibleItemIndex
                        val offsetPx = listState.firstVisibleItemScrollOffset
                        if (firstIdx == 0 && offsetPx in 8..(itemPitchPx * 0.85f).toInt()) {
                            listState.animateScrollToItem(0, 0)
                        }
                    } else if (listState.canScrollForward && listState.canScrollBackward) {
                        val currentPos = listState.firstVisibleItemIndex +
                            (listState.firstVisibleItemScrollOffset / itemPitchPx)
                        val anchorPos = (nowIndex - 1) + (peekOffsetPx / itemPitchPx)
                        val distance = abs(currentPos - anchorPos)
                        if (distance in 0.08f..0.95f) {
                            listState.animateScrollToItem(
                                index = (nowIndex - 1).coerceAtLeast(0),
                                scrollOffset = peekOffsetPx,
                            )
                        }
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
        todayHours = todayHours,
        nowIndex = nowIndex,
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
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(HourlyColumnSpacing),
            ) {
                itemsIndexed(
                    items = todayHours,
                    key = { index, item -> "${item.epochSeconds}_$index" },
                ) { index, hour ->
                    val isNow = if (hasExplicitCurrentFlag) hour.isCurrentHour else index == nowIndex
                    val isPast = hour.isPastHour || (!isNow && index < nowIndex)

                    HourlyColumnItem(
                        hour = hour,
                        timezone = timezone,
                        windUnit = windUnit,
                        unitLabel = unitLabel,
                        isNow = isNow,
                        isPast = isPast,
                        onClick = { onHourClick(hour) },
                    )
                }
            }
        }
    }
}

@Composable
private fun buildHourlySummaryText(
    todayHours: List<HourlyForecast>,
    nowIndex: Int,
    currentConditionWmoCode: Int,
    todayWindGustsMaxKmh: Double?,
    windUnit: WindUnit,
    unitLabel: String,
    timezone: String,
): String {
    val conditionText = stringResource(WmoWeatherMapper.descriptionResFor(currentConditionWmoCode))
    val upcoming = remember(todayHours, nowIndex) {
        todayHours.drop(nowIndex.coerceAtLeast(0))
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
    unitLabel: String,
    isNow: Boolean,
    isPast: Boolean,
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
            .clip(shape)
            .then(
                if (isNow) {
                    Modifier.background(Color.White.copy(alpha = 0.08f))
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

        // Compact wind row: rotated directional arrow (blowing toward) + speed in user's WindUnit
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
        Text(
            text = unitLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = 0.56f),
            maxLines = 1,
            softWrap = false,
        )
    }
}
