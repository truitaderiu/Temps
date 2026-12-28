package cat.temps.app.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.ui.icons.TempsMetricIcon
import cat.temps.app.ui.icons.WeatherVisualCondition
import cat.temps.app.ui.shaders.weatherCardGradientColors
import cat.temps.app.ui.theme.TempsColors

@Immutable
data class GlassPalette(
    val fillTop: Color,
    val fillBottom: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val pillFill: Color,
    val navBarFill: Color,
    val skyMidColor: Color = Color(0xFF102042),
    val skyDaylightFactor: Float = 0f,
)

val LocalGlassPalette = staticCompositionLocalOf {
    GlassPalette(
        fillTop = Color(0xFF0E1D38).copy(alpha = 0.34f),
        fillBottom = Color(0xFF0A162C).copy(alpha = 0.40f),
        borderTop = Color.White.copy(alpha = 0.12f),
        borderBottom = Color.White.copy(alpha = 0.06f),
        pillFill = Color(0xFF0F203D).copy(alpha = 0.36f),
        navBarFill = Color(0xFF0A152B).copy(alpha = 0.78f),
    )
}

fun glassPaletteFor(
    condition: WeatherVisualCondition,
    solarElevationNormalized: Float,
): GlassPalette {
    val isNight = solarElevationNormalized < -0.08f ||
        condition == WeatherVisualCondition.CLEAR_NIGHT ||
        condition == WeatherVisualCondition.PARTLY_CLOUDY_NIGHT

    val skyMidColor = weatherCardGradientColors(condition, solarElevationNormalized)
        .getOrElse(1) { Color(0xFF102042) }

    val effectiveElev = when (condition) {
        WeatherVisualCondition.CLEAR_DAY,
        WeatherVisualCondition.PARTLY_CLOUDY_DAY,
        -> solarElevationNormalized.coerceIn(-1f, 1f).coerceAtLeast(-0.04f)

        WeatherVisualCondition.CLEAR_NIGHT,
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        -> solarElevationNormalized.coerceIn(-1f, 1f).coerceAtMost(0.04f)

        else -> solarElevationNormalized.coerceIn(-1f, 1f)
    }
    val daylightT = ((effectiveElev + 0.18f) / 0.52f).coerceIn(0f, 1f)
    val skyDaylightFactor = daylightT * daylightT * (3f - 2f * daylightT)

    return when {
        isNight -> GlassPalette(
            fillTop = Color(0xFF0F1E3A).copy(alpha = 0.36f),
            fillBottom = Color(0xFF09142A).copy(alpha = 0.44f),
            borderTop = Color.White.copy(alpha = 0.11f),
            borderBottom = Color.White.copy(alpha = 0.05f),
            pillFill = Color(0xFF102140).copy(alpha = 0.42f),
            navBarFill = Color(0xFF081226).copy(alpha = 0.80f),
            skyMidColor = skyMidColor,
            skyDaylightFactor = skyDaylightFactor,
        )
        condition == WeatherVisualCondition.OVERCAST ||
            condition == WeatherVisualCondition.FOG ||
            condition == WeatherVisualCondition.DRIZZLE ||
            condition == WeatherVisualCondition.RAIN ||
            condition == WeatherVisualCondition.HEAVY_RAIN ||
            condition == WeatherVisualCondition.THUNDERSTORM -> GlassPalette(
            fillTop = Color(0xFF192738).copy(alpha = 0.38f),
            fillBottom = Color(0xFF121D2B).copy(alpha = 0.45f),
            borderTop = Color.White.copy(alpha = 0.11f),
            borderBottom = Color.White.copy(alpha = 0.05f),
            pillFill = Color(0xFF1A293D).copy(alpha = 0.42f),
            navBarFill = Color(0xFF121C2A).copy(alpha = 0.82f),
            skyMidColor = skyMidColor,
            skyDaylightFactor = skyDaylightFactor,
        )
        condition == WeatherVisualCondition.SNOW -> GlassPalette(
            fillTop = Color(0xFF1C324C).copy(alpha = 0.34f),
            fillBottom = Color(0xFF14273E).copy(alpha = 0.41f),
            borderTop = Color.White.copy(alpha = 0.13f),
            borderBottom = Color.White.copy(alpha = 0.06f),
            pillFill = Color(0xFF1A314B).copy(alpha = 0.38f),
            navBarFill = Color(0xFF14253B).copy(alpha = 0.78f),
            skyMidColor = skyMidColor,
            skyDaylightFactor = skyDaylightFactor,
        )
        else -> GlassPalette(
            fillTop = Color(0xFF113566).copy(alpha = 0.30f),
            fillBottom = Color(0xFF0C2950).copy(alpha = 0.37f),
            borderTop = Color.White.copy(alpha = 0.13f),
            borderBottom = Color.White.copy(alpha = 0.06f),
            pillFill = Color(0xFF0F305C).copy(alpha = 0.36f),
            navBarFill = Color(0xFF0D2A52).copy(alpha = 0.76f),
            skyMidColor = skyMidColor,
            skyDaylightFactor = skyDaylightFactor,
        )
    }
}

@Composable
fun ProvideGlassPalette(
    condition: WeatherVisualCondition,
    solarElevationNormalized: Float,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalGlassPalette provides glassPaletteFor(condition, solarElevationNormalized),
        content = content,
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    contentPadding: PaddingValues = PaddingValues(14.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    val baseModifier = modifier
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(palette.fillTop, palette.fillBottom),
            )
        )
        .border(
            border = BorderStroke(
                width = 0.5.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(palette.borderTop, palette.borderBottom),
                ),
            ),
            shape = shape,
        )
        .let { m ->
            if (onClick != null) m.clickable(onClick = onClick) else m
        }

    Column(
        modifier = baseModifier.padding(contentPadding),
        content = content,
    )
}

@Composable
fun GlassCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    metricIcon: TempsMetricIcon? = null,
    vectorIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            val headerTint = Color.White.copy(alpha = 0.56f)
            if (metricIcon != null) {
                Icon(
                    painter = painterResource(id = metricIcon.drawableRes),
                    contentDescription = null,
                    tint = headerTint,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
            } else if (vectorIcon != null) {
                Icon(
                    imageVector = vectorIcon,
                    contentDescription = null,
                    tint = headerTint,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                ),
                color = headerTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun GlassDivider(
    modifier: Modifier = Modifier,
) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 0.5.dp,
        color = Color.White.copy(alpha = 0.10f),
    )
}

@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val palette = LocalGlassPalette.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(palette.pillFill)
            .border(
                width = 0.5.dp,
                color = Color.White.copy(alpha = 0.09f),
                shape = CircleShape,
            )
            .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(color),
    )
}

val MetricSubtleTextColor: Color = TempsColors.TextSecondary
