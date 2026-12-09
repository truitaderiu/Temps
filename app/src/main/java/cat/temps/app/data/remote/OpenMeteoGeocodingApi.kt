package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.OpenMeteoGeocodingResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter

class OpenMeteoGeocodingApi(
    private val httpClient: HttpClient,
) {
    suspend fun searchCities(
        query: String,
        count: Int = DEFAULT_COUNT,
    ): OpenMeteoGeocodingResponse = httpClient.get(BASE_URL) {
        parameter("name", query.trim())
        parameter("count", count)
        parameter("language", "ca")
        parameter("format", "json")
    }.body()

    companion object {
        const val BASE_URL = "https://geocoding-api.open-meteo.com/v1/search"
        const val DEFAULT_COUNT = 12
    }
}
