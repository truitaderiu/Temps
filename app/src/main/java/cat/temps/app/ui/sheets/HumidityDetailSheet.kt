package cat.temps.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun HumidityDetailContent(
    bundle: WeatherBundle,
    selectedDayIndex: Int,
    initialHourEpoch: Long?,
    metricSwitcher: @Composable () -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val dayHours = remember(bundle.hourly, selectedDayIndex, bundle.city.timezone) {
        SheetFormatters.hourlyForSelectedDay(bundle, selectedDayIndex)
    }
    var selectedIdx by remember(selectedDayIndex, initialHourEpoch, dayHours.size) {
        mutableIntStateOf(
            SheetFormatters.initialHourIndexForDay(dayHours, selectedDayIndex, initialHourEpoch),
        )
    }

    val chartPoints = remember(dayHours, bundle.city.timezone) {
        dayHours.map { h ->
            HourlyChartPoint(
                epochSeconds = h.epochSeconds,
                hourLabel = WeatherFormatting.formatHour(h.epochSeconds, bundle.city.timezone),
                fullTimeLabel = WeatherFormatting.formatTime(h.epochSeconds, bundle.city.timezone),
                primaryValue = h.humidityPercent.toDouble(),
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val active = dayHours.getOrNull(safeIdx)
    val activeHumidity = active?.humidityPercent ?: bundle.current.humidityPercent
    val activeDewPoint = active?.dewPoint ?: bundle.current.dewPoint
    val comfortLabel = SheetFormatters.dewPointComfortLabel(activeDewPoint)
    val comfortColor = when {
        activeDewPoint < 10.0 -> TempsColors.AccentCyan
        activeDewPoint < 15.0 -> TempsColors.AccentGreen
        activeDewPoint < 19.0 -> TempsColors.AccentGold
        activeDewPoint < 23.0 -> TempsColors.AccentOrange
        else -> TempsColors.AccentRed
    }

    // 1. Live Scrub Header: Humidity % + Live Punt de rosada (°C) + Comfort Badge + Separated Metric Switcher
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (active != null) {
                    val t = WeatherFormatting.formatTime(active.epochSeconds, bundle.city.timezone)
                    if (active.isCurrentHour) "Ara · $t" else t
                } else {
                    "Ara"
                },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.AccentCyan,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "$activeHumidity%",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Punt de rosada: ${activeDewPoint.roundToInt()}°",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.TextPrimary,
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(comfortColor.copy(alpha = 0.15f))
                            .padding(horizontal = 9.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = comfortLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = comfortColor,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.padding(top = 6.dp)) {
            metricSwitcher()
        }
    }

    // 2. Interactive Relative Humidity Curve (0..100%)
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.SINGLE_AREA_CURVE,
            primaryColor = Color(0xFF38BDF8),
            fixedMinY = 0.0,
            fixedMaxY = 100.0,
            yAxisFormatter = { "${it.roundToInt()}%" },
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
    )

    // 3. Daily Humidity & Dew Point Summary
    if (dayHours.isNotEmpty()) {
        val avgHumidity = dayHours.map { it.humidityPercent }.average().roundToInt()
        val minHumidity = dayHours.minOf { it.humidityPercent }
        val maxHumidity = dayHours.maxOf { it.humidityPercent }
        val minDew = dayHours.minOf { it.dewPoint }.roundToInt()
        val maxDew = dayHours.maxOf { it.dewPoint }.roundToInt()

        SheetSectionCard(title = "Resum diari") {
            Text(
                text = "La humitat relativa mitjana del dia serà del $avgHumidity%, oscil·lant entre el $minHumidity% i el $maxHumidity%. El punt de rosada es mourà entre $minDew° i $maxDew° (${comfortLabel.lowercase()}).",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
            GlassDivider()
            SheetInfoRow(label = "Humitat mitjana", value = "$avgHumidity%")
            SheetInfoRow(label = "Rang d'humitat", value = "$minHumidity% – $maxHumidity%")
            SheetInfoRow(label = "Punt de rosada", value = "$minDew° – $maxDew°")
        }
    }

    // 4. Educational Dew Point Comfort Guide
    SheetSectionCard(title = "Sobre la humitat i el punt de rosada") {
        Text(
            text = "La humitat relativa indica el percentatge de vapor d'aigua a l'aire respecte del màxim possible a la temperatura actual. El punt de rosada és la temperatura a la qual l'aire se saturaria i reflecteix millor la sensació de xafogor.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
        GlassDivider()
        val dewScale = listOf(
            Triple("< 10°", "Ambient sec", TempsColors.AccentCyan),
            Triple("10° – 15°", "Confortable", TempsColors.AccentGreen),
            Triple("16° – 19°", "Lleugerament humit", TempsColors.AccentGold),
            Triple("20° – 23°", "Xafogós", TempsColors.AccentOrange),
            Triple("≥ 24°", "Molt xafogós / Opressiu", TempsColors.AccentRed),
        )
        dewScale.forEachIndexed { idx, (range, label, color) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = TempsColors.TextPrimary,
                    )
                }
                Text(
                    text = range,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextSecondary,
                )
            }
            if (idx < dewScale.lastIndex) {
                GlassDivider()
            }
        }
    }
}
