package cat.temps.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TempsColors {
    val DeepNight = Color(0xFF0A152C)
    val GlassSurface = Color(0x2E182B4C)
    val GlassBorder = Color(0x38FFFFFF)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xCCEEF5FF)
    val TextTertiary = Color(0x99DCEBFF)
    val AccentCyan = Color(0xFF5AC8FA)
    val AccentGold = Color(0xFFFFD60A)
    val AccentGreen = Color(0xFF34C759)
    val AccentOrange = Color(0xFFFF9F0A)
    val AccentRed = Color(0xFFFF453A)
}

private val TempsDarkColorScheme = darkColorScheme(
    primary = TempsColors.AccentCyan,
    onPrimary = Color(0xFF002438),
    secondary = TempsColors.AccentGold,
    onSecondary = Color(0xFF2B2200),
    tertiary = TempsColors.AccentGreen,
    background = TempsColors.DeepNight,
    onBackground = TempsColors.TextPrimary,
    surface = Color(0xFF101D38),
    onSurface = TempsColors.TextPrimary,
    surfaceVariant = Color(0xFF1A2B4C),
    onSurfaceVariant = TempsColors.TextSecondary,
    outline = TempsColors.GlassBorder,
)

@Composable
fun TempsTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = TempsDarkColorScheme,
        typography = TempsTypography,
        content = content,
    )
}
