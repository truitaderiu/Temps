package cat.temps.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateOf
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
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun WindDetailContent(
    bundle: WeatherBundle,
    windUnit: WindUnit,
    selectedDayIndex: Int,
    initialHourEpoch: Long?,
    metricSwitcher: @Composable () -> Unit,
    onOpenMapLayer: (WeatherMapLayer) -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val unitLabel = SheetFormatters.windUnitLabel(windUnit)
    val dayHours = remember(bundle.hourly, selectedDayIndex, bundle.city.timezone) {
        SheetFormatters.hourlyForSelectedDay(bundle, selectedDayIndex)
    }
    var selectedIdx by remember(selectedDayIndex, initialHourEpoch, dayHours.size) {
        mutableIntStateOf(
            SheetFormatters.initialHourIndexForDay(dayHours, selectedDayIndex, initialHourEpoch),
        )
    }
    var showFullBeaufort by remember { mutableStateOf(false) }

    val chartPoints = remember(dayHours, windUnit, bundle.city.timezone) {
        dayHours.map { h ->
            HourlyChartPoint(
                epochSeconds = h.epochSeconds,
                hourLabel = WeatherFormatting.formatHour(h.epochSeconds, bundle.city.timezone),
                fullTimeLabel = WeatherFormatting.formatTime(h.epochSeconds, bundle.city.timezone),
                primaryValue = windUnit.convertFromKmh(h.windSpeedKmh),
                secondaryValue = windUnit.convertFromKmh(h.windGustsKmh),
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
                windDirectionDeg = h.windDirectionDegrees,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val active = dayHours.getOrNull(safeIdx)
    val activeSpeedKmh = active?.windSpeedKmh ?: bundle.current.windSpeedKmh
    val activeGustsKmh = active?.windGustsKmh ?: bundle.current.windGustsKmh
    val activeDirDeg = active?.windDirectionDegrees ?: bundle.current.windDirectionDegrees
    val cardinal = SheetFormatters.compassCardinal16(activeDirDeg)
    val activeBeaufort = SheetFormatters.beaufortForKmh(activeSpeedKmh)

    // 1. Live Scrub Readout Header: Speed + Gusts + Compass + Beaufort Force + Separated Metric Switcher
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

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = WeatherFormatting.formatWindSpeedValue(activeSpeedKmh, windUnit),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "$unitLabel  $cardinal · ${activeDirDeg}°",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextSecondary,
                    modifier = Modifier.padding(bottom = 7.dp),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Ratxes de ${WeatherFormatting.formatWindWithUnit(activeGustsKmh, windUnit, unitLabel)}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextSecondary,
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(activeBeaufort.color.copy(alpha = 0.15f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "Força ${activeBeaufort.force} · ${activeBeaufort.name}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = activeBeaufort.color,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.padding(top = 6.dp)) {
            metricSwitcher()
        }
    }

    // 2. Dual Curve Wind Chart + Directional Wind Arrows Strip along top
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.DUAL_CURVE,
            primaryColor = Color(0xFF64D2FF),
            secondaryColor = Color.White.copy(alpha = 0.52f),
            fixedMinY = 0.0,
            minYSpan = when (windUnit) {
                WindUnit.MS -> 4.0
                else -> 12.0
            },
            yPadding = when (windUnit) {
                WindUnit.MS -> 1.5
                else -> 4.0
            },
            yAxisFormatter = { "${it.roundToInt()}" },
            showWindArrowsStrip = true,
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
        headerLegend = {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendInlineItem(color = Color(0xFF64D2FF), label = "Vent sostingut ($unitLabel)")
                LegendInlineItem(
                    color = Color.White.copy(alpha = 0.56f),
                    label = "Ratxes ($unitLabel)",
                    dashed = true,
                )
            }
        },
    )

    // 3. Daily Wind Summary + Yesterday Comparison
    if (dayHours.isNotEmpty()) {
        val peakSustained = dayHours.maxByOrNull { it.windSpeedKmh }
        val peakGust = dayHours.maxByOrNull { it.windGustsKmh }
        val minSustained = dayHours.minOf { it.windSpeedKmh }
        val dominantDir = dayHours
            .groupingBy { SheetFormatters.compassCardinal16(it.windDirectionDegrees) }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key ?: cardinal
        val yesterdayMaxGust = bundle.yesterdayHourly.maxOfOrNull { it.windGustsKmh }

        SheetSectionCard(title = "Resum diari") {
            val summary = buildString {
                append("Vent predominant de component $dominantDir entre ")
                append(WeatherFormatting.formatWindSpeedValue(minSustained, windUnit))
                append(" i ")
                append(WeatherFormatting.formatWindWithUnit(peakSustained?.windSpeedKmh ?: activeSpeedKmh, windUnit, unitLabel))
                if (peakGust != null) {
                    append(", amb ratxes màximes de ")
                    append(WeatherFormatting.formatWindWithUnit(peakGust.windGustsKmh, windUnit, unitLabel))
                    append(" cap a les ${WeatherFormatting.formatTime(peakGust.epochSeconds, bundle.city.timezone)}")
                }
                append(".")
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
            if (selectedDayIndex == 0 && yesterdayMaxGust != null && peakGust != null) {
                GlassDivider()
                SheetInfoRow(
                    label = "Ratxa màxima d'avui",
                    value = WeatherFormatting.formatWindWithUnit(peakGust.windGustsKmh, windUnit, unitLabel),
                )
                SheetInfoRow(
                    label = "Ratxa màxima d'ahir",
                    value = WeatherFormatting.formatWindWithUnit(yesterdayMaxGust, windUnit, unitLabel),
                    valueColor = TempsColors.TextSecondary,
                )
            }
        }
    }

    // 4. Open Wind Forecast Map Button
    OpenMapLayerButton(
        label = "Veure mapa de vent",
        accentColor = Color(0xFF64D2FF),
        onClick = { onOpenMapLayer(WeatherMapLayer.WIND) },
    )

    // 5. Escala de Beaufort (Apple Weather iOS 18 Signature Card)
    SheetSectionCard(
        title = "Escala de Beaufort",
        trailing = {
            Text(
                text = if (showFullBeaufort) "Mostra menys" else "Veure tots (0–12)",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.AccentCyan,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { showFullBeaufort = !showFullBeaufort }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        },
    ) {
        val visibleLevels = if (showFullBeaufort) {
            SheetFormatters.beaufortScale
        } else {
            val lo = (activeBeaufort.force - 1).coerceAtLeast(0)
            val hi = (lo + 4).coerceAtMost(SheetFormatters.beaufortScale.lastIndex)
            SheetFormatters.beaufortScale.subList(lo, hi + 1)
        }

        visibleLevels.forEachIndexed { idx, level ->
            val isCurrent = level.force == activeBeaufort.force
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isCurrent) level.color.copy(alpha = 0.12f) else Color.Transparent)
                    .border(
                        width = if (isCurrent) 0.5.dp else 0.dp,
                        color = if (isCurrent) level.color.copy(alpha = 0.34f) else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .padding(horizontal = if (isCurrent) 10.dp else 2.dp, vertical = if (isCurrent) 8.dp else 4.dp),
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
                                .background(level.color),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "F${level.force} · ${level.name}",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = TempsColors.TextPrimary,
                        )
                    }
                    Text(
                        text = level.rangeKmh,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (isCurrent) level.color else TempsColors.TextSecondary,
                    )
                }
                if (isCurrent || showFullBeaufort) {
                    Text(
                        text = level.description,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = TempsColors.TextSecondary,
                    )
                }
            }
            if (idx < visibleLevels.lastIndex && !isCurrent) {
                GlassDivider()
            }
        }
    }

    // 6. Sobre el vent
    SheetSectionCard(title = "Sobre el vent") {
        Text(
            text = "La velocitat del vent sostingut es calcula com la mitjana a 10 metres d'alçada, mentre que les ratxes reflecteixen els pics sobtats de curta durada. La direcció indica d'on bufa el vent.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
    }
}
