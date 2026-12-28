package cat.temps.app.ui.icons

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cat.temps.app.R

enum class TempsMetricIcon(@DrawableRes val drawableRes: Int) {
    WIND(R.drawable.ic_metric_wind),
    UV(R.drawable.ic_metric_uv),
    HUMIDITY(R.drawable.ic_metric_humidity),
    PRESSURE(R.drawable.ic_metric_pressure),
    VISIBILITY(R.drawable.ic_metric_visibility),
    FEELS_LIKE(R.drawable.ic_metric_feels_like),
    PRECIP(R.drawable.ic_metric_precip),
    AQI(R.drawable.ic_metric_aqi),
    SUN(R.drawable.ic_metric_sun),
    SUNRISE(R.drawable.ic_metric_sunrise),
    SUNSET(R.drawable.ic_metric_sunset),
    XEMA_SENSOR(R.drawable.ic_xema_sensor),
}

/**
 * Renders a polychrome weather condition VectorDrawable without applying a monochrome tint.
 */
@Composable
fun WeatherConditionIcon(
    wmoCode: Int,
    isDay: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    contentDescription: String? = null,
) {
    val info = WmoWeatherMapper.map(wmoCode = wmoCode, isDay = isDay)
    Image(
        painter = painterResource(id = info.iconRes),
        contentDescription = contentDescription ?: stringResource(id = info.descriptionRes),
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

/**
 * Renders a metric/sensor VectorDrawable for Bento headers, detail sheets, and badges.
 * Pass [tint] (e.g. `Color.White.copy(alpha = 0.56f)`) for Apple-style monochrome card headers,
 * or leave `null` to preserve the drawable's native polychrome styling.
 */
@Composable
fun MetricIcon(
    metric: TempsMetricIcon,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    contentDescription: String? = null,
    tint: Color? = null,
) {
    Image(
        painter = painterResource(id = metric.drawableRes),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        colorFilter = tint?.let { ColorFilter.tint(it) },
        modifier = modifier.size(size),
    )
}
