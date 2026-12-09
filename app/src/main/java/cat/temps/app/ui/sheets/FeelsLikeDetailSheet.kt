package cat.temps.app.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun FeelsLikeDetailContent(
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
                primaryValue = h.apparentTemperature,
                secondaryValue = h.temperature,
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val active = dayHours.getOrNull(safeIdx)
    val activeFeels = active?.apparentTemperature ?: bundle.current.apparentTemperature
    val activeReal = active?.temperature ?: bundle.current.temperature
    val delta = activeFeels - activeReal

    // 1. Live Dual Readout Header (Sensació vs Real + Delta) + Separated Metric Switcher
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (active != null) {
                    if (active.isCurrentHour) {
                        "Ara · ${WeatherFormatting.formatTime(active.epochSeconds, bundle.city.timezone)}"
                    } else {
                        WeatherFormatting.formatTime(active.epochSeconds, bundle.city.timezone)
                    }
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

            Spacer(modifier = Modifier.height(2.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = WeatherFormatting.formatTemperature(activeFeels),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.padding(bottom = 6.dp)) {
                    Text(
                        text = "Temperatura real: ${activeReal.roundToInt()}°",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.TextSecondary,
                    )
                    val deltaDesc = when {
                        delta <= -1.0 -> "${SheetFormatters.formatSignedIntTemp(delta)} respecte a la real"
                        delta >= 1.0 -> "${SheetFormatters.formatSignedIntTemp(delta)} respecte a la real"
                        else -> "Pràcticament idèntica a la real"
                    }
                    Text(
                        text = deltaDesc,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = when {
                            delta <= -1.5 -> TempsColors.AccentCyan
                            delta >= 1.5 -> TempsColors.AccentOrange
                            else -> Color.White.copy(alpha = 0.60f)
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.padding(top = 6.dp)) {
            metricSwitcher()
        }
    }

    // 2. Dual-Curve Chart: Sensació tèrmica (solid) vs Temperatura real (dashed)
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.DUAL_CURVE,
            primaryColor = TempsColors.AccentCyan,
            secondaryColor = Color.White.copy(alpha = 0.56f),
            yAxisFormatter = { "${it.roundToInt()}°" },
            minYSpan = 5.0,
            yPadding = 2.0,
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
        headerLegend = {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendInlineItem(color = TempsColors.AccentCyan, label = "Sensació tèrmica")
                LegendInlineItem(
                    color = Color.White.copy(alpha = 0.62f),
                    label = "Temperatura real",
                    dashed = true,
                )
            }
        },
    )

    // 3. Tailored Causal Explanation Card
    if (dayHours.isNotEmpty()) {
        val feelsMin = dayHours.minOf { it.apparentTemperature }
        val feelsMax = dayHours.maxOf { it.apparentTemperature }
        val realMin = dayHours.minOf { it.temperature }
        val realMax = dayHours.maxOf { it.temperature }
        val avgDelta = dayHours.map { it.apparentTemperature - it.temperature }.average()
        val avgWind = dayHours.map { it.windSpeedKmh }.average()
        val avgHumidity = dayHours.map { it.humidityPercent }.average()
        val maxDiffHour = dayHours.maxByOrNull { abs(it.apparentTemperature - it.temperature) }

        val driverText = when {
            avgDelta <= -1.5 && avgWind >= 12.0 ->
                "El vent (mitjana de ${avgWind.roundToInt()} km/h) intensifica el refredament i fa que la sensació tèrmica sigui més freda que la temperatura real."
            avgDelta <= -1.5 ->
                "La combinació de vent i ambient fresc situa la sensació tèrmica per sota dels valors del termòmetre."
            avgDelta >= 1.5 && avgHumidity >= 55.0 ->
                "La humitat ambiental (mitjana del ${avgHumidity.roundToInt()}%) i l'escalfament solar fan que la sensació sigui més càlida i xafogosa que la temperatura real."
            avgDelta >= 1.5 ->
                "La insolació i el vent fluix fan que la temperatura percebuda se situï lleugerament per sobre de la temperatura real."
            else ->
                "Amb vent suau i humitat moderada, la sensació tèrmica es manté molt propera a la temperatura real durant tota la jornada."
        }

        val peakDivergence = maxDiffHour?.let { h ->
            val d = h.apparentTemperature - h.temperature
            if (abs(d) >= 1.5) {
                val time = WeatherFormatting.formatTime(h.epochSeconds, bundle.city.timezone)
                " La diferència màxima (${SheetFormatters.formatSignedIntTemp(d)}) s'espera cap a les $time."
            } else {
                ""
            }
        }.orEmpty()

        SheetSectionCard(title = "Per què se sent així") {
            Text(
                text = driverText + peakDivergence,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
        }

        // 4. Side-by-side Range Comparison
        val globalMin = min(feelsMin, realMin) - 1.0
        val globalMax = max(feelsMax, realMax) + 1.0
        val span = max(2.0, globalMax - globalMin)

        SheetSectionCard(title = "Comparativa del dia") {
            ThermalComparisonBarRow(
                label = "Sensació",
                minTemp = feelsMin,
                maxTemp = feelsMax,
                globalMin = globalMin,
                span = span,
                emphasized = true,
            )
            ThermalComparisonBarRow(
                label = "Real",
                minTemp = realMin,
                maxTemp = realMax,
                globalMin = globalMin,
                span = span,
                emphasized = false,
            )
            GlassDivider()
            SheetInfoRow(
                label = "Rang de sensació",
                value = "Màx. ${feelsMax.roundToInt()}° · Mín. ${feelsMin.roundToInt()}°",
            )
            SheetInfoRow(
                label = "Rang real",
                value = "Màx. ${realMax.roundToInt()}° · Mín. ${realMin.roundToInt()}°",
                valueColor = TempsColors.TextSecondary,
            )
        }
    }

    // 5. Educational Card
    SheetSectionCard(title = "Sobre la sensació tèrmica") {
        Text(
            text = "La sensació tèrmica calcula com percep el cos humà la temperatura ambiental combinant el refredament causat pel vent (quan fa fred) i la xafogor produïda per la humitat i la radiació solar (quan fa calor).",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
    }
}
