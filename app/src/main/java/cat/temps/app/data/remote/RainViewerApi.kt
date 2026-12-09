package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.RainViewerResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get

class RainViewerApi(
    private val httpClient: HttpClient,
) {
    suspend fun fetchWeatherMaps(): RainViewerResponse =
        httpClient.get(MANIFEST_URL).body()

    companion object {
        const val MANIFEST_URL = "https://api.rainviewer.com/public/weather-maps.json"
    }
}
