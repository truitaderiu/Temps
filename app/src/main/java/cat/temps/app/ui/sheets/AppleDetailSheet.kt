package cat.temps.app.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.DailyForecast
import cat.temps.app.domain.model.HourlyAqiPoint
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.MoonPhaseType
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.StatusDot
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.theme.TempsColors
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class AppleDetailSheet {
    TEMPERATURE,
    FEELS_LIKE,
    AIR_QUALITY,
    WIND,
    MOON,
    SUN,
    UV_INDEX,
    AVERAGES,
    PRECIPITATION,
    VISIBILITY,
    HUMIDITY,
    PRESSURE,
}

internal val AppleSheetBg = Color(0xFF141821)
internal val AppleSheetCardBg = Color(0xFF1C212E)
internal val AppleSheetCardBorder = Color.White.copy(alpha = 0.07f)
internal val AppleBlue = Color(0xFF0A84FF)
internal val AromeModelColor = Color(0xFF5AC8FA)
internal val EcmwfModelColor = Color(0xFFFFD60A)
internal val IconEuModelColor = Color(0xFFBF5AF2)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherDetailSheetHost(
    sheet: AppleDetailSheet,
    bundle: WeatherBundle,
    windUnit: WindUnit,
    initialDayIndex: Int,
    initialHourEpoch: Long?,
    onSwitchSheet: (AppleDetailSheet) -> Unit,
    onOpenMapLayer: (WeatherMapLayer) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    var selectedDayIndex by remember(initialDayIndex, bundle.city.id, bundle.daily.size) {
        mutableIntStateOf(initialDayIndex.coerceIn(0, max(0, bundle.daily.lastIndex)))
    }
    var isChartScrubbing by remember { mutableStateOf(false) }

    LaunchedEffect(sheet) {
        isChartScrubbing = false
        scrollState.scrollTo(0)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppleSheetBg,
        scrimColor = Color(0xAD000000),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.93f)
                .navigationBarsPadding(),
        ) {
            AppleSheetTopBar(
                activeSheet = sheet,
                cityName = bundle.city.name,
                onDismiss = onDismiss,
            )

            if (sheet.showsDaySelector && bundle.daily.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                AppleDaySelectorStrip(
                    daily = bundle.daily,
                    selectedDayIndex = selectedDayIndex,
                    onSelectDay = { selectedDayIndex = it },
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            GlassDivider(modifier = Modifier.padding(horizontal = 16.dp))

            val metricSwitcher: @Composable () -> Unit = {
                AppleMetricSwitcherButton(
                    activeSheet = sheet,
                    onSwitchSheet = onSwitchSheet,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(
                        state = scrollState,
                        enabled = !isChartScrubbing,
                    )
                    .padding(top = 14.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (sheet) {
                    AppleDetailSheet.TEMPERATURE -> TemperatureDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onOpenMapLayer = onOpenMapLayer,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.FEELS_LIKE -> FeelsLikeDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.AIR_QUALITY -> AirQualityDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onOpenMapLayer = onOpenMapLayer,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.WIND -> WindDetailContent(
                        bundle = bundle,
                        windUnit = windUnit,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onOpenMapLayer = onOpenMapLayer,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.MOON -> MoonDetailContent(
                        bundle = bundle,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.SUN -> SunDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.UV_INDEX -> UvDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.AVERAGES -> AveragesDetailContent(
                        bundle = bundle,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.PRECIPITATION -> PrecipitationDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onOpenMapLayer = onOpenMapLayer,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.VISIBILITY -> VisibilityDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.HUMIDITY -> HumidityDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                    AppleDetailSheet.PRESSURE -> PressureDetailContent(
                        bundle = bundle,
                        selectedDayIndex = selectedDayIndex,
                        initialHourEpoch = initialHourEpoch,
                        metricSwitcher = metricSwitcher,
                        onScrubActiveChanged = { isChartScrubbing = it },
                    )
                }
            }
        }
    }
}

internal val AppleDetailSheet.catalanTitle: String
    get() = when (this) {
        AppleDetailSheet.TEMPERATURE -> "Temperatura"
        AppleDetailSheet.FEELS_LIKE -> "Sensació tèrmica"
        AppleDetailSheet.AIR_QUALITY -> "Qualitat de l'aire"
        AppleDetailSheet.WIND -> "Vent"
        AppleDetailSheet.MOON -> "Lluna"
        AppleDetailSheet.SUN -> "Sortida i posta de sol"
        AppleDetailSheet.UV_INDEX -> "Índex UV"
        AppleDetailSheet.AVERAGES -> "Mitjanes"
        AppleDetailSheet.PRECIPITATION -> "Precipitació"
        AppleDetailSheet.VISIBILITY -> "Visibilitat"
        AppleDetailSheet.HUMIDITY -> "Humitat"
        AppleDetailSheet.PRESSURE -> "Pressió"
    }

internal val AppleDetailSheet.iconVector: ImageVector
    get() = when (this) {
        AppleDetailSheet.TEMPERATURE -> Icons.Rounded.Thermostat
        AppleDetailSheet.FEELS_LIKE -> Icons.Rounded.DeviceThermostat
        AppleDetailSheet.AIR_QUALITY -> Icons.Rounded.Grain
        AppleDetailSheet.WIND -> Icons.Rounded.Air
        AppleDetailSheet.MOON -> Icons.Rounded.NightsStay
        AppleDetailSheet.SUN -> Icons.Rounded.WbTwilight
        AppleDetailSheet.UV_INDEX -> Icons.Rounded.WbSunny
        AppleDetailSheet.AVERAGES -> Icons.AutoMirrored.Rounded.ShowChart
        AppleDetailSheet.PRECIPITATION -> Icons.Rounded.WaterDrop
        AppleDetailSheet.VISIBILITY -> Icons.Rounded.Visibility
        AppleDetailSheet.HUMIDITY -> Icons.Rounded.Opacity
        AppleDetailSheet.PRESSURE -> Icons.Rounded.Speed
    }

internal val AppleDetailSheet.accentColor: Color
    get() = when (this) {
        AppleDetailSheet.TEMPERATURE -> Color(0xFFFF9F0A)
        AppleDetailSheet.FEELS_LIKE -> Color(0xFF5AC8FA)
        AppleDetailSheet.AIR_QUALITY -> Color(0xFF50CCAA)
        AppleDetailSheet.WIND -> Color(0xFF64D2FF)
        AppleDetailSheet.MOON -> Color(0xFFD6E4FF)
        AppleDetailSheet.SUN -> Color(0xFFFFD60A)
        AppleDetailSheet.UV_INDEX -> Color(0xFFFFCC00)
        AppleDetailSheet.AVERAGES -> Color(0xFFFF9F0A)
        AppleDetailSheet.PRECIPITATION -> Color(0xFF5AC8FA)
        AppleDetailSheet.VISIBILITY -> Color(0xFFCBD5E1)
        AppleDetailSheet.HUMIDITY -> Color(0xFF38BDF8)
        AppleDetailSheet.PRESSURE -> Color(0xFF818CF8)
    }

internal val AppleDetailSheet.showsDaySelector: Boolean
    get() = when (this) {
        AppleDetailSheet.MOON, AppleDetailSheet.AVERAGES -> false
        else -> true
    }

@Composable
private fun AppleSheetTopBar(
    activeSheet: AppleDetailSheet,
    cityName: String,
    onDismiss: () -> Unit,
) {
    // 1:1 Apple Weather iOS 18 sheet header: centered monochrome icon + title/city,
    // and ONLY the circular close button alone on the far right with generous breathing room.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = activeSheet.iconVector,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = activeSheet.catalanTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = TempsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = cityName,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                color = Color.White.copy(alpha = 0.56f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.11f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.sheet_close),
                    tint = Color.White.copy(alpha = 0.86f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * 1:1 Apple Weather iOS 18 Metric Switcher placed on the far right of each sheet's
 * summary/readout header row directly above the chart — completely separated from the
 * top-right `×` close button.
 */
@Composable
internal fun AppleMetricSwitcherButton(
    activeSheet: AppleDetailSheet,
    onSwitchSheet: (AppleDetailSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.09f))
                .border(0.5.dp, Color.White.copy(alpha = 0.11f), CircleShape)
                .clickable { pickerExpanded = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = activeSheet.iconVector,
                contentDescription = "Canvia la variable meteorològica",
                tint = Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.56f),
                modifier = Modifier.size(14.dp),
            )
        }

        DropdownMenu(
            expanded = pickerExpanded,
            onDismissRequest = { pickerExpanded = false },
            containerColor = Color(0xFF1C2230),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.width(228.dp),
        ) {
            AppleDetailSheet.entries.forEach { option ->
                val isSelected = option == activeSheet
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = option.iconVector,
                                    contentDescription = null,
                                    tint = if (isSelected) Color.White else Color.White.copy(alpha = 0.56f),
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = option.catalanTitle,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    color = if (isSelected) TempsColors.TextPrimary else Color.White.copy(alpha = 0.78f),
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = AppleBlue,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    },
                    onClick = {
                        pickerExpanded = false
                        onSwitchSheet(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun AppleDaySelectorStrip(
    daily: List<DailyForecast>,
    selectedDayIndex: Int,
    onSelectDay: (Int) -> Unit,
) {
    val selectedDay = daily.getOrNull(selectedDayIndex)
    val fullDateLabel = remember(selectedDay?.dateIso) {
        selectedDay?.dateIso?.let { SheetFormatters.formatFullCatalanDate(it) }.orEmpty()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(daily.take(10)) { index, day ->
                val isSelected = index == selectedDayIndex
                val isToday = index == 0
                val dayNum = WeatherFormatting.dayNumberFromIso(day.dateIso)
                val shortWeekday = if (isToday) "Avui" else day.dayLabel.removeSuffix(".")

                Column(
                    modifier = Modifier
                        .width(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectDay(index) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = shortWeekday,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) TempsColors.TextPrimary else Color.White.copy(alpha = 0.58f),
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isSelected && isToday -> AppleBlue
                                    isSelected -> Color.White
                                    else -> Color.Transparent
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = dayNum.ifEmpty { (index + 1).toString() },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = when {
                                isSelected && isToday -> Color.White
                                isSelected -> Color(0xFF0E1420)
                                isToday -> TempsColors.AccentCyan
                                else -> TempsColors.TextPrimary
                            },
                        )
                    }
                }
            }
        }

        if (fullDateLabel.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = fullDateLabel,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = 0.62f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
internal fun SheetSectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(AppleSheetCardBg)
            .border(0.5.dp, AppleSheetCardBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = TempsColors.TextPrimary,
                )
                if (trailing != null) {
                    trailing()
                }
            }
        }
        content()
    }
}

@Composable
internal fun SheetInfoRow(
    label: String,
    value: String,
    valueColor: Color = TempsColors.TextPrimary,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = TempsColors.TextSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
internal fun OpenMapLayerButton(
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Native iOS 18 clean dark row button (zero neon gradient CTA chrome)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppleSheetCardBg)
            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Map,
                contentDescription = null,
                tint = accentColor.copy(alpha = 0.88f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = TempsColors.TextPrimary,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.40f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun ModelToggleChip(
    label: String,
    dotColor: Color,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (checked) dotColor.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.06f),
            )
            .border(
                border = BorderStroke(
                    width = 0.5.dp,
                    color = if (checked) dotColor.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.10f),
                ),
                shape = CircleShape,
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color = if (checked) dotColor else Color.White.copy(alpha = 0.30f))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (checked) TempsColors.TextPrimary else TempsColors.TextSecondary,
        )
    }
}

@Composable
internal fun ModeMeteorolegCard(
    showUncertaintyBand: Boolean,
    onToggleUncertaintyBand: () -> Unit,
    showArome: Boolean,
    onToggleArome: () -> Unit,
    showEcmwf: Boolean,
    onToggleEcmwf: () -> Unit,
    showIcon: Boolean,
    onToggleIcon: () -> Unit,
    hasArome: Boolean,
    hasEcmwf: Boolean,
    hasIcon: Boolean,
    activeSpreadLabel: String?,
    activeConfidenceText: String?,
    activeConfidenceColor: Color?,
) {
    SheetSectionCard(
        title = "Mode meteoròleg",
        trailing = {
            if (activeConfidenceText != null && activeConfidenceColor != null) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(activeConfidenceColor.copy(alpha = 0.16f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(color = activeConfidenceColor)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = activeConfidenceText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = activeConfidenceColor,
                    )
                }
            }
        },
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                ModelToggleChip(
                    label = "Banda d'incertesa",
                    dotColor = Color.White.copy(alpha = 0.78f),
                    checked = showUncertaintyBand,
                    onToggle = onToggleUncertaintyBand,
                )
            }
            if (hasArome) {
                item {
                    ModelToggleChip(
                        label = "AROME HD",
                        dotColor = AromeModelColor,
                        checked = showArome,
                        onToggle = onToggleArome,
                    )
                }
            }
            if (hasEcmwf) {
                item {
                    ModelToggleChip(
                        label = "ECMWF IFS",
                        dotColor = EcmwfModelColor,
                        checked = showEcmwf,
                        onToggle = onToggleEcmwf,
                    )
                }
            }
            if (hasIcon) {
                item {
                    ModelToggleChip(
                        label = "ICON-EU",
                        dotColor = IconEuModelColor,
                        checked = showIcon,
                        onToggle = onToggleIcon,
                    )
                }
            }
        }

        if (!activeSpreadLabel.isNullOrBlank()) {
            Text(
                text = activeSpreadLabel,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.TextPrimary,
            )
        }

        Text(
            text = "AROME HD (1,5 km) domina de 0 a 48 h; transició automàtica a ECMWF IFS a partir de les 48 h, comparat amb ICON-EU.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = TempsColors.TextSecondary,
        )
    }
}

internal data class BeaufortLevel(
    val force: Int,
    val name: String,
    val rangeKmh: String,
    val minKmh: Double,
    val maxKmh: Double,
    val description: String,
    val color: Color,
)

internal object SheetFormatters {
    private val catalanLocale = Locale.forLanguageTag("ca-ES")

    val monthNamesFull = listOf(
        "Gener", "Febrer", "Març", "Abril", "Maig", "Juny",
        "Juliol", "Agost", "Setembre", "Octubre", "Novembre", "Desembre",
    )

    val monthNamesShort = listOf(
        "Gen.", "Feb.", "Mar.", "Abr.", "Mai.", "Jun.",
        "Jul.", "Ago.", "Set.", "Oct.", "Nov.", "Des.",
    )

    val monthInitials = listOf("G", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

    val beaufortScale: List<BeaufortLevel> = listOf(
        BeaufortLevel(0, "Calma", "< 1 km/h", 0.0, 1.0, "El fum puja verticalment; aire completament en calma.", Color(0xFF94A3B8)),
        BeaufortLevel(1, "Ventolina", "1–5 km/h", 1.0, 5.5, "La direcció del vent s'aprecia pel fum, però no pels penells.", Color(0xFF7DD3FC)),
        BeaufortLevel(2, "Brisa molt fluixa", "6–11 km/h", 5.5, 11.5, "El vent es nota a la cara i les fulles dels arbres remoregen.", Color(0xFF5AC8FA)),
        BeaufortLevel(3, "Brisa fluixa", "12–19 km/h", 11.5, 19.5, "Fulles i branques petites en moviment constant; onegen banderes lleugeres.", Color(0xFF38BDF8)),
        BeaufortLevel(4, "Brisa moderada", "20–28 km/h", 19.5, 28.5, "Aixeca pols i papers solts; les branques mitjanes es mouen.", Color(0xFF34D399)),
        BeaufortLevel(5, "Brisa fresca", "29–38 km/h", 28.5, 38.5, "Els arbres petits amb fulles comencen a balancejar-se.", Color(0xFFA3E635)),
        BeaufortLevel(6, "Vent fort", "39–49 km/h", 38.5, 49.5, "Branques grans en moviment; costa fer servir paraigua.", Color(0xFFFACC15)),
        BeaufortLevel(7, "Vent molt fort", "50–61 km/h", 49.5, 61.5, "Tots els arbres es mouen; dificultat per caminar contra el vent.", Color(0xFFFB923C)),
        BeaufortLevel(8, "Temporal", "62–74 km/h", 61.5, 74.5, "Trenca branques dels arbres; caminar contra el vent és molt difícil.", Color(0xFFF97316)),
        BeaufortLevel(9, "Temporal fort", "75–88 km/h", 74.5, 88.5, "Danys lleus en estructures, rètols, teules i xemeneies.", Color(0xFFEF4444)),
        BeaufortLevel(10, "Temporal molt fort", "89–102 km/h", 88.5, 102.5, "Arbres arrencats i danys estructurals considerables.", Color(0xFFDC2626)),
        BeaufortLevel(11, "Tempesta violenta", "103–117 km/h", 102.5, 117.5, "Danys greus i extensos; fenomen excepcional a terra ferma.", Color(0xFFC026D3)),
        BeaufortLevel(12, "Huracà", "≥ 118 km/h", 117.5, Double.MAX_VALUE, "Destrucció generalitzada de màxima intensitat.", Color(0xFF9333EA)),
    )

    fun beaufortForKmh(kmh: Double): BeaufortLevel =
        beaufortScale.firstOrNull { kmh < it.maxKmh } ?: beaufortScale.last()

    fun formatThousandsInt(value: Int): String {
        val negative = value < 0
        val digits = abs(value).toString()
        val sb = StringBuilder()
        for (i in digits.indices) {
            if (i > 0 && (digits.length - i) % 3 == 0) {
                sb.append('.')
            }
            sb.append(digits[i])
        }
        return if (negative) "−$sb" else sb.toString()
    }

    fun formatSignedElevationDelta(deltaMeters: Int): String {
        val absFormatted = formatThousandsInt(abs(deltaMeters))
        return when {
            deltaMeters > 0 -> "+$absFormatted m"
            deltaMeters < 0 -> "−$absFormatted m"
            else -> "0 m"
        }
    }

    fun formatFullCatalanDate(dateIso: String): String {
        val date = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
        return formatFullCatalanDate(date)
    }

    fun formatFullCatalanDate(date: LocalDate): String {
        val weekday = when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> "dilluns"
            DayOfWeek.TUESDAY -> "dimarts"
            DayOfWeek.WEDNESDAY -> "dimecres"
            DayOfWeek.THURSDAY -> "dijous"
            DayOfWeek.FRIDAY -> "divendres"
            DayOfWeek.SATURDAY -> "dissabte"
            DayOfWeek.SUNDAY -> "diumenge"
        }
        val monthLower = monthNamesFull[date.monthValue - 1].lowercase(catalanLocale)
        val prep = if (date.monthValue in setOf(4, 8, 10)) "d'" else "de "
        return "$weekday, ${date.dayOfMonth} $prep$monthLower de ${date.year}"
    }

    fun formatShortCatalanDate(date: LocalDate): String {
        val monthShort = monthNamesShort[date.monthValue - 1].lowercase(catalanLocale)
        return "${date.dayOfMonth} $monthShort"
    }

    fun formatShortCatalanDate(epochSeconds: Long, timezone: String): String {
        val date = Instant.ofEpochSecond(epochSeconds)
            .atZone(WeatherFormatting.safeZoneId(timezone))
            .toLocalDate()
        return formatShortCatalanDate(date)
    }

    fun formatMonthYearCatalan(year: Int, month1To12: Int): String {
        val name = monthNamesFull[(month1To12 - 1).coerceIn(0, 11)]
        return "$name $year"
    }

    fun moonPhaseCatalanName(phaseType: MoonPhaseType): String = when (phaseType) {
        MoonPhaseType.NEW_MOON -> "Lluna nova"
        MoonPhaseType.WAXING_CRESCENT -> "Lluna creixent"
        MoonPhaseType.FIRST_QUARTER -> "Quart creixent"
        MoonPhaseType.WAXING_GIBBOUS -> "Gibosa creixent"
        MoonPhaseType.FULL_MOON -> "Lluna plena"
        MoonPhaseType.WANING_GIBBOUS -> "Gibosa minvant"
        MoonPhaseType.LAST_QUARTER -> "Quart minvant"
        MoonPhaseType.WANING_CRESCENT -> "Lluna minvant"
    }

    fun compassCardinal16(degrees: Int): String {
        val normalized = ((degrees % 360) + 360) % 360
        val dirs = arrayOf(
            "N", "NNE", "NE", "ENE",
            "E", "ESE", "SE", "SSE",
            "S", "SSO", "SO", "OSO",
            "O", "ONO", "NO", "NNO",
        )
        val idx = (((normalized + 11.25) / 22.5).toInt()) % 16
        return dirs[idx]
    }

    fun formatPollutantLabel(raw: String?): String = when (raw?.trim()?.uppercase()) {
        "PM2.5", "PM2,5" -> "PM2,5"
        "PM10" -> "PM10"
        "O3", "O₃" -> "O₃"
        "NO2", "NO₂" -> "NO₂"
        null, "" -> "PM2,5"
        else -> raw
    }

    fun formatDaylightDuration(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return "$h h $m min"
    }

    fun formatDaylightDelta(deltaSeconds: Long): String {
        if (abs(deltaSeconds) < 30L) return "Mateixa durada que ahir"
        val sign = if (deltaSeconds > 0L) "+" else "−"
        val total = abs(deltaSeconds)
        val mins = total / 60L
        val secs = total % 60L
        return if (mins > 0L && secs > 0L) {
            "$sign$mins min $secs s respecte ahir"
        } else if (mins > 0L) {
            "$sign$mins min respecte ahir"
        } else {
            "$sign$secs s respecte ahir"
        }
    }

    fun hourlyForSelectedDay(
        bundle: WeatherBundle,
        selectedDayIndex: Int,
    ): List<HourlyForecast> {
        val day = bundle.daily.getOrNull(selectedDayIndex)
            ?: return bundle.hourly.take(24)
        return WeatherFormatting.hourlyForDay(bundle.hourly, day, bundle.city.timezone)
    }

    fun aqiForSelectedDay(
        bundle: WeatherBundle,
        selectedDayIndex: Int,
    ): List<HourlyAqiPoint> {
        val all = bundle.airQuality?.hourlyAqi.orEmpty()
        if (all.isEmpty()) return emptyList()
        val day = bundle.daily.getOrNull(selectedDayIndex) ?: return all.take(24)
        val zone = WeatherFormatting.safeZoneId(bundle.city.timezone)
        val targetDate = runCatching { LocalDate.parse(day.dateIso) }.getOrNull() ?: return all.take(24)
        return all.filter {
            Instant.ofEpochSecond(it.epochSeconds).atZone(zone).toLocalDate() == targetDate
        }
    }

    fun initialHourIndexForDay(
        hours: List<HourlyForecast>,
        selectedDayIndex: Int,
        initialHourEpoch: Long?,
    ): Int {
        if (hours.isEmpty()) return 0
        if (initialHourEpoch != null) {
            val match = hours.indexOfFirst { it.epochSeconds == initialHourEpoch }
            if (match >= 0) return match
        }
        if (selectedDayIndex == 0) {
            val nowIdx = hours.indexOfFirst { it.isCurrentHour }
            if (nowIdx >= 0) return nowIdx
        }
        return (hours.size / 2).coerceIn(0, hours.lastIndex)
    }

    fun dewPointComfortLabel(dewPointC: Double): String = when {
        dewPointC < 10.0 -> "Ambient sec"
        dewPointC < 15.0 -> "Confortable"
        dewPointC < 19.0 -> "Lleugerament humit"
        dewPointC < 23.0 -> "Xafogós"
        else -> "Molt xafogós"
    }

    fun visibilityCategory(meters: Double): Pair<String, Color> = when {
        meters >= 20_000.0 -> "Excel·lent" to TempsColors.AccentGreen
        meters >= 12_000.0 -> "Molt bona" to Color(0xFF50CCAA)
        meters >= 6_000.0 -> "Bona" to TempsColors.AccentCyan
        meters >= 2_000.0 -> "Moderada" to TempsColors.AccentGold
        else -> "Boira / Reduïda" to TempsColors.AccentOrange
    }

    fun windUnitLabel(unit: WindUnit): String = when (unit) {
        WindUnit.KMH -> "km/h"
        WindUnit.MS -> "m/s"
        WindUnit.KT -> "kt"
    }

    fun formatDecimal1(v: Double): String = String.format(catalanLocale, "%.1f", v)

    fun formatSignedIntTemp(delta: Double): String {
        val rounded = delta.roundToInt()
        return when {
            rounded > 0 -> "+$rounded°"
            rounded < 0 -> "−${abs(rounded)}°"
            else -> "0°"
        }
    }
}
