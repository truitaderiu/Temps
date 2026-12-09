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
internal fun VisibilityDetailContent(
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
                primaryValue = (h.visibilityMeters / 1000.0).coerceAtLeast(0.0),
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val active = dayHours.getOrNull(safeIdx)
    val activeMeters = active?.visibilityMeters ?: bundle.current.visibilityMeters
    val (clarityLabel, clarityColor) = SheetFormatters.visibilityCategory(activeMeters)

    // 1. Live Scrub Header + Separated Metric Switcher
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
                    text = WeatherFormatting.formatVisibilityKm(activeMeters),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(clarityColor.copy(alpha = 0.15f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = clarityLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = clarityColor,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.padding(top = 6.dp)) {
            metricSwitcher()
        }
    }

    // 2. Interactive Visibility Area Chart (km)
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.SINGLE_AREA_CURVE,
            primaryColor = Color(0xFFCBD5E1),
            fixedMinY = 0.0,
            minYSpan = 12.0,
            yPadding = 3.0,
            yAxisFormatter = { "${it.roundToInt()} km" },
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
    )

    // 3. Daily Visibility Summary
    if (dayHours.isNotEmpty()) {
        val minHour = dayHours.minByOrNull { it.visibilityMeters }
        val maxHour = dayHours.maxByOrNull { it.visibilityMeters }
        val minM = minHour?.visibilityMeters ?: activeMeters
        val maxM = maxHour?.visibilityMeters ?: activeMeters

        val summary = when {
            minM >= 16_000.0 ->
                "Visibilitat completament clara durant tota la jornada, amb l'horitzó nítid per sobre dels 16 km."
            minM < 1_000.0 && minHour != null ->
                "Possibles bancs de boira densa reduint la visibilitat fins a ${WeatherFormatting.formatVisibilityKm(minM)} cap a les ${WeatherFormatting.formatTime(minHour.epochSeconds, bundle.city.timezone)}."
            minM < 5_000.0 && minHour != null ->
                "Boirina o reducció de visibilitat fins a ${WeatherFormatting.formatVisibilityKm(minM)} al voltant de les ${WeatherFormatting.formatTime(minHour.epochSeconds, bundle.city.timezone)}, millorant fins a ${WeatherFormatting.formatVisibilityKm(maxM)}."
            else ->
                "Bona visibilitat general entre ${WeatherFormatting.formatVisibilityKm(minM)} i ${WeatherFormatting.formatVisibilityKm(maxM)} al llarg del dia."
        }

        SheetSectionCard(title = "Resum diari") {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
            GlassDivider()
            SheetInfoRow(
                label = "Mínima prevista",
                value = WeatherFormatting.formatVisibilityKm(minM),
            )
            SheetInfoRow(
                label = "Màxima prevista",
                value = WeatherFormatting.formatVisibilityKm(maxM),
            )
        }
    }

    // 4. Atmospheric Factors & Reference Thresholds
    SheetSectionCard(title = "Sobre la visibilitat") {
        Text(
            text = "La visibilitat mesura la distància horitzontal màxima a la qual es pot distingir un objecte amb claredat. La boira, la pluja, la neu, la calitja o les partícules en suspensió la redueixen significativament.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
        GlassDivider()
        val scale = listOf(
            Triple("Excel·lent", "≥ 20 km", TempsColors.AccentGreen),
            Triple("Molt bona", "12 – 20 km", Color(0xFF50CCAA)),
            Triple("Bona", "6 – 12 km", TempsColors.AccentCyan),
            Triple("Moderada / Boirina", "2 – 6 km", TempsColors.AccentGold),
            Triple("Boira / Reduïda", "< 2 km", TempsColors.AccentOrange),
        )
        scale.forEachIndexed { idx, (name, range, color) ->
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
                        text = name,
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
            if (idx < scale.lastIndex) {
                GlassDivider()
            }
        }
    }
}
