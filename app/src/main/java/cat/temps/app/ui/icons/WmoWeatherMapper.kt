package cat.temps.app.ui.icons

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import cat.temps.app.R
import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.WindUnit

/**
 * Semantic atmospheric regime consumed by AGSL sky shaders and card backgrounds.
 */
enum class WeatherVisualCondition {
    CLEAR_DAY,
    CLEAR_NIGHT,
    PARTLY_CLOUDY_DAY,
    PARTLY_CLOUDY_NIGHT,
    OVERCAST,
    FOG,
    DRIZZLE,
    RAIN,
    HEAVY_RAIN,
    SNOW,
    THUNDERSTORM,
}

data class WmoWeatherInfo(
    @DrawableRes val iconRes: Int,
    @StringRes val descriptionRes: Int,
    val visualCondition: WeatherVisualCondition,
)

object WmoWeatherMapper {

    fun map(wmoCode: Int, isDay: Boolean): WmoWeatherInfo = when (wmoCode) {
        0 -> WmoWeatherInfo(
            iconRes = if (isDay) R.drawable.ic_weather_clear_day else R.drawable.ic_weather_clear_night,
            descriptionRes = R.string.wmo_0,
            visualCondition = if (isDay) WeatherVisualCondition.CLEAR_DAY else WeatherVisualCondition.CLEAR_NIGHT,
        )
        1 -> WmoWeatherInfo(
            iconRes = if (isDay) R.drawable.ic_weather_mainly_clear_day else R.drawable.ic_weather_mainly_clear_night,
            descriptionRes = R.string.wmo_1,
            visualCondition = if (isDay) WeatherVisualCondition.PARTLY_CLOUDY_DAY else WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        )
        2 -> WmoWeatherInfo(
            iconRes = if (isDay) R.drawable.ic_weather_partly_cloudy_day else R.drawable.ic_weather_partly_cloudy_night,
            descriptionRes = R.string.wmo_2,
            visualCondition = if (isDay) WeatherVisualCondition.PARTLY_CLOUDY_DAY else WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        )
        3 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_overcast,
            descriptionRes = R.string.wmo_3,
            visualCondition = WeatherVisualCondition.OVERCAST,
        )
        45 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_fog,
            descriptionRes = R.string.wmo_45,
            visualCondition = WeatherVisualCondition.FOG,
        )
        48 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_fog,
            descriptionRes = R.string.wmo_48,
            visualCondition = WeatherVisualCondition.FOG,
        )
        51 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_drizzle,
            descriptionRes = R.string.wmo_51,
            visualCondition = WeatherVisualCondition.DRIZZLE,
        )
        53 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_drizzle,
            descriptionRes = R.string.wmo_53,
            visualCondition = WeatherVisualCondition.DRIZZLE,
        )
        55 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_drizzle,
            descriptionRes = R.string.wmo_55,
            visualCondition = WeatherVisualCondition.DRIZZLE,
        )
        56 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_freezing_rain,
            descriptionRes = R.string.wmo_56,
            visualCondition = WeatherVisualCondition.DRIZZLE,
        )
        57 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_freezing_rain,
            descriptionRes = R.string.wmo_57,
            visualCondition = WeatherVisualCondition.RAIN,
        )
        61 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_rain_light,
            descriptionRes = R.string.wmo_61,
            visualCondition = WeatherVisualCondition.RAIN,
        )
        63 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_rain_moderate,
            descriptionRes = R.string.wmo_63,
            visualCondition = WeatherVisualCondition.RAIN,
        )
        65 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_rain_heavy,
            descriptionRes = R.string.wmo_65,
            visualCondition = WeatherVisualCondition.HEAVY_RAIN,
        )
        66 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_freezing_rain,
            descriptionRes = R.string.wmo_66,
            visualCondition = WeatherVisualCondition.RAIN,
        )
        67 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_freezing_rain,
            descriptionRes = R.string.wmo_67,
            visualCondition = WeatherVisualCondition.HEAVY_RAIN,
        )
        71 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_snow_light,
            descriptionRes = R.string.wmo_71,
            visualCondition = WeatherVisualCondition.SNOW,
        )
        73 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_snow_heavy,
            descriptionRes = R.string.wmo_73,
            visualCondition = WeatherVisualCondition.SNOW,
        )
        75 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_snow_heavy,
            descriptionRes = R.string.wmo_75,
            visualCondition = WeatherVisualCondition.SNOW,
        )
        77 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_snow_light,
            descriptionRes = R.string.wmo_77,
            visualCondition = WeatherVisualCondition.SNOW,
        )
        80 -> WmoWeatherInfo(
            iconRes = if (isDay) R.drawable.ic_weather_rain_sun else R.drawable.ic_weather_rain_moon,
            descriptionRes = R.string.wmo_80,
            visualCondition = WeatherVisualCondition.RAIN,
        )
        81 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_rain_moderate,
            descriptionRes = R.string.wmo_81,
            visualCondition = WeatherVisualCondition.RAIN,
        )
        82 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_rain_heavy,
            descriptionRes = R.string.wmo_82,
            visualCondition = WeatherVisualCondition.HEAVY_RAIN,
        )
        85 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_snow_light,
            descriptionRes = R.string.wmo_85,
            visualCondition = WeatherVisualCondition.SNOW,
        )
        86 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_snow_heavy,
            descriptionRes = R.string.wmo_86,
            visualCondition = WeatherVisualCondition.SNOW,
        )
        95 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_thunderstorm,
            descriptionRes = R.string.wmo_95,
            visualCondition = WeatherVisualCondition.THUNDERSTORM,
        )
        96 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_thunderstorm_hail,
            descriptionRes = R.string.wmo_96,
            visualCondition = WeatherVisualCondition.THUNDERSTORM,
        )
        99 -> WmoWeatherInfo(
            iconRes = R.drawable.ic_weather_thunderstorm_hail,
            descriptionRes = R.string.wmo_99,
            visualCondition = WeatherVisualCondition.THUNDERSTORM,
        )
        else -> WmoWeatherInfo(
            iconRes = if (isDay) R.drawable.ic_weather_partly_cloudy_day else R.drawable.ic_weather_partly_cloudy_night,
            descriptionRes = R.string.wmo_unknown,
            visualCondition = if (isDay) WeatherVisualCondition.PARTLY_CLOUDY_DAY else WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        )
    }

    @DrawableRes
    fun iconResFor(wmoCode: Int, isDay: Boolean): Int = map(wmoCode, isDay).iconRes

    @StringRes
    fun descriptionResFor(wmoCode: Int): Int = map(wmoCode, isDay = true).descriptionRes

    fun visualConditionFor(wmoCode: Int, isDay: Boolean): WeatherVisualCondition =
        map(wmoCode, isDay).visualCondition

    @StringRes
    fun compassDirectionRes(degrees: Int): Int {
        val normalized = ((degrees % 360) + 360) % 360
        return when (((normalized + 22.5) / 45.0).toInt() % 8) {
            0 -> R.string.compass_n
            1 -> R.string.compass_ne
            2 -> R.string.compass_e
            3 -> R.string.compass_se
            4 -> R.string.compass_s
            5 -> R.string.compass_sw
            6 -> R.string.compass_w
            else -> R.string.compass_nw
        }
    }

    @StringRes
    fun confidenceLabelRes(confidence: ForecastConfidence): Int = when (confidence) {
        ForecastConfidence.HIGH -> R.string.confidence_high
        ForecastConfidence.MEDIUM -> R.string.confidence_medium
        ForecastConfidence.LOW -> R.string.confidence_low
    }

    @StringRes
    fun pressureTrendLabelRes(trend: PressureTrend): Int = when (trend) {
        PressureTrend.RISING -> R.string.pressure_rising
        PressureTrend.STEADY -> R.string.pressure_steady
        PressureTrend.FALLING -> R.string.pressure_falling
    }

    @StringRes
    fun windUnitLabelRes(unit: WindUnit): Int = when (unit) {
        WindUnit.KMH -> R.string.unit_kmh
        WindUnit.MS -> R.string.unit_ms
        WindUnit.KT -> R.string.unit_kt
    }
}
