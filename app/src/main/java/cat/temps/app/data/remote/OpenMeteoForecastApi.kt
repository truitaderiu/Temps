package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.OpenMeteoForecastResponse
import cat.temps.app.data.remote.dto.OpenMeteoMtdPrecipResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.util.Locale

class OpenMeteoForecastApi(
    private val httpClient: HttpClient,
) {
    suspend fun fetchForecast(
        latitude: Double,
        longitude: Double,
    ): OpenMeteoForecastResponse = httpClient.get(BASE_URL) {
        parameter("latitude", formatCoord(latitude))
        parameter("longitude", formatCoord(longitude))
        parameter("models", MODELS)
        parameter("current", CURRENT_VARS)
        parameter("hourly", HOURLY_VARS)
        parameter("daily", DAILY_VARS)
        parameter("past_days", PAST_DAYS)
        parameter("forecast_days", FORECAST_DAYS)
        parameter("timezone", "auto")
        parameter("timeformat", "unixtime")
    }.body()

    /**
     * Lightweight ~400 B single call returning exact Copernicus 90m DEM `elevation`,
     * `timezone`, and live `current` temperature / weather_code / is_day for map pin-drop inspection.
     */
    suspend fun fetchPinPreview(
        latitude: Double,
        longitude: Double,
    ): OpenMeteoForecastResponse = httpClient.get(BASE_URL) {
        parameter("latitude", formatCoord(latitude))
        parameter("longitude", formatCoord(longitude))
        parameter("current", PIN_CURRENT_VARS)
        parameter("timezone", "auto")
        parameter("timeformat", "unixtime")
    }.body()

    /**
     * Low-cost (1.0 credit, zero archive lag) 31-day precipitation history for month-to-date
     * observed rainfall comparison in `Mitjanes`.
     */
    suspend fun fetchMonthToDatePrecip(
        latitude: Double,
        longitude: Double,
    ): OpenMeteoMtdPrecipResponse = httpClient.get(BASE_URL) {
        parameter("latitude", formatCoord(latitude))
        parameter("longitude", formatCoord(longitude))
        parameter("daily", "precipitation_sum")
        parameter("past_days", MTD_PAST_DAYS)
        parameter("forecast_days", 1)
        parameter("timezone", "auto")
        parameter("timeformat", "iso8601")
    }.body()

    private fun formatCoord(value: Double): String =
        String.format(Locale.US, "%.5f", value)

    companion object {
        const val BASE_URL = "https://api.open-meteo.com/v1/forecast"
        // CRITICAL: best_match MUST be first so `current` has zero null fields globally
        // and uv_index/visibility/uv_index_max are populated.
        const val MODELS = "best_match,meteofrance_arome_france_hd,icon_eu,ecmwf_ifs025"
        const val CURRENT_VARS =
            "temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m," +
                "precipitation,weather_code,pressure_msl,wind_speed_10m,wind_direction_10m," +
                "wind_gusts_10m,cloud_cover,is_day,uv_index,visibility"
        const val PIN_CURRENT_VARS = "temperature_2m,weather_code,is_day"
        const val HOURLY_VARS =
            "temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m," +
                "precipitation,precipitation_probability,weather_code,pressure_msl," +
                "wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility," +
                "cloud_cover,is_day"
        const val DAILY_VARS =
            "weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset," +
                "uv_index_max,precipitation_sum,precipitation_probability_max," +
                "wind_speed_10m_max,wind_gusts_10m_max"
        const val PAST_DAYS = 1
        const val FORECAST_DAYS = 10
        const val MTD_PAST_DAYS = 31
    }
}
