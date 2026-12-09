package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.OpenMeteoClimateArchiveResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.time.LocalDate
import java.util.Locale

/**
 * Client for Open-Meteo ERA5 Historical Weather Archive (`archive-api.open-meteo.com`).
 *
 * Uses a 10-year completed calendar baseline (`currentYear - 10` through `currentYear - 1`),
 * empirically verified in `docs/apple-weather-ios18-spec.md`:
 * - ~850 ms latency, ~21 KB gzip, 0 nulls, `X-RateLimit-Cost: 78.28` (vs 234.81 for 30y).
 * - Results are cached for 30 days in Room (`climate_normals`) keyed by 0.1° grid cell.
 */
class OpenMeteoClimateApi(
    private val httpClient: HttpClient,
) {
    suspend fun fetchHistoricalDaily(
        latitude: Double,
        longitude: Double,
        startYear: Int,
        endYear: Int,
    ): OpenMeteoClimateArchiveResponse = httpClient.get(BASE_URL) {
        parameter("latitude", String.format(Locale.US, "%.4f", latitude))
        parameter("longitude", String.format(Locale.US, "%.4f", longitude))
        parameter("start_date", String.format(Locale.US, "%04d-01-01", startYear))
        parameter("end_date", String.format(Locale.US, "%04d-12-31", endYear))
        parameter("daily", DAILY_VARS)
        parameter("timezone", "auto")
    }.body()

    companion object {
        const val BASE_URL = "https://archive-api.open-meteo.com/v1/archive"
        const val DAILY_VARS = "temperature_2m_max,temperature_2m_min,precipitation_sum"
        const val BASELINE_YEARS = 10

        fun defaultYearRange(today: LocalDate): Pair<Int, Int> {
            val endYear = (today.year - 1).coerceAtLeast(2020)
            val startYear = endYear - (BASELINE_YEARS - 1)
            return startYear to endYear
        }
    }
}
