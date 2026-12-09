package cat.temps.app.widget

import android.content.Context

/**
 * Visual backdrop modes configurable per widget instance on the Android home screen.
 */
enum class WidgetBackgroundStyle(val storageKey: String) {
    TRANSPARENT("transparent"),
    FROSTED_GLASS("frosted_glass"),
    DYNAMIC_SKY("dynamic_sky");

    companion object {
        fun fromStorageKey(key: String?, default: WidgetBackgroundStyle): WidgetBackgroundStyle =
            entries.firstOrNull { it.storageKey == key } ?: default
    }
}

/**
 * Persisted configuration for a single home-screen widget instance (`appWidgetId`).
 *
 * When [cityId] is null, the widget dynamically follows the primary / current GPS location.
 */
data class WidgetInstanceConfig(
    val backgroundStyle: WidgetBackgroundStyle,
    val cityId: String? = null,
)

/**
 * Lightweight per-instance widget preferences backed by `temps_widget_prefs`.
 */
object TempsWidgetPreferences {
    private const val PREFS_NAME = "temps_widget_prefs"
    private const val KEY_BG_PREFIX = "widget_bg_"
    private const val KEY_CITY_PREFIX = "widget_city_"

    fun getConfig(
        context: Context,
        appWidgetId: Int,
        defaultBackground: WidgetBackgroundStyle,
    ): WidgetInstanceConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val styleKey = prefs.getString("$KEY_BG_PREFIX$appWidgetId", null)
        val cityId = prefs.getString("$KEY_CITY_PREFIX$appWidgetId", null)?.takeIf { it.isNotBlank() }
        return WidgetInstanceConfig(
            backgroundStyle = WidgetBackgroundStyle.fromStorageKey(styleKey, defaultBackground),
            cityId = cityId,
        )
    }

    fun saveConfig(
        context: Context,
        appWidgetId: Int,
        config: WidgetInstanceConfig,
    ) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString("$KEY_BG_PREFIX$appWidgetId", config.backgroundStyle.storageKey)
            if (config.cityId.isNullOrBlank()) {
                remove("$KEY_CITY_PREFIX$appWidgetId")
            } else {
                putString("$KEY_CITY_PREFIX$appWidgetId", config.cityId)
            }
        }.apply()
    }

    fun deleteConfig(context: Context, appWidgetId: Int) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove("$KEY_BG_PREFIX$appWidgetId")
            .remove("$KEY_CITY_PREFIX$appWidgetId")
            .apply()
    }
}
