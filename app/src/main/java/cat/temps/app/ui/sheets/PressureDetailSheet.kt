package cat.temps.app.ui.sheets

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun PressureDetailContent(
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
                primaryValue = h.pressureHpa,
                isPastHour = h.isPastHour,
                isCurrentHour = h.isCurrentHour,
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayHours.lastIndex))
    val active = dayHours.getOrNull(safeIdx)
    val activePressure = active?.pressureHpa ?: bundle.current.pressureHpa

    // Compute local 3h trend around scrubbed hour (or bundle.current.pressureTrend at current hour)
    val trend = remember(dayHours, safeIdx, selectedDayIndex, bundle.current.pressureTrend) {
        if (selectedDayIndex == 0 && active?.isCurrentHour == true) {
            bundle.current.pressureTrend
        } else if (dayHours.isNotEmpty()) {
            val prev = dayHours.getOrNull((safeIdx - 3).coerceAtLeast(0))?.pressureHpa ?: activePressure
            val next = dayHours.getOrNull((safeIdx + 3).coerceAtMost(dayHours.lastIndex))?.pressureHpa ?: activePressure
            val delta = if (safeIdx >= 3) activePressure - prev else next - activePressure
            when {
                delta >= 1.0 -> PressureTrend.RISING
                delta <= -1.0 -> PressureTrend.FALLING
                else -> PressureTrend.STEADY
            }
        } else {
            bundle.current.pressureTrend
        }
    }

    val (trendLabel, trendArrow, trendColor) = when (trend) {
        PressureTrend.RISING -> Triple("En pujada", "↑", TempsColors.AccentGreen)
        PressureTrend.STEADY -> Triple("Estable", "→", TempsColors.AccentCyan)
        PressureTrend.FALLING -> Triple("En baixada", "↓", TempsColors.AccentOrange)
    }

    // 1. Live Scrub Header with Separated Metric Switcher & Radial Barometer Gauge
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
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
            metricSwitcher()
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = SheetFormatters.formatThousandsInt(activePressure.roundToInt()),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "hPa",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                        color = TempsColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(trendColor.copy(alpha = 0.15f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "$trendLabel $trendArrow",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = trendColor,
                    )
                }
            }

            // Apple Weather 270° Horseshoe Barometer Gauge
            RadialBarometerGauge(
                pressureHpa = activePressure,
                trendArrow = trendArrow,
            )
        }
    }

    // 2. Interactive Barometric Pressure Curve with 1.013 hPa Reference Line
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.SINGLE_AREA_CURVE,
            primaryColor = Color(0xFF818CF8),
            minYSpan = 12.0,
            yPadding = 4.0,
            yAxisFormatter = { SheetFormatters.formatThousandsInt(it.roundToInt()) },
            referenceLineValue = 1013.25,
            referenceLineLabel = "Normal (1.013 hPa)",
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
    )

    // 3. Daily Pressure Summary
    if (dayHours.isNotEmpty()) {
        val minP = dayHours.minOf { it.pressureHpa }
        val maxP = dayHours.maxOf { it.pressureHpa }
        val regimeText = when {
            activePressure >= 1020.0 ->
                "Pressió alta al voltant dels ${SheetFormatters.formatThousandsInt(activePressure.roundToInt())} hPa, típica de situacions anticiclòniques associades a temps estable i tranquil."
            activePressure <= 1005.0 ->
                "Pressió baixa al voltant dels ${SheetFormatters.formatThousandsInt(activePressure.roundToInt())} hPa, pròpia del pas de borrasques o fronts amb major inestabilitat i vent."
            else ->
                "Pressió propera al valor estàndard (1.013 hPa), amb tendència ${trendLabel.lowercase()} durant les darreres hores."
        }
        SheetSectionCard(title = "Resum diari") {
            Text(
                text = regimeText,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
            GlassDivider()
            SheetInfoRow(
                label = "Màxima del dia",
                value = "${SheetFormatters.formatThousandsInt(maxP.roundToInt())} hPa",
            )
            SheetInfoRow(
                label = "Mínima del dia",
                value = "${SheetFormatters.formatThousandsInt(minP.roundToInt())} hPa",
            )
            SheetInfoRow(
                label = "Tendència (3 h)",
                value = "$trendLabel $trendArrow",
                valueColor = trendColor,
            )
        }
    }

    // 4. Meteorological Explanation (Anticicló vs Borrasca)
    SheetSectionCard(title = "Sobre la pressió atmosfèrica") {
        Text(
            text = "La pressió es mostra normalitzada a nivell del mar (QNH), on la referència estàndard és de 1.013,25 hPa. Els valors alts (anticicló) solen portar estabilitat i cel més serè, mentre que els descensos ràpids o pressions baixes (borrasca) solen anunciar fronts, vent i precipitació.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
    }
}

@Composable
private fun RadialBarometerGauge(
    pressureHpa: Double,
    trendArrow: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(92.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(92.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension / 2f - 4.dp.toPx()
            val innerR = outerR - 8.dp.toPx()

            val tickCount = 36
            val startDeg = 135.0
            val sweepDeg = 270.0
            val normalized = ((pressureHpa - 960.0) / 90.0).coerceIn(0.0, 1.0)
            val activeTick = (normalized * (tickCount - 1)).roundToInt()

            for (i in 0 until tickCount) {
                val deg = startDeg + (i.toDouble() / (tickCount - 1)) * sweepDeg
                val rad = deg * PI / 180.0
                val isPointer = i == activeTick
                val tickInner = if (isPointer) innerR - 3.dp.toPx() else innerR
                val tickOuter = if (isPointer) outerR + 2.dp.toPx() else outerR
                val start = Offset(
                    x = cx + (cos(rad) * tickInner).toFloat(),
                    y = cy + (sin(rad) * tickInner).toFloat(),
                )
                val end = Offset(
                    x = cx + (cos(rad) * tickOuter).toFloat(),
                    y = cy + (sin(rad) * tickOuter).toFloat(),
                )
                drawLine(
                    color = if (isPointer) Color.White else Color.White.copy(alpha = 0.28f),
                    start = start,
                    end = end,
                    strokeWidth = if (isPointer) 3.dp.toPx() else 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = trendArrow,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color(0xFF818CF8),
            )
            Text(
                text = "1013",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White.copy(alpha = 0.50f),
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Baixa",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = Color.White.copy(alpha = 0.56f),
            )
            Text(
                text = "Alta",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = Color.White.copy(alpha = 0.56f),
            )
        }
    }
}
