package cat.temps.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun UvDetailContent(
    bundle: WeatherBundle,
    selectedDayIndex: Int,
    initialHourEpoch: Long?,
    metricSwitcher: @Composable () -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val selectedDay = bundle.daily.getOrNull(selectedDayIndex)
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
                primaryValue = h.uvIndex.coerceAtLeast(0.0),
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val active = dayHours.getOrNull(safeIdx)
    val activeUv = active?.uvIndex ?: bundle.current.uvIndex
    val activeColor = WeatherFormatting.uvAccentColor(activeUv)
    val peakHour = remember(dayHours) { dayHours.maxByOrNull { it.uvIndex } }
    val peakUv = max(peakHour?.uvIndex ?: 0.0, selectedDay?.uvIndexMax ?: 0.0)
    val protectionHours = remember(dayHours) { dayHours.filter { it.uvIndex >= 3.0 } }

    // 1. Live UV Headline + Separated Metric Switcher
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = activeUv.roundToInt().toString(),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 42.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(activeColor.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = stringResource(WeatherFormatting.uvCategoryRes(activeUv)),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = activeColor,
                        )
                    }
                    val peakDesc = buildString {
                        append("Màxim del dia: ${peakUv.roundToInt()} (${stringResource(WeatherFormatting.uvCategoryRes(peakUv))})")
                        if (peakHour != null && peakHour.uvIndex > 0.2) {
                            append(" a les ${WeatherFormatting.formatTime(peakHour.epochSeconds, bundle.city.timezone)}")
                        }
                    }
                    Text(
                        text = peakDesc,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.TextSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.padding(top = 6.dp)) {
            metricSwitcher()
        }
    }

    // 2. Spectral UV Chart (00:00-23:59)
    val chartMaxY = max(6.0, ceil(peakUv + 1.5)).coerceAtMost(13.0)
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.UV_SPECTRAL_CURVE,
            primaryColor = TempsColors.AccentGold,
            fixedMinY = 0.0,
            fixedMaxY = chartMaxY,
            yAxisFormatter = { "${it.roundToInt()}" },
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
    )

    // 3. Tailored Protection Recommendation Card
    SheetSectionCard(title = "Protecció solar") {
        val windowText = if (protectionHours.isNotEmpty()) {
            val firstT = WeatherFormatting.formatTime(protectionHours.first().epochSeconds, bundle.city.timezone)
            val lastT = WeatherFormatting.formatTime(protectionHours.last().epochSeconds + 3600L, bundle.city.timezone)
            "Cal protecció solar entre les $firstT i les $lastT (índex UV ≥ 3). ${stringResource(WeatherFormatting.uvAdviceRes(peakUv))}"
        } else {
            "Nivell d'índex UV baix durant tota la jornada. No cal protecció solar especial."
        }
        Text(
            text = windowText,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = TempsColors.TextSecondary,
        )
    }

    // 4. WHO UV Index Scale Legend
    val whoTiers = listOf(
        UvWhoTier("0–2", "Baix", Color(0xFF34C759), 0.0..2.99, "Segur estar a l'exterior; ulleres de sol en dies molt clars."),
        UvWhoTier("3–5", "Moderat", Color(0xFFFFD60A), 3.0..5.99, "Busca ombra al migdia i aplica crema SPF 30+."),
        UvWhoTier("6–7", "Alt", Color(0xFFFF9500), 6.0..7.99, "Redueix l'exposició directa entre les 11 h i les 16 h; gorra, ulleres i SPF 30–50."),
        UvWhoTier("8–10", "Molt alt", Color(0xFFFF453A), 8.0..10.99, "Protecció imprescindible: pell i ulls es poden cremar ràpidament."),
        UvWhoTier("11+", "Extrem", Color(0xFFAF52DE), 11.0..99.0, "Evita el sol directe a les hores centrals i aplica SPF 50+ freqüentment."),
    )

    SheetSectionCard(title = "Escala de l'Índex UV (OMS)") {
        whoTiers.forEachIndexed { idx, tier ->
            val isActive = peakUv in tier.range
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isActive) tier.color.copy(alpha = 0.12f) else Color.Transparent)
                    .border(
                        width = if (isActive) 0.5.dp else 0.dp,
                        color = if (isActive) tier.color.copy(alpha = 0.34f) else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .padding(horizontal = if (isActive) 10.dp else 2.dp, vertical = if (isActive) 8.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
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
                                .background(tier.color),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tier.name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = TempsColors.TextPrimary,
                        )
                    }
                    Text(
                        text = tier.rangeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (isActive) tier.color else TempsColors.TextSecondary,
                    )
                }
                Text(
                    text = tier.guidance,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = TempsColors.TextSecondary,
                )
            }
            if (idx < whoTiers.lastIndex && !isActive) {
                GlassDivider()
            }
        }
    }
}

private data class UvWhoTier(
    val rangeLabel: String,
    val name: String,
    val color: Color,
    val range: ClosedFloatingPointRange<Double>,
    val guidance: String,
)
