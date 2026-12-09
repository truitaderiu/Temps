package cat.temps.app.ui.sheets

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.max

@Composable
internal fun AirQualityDetailContent(
    bundle: WeatherBundle,
    selectedDayIndex: Int,
    initialHourEpoch: Long?,
    metricSwitcher: @Composable () -> Unit,
    onOpenMapLayer: (WeatherMapLayer) -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val aqiData = bundle.airQuality
    val currentHourEpoch = remember(bundle.hourly) {
        bundle.hourly.firstOrNull { it.isCurrentHour }?.epochSeconds
    }
    val dayPoints = remember(aqiData, selectedDayIndex, bundle.city.timezone) {
        SheetFormatters.aqiForSelectedDay(bundle, selectedDayIndex)
    }

    var selectedIdx by remember(selectedDayIndex, initialHourEpoch, dayPoints.size) {
        val init = when {
            dayPoints.isEmpty() -> 0
            initialHourEpoch != null -> dayPoints.indexOfFirst { it.epochSeconds == initialHourEpoch }.takeIf { it >= 0 } ?: 0
            selectedDayIndex == 0 -> dayPoints.indexOfFirst {
                it.localHourLabel == "Ara" || (currentHourEpoch != null && it.epochSeconds == currentHourEpoch)
            }.takeIf { it >= 0 } ?: 0
            else -> (dayPoints.size / 2).coerceIn(0, dayPoints.lastIndex)
        }
        mutableIntStateOf(init)
    }

    val chartPoints = remember(dayPoints, currentHourEpoch, bundle.city.timezone) {
        dayPoints.map { pt ->
            val isNow = pt.localHourLabel == "Ara" ||
                (currentHourEpoch != null && pt.epochSeconds == currentHourEpoch)
            val isPast = currentHourEpoch != null && pt.epochSeconds < currentHourEpoch
            HourlyChartPoint(
                epochSeconds = pt.epochSeconds,
                hourLabel = WeatherFormatting.formatHour(pt.epochSeconds, bundle.city.timezone),
                fullTimeLabel = WeatherFormatting.formatTime(pt.epochSeconds, bundle.city.timezone),
                primaryValue = pt.europeanAqi.toDouble(),
                isPastHour = isPast,
                isCurrentHour = isNow,
                barColor = WeatherFormatting.aqiAccentColor(pt.europeanAqi),
            )
        }
    }

    val safeIdx = selectedIdx.coerceIn(0, max(0, dayPoints.lastIndex))
    val activePoint = dayPoints.getOrNull(safeIdx)
    val displayEaqi = activePoint?.europeanAqi ?: aqiData?.europeanAqi
    val primaryPollutantLabel = SheetFormatters.formatPollutantLabel(aqiData?.primaryPollutant)

    // 1. Headline: Big EAQI score + Category pill + Primary Pollutant + Separated Metric Switcher
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (displayEaqi != null) {
            val accent = WeatherFormatting.aqiAccentColor(displayEaqi)
            val category = stringResource(WeatherFormatting.aqiCategoryRes(displayEaqi))
            val timeLabel = activePoint?.let { pt ->
                val t = WeatherFormatting.formatTime(pt.epochSeconds, bundle.city.timezone)
                if (pt.localHourLabel == "Ara") "Ara · $t" else t
            } ?: "Ara"

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = timeLabel,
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
                            text = displayEaqi.toString(),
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
                                    .background(accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = category,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accent,
                                )
                            }
                            if (!aqiData?.primaryPollutant.isNullOrBlank()) {
                                Text(
                                    text = "Contaminant principal: $primaryPollutantLabel",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = TempsColors.TextSecondary,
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

            EaqiRainbowSpectrumBar(
                eaqi = displayEaqi,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Dades de qualitat de l'aire no disponibles.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TempsColors.TextSecondary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(10.dp))
                metricSwitcher()
            }
        }
    }

    // 2. Actionable Health Guidance Banner
    if (displayEaqi != null) {
        val advice = aqiHealthAdviceCatalan(displayEaqi)
        SheetSectionCard(title = "Recomanació sanitària") {
            Text(
                text = advice,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
        }
    }

    // 3. Scrubbable Hourly EAQI Bar Chart (00:00-23:59)
    AppleWeatherChartCard(
        points = chartPoints,
        selectedIndex = safeIdx,
        config = AppleChartConfig(
            mode = AppleChartVisualMode.EAQI_BARS,
            primaryColor = Color(0xFF50CCAA),
            fixedMinY = 0.0,
            minYSpan = 60.0,
            yPadding = 12.0,
            yAxisFormatter = { "${it.toInt()}" },
            emptyMessage = "Qualitat de l'aire horària disponible fins a 5 dies.",
        ),
        onIndexSelected = { selectedIdx = it },
        onScrubActiveChanged = onScrubActiveChanged,
    )

    // 4. Individual Pollutant Breakdown Grid (PM2,5 · PM10 · O₃ · NO₂)
    val pm25 = activePoint?.pm25 ?: aqiData?.pm25
    val pm10 = activePoint?.pm10 ?: aqiData?.pm10
    val o3 = activePoint?.ozone ?: aqiData?.ozone
    val no2 = activePoint?.nitrogenDioxide ?: aqiData?.nitrogenDioxide

    if (pm25 != null || pm10 != null || o3 != null || no2 != null) {
        SheetSectionCard(title = "Contaminants individuals") {
            val items = listOf(
                PollutantSpec(
                    code = "PM2,5",
                    subtitle = "Partícules fines",
                    value = pm25,
                    scaleMax = 50.0,
                    status = pollutantStatusPm25(pm25),
                    isPrimary = primaryPollutantLabel == "PM2,5",
                ),
                PollutantSpec(
                    code = "PM10",
                    subtitle = "Partícules gruixudes",
                    value = pm10,
                    scaleMax = 100.0,
                    status = pollutantStatusPm10(pm10),
                    isPrimary = primaryPollutantLabel == "PM10",
                ),
                PollutantSpec(
                    code = "O₃",
                    subtitle = "Ozó troposfèric",
                    value = o3,
                    scaleMax = 180.0,
                    status = pollutantStatusO3(o3),
                    isPrimary = primaryPollutantLabel == "O₃",
                ),
                PollutantSpec(
                    code = "NO₂",
                    subtitle = "Diòxid de nitrogen",
                    value = no2,
                    scaleMax = 120.0,
                    status = pollutantStatusNo2(no2),
                    isPrimary = primaryPollutantLabel == "NO₂",
                ),
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PollutantTile(items[0], modifier = Modifier.weight(1f))
                    PollutantTile(items[1], modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PollutantTile(items[2], modifier = Modifier.weight(1f))
                    PollutantTile(items[3], modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // 5. Open Air Quality Map Button
    OpenMapLayerButton(
        label = "Veure mapa de qualitat de l'aire",
        accentColor = Color(0xFF50CCAA),
        onClick = { onOpenMapLayer(WeatherMapLayer.AIR_QUALITY) },
    )

    // 6. European EAQI Scale Guide
    SheetSectionCard(title = "Escala europea EAQI") {
        val bands = listOf(
            Triple("0–20", "Bona", Color(0xFF50F0E6)),
            Triple("21–40", "Acceptable", Color(0xFF50CCAA)),
            Triple("41–60", "Moderada", Color(0xFFF0E641)),
            Triple("61–80", "Dolenta", Color(0xFFFF8F24)),
            Triple("81–100", "Molt dolenta", Color(0xFFFF453A)),
            Triple("> 100", "Extremadament dolenta", Color(0xFF960064)),
        )
        bands.forEachIndexed { idx, (range, name, color) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = name,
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
            if (idx < bands.lastIndex) {
                GlassDivider()
            }
        }
    }
}

@Composable
private fun EaqiRainbowSpectrumBar(
    eaqi: Int,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.height(14.dp)) {
        val barH = 6.dp.toPx()
        val barY = (size.height - barH) / 2f
        val radius = barH / 2f
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF50F0E6),
                    Color(0xFF50CCAA),
                    Color(0xFFF0E641),
                    Color(0xFFFF8F24),
                    Color(0xFFFF453A),
                    Color(0xFF960064),
                ),
            ),
            topLeft = Offset(0f, barY),
            size = Size(size.width, barH),
            cornerRadius = CornerRadius(radius, radius),
        )
        val frac = (eaqi.toFloat() / 120f).coerceIn(0f, 1f)
        val markerX = (size.width * frac).coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
        val cy = size.height / 2f
        drawCircle(
            color = Color.White.copy(alpha = 0.35f),
            radius = 7.dp.toPx(),
            center = Offset(markerX, cy),
        )
        drawCircle(
            color = Color.White,
            radius = 5.dp.toPx(),
            center = Offset(markerX, cy),
        )
        drawCircle(
            color = Color(0xFF121824),
            radius = 5.dp.toPx(),
            center = Offset(markerX, cy),
            style = Stroke(width = 1.4.dp.toPx()),
        )
    }
}

private data class PollutantSpec(
    val code: String,
    val subtitle: String,
    val value: Double?,
    val scaleMax: Double,
    val status: Pair<String, Color>,
    val isPrimary: Boolean,
)

@Composable
private fun PollutantTile(
    spec: PollutantSpec,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (spec.isPrimary) spec.status.second.copy(alpha = 0.36f) else Color.White.copy(alpha = 0.06f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .border(0.5.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = spec.code,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = TempsColors.TextPrimary,
            )
            Text(
                text = spec.status.first,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = spec.status.second,
            )
        }
        Text(
            text = spec.subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color.White.copy(alpha = 0.55f),
        )
        Text(
            text = spec.value?.let { "${SheetFormatters.formatDecimal1(it)} µg/m³" } ?: "–",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp),
        ) {
            val r = size.height / 2f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.12f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(r, r),
            )
            val frac = ((spec.value ?: 0.0) / spec.scaleMax).toFloat().coerceIn(0f, 1f)
            if (frac > 0f) {
                drawRoundRect(
                    color = spec.status.second,
                    topLeft = Offset.Zero,
                    size = Size((size.width * frac).coerceAtLeast(size.height), size.height),
                    cornerRadius = CornerRadius(r, r),
                )
            }
        }
    }
}

private fun aqiHealthAdviceCatalan(eaqi: Int): String = when {
    eaqi <= 20 -> "La qualitat de l'aire és excel·lent. Condicions ideals per practicar esport i activitats a l'aire lliure."
    eaqi <= 40 -> "La qualitat de l'aire és acceptable per a la majoria de persones. Persones extremadament sensibles poden moderar esforços prolongats."
    eaqi <= 60 -> "Qualitat moderada. Els grups sensibles (persones amb asma o malalties cardiorespiratòries) haurien de reduir l'exercici intens a l'exterior."
    eaqi <= 80 -> "Qualitat dolenta. Es recomana reduir l'activitat física intensa a l'aire lliure, especialment en grups sensibles i infants."
    eaqi <= 100 -> "Qualitat molt dolenta. Evita l'exercici intens a l'exterior i mantén les finestres tancades en hores punta."
    else -> "Nivell extremadament dolent. Evita activitats a l'exterior i segueix les recomanacions sanitàries oficials."
}

private fun pollutantStatusPm25(v: Double?): Pair<String, Color> = when {
    v == null -> "–" to Color.White.copy(alpha = 0.45f)
    v <= 10.0 -> "Bona" to Color(0xFF50F0E6)
    v <= 20.0 -> "Acceptable" to Color(0xFF50CCAA)
    v <= 25.0 -> "Moderada" to Color(0xFFF0E641)
    v <= 50.0 -> "Dolenta" to Color(0xFFFF8F24)
    else -> "Molt dolenta" to Color(0xFFFF453A)
}

private fun pollutantStatusPm10(v: Double?): Pair<String, Color> = when {
    v == null -> "–" to Color.White.copy(alpha = 0.45f)
    v <= 20.0 -> "Bona" to Color(0xFF50F0E6)
    v <= 40.0 -> "Acceptable" to Color(0xFF50CCAA)
    v <= 50.0 -> "Moderada" to Color(0xFFF0E641)
    v <= 100.0 -> "Dolenta" to Color(0xFFFF8F24)
    else -> "Molt dolenta" to Color(0xFFFF453A)
}

private fun pollutantStatusO3(v: Double?): Pair<String, Color> = when {
    v == null -> "–" to Color.White.copy(alpha = 0.45f)
    v <= 50.0 -> "Bona" to Color(0xFF50F0E6)
    v <= 100.0 -> "Acceptable" to Color(0xFF50CCAA)
    v <= 130.0 -> "Moderada" to Color(0xFFF0E641)
    v <= 240.0 -> "Dolenta" to Color(0xFFFF8F24)
    else -> "Molt dolenta" to Color(0xFFFF453A)
}

private fun pollutantStatusNo2(v: Double?): Pair<String, Color> = when {
    v == null -> "–" to Color.White.copy(alpha = 0.45f)
    v <= 40.0 -> "Bona" to Color(0xFF50F0E6)
    v <= 90.0 -> "Acceptable" to Color(0xFF50CCAA)
    v <= 120.0 -> "Moderada" to Color(0xFFF0E641)
    v <= 230.0 -> "Dolenta" to Color(0xFFFF8F24)
    else -> "Molt dolenta" to Color(0xFFFF453A)
}
