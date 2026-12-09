package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.OpenMeteoAirQualityResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.util.Locale

class OpenMeteoAirQualityApi(
    private val httpClient: HttpClient,
) {
    suspend fun fetchAirQuality(
        latitude: Double,
        longitude: Double,
    ): OpenMeteoAirQualityResponse = httpClient.get(BASE_URL) {
        parameter("latitude", String.format(Locale.US, "%.5f", latitude))
        parameter("longitude", String.format(Locale.US, "%.5f", longitude))
        parameter("current", CURRENT_VARS)
        parameter("hourly", HOURLY_VARS)
        parameter("past_days", PAST_DAYS)
        parameter("forecast_days", FORECAST_DAYS)
        parameter("timezone", "auto")
        parameter("timeformat", "unixtime")
    }.body()

    companion object {
        const val BASE_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"
        const val POLLUTANTS = "european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide"
        const val CURRENT_VARS =
            "european_aqi,european_aqi_pm2_5,european_aqi_pm10," +
                "european_aqi_nitrogen_dioxide,european_aqi_ozone," +
                "pm2_5,pm10,ozone,nitrogen_dioxide"
        const val HOURLY_VARS = POLLUTANTS
        const val PAST_DAYS = 1
        const val FORECAST_DAYS = 5
    }
}
