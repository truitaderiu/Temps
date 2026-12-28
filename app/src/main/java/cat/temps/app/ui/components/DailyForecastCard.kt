package cat.temps.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.DailyForecast
import cat.temps.app.ui.icons.WeatherConditionIcon
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun DailyForecastCard(
    daily: List<DailyForecast>,
    currentTemp: Double,
    onDayClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleDays = remember(daily) { daily.take(10) }
    if (visibleDays.isEmpty()) return

    val globalMin = remember(visibleDays) { visibleDays.minOf { it.tempMin } }
    val globalMax = remember(visibleDays) { visibleDays.maxOf { it.tempMax } }
    val globalSpan = max(1.0, globalMax - globalMin)

    val spectrumColors = remember(globalMin, globalMax) {
        val steps = 8
        List(steps + 1) { i ->
            val t = globalMin + (globalSpan * i / steps)
            WeatherFormatting.tempToThermalColor(t)
        }
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        GlassCardHeader(
            title = stringResource(R.string.daily_forecast_title),
            vectorIcon = Icons.Rounded.CalendarMonth,
        )
        Spacer(modifier = Modifier.height(8.dp))

        visibleDays.forEachIndexed { index, day ->
            GlassDivider()
            DailyForecastRow(
                day = day,
                isToday = index == 0,
                globalMin = globalMin,
                globalSpan = globalSpan,
                spectrumColors = spectrumColors,
                currentTemp = if (index == 0) currentTemp else null,
                onClick = { onDayClick(index) },
            )
        }
    }
}

@Composable
private fun DailyForecastRow(
    day: DailyForecast,
    isToday: Boolean,
    globalMin: Double,
    globalSpan: Double,
    spectrumColors: List<Color>,
    currentTemp: Double?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dayLabelText = if (isToday) stringResource(R.string.today) else day.dayLabel
        val dayNum = WeatherFormatting.dayNumberFromIso(day.dateIso)
        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        fontSize = 17.5.sp,
                        fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Medium,
                        color = TempsColors.TextPrimary,
                    ),
                ) {
                    append(dayLabelText)
                }
                if (dayNum.isNotEmpty()) {
                    append(" ")
                    withStyle(
                        SpanStyle(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.52f),
                            fontFeatureSettings = "tnum",
                        ),
                    ) {
                        append(dayNum)
                    }
                }
            },
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.5.sp,
                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = TempsColors.TextPrimary,
            modifier = Modifier.width(68.dp),
            maxLines = 1,
            softWrap = false,
        )

        Column(
            modifier = Modifier.width(42.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WeatherConditionIcon(
                wmoCode = day.weatherCode,
                isDay = true,
                size = 26.dp,
            )
            if (day.precipProbabilityMax >= 15) {
                Text(
                    text = stringResource(R.string.precip_prob_format, day.precipProbabilityMax),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.AccentCyan,
                    maxLines = 1,
                )
            }
        }

        Text(
            text = "${day.tempMin.roundToInt()}°",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White.copy(alpha = 0.56f),
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp),
            maxLines = 1,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .height(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            GloballyNormalizedTempBar(
                dayMin = day.tempMin,
                dayMax = day.tempMax,
                globalMin = globalMin,
                globalSpan = globalSpan,
                spectrumColors = spectrumColors,
                currentTemp = currentTemp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
            )
        }

        Text(
            text = "${day.tempMax.roundToInt()}°",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun GloballyNormalizedTempBar(
    dayMin: Double,
    dayMax: Double,
    globalMin: Double,
    globalSpan: Double,
    spectrumColors: List<Color>,
    currentTemp: Double?,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val barHeight = 5.dp.toPx()
        val barTop = (size.height - barHeight) / 2f
        val radius = CornerRadius(barHeight / 2f, barHeight / 2f)

        // Track background
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.24f),
            topLeft = Offset(0f, barTop),
            size = Size(size.width, barHeight),
            cornerRadius = radius,
        )

        val startFrac = ((dayMin - globalMin) / globalSpan).toFloat().coerceIn(0f, 1f)
        val endFrac = ((dayMax - globalMin) / globalSpan).toFloat().coerceIn(startFrac, 1f)

        val minVisualWidth = barHeight * 1.4f
        var startX = startFrac * size.width
        var endX = endFrac * size.width
        if (endX - startX < minVisualWidth) {
            val mid = (startX + endX) / 2f
            startX = (mid - minVisualWidth / 2f).coerceIn(0f, max(0f, size.width - minVisualWidth))
            endX = (startX + minVisualWidth).coerceAtMost(size.width)
        }

        // Global thermal brush clipped accurately to [startX..endX]
        val fullBrush = Brush.horizontalGradient(
            colors = spectrumColors,
            startX = 0f,
            endX = size.width,
        )
        clipRect(
            left = startX,
            top = barTop,
            right = endX,
            bottom = barTop + barHeight,
        ) {
            drawRoundRect(
                brush = fullBrush,
                topLeft = Offset(startX, barTop),
                size = Size(endX - startX, barHeight),
                cornerRadius = radius,
            )
        }

        // Apple Weather current temperature dot on today's row
        if (currentTemp != null) {
            val dotRadius = 3.8.dp.toPx()
            val curFrac = ((currentTemp - globalMin) / globalSpan).toFloat().coerceIn(0f, 1f)
            val dotX = (curFrac * size.width).coerceIn(
                (startX + dotRadius).coerceAtMost(endX),
                (endX - dotRadius).coerceAtLeast(startX),
            ).coerceIn(dotRadius, size.width - dotRadius)
            val center = Offset(dotX, size.height / 2f)

            drawCircle(
                color = Color(0xFF0A162D).copy(alpha = 0.82f),
                radius = dotRadius + 1.6.dp.toPx(),
                center = center,
            )
            drawCircle(
                color = Color.White,
                radius = dotRadius,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.45f),
                radius = dotRadius + 0.5.dp.toPx(),
                center = center,
                style = Stroke(width = 0.5.dp.toPx()),
            )
        }
    }
}
