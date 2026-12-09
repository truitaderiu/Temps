package cat.temps.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import cat.temps.app.MainActivity
import cat.temps.app.domain.model.WeatherBundle

/**
 * 1:1 Apple Weather `2×2` Small Home Screen Widget powered by Jetpack Glance (`SizeMode.Exact`).
 *
 * Defaults to [WidgetBackgroundStyle.TRANSPARENT] (0% box fill, crisp white typography with soft
 * optical drop shadows over any wallpaper) and supports [WidgetBackgroundStyle.FROSTED_GLASS] and
 * [WidgetBackgroundStyle.DYNAMIC_SKY], configurable per widget instance via [TempsWidgetConfigActivity].
 */
class TempsSmallWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(id)
        }.getOrDefault(-1)

        val config = TempsWidgetPreferences.getConfig(
            context = context,
            appWidgetId = appWidgetId,
            defaultBackground = WidgetBackgroundStyle.TRANSPARENT,
        )
        val bundle = TempsWidgetRenderer.loadWeatherForWidget(
            context = context,
            configuredCityId = config.cityId,
        )

        provideContent {
            TempsSmallWidgetContent(
                bundle = bundle,
                style = config.backgroundStyle,
            )
        }
    }
}

@Composable
private fun TempsSmallWidgetContent(
    bundle: WeatherBundle?,
    style: WidgetBackgroundStyle,
) {
    val context = LocalContext.current
    val exactSize = LocalSize.current
    val widthDp = exactSize.width.value.takeIf { it > 40f } ?: DEFAULT_SMALL_WIDTH_DP
    val heightDp = exactSize.height.value.takeIf { it > 40f } ?: DEFAULT_SMALL_HEIGHT_DP

    val bitmap = remember(bundle, style, widthDp, heightDp) {
        TempsWidgetRenderer.renderSmallWidgetBitmap(
            context = context,
            bundle = bundle,
            style = style,
            widthDp = widthDp,
            heightDp = heightDp,
        )
    }
    val contentDesc = TempsWidgetRenderer.buildSmallAccessibilityDescription(context, bundle)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        Image(
            provider = ImageProvider(bitmap),
            contentDescription = contentDesc,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize(),
        )
    }
}

private const val DEFAULT_SMALL_WIDTH_DP = 158f
private const val DEFAULT_SMALL_HEIGHT_DP = 158f
