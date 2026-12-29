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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherModelSource
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.domain.model.XemaOverrideBlockedReason
import cat.temps.app.domain.model.XemaTelemetry
import cat.temps.app.ui.components.GlassDivider
import cat.temps.app.ui.components.StatusDot
import cat.temps.app.ui.components.WeatherFormatting
import cat.temps.app.ui.icons.TempsMetricIcon
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.theme.TempsColors
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XemaTelemetrySheet(
    bundle: WeatherBundle,
    windUnit: WindUnit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppleSheetBg,
        scrimColor = Color(0xAD000000),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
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
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Centered iOS 18 Header with lone circular close button on the far right
            Box(modifier = Modifier.fillMaxWidth()) {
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
                            painter = painterResource(id = TempsMetricIcon.XEMA_SENSOR.drawableRes),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.xema_sheet_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = TempsColors.TextPrimary,
                        )
                    }
                    val elevSuffix = bundle.locationElevationMeters?.let {
                        " · ${SheetFormatters.formatThousandsInt(it)} m"
                    }.orEmpty()
                    Text(
                        text = "${bundle.city.name}$elevSuffix",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color.White.copy(alpha = 0.56f),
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

            // Section 1: Altitude-Aware XEMA Station Telemetry Card
            val xema = bundle.xemaTelemetry
            if (xema != null) {
                XemaStationCard(
                    xema = xema,
                    fallbackLocationElevationMeters = bundle.locationElevationMeters,
                    timezone = bundle.city.timezone,
                    windUnit = windUnit,
                )
            } else {
                NoXemaStationCard(locationElevationMeters = bundle.locationElevationMeters)
            }

            // Section 2: Multi-Model Consensus Card
            MultiModelConsensusCard(bundle = bundle)
        }
    }
}

@Composable
private fun XemaStationCard(
    xema: XemaTelemetry,
    fallbackLocationElevationMeters: Int?,
    timezone: String,
    windUnit: WindUnit,
) {
    val unitWindLabel = stringResource(WmoWeatherMapper.windUnitLabelRes(windUnit))
    val formattedObsTime = WeatherFormatting.formatTime(xema.observationEpochSeconds, timezone)
    val ageMinutes = max(0L, (Instant.now().epochSecond - xema.observationEpochSeconds) / 60L)
    val obsLabel = if (ageMinutes <= 1L) {
        stringResource(R.string.xema_observed_ago_now, formattedObsTime)
    } else {
        stringResource(R.string.xema_observed_ago_min, ageMinutes.toInt(), formattedObsTime)
    }

    val locationElev = xema.locationElevationMeters ?: fallbackLocationElevationMeters
    val elevDiff = xema.elevationDifferenceMeters ?: locationElev?.let { xema.altitudeMeters - it }
    val isAltitudeMismatch = xema.overrideBlockedReason == XemaOverrideBlockedReason.ALTITUDE_MISMATCH ||
        (elevDiff != null && abs(elevDiff) > 300)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppleSheetCardBg)
            .border(0.5.dp, AppleSheetCardBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Station Title + Code Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = xema.stationName,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = TempsColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${xema.municipality} · ${
                        stringResource(
                            R.string.xema_distance_text_format,
                            WeatherFormatting.formatDecimal1(xema.distanceKm),
                        )
                    }",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextSecondary,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = xema.stationCode,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = TempsColors.TextPrimary,
                )
            }
        }

        // Observation timestamp pill
        InfoBadge(text = "Observació: $obsLabel")

        // 3D Altitude Comparison Strip (User Elevation vs Station Altitude vs Signed Delta)
        AltitudeComparisonBanner(
            locationElevationMeters = locationElev,
            stationAltitudeMeters = xema.altitudeMeters,
            elevationDifferenceMeters = elevDiff,
            isMismatch = isAltitudeMismatch,
        )

        // Clear Catalan Override Status Banner covering all 4 states
        OverrideStatusBanner(
            xema = xema,
            elevationDifferenceMeters = elevDiff,
        )

        GlassDivider()

        Text(
            text = stringResource(R.string.xema_vs_model_title).uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
            ),
            color = Color.White.copy(alpha = 0.65f),
        )

        // Side-by-side comparison table header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.xema_col_metric),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.weight(1.3f),
            )
            Text(
                text = stringResource(R.string.xema_col_xema),
                style = MaterialTheme.typography.labelSmall,
                color = TempsColors.AccentCyan,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.9f),
            )
            Text(
                text = stringResource(R.string.xema_col_model),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f),
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.9f),
            )
            Text(
                text = stringResource(R.string.xema_col_delta),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.8f),
            )
        }

        GlassDivider()

        ComparisonRow(
            label = stringResource(R.string.xema_metric_temp),
            xemaValue = xema.xemaTemp?.let { "${WeatherFormatting.formatDecimal1(it)}°" } ?: "–",
            modelValue = xema.modelComparisonTemp?.let { "${WeatherFormatting.formatDecimal1(it)}°" } ?: "–",
            deltaValue = if (xema.xemaTemp != null && xema.modelComparisonTemp != null) {
                WeatherFormatting.formatSignedDecimal1(xema.xemaTemp - xema.modelComparisonTemp, "°")
            } else {
                "–"
            },
        )

        ComparisonRow(
            label = stringResource(R.string.xema_metric_humidity),
            xemaValue = xema.xemaHumidity?.let { "$it%" } ?: "–",
            modelValue = xema.modelComparisonHumidity?.let { "$it%" } ?: "–",
            deltaValue = if (xema.xemaHumidity != null && xema.modelComparisonHumidity != null) {
                WeatherFormatting.formatSignedInt(xema.xemaHumidity - xema.modelComparisonHumidity, "%")
            } else {
                "–"
            },
        )

        ComparisonRow(
            label = stringResource(R.string.xema_metric_gusts),
            xemaValue = xema.xemaWindGustsKmh?.let {
                WeatherFormatting.formatWindWithUnit(it, windUnit, unitWindLabel)
            } ?: "–",
            modelValue = xema.modelComparisonGustsKmh?.let {
                WeatherFormatting.formatWindWithUnit(it, windUnit, unitWindLabel)
            } ?: "–",
            deltaValue = if (xema.xemaWindGustsKmh != null && xema.modelComparisonGustsKmh != null) {
                val d = windUnit.convertFromKmh(xema.xemaWindGustsKmh - xema.modelComparisonGustsKmh)
                WeatherFormatting.formatSignedDecimal1(d)
            } else {
                "–"
            },
        )

        if (xema.xemaWindSpeedKmh != null) {
            val dirText = xema.xemaWindDirectionDeg?.let {
                " (${stringResource(WmoWeatherMapper.compassDirectionRes(it))})"
            }.orEmpty()
            ComparisonRow(
                label = stringResource(R.string.xema_metric_wind),
                xemaValue = WeatherFormatting.formatWindWithUnit(
                    xema.xemaWindSpeedKmh,
                    windUnit,
                    unitWindLabel,
                ) + dirText,
                modelValue = "–",
                deltaValue = "–",
            )
        }
    }
}

@Composable
private fun AltitudeComparisonBanner(
    locationElevationMeters: Int?,
    stationAltitudeMeters: Int,
    elevationDifferenceMeters: Int?,
    isMismatch: Boolean,
) {
    val deltaColor = when {
        elevationDifferenceMeters == null -> TempsColors.TextSecondary
        isMismatch -> TempsColors.AccentOrange
        else -> TempsColors.AccentGreen
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .border(
                width = 0.5.dp,
                color = if (isMismatch) TempsColors.AccentOrange.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.07f),
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AltitudeMetricColumn(
            label = "La teva cota",
            value = locationElevationMeters?.let { "${SheetFormatters.formatThousandsInt(it)} m" } ?: "–",
            valueColor = TempsColors.TextPrimary,
            modifier = Modifier.weight(1f),
            alignment = Alignment.Start,
        )
        AltitudeMetricColumn(
            label = "Estació XEMA",
            value = "${SheetFormatters.formatThousandsInt(stationAltitudeMeters)} m",
            valueColor = TempsColors.AccentCyan,
            modifier = Modifier.weight(1f),
            alignment = Alignment.CenterHorizontally,
        )
        AltitudeMetricColumn(
            label = "Diferència",
            value = elevationDifferenceMeters?.let { "Δ ${SheetFormatters.formatSignedElevationDelta(it)}" } ?: "–",
            valueColor = deltaColor,
            modifier = Modifier.weight(1f),
            alignment = Alignment.End,
        )
    }
}

@Composable
private fun AltitudeMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    alignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color.White.copy(alpha = 0.56f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
        )
    }
}

@Composable
private fun OverrideStatusBanner(
    xema: XemaTelemetry,
    elevationDifferenceMeters: Int?,
) {
    val (accentColor, title, description) = when {
        xema.isActiveOverride -> Triple(
            TempsColors.AccentGreen,
            "Sensor XEMA aplicat a les dades actuals",
            "Estació compatible en distància (≤ 15 km), altitud (|Δ| ≤ 300 m) i frescor (≤ 90 min). La pressió es manté normalitzada a nivell del mar (QNH).",
        )
        xema.overrideBlockedReason == XemaOverrideBlockedReason.ALTITUDE_MISMATCH -> {
            val deltaLabel = elevationDifferenceMeters?.let {
                " (Δ ${SheetFormatters.formatSignedElevationDelta(it)} > 300 m)"
            }.orEmpty()
            Triple(
                TempsColors.AccentOrange,
                "Estació d'alta muntanya / cota diferent$deltaLabel",
                "Es manté AROME HD per a la teva altitud; lectura XEMA només informativa per evitar biaixos tèrmics per diferència de cota.",
            )
        }
        xema.overrideBlockedReason == XemaOverrideBlockedReason.STALE_READING -> Triple(
            TempsColors.AccentGold,
            "Darrera lectura de fa > 90 min — es manté el model",
            "La lectura del sensor supera el llindar de frescor i no substitueix les condicions actuals.",
        )
        xema.overrideBlockedReason == XemaOverrideBlockedReason.DISABLED_BY_USER -> Triple(
            TempsColors.AccentGold,
            "Correcció XEMA desactivada als ajustaments",
            "Pots reactivar la substitució local amb estacions del Meteocat des del menú d'opcions.",
        )
        else -> Triple(
            TempsColors.AccentGold,
            "Lectura XEMA només informativa",
            "Es manté la fusió multimodel per a les dades actuals.",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accentColor.copy(alpha = 0.11f))
            .border(0.5.dp, accentColor.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color = accentColor)
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = accentColor,
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp),
            color = TempsColors.TextSecondary,
        )
    }
}

@Composable
private fun ComparisonRow(
    label: String,
    xemaValue: String,
    modelValue: String,
    deltaValue: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = TempsColors.TextPrimary,
            modifier = Modifier.weight(1.3f),
        )
        Text(
            text = xemaValue,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.AccentCyan,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.9f),
        )
        Text(
            text = modelValue,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.9f),
        )
        Text(
            text = deltaValue,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = when {
                deltaValue.startsWith("+") -> TempsColors.AccentOrange
                deltaValue.startsWith("-") || deltaValue.startsWith("−") -> TempsColors.AccentCyan
                else -> Color.White.copy(alpha = 0.55f)
            },
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.8f),
        )
    }
}

@Composable
private fun NoXemaStationCard(
    locationElevationMeters: Int?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppleSheetCardBg)
            .border(0.5.dp, AppleSheetCardBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.xema_no_station_title),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = TempsColors.TextPrimary,
        )
        if (locationElevationMeters != null) {
            InfoBadge(text = "Altitud de la ubicació: ${SheetFormatters.formatThousandsInt(locationElevationMeters)} m")
        }
        Text(
            text = stringResource(R.string.xema_no_station_desc),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
            color = TempsColors.TextSecondary,
        )
    }
}

@Composable
private fun MultiModelConsensusCard(
    bundle: WeatherBundle,
) {
    val next24h = remember(bundle.hourly) {
        val nowIdx = bundle.hourly.indexOfFirst { it.isCurrentHour }.coerceAtLeast(0)
        bundle.hourly.drop(nowIdx).take(24)
    }
    val maxTempRange = remember(next24h) {
        next24h.maxOfOrNull { it.modelBreakdown.tempMaxSpread - it.modelBreakdown.tempMinSpread } ?: 0.0
    }
    val maxPrecipRange = remember(next24h) {
        next24h.maxOfOrNull { it.modelBreakdown.precipMaxSpread - it.modelBreakdown.precipMinSpread } ?: 0.0
    }
    val contributingSources = remember(bundle.hourly) {
        buildList {
            if (bundle.hourly.any { it.modelBreakdown.aromeTemp != null }) add(WeatherModelSource.AROME_HD)
            if (bundle.hourly.any { it.modelBreakdown.ecmwfTemp != null }) add(WeatherModelSource.ECMWF_IFS)
            if (bundle.hourly.any { it.modelBreakdown.iconTemp != null }) add(WeatherModelSource.ICON_EU)
        }
    }
    val confidenceColor = WeatherFormatting.confidenceColor(bundle.confidence)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppleSheetCardBg)
            .border(0.5.dp, AppleSheetCardBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.model_fusion_title),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextPrimary,
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(confidenceColor.copy(alpha = 0.18f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(color = confidenceColor)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(WmoWeatherMapper.confidenceLabelRes(bundle.confidence)),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = confidenceColor,
                )
            }
        }

        if (bundle.activeModelSummary.isNotBlank()) {
            Text(
                text = "${stringResource(R.string.model_chain_title)}: ${bundle.activeModelSummary}",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = TempsColors.TextPrimary,
            )
        }

        Text(
            text = stringResource(R.string.model_handoff_note),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = TempsColors.TextSecondary,
        )

        if (contributingSources.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                contributingSources.forEach { src ->
                    val color = WeatherFormatting.modelSourceColor(src)
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.07f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.11f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(color = color)
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(WeatherFormatting.modelSourceLabelRes(src)),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = TempsColors.TextPrimary,
                        )
                    }
                }
            }
        }

        GlassDivider()

        Text(
            text = stringResource(R.string.model_dispersion_24h).uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
            ),
            color = Color.White.copy(alpha = 0.65f),
        )

        Text(
            text = stringResource(
                R.string.model_dispersion_temp_range,
                "${WeatherFormatting.formatDecimal1(maxTempRange)}°",
            ),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )
        Text(
            text = stringResource(
                R.string.model_dispersion_precip_range,
                WeatherFormatting.formatPrecipMm(maxPrecipRange),
            ),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )
    }
}

@Composable
private fun InfoBadge(text: String) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextSecondary,
        )
    }
}
