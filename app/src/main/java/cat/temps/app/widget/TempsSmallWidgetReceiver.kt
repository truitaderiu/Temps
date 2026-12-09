package cat.temps.app.widget

import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Broadcast receiver for the `2×2` Small Temps Glance home screen widget.
 *
 * Responds to standard `APPWIDGET_UPDATE` broadcasts as well as app-internal
 * `cat.temps.app.ACTION_WEATHER_UPDATED` refreshes, and cleans up persisted instance preferences
 * when a widget is removed from the launcher.
 */
class TempsSmallWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = TempsSmallWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { widgetId ->
            TempsWidgetPreferences.deleteConfig(context, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == TempsWidgetReceiver.ACTION_WEATHER_UPDATED) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    TempsSmallWidget().updateAll(appContext)
                } catch (_: Throwable) {
                    // Never crash widget update broadcast if launcher host is momentarily unavailable.
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
