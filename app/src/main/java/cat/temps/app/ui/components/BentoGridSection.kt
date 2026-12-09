package cat.temps.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.AirQualityData
import cat.temps.app.domain.model.ClimateAverages
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.RadarTimeline
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.icons.TempsMetricIcon
import cat.temps.app.ui.radar.MiniRadarPreview
import cat.temps.app.ui.sheets.AppleDetailSheet
import cat.temps.app.ui.theme.TempsColors
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Exact 1:1 Apple Weather iOS 18 Bento Section following Hero, Hourly, and 10-Day cards:
 * 4. Mapa de precipitació / Radar (Full-width)
 * 5. Qualitat de l'aire (Full-width)
 * 6. Lluna (Full-width)
 * 7. Vent (Full-width)
 * 8. Row 1 (2-col): Sortida / Posta de sol | Índex UV
 * 9. Row 2 (2-col): Sensació | Mitjanes
 * 10. Row 3 (2-col): Precipitació | Visibilitat
 * 11. Row 4 (2-col): Humitat | Pressió
 */
@Composable
fun BentoGridSection(
    bundle: WeatherBundle,
    windUnit: WindUnit,
    radarTimeline: RadarTimeline?,
    onOpenRadar: () -> Unit,
    onOpenSheet: (AppleDetailSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = bundle.current
    val today = bundle.daily.firstOrNull()
    val upcoming24h = remember(bundle.hourly) {
        WeatherFormatting.upcomingHours(bundle.hourly, count = 24)
    }
    val next24hPrecipMm = remember(upcoming24h) { upcoming24h.sumOf { it.precipMm } }
    val nextHourPrecipMm = upcoming24h.firstOrNull()?.precipMm ?: current.precipLastHourMm
    val last24hPrecipMm = bundle.precipLast24hMm ?: current.precipLastHourMm

    val sunriseEpoch = bundle.solarTwilight?.sunriseEpochSeconds?.takeIf { it > 0L }
        ?: current.sunriseEpochSeconds
    val sunsetEpoch = bundle.solarTwilight?.sunsetEpochSeconds?.takeIf { it > 0L }
        ?: current.sunsetEpochSeconds

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // #4 — Full-Width Radar / Precipitation Map Card
        RadarPreviewBentoCard(
            latitude = bundle.city.latitude,
            longitude = bundle.city.longitude,
            radarTimeline = radarTimeline,
            nextHourPrecipMm = nextHourPrecipMm,
            precip24hMm = next24hPrecipMm,
            onClick = onOpenRadar,
        )

        // #5 — Full-Width Air Quality Card
        AirQualityBentoCard(
            airQuality = bundle.airQuality,
            onClick = { onOpenSheet(AppleDetailSheet.AIR_QUALITY) },
        )

        // #6 — Full-Width Moon Card (1:1 iOS 18)
        MoonFullWidthBentoCard(
            moonData = bundle.moonData,
            timezone = bundle.city.timezone,
            onClick = { onOpenSheet(AppleDetailSheet.MOON) },
        )

        // #7 — Full-Width Wind Card (1:1 iOS 18)
        WindFullWidthBentoCard(
            windSpeedKmh = current.windSpeedKmh,
            windGustsKmh = current.windGustsKmh,
            windDirectionDegrees = current.windDirectionDegrees,
            windUnit = windUnit,
            onClick = { onOpenSheet(AppleDetailSheet.WIND) },
        )

        // #8 — 2-Column Bento Row 1: Sortida / Posta de sol | Índex UV
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SunCycleBentoCard(
                sunriseEpochSeconds = sunriseEpoch,
                sunsetEpochSeconds = sunsetEpoch,
                timezone = bundle.city.timezone,
                onClick = { onOpenSheet(AppleDetailSheet.SUN) },
                modifier = Modifier
                    .weight(1f)
                    .height(176.dp),
            )
            UvIndexBentoCard(
                currentUv = current.uvIndex,
                upcoming24h = upcoming24h,
                timezone = bundle.city.timezone,
                onClick = { onOpenSheet(AppleDetailSheet.UV_INDEX) },
                modifier = Modifier
                    .weight(1f)
                    .height(176.dp),
            )
        }

        // #9 — 2-Column Bento Row 2: Sensació | Mitjanes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FeelsLikeBentoCard(
                actualTemp = current.temperature,
                apparentTemp = current.apparentTemperature,
                windSpeedKmh = current.windSpeedKmh,
                humidityPercent = current.humidityPercent,
                onClick = { onOpenSheet(AppleDetailSheet.FEELS_LIKE) },
                modifier = Modifier
                    .weight(1f)
                    .height(174.dp),
            )
            AveragesBentoCard(
                climateAverages = bundle.climateAverages,
                todayMaxTemp = today?.tempMax ?: current.temperature,
                onClick = { onOpenSheet(AppleDetailSheet.AVERAGES) },
                modifier = Modifier
                    .weight(1f)
                    .height(174.dp),
            )
        }

        // #10 — 2-Column Bento Row 3: Precipitació | Visibilitat
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PrecipitationBentoCard(
                precipLast24hMm = last24hPrecipMm,
                precipNext24hMm = next24hPrecipMm,
                onClick = { onOpenSheet(AppleDetailSheet.PRECIPITATION) },
                modifier = Modifier
                    .weight(1f)
                    .height(172.dp),
            )
            VisibilityBentoCard(
                visibilityMeters = current.visibilityMeters,
                onClick = { onOpenSheet(AppleDetailSheet.VISIBILITY) },
                modifier = Modifier
                    .weight(1f)
                    .height(172.dp),
            )
        }

        // #11 — 2-Column Bento Row 4: Humitat | Pressió
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HumidityBentoCard(
                humidityPercent = current.humidityPercent,
                dewPoint = current.dewPoint,
                onClick = { onOpenSheet(AppleDetailSheet.HUMIDITY) },
                modifier = Modifier
                    .weight(1f)
                    .height(176.dp),
            )
            PressureBentoCard(
                pressureHpa = current.pressureHpa,
                trend = current.pressureTrend,
                onClick = { onOpenSheet(AppleDetailSheet.PRESSURE) },
                modifier = Modifier
                    .weight(1f)
                    .height(176.dp),
            )
        }
    }
}

@Composable
private fun RadarPreviewBentoCard(
    latitude: Double,
    longitude: Double,
    radarTimeline: RadarTimeline?,
    nextHourPrecipMm: Double,
    precip24hMm: Double,
    onClick: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_radar_map),
            metricIcon = TempsMetricIcon.PRECIP,
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.radar_expand),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color.White.copy(alpha = 0.56f),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.56f),
                        modifier = Modifier.size(11.dp),
                    )
                }
            },
        )

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(192.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    width = 0.5.dp,
                    color = Color.White.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(12.dp),
                ),
        ) {
            MiniRadarPreview(
                latitude = latitude,
                longitude = longitude,
                radarTimeline = radarTimeline,
                modifier = Modifier.fillMaxSize(),
            )

            // Bottom subtle gradient overlay with real precipitation summary
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xC208101E),
                            )
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (nextHourPrecipMm >= 0.1) {
                        stringResource(
                            R.string.precip_next_hour_rain,
                            WeatherFormatting.formatPrecipMm(nextHourPrecipMm),
                        )
                    } else {
                        stringResource(R.string.precip_next_hour_none)
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = TempsColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFF0A1424).copy(alpha = 0.72f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.radar_24h_badge,
                            WeatherFormatting.formatPrecipMm(precip24hMm),
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun AirQualityBentoCard(
    airQuality: AirQualityData?,
    onClick: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_air_quality),
            metricIcon = TempsMetricIcon.AQI,
            trailing = {
                Text(
                    text = stringResource(R.string.aqi_european_index),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = Color.White.copy(alpha = 0.58f),
                )
            },
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (airQuality == null) {
            Text(
                text = stringResource(R.string.aqi_no_data),
                style = MaterialTheme.typography.bodyMedium,
                color = TempsColors.TextSecondary,
            )
            return@GlassCard
        }

        val eaqi = airQuality.europeanAqi
        val categoryRes = WeatherFormatting.aqiCategoryRes(eaqi)
        val fraction = (eaqi / 120f).coerceIn(0f, 1f)
        val baseDescription = stringResource(WeatherFormatting.aqiDescriptionRes(eaqi))
        val description = if (!airQuality.primaryPollutant.isNullOrBlank()) {
            stringResource(
                R.string.aqi_primary_pollutant_format,
                baseDescription,
                airQuality.primaryPollutant,
            )
        } else {
            baseDescription
        }

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "$eaqi –",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.TextPrimary,
            )
            Text(
                text = stringResource(categoryRes),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                lineHeight = 17.sp,
            ),
            color = TempsColors.TextPrimary.copy(alpha = 0.82f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(10.dp))

        SpectralIndicatorBar(
            fraction = fraction,
            colors = listOf(
                Color(0xFF50F0E6),
                Color(0xFF50CCAA),
                Color(0xFFF0E641),
                Color(0xFFFF5050),
                Color(0xFF960032),
                Color(0xFF7D2181),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        )

        Spacer(modifier = Modifier.height(10.dp))
        GlassDivider()
        Spacer(modifier = Modifier.height(9.dp))

        // Clean Apple typographic pollutant row separated by whisper-thin hairlines (no boxed sub-cards)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PollutantMetricColumn(
                label = stringResource(R.string.pollutant_pm25),
                value = airQuality.pm25,
                modifier = Modifier.weight(1f),
            )
            PollutantVerticalHairline()
            PollutantMetricColumn(
                label = stringResource(R.string.pollutant_pm10),
                value = airQuality.pm10,
                modifier = Modifier.weight(1f),
            )
            PollutantVerticalHairline()
            PollutantMetricColumn(
                label = stringResource(R.string.pollutant_o3),
                value = airQuality.ozone,
                modifier = Modifier.weight(1f),
            )
            PollutantVerticalHairline()
            PollutantMetricColumn(
                label = stringResource(R.string.pollutant_no2),
                value = airQuality.nitrogenDioxide,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PollutantVerticalHairline() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .height(28.dp)
            .background(Color.White.copy(alpha = 0.10f)),
    )
}

@Composable
private fun PollutantMetricColumn(
    label: String,
    value: Double?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = 0.56f),
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value?.let { WeatherFormatting.formatDecimal1(it) } ?: "–",
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
        )
        Text(
            text = stringResource(R.string.unit_ugm3),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = Color.White.copy(alpha = 0.44f),
            maxLines = 1,
        )
    }
}

@Composable
private fun SunCycleBentoCard(
    sunriseEpochSeconds: Long,
    sunsetEpochSeconds: Long,
    timezone: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = Instant.now().epochSecond
    val isDaylight = sunriseEpochSeconds > 0L && sunsetEpochSeconds > sunriseEpochSeconds &&
        now in sunriseEpochSeconds..sunsetEpochSeconds

    val primaryTitle = if (isDaylight) {
        stringResource(R.string.sunset)
    } else {
        stringResource(R.string.sunrise)
    }
    val primaryTime = if (isDaylight) {
        WeatherFormatting.formatTime(sunsetEpochSeconds, timezone)
    } else {
        WeatherFormatting.formatTime(sunriseEpochSeconds, timezone)
    }
    val secondaryText = if (isDaylight) {
        stringResource(R.string.sun_next_sunrise, WeatherFormatting.formatTime(sunriseEpochSeconds, timezone))
    } else {
        stringResource(R.string.sun_next_sunset, WeatherFormatting.formatTime(sunsetEpochSeconds, timezone))
    }

    // Normalized solar cycle position in [0..1] across 24h centered on solar noon
    val dayFraction = remember(now, sunriseEpochSeconds, sunsetEpochSeconds) {
        if (sunriseEpochSeconds <= 0L || sunsetEpochSeconds <= sunriseEpochSeconds) {
            0.5f
        } else {
            val dayLength = (sunsetEpochSeconds - sunriseEpochSeconds).toFloat().coerceAtLeast(1f)
            val nightLength = (86_400f - dayLength).coerceAtLeast(1f)
            when {
                now in sunriseEpochSeconds..sunsetEpochSeconds -> {
                    0.25f + 0.50f * ((now - sunriseEpochSeconds) / dayLength)
                }
                now < sunriseEpochSeconds -> {
                    val beforeSunrise = (sunriseEpochSeconds - now).toFloat().coerceAtMost(nightLength / 2f)
                    (0.25f - 0.25f * (beforeSunrise / (nightLength / 2f))).coerceIn(0.02f, 0.25f)
                }
                else -> {
                    val afterSunset = (now - sunsetEpochSeconds).toFloat().coerceAtMost(nightLength / 2f)
                    (0.75f + 0.25f * (afterSunset / (nightLength / 2f))).coerceIn(0.75f, 0.98f)
                }
            }
        }
    }

    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = primaryTitle,
            metricIcon = TempsMetricIcon.SUN,
        )
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = primaryTime,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 30.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            val w = size.width
            val h = size.height
            val horizonY = h * 0.58f
            val amp = h * 0.38f

            drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(0f, horizonY),
                end = Offset(w, horizonY),
                strokeWidth = 1.dp.toPx(),
            )

            val steps = 60
            val abovePath = Path()
            val belowLeftPath = Path()
            val belowRightPath = Path()
            val aboveFill = Path()

            var aboveStarted = false
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = t * w
                val phase = (t - 0.25f) * 2f * PI.toFloat()
                val y = horizonY - sin(phase) * amp

                if (t < 0.25f) {
                    if (i == 0) belowLeftPath.moveTo(x, y) else belowLeftPath.lineTo(x, y)
                } else if (t <= 0.75f) {
                    if (!aboveStarted) {
                        belowLeftPath.lineTo(x, horizonY)
                        abovePath.moveTo(x, horizonY)
                        aboveFill.moveTo(x, horizonY)
                        aboveStarted = true
                    }
                    abovePath.lineTo(x, y)
                    aboveFill.lineTo(x, y)
                } else {
                    if (belowRightPath.isEmpty) {
                        abovePath.lineTo(w * 0.75f, horizonY)
                        aboveFill.lineTo(w * 0.75f, horizonY)
                        aboveFill.close()
                        belowRightPath.moveTo(w * 0.75f, horizonY)
                    }
                    belowRightPath.lineTo(x, y)
                }
            }

            drawPath(
                path = aboveFill,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        TempsColors.AccentGold.copy(alpha = 0.24f),
                        Color.Transparent,
                    ),
                    startY = horizonY - amp,
                    endY = horizonY,
                ),
            )

            drawPath(
                path = belowLeftPath,
                color = Color.White.copy(alpha = 0.24f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )
            drawPath(
                path = belowRightPath,
                color = Color.White.copy(alpha = 0.24f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )

            drawPath(
                path = abovePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFFFF9F0A),
                        Color(0xFFFFD60A),
                        Color(0xFFFF9F0A),
                    ),
                    startX = w * 0.25f,
                    endX = w * 0.75f,
                ),
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
            )

            val sunX = dayFraction * w
            val sunY = horizonY - sin((dayFraction - 0.25f) * 2f * PI.toFloat()) * amp
            val sunPos = Offset(sunX, sunY)

            drawCircle(
                color = if (isDaylight) {
                    TempsColors.AccentGold.copy(alpha = 0.36f)
                } else {
                    TempsColors.AccentCyan.copy(alpha = 0.28f)
                },
                radius = 7.dp.toPx(),
                center = sunPos,
            )
            drawCircle(
                color = if (isDaylight) Color.White else TempsColors.TextSecondary,
                radius = 3.5.dp.toPx(),
                center = sunPos,
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = secondaryText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UvIndexBentoCard(
    currentUv: Double,
    upcoming24h: List<HourlyForecast>,
    timezone: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val peakHour = remember(upcoming24h) { upcoming24h.maxByOrNull { it.uvIndex } }
    val uvFraction = (currentUv / 11.0).toFloat().coerceIn(0f, 1f)

    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_uv_index),
            metricIcon = TempsMetricIcon.UV,
        )
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = currentUv.roundToInt().toString(),
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 32.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )
        Text(
            text = stringResource(WeatherFormatting.uvCategoryRes(currentUv)),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = TempsColors.TextPrimary,
        )

        Spacer(modifier = Modifier.height(10.dp))

        SpectralIndicatorBar(
            fraction = uvFraction,
            colors = listOf(
                Color(0xFF34C759),
                Color(0xFFFFD60A),
                Color(0xFFFF9500),
                Color(0xFFFF3B30),
                Color(0xFFAF52DE),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        )

        Spacer(modifier = Modifier.weight(1f))

        val footerText = if (peakHour != null && peakHour.uvIndex >= 3.0) {
            stringResource(
                R.string.uv_peak_at,
                WeatherFormatting.formatTime(peakHour.epochSeconds, timezone),
            )
        } else {
            stringResource(WeatherFormatting.uvAdviceRes(currentUv))
        }
        Text(
            text = footerText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                lineHeight = 15.5.sp,
            ),
            color = TempsColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FeelsLikeBentoCard(
    actualTemp: Double,
    apparentTemp: Double,
    windSpeedKmh: Double,
    humidityPercent: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_feels_like),
            metricIcon = TempsMetricIcon.FEELS_LIKE,
        )
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = WeatherFormatting.formatTemperature(apparentTemp),
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 34.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )

        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.feels_like_actual_format, actualTemp.roundToInt()),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White.copy(alpha = 0.72f),
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = stringResource(
                WeatherFormatting.feelsLikeSummaryV2Res(
                    actualTemp = actualTemp,
                    apparentTemp = apparentTemp,
                    windSpeedKmh = windSpeedKmh,
                    humidityPercent = humidityPercent,
                )
            ),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
            ),
            color = TempsColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 1:1 Apple Weather iOS 18 2-Column Averages (Mitjanes) Card.
 */
@Composable
private fun AveragesBentoCard(
    climateAverages: ClimateAverages?,
    todayMaxTemp: Double,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_averages),
            vectorIcon = Icons.AutoMirrored.Rounded.ShowChart,
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (climateAverages == null) {
            Text(
                text = "–°",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Normal,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.TextPrimary,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.averages_unavailable),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                ),
                color = TempsColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            return@GlassCard
        }

        val deltaRounded = climateAverages.todayTempDeltaFromNormal.roundToInt()
        val deltaText = WeatherFormatting.formatSignedTempDelta(climateAverages.todayTempDeltaFromNormal)
        val subtitleRes = when {
            deltaRounded > 0 -> R.string.averages_above_daily
            deltaRounded < 0 -> R.string.averages_below_daily
            else -> R.string.averages_within_daily
        }

        Text(
            text = deltaText,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 32.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
        )

        Text(
            text = stringResource(subtitleRes),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                lineHeight = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = TempsColors.TextPrimary.copy(alpha = 0.90f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.weight(1f))

        // Compact 2-row iOS 18 footer table: Avui vs Mitjana
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.averages_today),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = Color.White.copy(alpha = 0.70f),
            )
            Text(
                text = stringResource(R.string.averages_max_short, todayMaxTemp.roundToInt()),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.TextPrimary,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.averages_average),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = Color.White.copy(alpha = 0.70f),
            )
            Text(
                text = stringResource(
                    R.string.averages_max_short,
                    climateAverages.todayNormalHigh.roundToInt(),
                ),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = TempsColors.TextPrimary,
            )
        }
    }
}

@Composable
private fun PrecipitationBentoCard(
    precipLast24hMm: Double,
    precipNext24hMm: Double,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_precipitation),
            metricIcon = TempsMetricIcon.PRECIP,
        )
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = WeatherFormatting.formatPrecipMm(precipLast24hMm),
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 30.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
        )
        Text(
            text = stringResource(R.string.card_precip_last_24h),
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = TempsColors.TextPrimary.copy(alpha = 0.90f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = if (precipNext24hMm >= 0.2) {
                stringResource(
                    R.string.card_precip_next_expected,
                    WeatherFormatting.formatPrecipMm(precipNext24hMm),
                )
            } else {
                stringResource(R.string.card_precip_next_none)
            },
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun VisibilityBentoCard(
    visibilityMeters: Double,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clarityFraction = (visibilityMeters / 24_000.0).toFloat().coerceIn(0f, 1f)

    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_visibility),
            metricIcon = TempsMetricIcon.VISIBILITY,
        )
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = WeatherFormatting.formatVisibilityKm(visibilityMeters),
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 32.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
            maxLines = 1,
        )

        Spacer(modifier = Modifier.height(10.dp))

        SpectralIndicatorBar(
            fraction = clarityFraction,
            colors = listOf(
                Color(0xFF8E9BB0),
                Color(0xFF8CC5FF),
                Color(0xFFFFFFFF),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = stringResource(WeatherFormatting.visibilitySummaryV2Res(visibilityMeters)),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
            ),
            color = TempsColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HumidityBentoCard(
    humidityPercent: Int,
    dewPoint: Double,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_humidity),
            metricIcon = TempsMetricIcon.HUMIDITY,
        )
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "$humidityPercent%",
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 34.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextPrimary,
        )

        Spacer(modifier = Modifier.height(10.dp))

        SpectralIndicatorBar(
            fraction = (humidityPercent / 100f).coerceIn(0f, 1f),
            colors = listOf(
                Color(0xFF64D2FF).copy(alpha = 0.45f),
                Color(0xFF5AC8FA),
                Color(0xFF0A84FF),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = stringResource(R.string.card_dew_point_detail, dewPoint.roundToInt()),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
            ),
            color = TempsColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PressureBentoCard(
    pressureHpa: Double,
    trend: PressureTrend,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 960..1050 hPa range across a 270-degree horseshoe gauge (135° to 405°)
    val normalized = ((pressureHpa - 960.0) / 90.0).toFloat().coerceIn(0f, 1f)
    val trendSymbol = WeatherFormatting.pressureTrendSymbol(trend)
    val formattedPressure = WeatherFormatting.formatPressureInteger(pressureHpa)

    GlassCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        GlassCardHeader(
            title = stringResource(R.string.card_pressure),
            metricIcon = TempsMetricIcon.PRESSURE,
        )
        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(112.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.minDimension / 2f - 5.dp.toPx()
                    val startAngle = 135f
                    val sweepAngle = 270f

                    val tickCount = 36
                    for (i in 0..tickCount) {
                        val frac = i.toFloat() / tickCount
                        val angleDeg = startAngle + frac * sweepAngle
                        val rad = Math.toRadians(angleDeg.toDouble())
                        val isQuarter = i % 9 == 0
                        val inner = radius - if (isQuarter) 7.5.dp.toPx() else 5.dp.toPx()
                        val tickColor = if (frac <= normalized) {
                            Color.White.copy(alpha = 0.68f)
                        } else {
                            Color.White.copy(alpha = 0.20f)
                        }
                        drawLine(
                            color = tickColor,
                            start = Offset(
                                center.x + cos(rad).toFloat() * inner,
                                center.y + sin(rad).toFloat() * inner,
                            ),
                            end = Offset(
                                center.x + cos(rad).toFloat() * radius,
                                center.y + sin(rad).toFloat() * radius,
                            ),
                            strokeWidth = if (isQuarter) 1.8.dp.toPx() else 1.15.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    // Highlighted crisp white pointer tick
                    val indicatorDeg = startAngle + normalized * sweepAngle
                    val indicatorRad = Math.toRadians(indicatorDeg.toDouble())
                    drawLine(
                        color = Color.White,
                        start = Offset(
                            center.x + cos(indicatorRad).toFloat() * (radius - 10.5.dp.toPx()),
                            center.y + sin(indicatorRad).toFloat() * (radius - 10.5.dp.toPx()),
                        ),
                        end = Offset(
                            center.x + cos(indicatorRad).toFloat() * (radius + 2.dp.toPx()),
                            center.y + sin(indicatorRad).toFloat() * (radius + 2.dp.toPx()),
                        ),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        text = trendSymbol,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = TempsColors.TextPrimary,
                    )
                    Text(
                        text = formattedPressure,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.TextPrimary,
                    )
                    Text(
                        text = stringResource(R.string.unit_hpa),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = Color.White.copy(alpha = 0.74f),
                    )
                }

                // Bottom-left "Baixa" and bottom-right "Alta" labels (1:1 Apple Weather iOS 18)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.pressure_low_label),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color.White.copy(alpha = 0.70f),
                    )
                    Text(
                        text = stringResource(R.string.pressure_high_label),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = Color.White.copy(alpha = 0.70f),
                    )
                }
            }
        }
    }
}

@Composable
fun SpectralIndicatorBar(
    fraction: Float,
    colors: List<Color>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val barH = 5.dp.toPx()
        val barTop = (size.height - barH) / 2f
        val corner = CornerRadius(barH / 2f, barH / 2f)

        drawRoundRect(
            brush = Brush.horizontalGradient(colors = colors),
            topLeft = Offset(0f, barTop),
            size = Size(size.width, barH),
            cornerRadius = corner,
        )

        val dotR = 3.8.dp.toPx()
        val dotX = (fraction.coerceIn(0f, 1f) * size.width).coerceIn(dotR, size.width - dotR)
        val center = Offset(dotX, size.height / 2f)

        drawCircle(
            color = Color(0xFF0A162D).copy(alpha = 0.85f),
            radius = dotR + 1.5.dp.toPx(),
            center = center,
        )
        drawCircle(
            color = Color.White,
            radius = dotR,
            center = center,
        )
    }
}
