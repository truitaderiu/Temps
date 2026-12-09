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
 * Broadcast receiver for the `4×2` Medium Temps Glance home screen widget.
 *
 * Responds to standard `APPWIDGET_UPDATE` broadcasts as well as app-internal
 * `cat.temps.app.ACTION_WEATHER_UPDATED` broadcasts emitted whenever `WeatherRepository`
 * or `WeatherSyncWorker` refreshes Room cache.
 */
class TempsWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = TempsWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { widgetId ->
            TempsWidgetPreferences.deleteConfig(context, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WEATHER_UPDATED) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    TempsWidget().updateAll(appContext)
                } catch (_: Throwable) {
                    // Never crash widget update broadcast if launcher host is momentarily unavailable.
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_WEATHER_UPDATED = "cat.temps.app.ACTION_WEATHER_UPDATED"
    }
}
