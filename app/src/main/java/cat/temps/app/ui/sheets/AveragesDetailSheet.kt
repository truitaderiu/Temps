package cat.temps.app.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.domain.model.ClimateAverages
import cat.temps.app.domain.model.MonthlyClimateNormal
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun AveragesDetailContent(
    bundle: WeatherBundle,
    metricSwitcher: @Composable () -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val climate = bundle.climateAverages
    if (climate == null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Mitjanes climàtiques",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(10.dp))
            metricSwitcher()
        }
        SheetSectionCard(title = "Mitjanes climàtiques") {
            Text(
                text = "Les mitjanes climàtiques històriques s'estan carregant per a ${bundle.city.name}. Actualitza la previsió amb connexió per consultar les normals mensuals de temperatura i precipitació.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TempsColors.TextSecondary,
            )
        }
        return
    }

    val todayDaily = bundle.daily.firstOrNull()
    val todayMax = todayDaily?.tempMax ?: bundle.current.temperature
    val todayMin = todayDaily?.tempMin ?: bundle.current.temperature
    val deltaRounded = climate.todayTempDeltaFromNormal.roundToInt()
    val currentMonth1To12 = climate.currentMonthIndex.coerceIn(1, 12)

    var selectedMonthIdx by remember(currentMonth1To12) {
        mutableIntStateOf(currentMonth1To12 - 1)
    }

    // 1. Hero Delta Headline + Separated Metric Switcher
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
            val deltaHeadline = when {
                deltaRounded > 0 -> "+$deltaRounded°"
                deltaRounded < 0 -> "−${abs(deltaRounded)}°"
                else -> "0°"
            }
            val deltaSubtitle = when {
                deltaRounded > 0 -> "per sobre de la mitjana climàtica"
                deltaRounded < 0 -> "per sota de la mitjana climàtica"
                else -> "dins de la mitjana climàtica"
            }
            Text(
                text = deltaHeadline,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 42.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = when {
                    deltaRounded >= 2 -> TempsColors.AccentOrange
                    deltaRounded <= -2 -> TempsColors.AccentCyan
                    else -> TempsColors.TextPrimary
                },
            )
            Text(
                text = deltaSubtitle.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextPrimary,
            )
            Text(
                text = "Referència històrica ${climate.baselineLabel} per a aquesta data.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = TempsColors.TextSecondary,
            )
        }

        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.padding(top = 6.dp)) {
            metricSwitcher()
        }
    }

    // 2. Avui vs Mitjana històrica Side-by-Side Thermal Bars
    val globalMin = min(todayMin, climate.todayNormalLow) - 1.5
    val globalMax = max(todayMax, climate.todayNormalHigh) + 1.5
    val span = max(4.0, globalMax - globalMin)

    SheetSectionCard(title = "Avui vs. Mitjana (${climate.baselineLabel})") {
        ThermalComparisonBarRow(
            label = "Avui",
            minTemp = todayMin,
            maxTemp = todayMax,
            globalMin = globalMin,
            span = span,
            emphasized = true,
        )
        ThermalComparisonBarRow(
            label = "Mitjana",
            minTemp = climate.todayNormalLow,
            maxTemp = climate.todayNormalHigh,
            globalMin = globalMin,
            span = span,
            emphasized = false,
        )
        GlassDivider()
        SheetInfoRow(
            label = "Avui (previsió)",
            value = "Màx. ${todayMax.roundToInt()}° · Mín. ${todayMin.roundToInt()}°",
        )
        SheetInfoRow(
            label = "Mitjana històrica",
            value = "Màx. ${climate.todayNormalHigh.roundToInt()}° · Mín. ${climate.todayNormalLow.roundToInt()}°",
            valueColor = TempsColors.TextSecondary,
        )
    }

    // 3. Interactive 12-Month Temperature Range Chart (Gen..Des)
    if (climate.monthlyNormals.isNotEmpty()) {
        val sortedMonths = remember(climate.monthlyNormals) {
            climate.monthlyNormals.sortedBy { it.month }
        }
        val safeMonthIdx = selectedMonthIdx.coerceIn(0, sortedMonths.lastIndex)
        val focusedMonth = sortedMonths[safeMonthIdx]

        MonthlyTemperaturesChartCard(
            months = sortedMonths,
            currentMonthNumber = currentMonth1To12,
            selectedIndex = safeMonthIdx,
            focusedMonth = focusedMonth,
            onSelectIndex = { selectedMonthIdx = it },
            onScrubActiveChanged = onScrubActiveChanged,
        )

        // 4. Monthly Precipitation Card (Observed MTD vs Historical Normal + 12-Month Bars)
        MonthlyPrecipitationCard(
            climate = climate,
            months = sortedMonths,
            currentMonthNumber = currentMonth1To12,
        )
    }

    // 5. Climatic Context Note
    SheetSectionCard(title = "Sobre les mitjanes") {
        val elevText = bundle.locationElevationMeters?.let {
            " (${SheetFormatters.formatThousandsInt(it)} m d'altitud)"
        }.orEmpty()
        Text(
            text = "Les normals climàtiques es calculen a partir de la sèrie històrica de 10 anys (${climate.baselineLabel}, reanàlisi ERA5) per a les coordenades exactes de ${bundle.city.name}$elevText, suavitzades amb una finestra mòbil de ±3 dies al voltant de la data actual.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
    }
}

@Composable
private fun MonthlyTemperaturesChartCard(
    months: List<MonthlyClimateNormal>,
    currentMonthNumber: Int,
    selectedIndex: Int,
    focusedMonth: MonthlyClimateNormal,
    onSelectIndex: (Int) -> Unit,
    onScrubActiveChanged: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()
    val latestCount by rememberUpdatedState(months.size)
    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onSelectIndex)
    val latestOnScrub by rememberUpdatedState(onScrubActiveChanged)

    val minTemp = remember(months) { floor((months.minOfOrNull { it.avgLow } ?: 0.0) - 3.0) }
    val maxTemp = remember(months) { ceil((months.maxOfOrNull { it.avgHigh } ?: 30.0) + 3.0) }
    val span = max(10.0, maxTemp - minTemp)

    val axisStyle = remember {
        TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.54f),
            fontFeatureSettings = "tnum",
        )
    }

    SheetSectionCard(
        title = "Temperatures mitjanes mensuals",
        trailing = {
            val monthName = SheetFormatters.monthNamesShort.getOrElse(focusedMonth.month - 1) { "" }
            Text(
                text = "$monthName  M:${focusedMonth.avgHigh.roundToInt()}°  m:${focusedMonth.avgLow.roundToInt()}°",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.AccentCyan,
            )
        },
    ) {
        val scrubModifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    try {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val count = latestCount
                        if (count <= 0) return@awaitEachGesture
                        val leftPad = 8.dp.toPx()
                        val rightPad = 36.dp.toPx()

                        fun idxForX(x: Float): Int {
                            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                            val frac = ((x - leftPad) / plotW).coerceIn(0f, 0.9999f)
                            return (frac * count).toInt().coerceIn(0, count - 1)
                        }

                        var last = latestSelected
                        fun emit(i: Int) {
                            if (i != last) {
                                last = i
                                latestOnSelect(i)
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }

                        emit(idxForX(down.position.x))
                        var lockedH = false
                        var lockedV = false
                        var dx = 0f
                        var dy = 0f
                        val slop = viewConfiguration.touchSlop

                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                if (lockedH) ch.consume()
                                break
                            }
                            val d = ch.positionChange()
                            dx += d.x
                            dy += d.y
                            if (!lockedH && !lockedV) {
                                if (abs(dx) >= 4f && abs(dx) >= abs(dy) * 0.55f) {
                                    lockedH = true
                                    latestOnScrub(true)
                                } else if (abs(dy) > slop * 1.25f && abs(dy) > abs(dx) * 1.65f) {
                                    lockedV = true
                                }
                            }
                            if (lockedH) {
                                ch.consume()
                                emit(idxForX(ch.position.x))
                            } else if (lockedV) {
                                break
                            }
                        }
                    } finally {
                        latestOnScrub(false)
                    }
                }
            }

        Canvas(modifier = scrubModifier) {
            val leftPad = 8.dp.toPx()
            val rightPad = 36.dp.toPx()
            val topPad = 10.dp.toPx()
            val bottomPad = 24.dp.toPx()
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun yFor(temp: Double): Float {
                val f = ((temp - minTemp) / span).toFloat().coerceIn(0f, 1f)
                return topPad + plotH * (1f - f)
            }

            // Horizontal Y grid
            for (i in 0..3) {
                val f = i / 3f
                val y = topPad + plotH * f
                val v = maxTemp - span * f
                drawLine(
                    color = Color.White.copy(alpha = 0.10f),
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + plotW, y),
                    strokeWidth = 0.8.dp.toPx(),
                )
                val m = textMeasurer.measure("${v.roundToInt()}°", style = axisStyle)
                drawText(
                    textLayoutResult = m,
                    topLeft = Offset(leftPad + plotW + 6.dp.toPx(), (y - m.size.height / 2f).coerceIn(0f, size.height - m.size.height)),
                )
            }

            val colW = plotW / max(1, months.size)
            val capsuleW = (colW * 0.44f).coerceIn(7.dp.toPx(), 14.dp.toPx())

            months.forEachIndexed { idx, item ->
                val cx = leftPad + colW * (idx + 0.5f)
                val topY = yFor(item.avgHigh)
                val botY = yFor(item.avgLow)
                val capsuleH = (botY - topY).coerceAtLeast(capsuleW)
                val isCurrent = item.month == currentMonthNumber
                val isSelected = idx == selectedIndex
                val alpha = when {
                    isSelected -> 1f
                    isCurrent -> 0.90f
                    else -> 0.58f
                }

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            WeatherFormatting.tempToThermalColor(item.avgHigh).copy(alpha = alpha),
                            WeatherFormatting.tempToThermalColor(item.avgLow).copy(alpha = alpha),
                        ),
                        startY = topY,
                        endY = topY + capsuleH,
                    ),
                    topLeft = Offset(cx - capsuleW / 2f, topY),
                    size = Size(capsuleW, capsuleH),
                    cornerRadius = CornerRadius(capsuleW / 2f, capsuleW / 2f),
                )

                if (isSelected || isCurrent) {
                    drawRoundRect(
                        color = if (isSelected) Color.White else TempsColors.AccentCyan.copy(alpha = 0.8f),
                        topLeft = Offset(cx - capsuleW / 2f - 1.dp.toPx(), topY - 1.dp.toPx()),
                        size = Size(capsuleW + 2.dp.toPx(), capsuleH + 2.dp.toPx()),
                        cornerRadius = CornerRadius(capsuleW / 2f + 1.dp.toPx(), capsuleW / 2f + 1.dp.toPx()),
                        style = Stroke(width = if (isSelected) 1.6.dp.toPx() else 1.dp.toPx()),
                    )
                }

                val initial = SheetFormatters.monthInitials.getOrElse(item.month - 1) { "" }
                val m = textMeasurer.measure(
                    text = initial,
                    style = axisStyle.copy(
                        color = when {
                            isSelected -> Color.White
                            isCurrent -> TempsColors.AccentCyan
                            else -> Color.White.copy(alpha = 0.54f)
                        },
                        fontWeight = if (isSelected || isCurrent) FontWeight.Bold else FontWeight.Medium,
                    ),
                )
                drawText(
                    textLayoutResult = m,
                    topLeft = Offset(cx - m.size.width / 2f, topPad + plotH + 6.dp.toPx()),
                )
            }
        }
        Text(
            text = "Toca o arrossega pels mesos per consultar la mitjana històrica",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = Color.White.copy(alpha = 0.48f),
        )
    }
}

@Composable
private fun MonthlyPrecipitationCard(
    climate: ClimateAverages,
    months: List<MonthlyClimateNormal>,
    currentMonthNumber: Int,
) {
    val monthFullName = SheetFormatters.monthNamesFull.getOrElse(currentMonthNumber - 1) { "Aquest mes" }
    val observed = climate.currentMonthObservedPrecipMm
    val normal = climate.currentMonthNormalPrecipMm
    val annualNormal = remember(months) { months.sumOf { it.avgPrecipMm } }
    val maxMonthlyPrecip = remember(months) { max(20.0, months.maxOfOrNull { it.avgPrecipMm } ?: 80.0) }
    val textMeasurer = rememberTextMeasurer()
    val axisStyle = remember {
        TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.54f),
            fontFeatureSettings = "tnum",
        )
    }

    SheetSectionCard(title = "Precipitació mensual") {
        SheetInfoRow(
            label = "$monthFullName (acumulat fins avui)",
            value = observed?.let { WeatherFormatting.formatPrecipMm(it) } ?: "–",
            valueColor = TempsColors.AccentCyan,
        )
        SheetInfoRow(
            label = "Mitjana històrica de ${monthFullName.lowercase()}",
            value = WeatherFormatting.formatPrecipMm(normal),
            valueColor = TempsColors.TextSecondary,
        )

        // Progress bar: observed MTD vs monthly average
        val ratio = if (observed != null && normal > 0.1) (observed / normal).toFloat().coerceIn(0f, 1.5f) else 0f
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
        ) {
            val r = size.height / 2f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.12f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(r, r),
            )
            if (ratio > 0f) {
                val fillFrac = ratio.coerceAtMost(1f)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(TempsColors.AccentCyan, AppleBlue),
                    ),
                    topLeft = Offset.Zero,
                    size = Size((size.width * fillFrac).coerceAtLeast(size.height), size.height),
                    cornerRadius = CornerRadius(r, r),
                )
            }
        }

        GlassDivider()

        // 12-month historical precipitation bars
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp),
        ) {
            val leftPad = 6.dp.toPx()
            val rightPad = 36.dp.toPx()
            val topPad = 8.dp.toPx()
            val bottomPad = 22.dp.toPx()
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
            val baseY = topPad + plotH

            for (i in 0..2) {
                val f = i / 2f
                val y = topPad + plotH * f
                val v = maxMonthlyPrecip * (1.0 - f)
                drawLine(
                    color = Color.White.copy(alpha = 0.10f),
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + plotW, y),
                    strokeWidth = 0.8.dp.toPx(),
                )
                val m = textMeasurer.measure("${v.roundToInt()}", style = axisStyle)
                drawText(
                    textLayoutResult = m,
                    topLeft = Offset(leftPad + plotW + 6.dp.toPx(), (y - m.size.height / 2f).coerceIn(0f, size.height - m.size.height)),
                )
            }

            val colW = plotW / max(1, months.size)
            val barW = (colW * 0.52f).coerceIn(7.dp.toPx(), 15.dp.toPx())
            months.forEachIndexed { idx, item ->
                val cx = leftPad + colW * (idx + 0.5f)
                val h = ((item.avgPrecipMm / maxMonthlyPrecip).toFloat().coerceIn(0f, 1f) * plotH).coerceAtLeast(2.dp.toPx())
                val isCurrent = item.month == currentMonthNumber
                drawRoundRect(
                    color = if (isCurrent) TempsColors.AccentCyan else AppleBlue.copy(alpha = 0.45f),
                    topLeft = Offset(cx - barW / 2f, baseY - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
                val initial = SheetFormatters.monthInitials.getOrElse(item.month - 1) { "" }
                val m = textMeasurer.measure(
                    text = initial,
                    style = axisStyle.copy(
                        color = if (isCurrent) TempsColors.AccentCyan else Color.White.copy(alpha = 0.54f),
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    ),
                )
                drawText(
                    textLayoutResult = m,
                    topLeft = Offset(cx - m.size.width / 2f, baseY + 5.dp.toPx()),
                )
            }
        }

        SheetInfoRow(
            label = "Mitjana anual",
            value = "${SheetFormatters.formatThousandsInt(annualNormal.roundToInt())} mm/any",
            valueColor = TempsColors.TextSecondary,
        )
    }
}
