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
import androidx.compose.runtime.mutableStateOf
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
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.ceil
import kotlin.math.max

@Composable
internal fun PrecipitationDetailContent(
    bundle: WeatherBundle,
    selectedDayIndex: Int,
    initialHourEpoch: Long?,
    metricSwitcher: @Composable () -> Unit,
    onOpenMapLayer: (WeatherMapLayer) -> Unit,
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
    var showUncertaintyBand by remember { mutableStateOf(true) }
    var showArome by remember { mutableStateOf(false) }
    var showEcmwf by remember { mutableStateOf(false) }
    var showIcon by remember { mutableStateOf(false) }

    val chartPoints = remember(dayHours, bundle.city.timezone) {
        dayHours.map { h ->
            val isSnow = h.weatherCode in setOf(71, 73, 75, 77, 85, 86)
            HourlyChartPoint(
                epochSeconds = h.epochSeconds,
                hourLabel = WeatherFormatting.formatHour(h.epochSeconds, bundle.city.timezone),
                fullTimeLabel = WeatherFormatting.formatTime(h.epochSeconds, bundle.city.timezone),
                primaryValue = h.precipMm.coerceAtLeast(0.0),
                secondaryValue = h.precipProbability.toDouble(),
                bandMin = h.modelBreakdown.precipMinSpread,
                bandMax = h.modelBreakdown.precipMaxSpread,
                aromeValue = h.modelBreakdown.aromePrecip,
                ecmwfValue = h.modelBreakdown.ecmwfPrecip,
                iconValue = h.modelBreakdown.iconPrecip,
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
                barColor = if (isSnow) Color(0xFFE0F2FE) else null,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val active = dayHours.getOrNull(safeIdx)
    val activeMm = active?.precipMm ?: bundle.current.precipLastHourMm
    val activeProb = active?.precipProbability ?: (selectedDay?.precipProbabilityMax ?: 0)
    val isSnowActive = active?.weatherCode in setOf(71, 73, 75, 77, 85, 86)

    val dayTotalMm = selectedDay?.precipSumMm ?: dayHours.sumOf { it.precipMm }
    val next24hMm = remember(bundle.hourly) {
        val nowIdx = bundle.hourly.indexOfFirst { it.isCurrentHour }.coerceAtLeast(0)
        bundle.hourly.drop(nowIdx).take(24).sumOf { it.precipMm }
    }
    val last24hMm = bundle.precipLast24hMm ?: bundle.current.precipLastHourMm

    val hasArome = remember(dayHours) { dayHours.any { it.modelBreakdown.aromePrecip != null } }
    val hasEcmwf = remember(dayHours) { dayHours.any { it.modelBreakdown.ecmwfPrecip != null } }
    val hasIcon = remember(dayHours) { dayHours.any { it.modelBreakdown.iconPrecip != null } }

    // 1. Live Scrub Readout Header + Separated Metric Switcher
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
            Text(
                text = if (active != null) {
                    val t = WeatherFormatting.formatTime(active.epochSeconds, bundle.city.timezone)
                    if (active.isCurrentHour) "Ara · $t" else t
                } else {
                    "Avui"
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
                    text = WeatherFormatting.formatPrecipMm(activeMm),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.padding(bottom = 5.dp)) {
                    val precipKind = if (isSnowActive) "Neu" else "Pluja"
                    Text(
                        text = "$precipKind · Probabilitat $activeProb%",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.AccentCyan,
                    )
                    Text(
                        text = "Total previst del dia: ${WeatherFormatting.formatPrecipMm(dayTotalMm)}",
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

    // 2. Interactive Precipitation Bar + Probability % Overlay Chart
    val maxPeak = max(2.0, ceil((chartPoints.maxOfOrNull { it.primaryValue } ?: 0.0) * 1.25))
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.PRECIP_BARS_WITH_PROB,
            primaryColor = TempsColors.AccentCyan,
            fixedMinY = 0.0,
            minYSpan = maxPeak,
            yPadding = 0.5,
            yAxisFormatter = { "${SheetFormatters.formatDecimal1(it)}" },
            showUncertaintyBand = showUncertaintyBand,
            showArome = showArome,
            showEcmwf = showEcmwf,
            showIcon = showIcon,
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
        headerLegend = {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendInlineItem(color = TempsColors.AccentCyan, label = "Intensitat (mm/h)")
                LegendInlineItem(
                    color = Color(0xFF7DD3FC).copy(alpha = 0.7f),
                    label = "Probabilitat (%)",
                    dashed = true,
                )
            }
        },
    )

    // 3. Mode Meteoròleg Multi-Model Toggles
    if (dayHours.isNotEmpty()) {
        val activeConf = active?.confidence ?: bundle.confidence
        val spreadRange = active?.let { it.modelBreakdown.precipMaxSpread - it.modelBreakdown.precipMinSpread } ?: 0.0
        val spreadText = if (spreadRange > 0.15) {
            "Rang entre models a aquesta hora: ${WeatherFormatting.formatPrecipMm(active?.modelBreakdown?.precipMinSpread ?: 0.0)} – ${WeatherFormatting.formatPrecipMm(active?.modelBreakdown?.precipMaxSpread ?: 0.0)}"
        } else {
            "Acord molt alt entre AROME HD, ICON-EU i ECMWF IFS per a aquesta hora."
        }
        ModeMeteorolegCard(
            showUncertaintyBand = showUncertaintyBand,
            onToggleUncertaintyBand = { showUncertaintyBand = !showUncertaintyBand },
            showArome = showArome,
            onToggleArome = { showArome = !showArome },
            showEcmwf = showEcmwf,
            onToggleEcmwf = { showEcmwf = !showEcmwf },
            showIcon = showIcon,
            onToggleIcon = { showIcon = !showIcon },
            hasArome = hasArome,
            hasEcmwf = hasEcmwf,
            hasIcon = hasIcon,
            activeSpreadLabel = spreadText,
            activeConfidenceText = stringResource(WmoWeatherMapper.confidenceLabelRes(activeConf)),
            activeConfidenceColor = WeatherFormatting.confidenceColor(activeConf),
        )
    }

    // 4. Side-by-side Totals Card: Últimes 24 h & Pròximes 24 h
    SheetSectionCard(title = "Totals de precipitació") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrecipTotalTile(
                title = "Últimes 24 h",
                value = WeatherFormatting.formatPrecipMm(last24hMm),
                subtitle = "Acumulat recent",
                modifier = Modifier.weight(1f),
            )
            PrecipTotalTile(
                title = "Pròximes 24 h",
                value = WeatherFormatting.formatPrecipMm(next24hMm),
                subtitle = "Previsió immediata",
                modifier = Modifier.weight(1f),
            )
        }
    }

    // 5. Daily Summary
    if (dayHours.isNotEmpty()) {
        val wetHours = dayHours.filter { it.precipMm >= 0.1 || it.precipProbability >= 40 }
        val peakHour = dayHours.maxByOrNull { it.precipMm }
        val hasSnow = dayHours.any { it.weatherCode in setOf(71, 73, 75, 77, 85, 86) && it.precipMm >= 0.1 }
        val summaryText = if (wetHours.isEmpty() && dayTotalMm < 0.1) {
            "No s'espera precipitació significativa durant aquesta jornada."
        } else {
            val firstT = wetHours.firstOrNull()?.let { WeatherFormatting.formatTime(it.epochSeconds, bundle.city.timezone) }
            val lastT = wetHours.lastOrNull()?.let { WeatherFormatting.formatTime(it.epochSeconds, bundle.city.timezone) }
            val kind = if (hasSnow) "Precipitació en forma de neu" else "Precipitació prevista"
            buildString {
                append(kind)
                if (firstT != null && lastT != null && firstT != lastT) {
                    append(" principalment entre les $firstT i les $lastT")
                } else if (firstT != null) {
                    append(" cap a les $firstT")
                }
                append(", amb un acumulat estimat de ${WeatherFormatting.formatPrecipMm(dayTotalMm)}.")
                if (peakHour != null && peakHour.precipMm >= 0.2) {
                    append(" Màxima intensitat de ${WeatherFormatting.formatPrecipMm(peakHour.precipMm)}/h a les ${WeatherFormatting.formatTime(peakHour.epochSeconds, bundle.city.timezone)}.")
                }
            }
        }
        SheetSectionCard(title = "Resum diari") {
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
        }
    }

    // 6. Open Radar & Forecast Map Button
    OpenMapLayerButton(
        label = "Veure radar i previsió",
        accentColor = TempsColors.AccentCyan,
        onClick = { onOpenMapLayer(WeatherMapLayer.PRECIPITATION) },
    )

    // 7. Catalan Intensity Guide
    SheetSectionCard(title = "Guia d'intensitat") {
        val tiers = listOf(
            Triple("Feble", "< 2,5 mm/h", Color(0xFF5AC8FA)),
            Triple("Moderada", "2,5 – 7,6 mm/h", AppleBlue),
            Triple("Forta", "7,6 – 30 mm/h", Color(0xFF5E5CE6)),
            Triple("Torrencial", "> 30 mm/h", Color(0xFFBF5AF2)),
        )
        tiers.forEachIndexed { idx, (label, range, color) ->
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
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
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
            if (idx < tiers.lastIndex) {
                GlassDivider()
            }
        }
    }
}

@Composable
private fun PrecipTotalTile(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .border(0.5.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = TempsColors.TextSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color.White.copy(alpha = 0.52f),
        )
    }
}
