package cat.temps.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.MoonData
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.icons.TempsMetricIcon
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.shaders.RealisticMoonView
import cat.temps.app.ui.theme.TempsColors
import java.time.Instant
import kotlin.math.cos
import kotlin.math.sin

/**
 * 1:1 Apple Weather iOS 18 Full-Width Moon Card.
 * Left column: stacked rows (Il·luminació, next Moonset/Moonrise, Pròxima lluna plena).
 * Right column: astronomically accurate realistic Compose Canvas lunar disk.
 */
@Composable
fun MoonFullWidthBentoCard(
    moonData: MoonData?,
    timezone: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val headerTitle = if (moonData != null) {
        stringResource(WeatherFormatting.moonPhaseNameRes(moonData.phaseType))
    } else {
        stringResource(R.string.card_moon)
    }

    val now = Instant.now().epochSecond
    val (nextEventLabel, nextEventTime) = if (moonData != null) {
        val rise = moonData.moonriseEpochSeconds
        val set = moonData.moonsetEpochSeconds
        when {
            set != null && set >= now && (rise == null || rise < now || set <= rise) ->
                stringResource(R.string.moon_set) to WeatherFormatting.formatTime(set, timezone)
            rise != null && rise >= now ->
                stringResource(R.string.moon_rise) to WeatherFormatting.formatTime(rise, timezone)
            set != null ->
                stringResource(R.string.moon_set) to WeatherFormatting.formatTime(set, timezone)
            rise != null ->
                stringResource(R.string.moon_rise) to WeatherFormatting.formatTime(rise, timezone)
            else ->
                stringResource(R.string.moon_set) to "--:--"
        }
    } else {
        stringResource(R.string.moon_set) to "--:--"
    }

    val nextFullMoonText = when (val days = moonData?.daysUntilFullMoon) {
        null -> "–"
        0 -> stringResource(R.string.moon_today)
        1 -> stringResource(R.string.moon_tomorrow)
        else -> stringResource(R.string.moon_days_until, days)
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = headerTitle,
            vectorIcon = Icons.Rounded.NightsStay,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Left telemetry rows with subtle Apple hairline dividers
            Column(
                modifier = Modifier.weight(1.38f),
            ) {
                BentoMetricKeyValueRow(
                    label = stringResource(R.string.moon_illumination),
                    value = moonData?.let { "${it.illuminationPercent}%" } ?: "–",
                )
                GlassDivider(modifier = Modifier.padding(vertical = 8.dp))
                BentoMetricKeyValueRow(
                    label = nextEventLabel,
                    value = nextEventTime,
                )
                GlassDivider(modifier = Modifier.padding(vertical = 8.dp))
                BentoMetricKeyValueRow(
                    label = stringResource(R.string.moon_next_full),
                    value = nextFullMoonText,
                )
            }

            // Right photographic 3D lunar sphere blended into the active sky color
            val palette = LocalGlassPalette.current
            val skyBlend = 0.18f + palette.skyDaylightFactor * 0.64f
            Box(
                modifier = Modifier.weight(0.88f),
                contentAlignment = Alignment.Center,
            ) {
                RealisticMoonView(
                    phaseFraction = moonData?.phaseFraction ?: 0.5,
                    modifier = Modifier.size(104.dp),
                    showAtmosphericGlow = true,
                    skyTintColor = palette.skyMidColor,
                    skyBlendStrength = skyBlend,
                    oscillate = false,
                )
            }
        }
    }
}

/**
 * 1:1 Apple Weather iOS 18 Redesigned Full-Width Wind Card.
 * Left column: stacked rows (Vent, Ratxes, Direcció) with hairline dividers.
 * Right column: 72-tick circular compass dial (N/E/S/O) with wind arrow and centered speed readout.
 */
@Composable
fun WindFullWidthBentoCard(
    windSpeedKmh: Double,
    windGustsKmh: Double,
    windDirectionDegrees: Int,
    windUnit: WindUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unitLabel = stringResource(WmoWeatherMapper.windUnitLabelRes(windUnit))
    val speedFormatted = WeatherFormatting.formatWindWithUnit(windSpeedKmh, windUnit, unitLabel)
    val gustsFormatted = WeatherFormatting.formatWindWithUnit(windGustsKmh, windUnit, unitLabel)
    val cardinal = stringResource(WeatherFormatting.compassDirection16Res(windDirectionDegrees))
    val normalizedDeg = ((windDirectionDegrees % 360) + 360) % 360
    val directionFormatted = stringResource(R.string.wind_direction_format, normalizedDeg, cardinal)

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_wind),
            metricIcon = TempsMetricIcon.WIND,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Left telemetry rows
            Column(
                modifier = Modifier.weight(1.30f),
            ) {
                BentoMetricKeyValueRow(
                    label = stringResource(R.string.wind_row_speed),
                    value = speedFormatted,
                )
                GlassDivider(modifier = Modifier.padding(vertical = 8.dp))
                BentoMetricKeyValueRow(
                    label = stringResource(R.string.wind_row_gusts),
                    value = gustsFormatted,
                )
                GlassDivider(modifier = Modifier.padding(vertical = 8.dp))
                BentoMetricKeyValueRow(
                    label = stringResource(R.string.wind_row_direction),
                    value = directionFormatted,
                )
            }

            // Right circular iOS 18 compass dial
            Box(
                modifier = Modifier.weight(0.95f),
                contentAlignment = Alignment.Center,
            ) {
                AppleWindCompassDial(
                    windSpeedKmh = windSpeedKmh,
                    windDirectionDegrees = normalizedDeg,
                    windUnit = windUnit,
                    unitLabel = unitLabel,
                    size = 112.dp,
                )
            }
        }
    }
}

@Composable
private fun AppleWindCompassDial(
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    windUnit: WindUnit,
    unitLabel: String,
    size: Dp,
) {
    val speedValue = WeatherFormatting.formatWindSpeedValue(windSpeedKmh, windUnit)
    val compassN = stringResource(R.string.compass_n)
    val compassE = stringResource(R.string.compass_e)
    val compassS = stringResource(R.string.compass_s)
    val compassO = stringResource(R.string.compass_w)

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val outerR = this.size.minDimension / 2f - 2.dp.toPx()

            // 72 fine perimeter ticks (every 5 degrees)
            for (deg in 0 until 360 step 5) {
                val rad = Math.toRadians((deg - 90).toDouble())
                val isCardinal = deg % 90 == 0
                val isMajor = deg % 30 == 0
                val tickLen = when {
                    isCardinal -> 6.5.dp.toPx()
                    isMajor -> 5.dp.toPx()
                    else -> 3.5.dp.toPx()
                }
                val tickAlpha = when {
                    isCardinal -> 0.78f
                    isMajor -> 0.36f
                    else -> 0.20f
                }
                val innerR = outerR - tickLen
                drawLine(
                    color = Color.White.copy(alpha = tickAlpha),
                    start = Offset(
                        center.x + cos(rad).toFloat() * innerR,
                        center.y + sin(rad).toFloat() * innerR,
                    ),
                    end = Offset(
                        center.x + cos(rad).toFloat() * outerR,
                        center.y + sin(rad).toFloat() * outerR,
                    ),
                    strokeWidth = if (isCardinal) 1.5.dp.toPx() else 0.85.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Small North indicator triangle above N
            val northTriTopY = center.y - outerR + 0.5.dp.toPx()
            val northTri = Path().apply {
                moveTo(center.x, northTriTopY)
                lineTo(center.x - 3.dp.toPx(), northTriTopY + 4.5.dp.toPx())
                lineTo(center.x + 3.dp.toPx(), northTriTopY + 4.5.dp.toPx())
                close()
            }
            drawPath(path = northTri, color = Color.White.copy(alpha = 0.85f))

            // Directional wind arrow: tail ring at upwind rim, sharp arrowhead at downwind rim
            val downwindDeg = (windDirectionDegrees + 180f) % 360f
            rotate(degrees = downwindDeg, pivot = center) {
                val tipY = center.y - outerR + 1.5.dp.toPx()
                val tailY = center.y + outerR - 4.dp.toPx()

                // Subtle shaft passing behind the center disk
                drawLine(
                    color = Color.White.copy(alpha = 0.65f),
                    start = Offset(center.x, tailY - 2.5.dp.toPx()),
                    end = Offset(center.x, tipY + 6.5.dp.toPx()),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )

                // Upwind open circle tail
                drawCircle(
                    color = Color(0xFF0A162D),
                    radius = 2.6.dp.toPx(),
                    center = Offset(center.x, tailY),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = 2.6.dp.toPx(),
                    center = Offset(center.x, tailY),
                    style = Stroke(width = 1.5.dp.toPx()),
                )

                // Downwind crisp arrowhead
                val headPath = Path().apply {
                    moveTo(center.x, tipY)
                    lineTo(center.x - 4.2.dp.toPx(), tipY + 7.5.dp.toPx())
                    lineTo(center.x + 4.2.dp.toPx(), tipY + 7.5.dp.toPx())
                    close()
                }
                drawPath(path = headPath, color = Color.White)
            }

            // Center translucent dark disk framing speed readout cleanly over the shaft
            drawCircle(
                color = Color(0xFF0A1426).copy(alpha = 0.56f),
                radius = outerR * 0.50f,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = outerR * 0.50f,
                center = center,
                style = Stroke(width = 0.5.dp.toPx()),
            )
        }

        // Cardinal letters N / E / S / O nested cleanly inside the ring
        Text(
            text = compassN,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White.copy(alpha = 0.86f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 11.dp),
        )
        Text(
            text = compassS,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White.copy(alpha = 0.62f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp),
        )
        Text(
            text = compassE,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White.copy(alpha = 0.62f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 11.dp),
        )
        Text(
            text = compassO,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White.copy(alpha = 0.62f),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 11.dp),
        )

        // Centered bold speed + unit
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = speedValue,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.TextPrimary,
                maxLines = 1,
            )
            Text(
                text = unitLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = 0.74f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BentoMetricKeyValueRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextSecondary,
            maxLines = 1,
        )
    }
}
