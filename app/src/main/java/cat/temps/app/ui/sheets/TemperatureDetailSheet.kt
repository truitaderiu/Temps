package cat.temps.app.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.StatusDot
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.icons.WeatherConditionIcon
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun TemperatureDetailContent(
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
    var showYesterdayGhost by remember { mutableStateOf(true) }

    val yesterdayByHour = remember(bundle.yesterdayHourly, bundle.city.timezone) {
        bundle.yesterdayHourly.associateBy {
            WeatherFormatting.formatHour(it.epochSeconds, bundle.city.timezone)
        }
    }

    val chartPoints = remember(dayHours, selectedDayIndex, yesterdayByHour, showYesterdayGhost, bundle.city.timezone) {
        dayHours.map { h ->
            val hourStr = WeatherFormatting.formatHour(h.epochSeconds, bundle.city.timezone)
            HourlyChartPoint(
                epochSeconds = h.epochSeconds,
                hourLabel = hourStr,
                fullTimeLabel = WeatherFormatting.formatTime(h.epochSeconds, bundle.city.timezone),
                primaryValue = h.temperature,
                ghostValue = if (selectedDayIndex == 0 && showYesterdayGhost) {
                    yesterdayByHour[hourStr]?.temperature
                } else {
                    null
                },
                bandMin = h.modelBreakdown.tempMinSpread,
                bandMax = h.modelBreakdown.tempMaxSpread,
                aromeValue = h.modelBreakdown.aromeTemp,
                ecmwfValue = h.modelBreakdown.ecmwfTemp,
                iconValue = h.modelBreakdown.iconTemp,
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
                weatherCode = h.weatherCode,
                isDay = h.isDay,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val activeHour = dayHours.getOrNull(safeIdx)

    val hasArome = remember(dayHours) { dayHours.any { it.modelBreakdown.aromeTemp != null } }
    val hasEcmwf = remember(dayHours) { dayHours.any { it.modelBreakdown.ecmwfTemp != null } }
    val hasIcon = remember(dayHours) { dayHours.any { it.modelBreakdown.iconTemp != null } }

    // 1. Live Scrubbing Headline + Separated Metric Switcher (far right)
    TemperatureHeadline(
        activeHour = activeHour,
        dayHigh = selectedDay?.tempMax ?: dayHours.maxOfOrNull { it.temperature } ?: bundle.current.temperature,
        dayLow = selectedDay?.tempMin ?: dayHours.minOfOrNull { it.temperature } ?: bundle.current.temperature,
        timezone = bundle.city.timezone,
        metricSwitcher = metricSwitcher,
    )

    // 2. Interactive Thermal Gradient Chart (00:00-23:59)
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.THERMAL_CURVE,
            primaryColor = Color(0xFFFF9F0A),
            ghostColor = Color.White.copy(alpha = 0.28f),
            yAxisFormatter = { "${it.roundToInt()}°" },
            minYSpan = 5.0,
            yPadding = 2.0,
            showHighLowCallouts = true,
            showWeatherIconsStrip = true,
            showUncertaintyBand = showUncertaintyBand,
            showArome = showArome,
            showEcmwf = showEcmwf,
            showIcon = showIcon,
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
        headerLegend = if (selectedDayIndex == 0 && yesterdayByHour.isNotEmpty()) {
            {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LegendInlineItem(color = Color(0xFFFF9F0A), label = "Avui")
                        if (showYesterdayGhost) {
                            LegendInlineItem(
                                color = Color.White.copy(alpha = 0.45f),
                                label = "Ahir (discontínua)",
                                dashed = true,
                            )
                        }
                    }
                    ModelToggleChip(
                        label = "Ahir",
                        dotColor = Color.White.copy(alpha = 0.6f),
                        checked = showYesterdayGhost,
                        onToggle = { showYesterdayGhost = !showYesterdayGhost },
                    )
                }
            }
        } else {
            null
        },
    )

    // 3. Mode Meteoròleg Multi-Model Comparison Card
    if (dayHours.isNotEmpty()) {
        val activeConf = activeHour?.confidence ?: bundle.confidence
        val spread = activeHour?.modelBreakdown?.tempStdDev ?: 0.0
        val spreadText = if (spread > 0.05) {
            "Dispersió a les ${WeatherFormatting.formatTime(activeHour?.epochSeconds ?: 0L, bundle.city.timezone)}: ±${SheetFormatters.formatDecimal1(spread)}°"
        } else {
            "Consens molt estret entre els models actius per a aquesta hora."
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

    // 4. Resum diari
    if (dayHours.isNotEmpty()) {
        val minHour = dayHours.minByOrNull { it.temperature }
        val maxHour = dayHours.maxByOrNull { it.temperature }
        val dayPrefix = if (selectedDayIndex == 0) "Avui" else (selectedDay?.dayLabel ?: "Aquest dia")
        val summarySentence = buildString {
            append("$dayPrefix les temperatures oscil·laran entre els ")
            append("${(selectedDay?.tempMin ?: minHour?.temperature ?: 0.0).roundToInt()}° de mínima")
            if (minHour != null) {
                append(" cap a les ${WeatherFormatting.formatTime(minHour.epochSeconds, bundle.city.timezone)}")
            }
            append(" i els ${(selectedDay?.tempMax ?: maxHour?.temperature ?: 0.0).roundToInt()}° de màxima")
            if (maxHour != null) {
                append(" cap a les ${WeatherFormatting.formatTime(maxHour.epochSeconds, bundle.city.timezone)}")
            }
            append(".")
        }

        SheetSectionCard(title = "Resum diari") {
            Text(
                text = summarySentence,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
        }
    }

    // 5. Comparativa Avui vs Ahir (using real past_days=1 data!)
    val yMax = bundle.yesterdayTempMax
    val yMin = bundle.yesterdayTempMin
    val todayDaily = bundle.daily.firstOrNull()
    if (yMax != null && yMin != null && todayDaily != null) {
        YesterdayComparisonCard(
            todayMax = todayDaily.tempMax,
            todayMin = todayDaily.tempMin,
            yesterdayMax = yMax,
            yesterdayMin = yMin,
        )
    }

    // 6. Open Temperature Forecast Map Button
    OpenMapLayerButton(
        label = "Veure mapa de temperatura",
        accentColor = Color(0xFFFF9F0A),
        onClick = { onOpenMapLayer(WeatherMapLayer.TEMPERATURE) },
    )

    // 7. Sobre la temperatura + location elevation context
    SheetSectionCard(title = "Sobre la temperatura") {
        val elevNote = bundle.locationElevationMeters?.let { elev ->
            " Les dades estan ajustades per a l'altitud d'aquesta ubicació (${SheetFormatters.formatThousandsInt(elev)} m sobre el nivell del mar)."
        }.orEmpty()
        Text(
            text = "La temperatura de l'aire es mesura a 2 metres sobre el terra i a l'ombra segons l'estàndard meteorològic internacional.$elevNote",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
    }
}

@Composable
private fun TemperatureHeadline(
    activeHour: HourlyForecast?,
    dayHigh: Double,
    dayLow: Double,
    timezone: String,
    metricSwitcher: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val timeLabel = if (activeHour != null) {
                    if (activeHour.isCurrentHour) {
                        "Ara · ${WeatherFormatting.formatTime(activeHour.epochSeconds, timezone)}"
                    } else {
                        WeatherFormatting.formatTime(activeHour.epochSeconds, timezone)
                    }
                } else {
                    "Avui"
                }
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.AccentCyan,
                )
                if (activeHour != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    WeatherConditionIcon(
                        wmoCode = activeHour.weatherCode,
                        isDay = activeHour.isDay,
                        size = 18.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(WmoWeatherMapper.descriptionResFor(activeHour.weatherCode)),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = TempsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = WeatherFormatting.formatTemperature(activeHour?.temperature ?: dayHigh),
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
                        text = "Màx.: ${dayHigh.roundToInt()}°  Mín.: ${dayLow.roundToInt()}°",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.TextSecondary,
                    )
                    if (activeHour != null) {
                        val srcLabel = stringResource(
                            WeatherFormatting.modelSourceLabelRes(activeHour.modelBreakdown.primarySource)
                        )
                        Text(
                            text = "Sensació de ${activeHour.apparentTemperature.roundToInt()}° · $srcLabel",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White.copy(alpha = 0.56f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
}

@Composable
private fun YesterdayComparisonCard(
    todayMax: Double,
    todayMin: Double,
    yesterdayMax: Double,
    yesterdayMin: Double,
) {
    val diffMax = (todayMax - yesterdayMax).roundToInt()
    val headline = when {
        diffMax >= 2 -> "Avui fa $diffMax° més de calor que ahir."
        diffMax <= -2 -> "Avui fa ${abs(diffMax)}° més fred que ahir."
        diffMax == 1 -> "Avui la màxima és 1° més alta que ahir."
        diffMax == -1 -> "Avui la màxima és 1° més baixa que ahir."
        else -> "Avui fa una temperatura molt similar a la d'ahir."
    }

    val globalMin = min(todayMin, yesterdayMin) - 1.0
    val globalMax = max(todayMax, yesterdayMax) + 1.0
    val span = max(2.0, globalMax - globalMin)

    SheetSectionCard(title = "Comparativa · Avui vs Ahir") {
        Text(
            text = headline,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = TempsColors.TextPrimary,
        )

        GlassDivider()

        ThermalComparisonBarRow(
            label = "Avui",
            minTemp = todayMin,
            maxTemp = todayMax,
            globalMin = globalMin,
            span = span,
            emphasized = true,
        )
        ThermalComparisonBarRow(
            label = "Ahir",
            minTemp = yesterdayMin,
            maxTemp = yesterdayMax,
            globalMin = globalMin,
            span = span,
            emphasized = false,
        )
    }
}

@Composable
internal fun ThermalComparisonBarRow(
    label: String,
    minTemp: Double,
    maxTemp: Double,
    globalMin: Double,
    span: Double,
    emphasized: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.sp,
                fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (emphasized) TempsColors.TextPrimary else TempsColors.TextSecondary,
            modifier = Modifier.width(66.dp),
        )
        Text(
            text = "${minTemp.roundToInt()}°",
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextSecondary,
            modifier = Modifier.width(30.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(8.dp),
        ) {
            val radius = size.height / 2f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.10f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(radius, radius),
            )
            val startFrac = ((minTemp - globalMin) / span).toFloat().coerceIn(0f, 1f)
            val endFrac = ((maxTemp - globalMin) / span).toFloat().coerceIn(startFrac, 1f)
            val barStart = size.width * startFrac
            val barW = max(size.height, size.width * (endFrac - startFrac))
            val alpha = if (emphasized) 1f else 0.50f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        WeatherFormatting.tempToThermalColor(minTemp).copy(alpha = alpha),
                        WeatherFormatting.tempToThermalColor(maxTemp).copy(alpha = alpha),
                    ),
                    startX = barStart,
                    endX = barStart + barW,
                ),
                topLeft = Offset(barStart, 0f),
                size = Size(barW.coerceAtMost(size.width - barStart), size.height),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
        Text(
            text = "${maxTemp.roundToInt()}°",
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = if (emphasized) TempsColors.TextPrimary else TempsColors.TextSecondary,
            modifier = Modifier.width(30.dp),
        )
    }
}

@Composable
internal fun LegendInlineItem(
    color: Color,
    label: String,
    dashed: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (dashed) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(2.dp)
                            .background(color),
                    )
                }
            }
        } else {
            StatusDot(color = color)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = TempsColors.TextSecondary,
        )
    }
}
