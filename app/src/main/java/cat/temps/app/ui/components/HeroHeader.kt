package cat.temps.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.R
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.icons.TempsMetricIcon
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.theme.TempsColors
import kotlin.math.abs
import kotlin.math.roundToInt

private val HeroTextShadow = Shadow(
    color = Color(0x52000000),
    offset = Offset(0f, 2f),
    blurRadius = 12f,
)

@Composable
fun HeroHeader(
    bundle: WeatherBundle,
    hasRefreshError: Boolean,
    onOpenTemperatureDetail: () -> Unit,
    onOpenXemaTelemetry: () -> Unit,
    onRetryRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    collapseProgress: Float = 0f,
) {
    val current = bundle.current
    val today = bundle.daily.firstOrNull()
    val conditionRes = WmoWeatherMapper.descriptionResFor(current.conditionWmoCode)
    val confidenceRes = WmoWeatherMapper.confidenceLabelRes(bundle.confidence)
    val showFeelsLikeLine = abs(current.apparentTemperature - current.temperature) >= 2.0
    val activeXema = bundle.xemaTelemetry?.takeIf { it.isActiveOverride }

    val clampedCollapse = collapseProgress.coerceIn(0f, 1f)
    val titleAlpha = (1f - ((clampedCollapse - 0.15f) / 0.55f)).coerceIn(0f, 1f)
    val detailAlpha = (1f - clampedCollapse * 1.65f).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 20.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Primary iOS 18 Hero Stack — tapping opens the dedicated Temperature detail sheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenTemperatureDetail,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.graphicsLayer { alpha = titleAlpha },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (bundle.city.isCurrentLocation) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NearMe,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(11.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.my_location).uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                shadow = HeroTextShadow,
                            ),
                            color = Color.White.copy(alpha = 0.90f),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                }

                Text(
                    text = bundle.city.name,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Normal,
                        shadow = HeroTextShadow,
                    ),
                    color = TempsColors.TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                modifier = Modifier.graphicsLayer { alpha = detailAlpha },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(2.dp))

                // Optical centering of huge thin temperature (compensating for trailing degree sign)
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Spacer(modifier = Modifier.width(18.dp))
                    Text(
                        text = "${current.temperature.roundToInt()}",
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 96.sp,
                            lineHeight = 98.sp,
                            fontWeight = FontWeight.Thin,
                            fontFeatureSettings = "tnum",
                            shadow = HeroTextShadow,
                        ),
                        color = TempsColors.TextPrimary,
                    )
                    Text(
                        text = "°",
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 96.sp,
                            lineHeight = 98.sp,
                            fontWeight = FontWeight.Thin,
                            shadow = HeroTextShadow,
                        ),
                        color = TempsColors.TextPrimary,
                    )
                }

                // iOS 18 conditional "Sensació de X°" subtle line directly under hero temperature
                if (showFeelsLikeLine) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.hero_feels_like_format,
                            current.apparentTemperature.roundToInt(),
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                            shadow = HeroTextShadow,
                        ),
                        color = Color.White.copy(alpha = 0.84f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }

                Text(
                    text = stringResource(conditionRes),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        shadow = HeroTextShadow,
                    ),
                    color = TempsColors.TextPrimary.copy(alpha = 0.95f),
                    textAlign = TextAlign.Center,
                )

                if (today != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(
                            R.string.high_low_format,
                            today.tempMax.roundToInt(),
                            today.tempMin.roundToInt(),
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                            shadow = HeroTextShadow,
                        ),
                        color = TempsColors.TextPrimary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Single Unified Telemetry / Model Confidence Glass Pill — restrained monochrome icon + text
        GlassPill(
            modifier = Modifier.graphicsLayer { alpha = detailAlpha },
            onClick = onOpenXemaTelemetry,
        ) {
            if (activeXema != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(id = TempsMetricIcon.XEMA_SENSOR.drawableRes),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier.size(12.5.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.xema_pill_format, activeXema.stationName),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.15.sp,
                        ),
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sensors,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.62f),
                        modifier = Modifier.size(12.5.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(confidenceRes),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.15.sp,
                        ),
                        color = Color.White.copy(alpha = 0.86f),
                    )
                    if (bundle.activeModelSummary.isNotBlank()) {
                        Text(
                            text = " · ",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.45f),
                        )
                        Text(
                            text = bundle.activeModelSummary,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Normal,
                                letterSpacing = 0.15.sp,
                            ),
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (hasRefreshError) {
            Spacer(modifier = Modifier.height(8.dp))
            GlassPill(
                modifier = Modifier.graphicsLayer { alpha = detailAlpha },
                onClick = onRetryRefresh,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.error_retry_inline),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = TempsColors.TextSecondary,
                    )
                }
            }
        }
    }
}
