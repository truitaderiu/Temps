package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.OpenMeteoAqiGridPointDto
import cat.temps.app.data.remote.dto.OpenMeteoForecastGridPointDto
import cat.temps.app.domain.model.GeoBounds
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.util.Locale

/**
 * Multi-coordinate batch spatial grid client for Open-Meteo Forecast & Air Quality APIs.
 *
 * V3 high-resolution spatial grid:
 * - Default grid: `8×8` (64 pts in ONE single HTTP GET, well under Open-Meteo's 600/min limit).
 * - ALWAYS sends `timezone=GMT&timeformat=unixtime` so every grid node aligns to identical
 *   UTC epochs across timezone boundaries (Spain/Portugal/etc.).
 * - Fetches all 4 forecast variables (`temperature_2m,precipitation,wind_speed_10m,wind_direction_10m`)
 *   in ONE single batched call to populate TEMPERATURE, PRECIPITATION, and WIND simultaneously.
 */
class OpenMeteoMapGridApi(
    private val httpClient: HttpClient,
) {
    suspend fun fetchForecastGrid(
        bounds: GeoBounds,
        rows: Int = DEFAULT_ROWS,
        cols: Int = DEFAULT_COLS,
    ): List<OpenMeteoForecastGridPointDto> {
        val (latsCsv, lonsCsv) = buildRowMajorCoordinateCsv(bounds, rows, cols)
        return httpClient.get(FORECAST_BASE_URL) {
            parameter("latitude", latsCsv)
            parameter("longitude", lonsCsv)
            parameter("hourly", FORECAST_GRID_VARS)
            parameter("forecast_days", FORECAST_DAYS)
            parameter("timeformat", "unixtime")
            parameter("timezone", "GMT")
        }.body()
    }

    suspend fun fetchAirQualityGrid(
        bounds: GeoBounds,
        rows: Int = DEFAULT_ROWS,
        cols: Int = DEFAULT_COLS,
    ): List<OpenMeteoAqiGridPointDto> {
        val (latsCsv, lonsCsv) = buildRowMajorCoordinateCsv(bounds, rows, cols)
        return httpClient.get(AQI_BASE_URL) {
            parameter("latitude", latsCsv)
            parameter("longitude", lonsCsv)
            parameter("hourly", AQI_GRID_VARS)
            parameter("forecast_days", FORECAST_DAYS)
            parameter("timeformat", "unixtime")
            parameter("timezone", "GMT")
        }.body()
    }

    companion object {
        const val FORECAST_BASE_URL = "https://api.open-meteo.com/v1/forecast"
        const val AQI_BASE_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"
        const val FORECAST_GRID_VARS = "temperature_2m,precipitation,wind_speed_10m,wind_direction_10m"
        const val AQI_GRID_VARS = "european_aqi"
        const val FORECAST_DAYS = 2
        const val DEFAULT_ROWS = 8
        const val DEFAULT_COLS = 8

        /**
         * Builds comma-separated `(latitudeCsv, longitudeCsv)` in row-major order:
         * - North to South (`row = 0` is `maxLat`, `row = rows - 1` is `minLat`)
         * - West to East (`col = 0` is `minLon`, `col = cols - 1` is `maxLon`)
         */
        fun buildRowMajorCoordinateCsv(
            bounds: GeoBounds,
            rows: Int = DEFAULT_ROWS,
            cols: Int = DEFAULT_COLS,
        ): Pair<String, String> {
            val safeRows = rows.coerceAtLeast(2)
            val safeCols = cols.coerceAtLeast(2)
            val lats = ArrayList<String>(safeRows * safeCols)
            val lons = ArrayList<String>(safeRows * safeCols)

            for (r in 0 until safeRows) {
                val lat = bounds.maxLat - (bounds.maxLat - bounds.minLat) * (r.toDouble() / (safeRows - 1))
                val latStr = String.format(Locale.US, "%.4f", lat)
                for (c in 0 until safeCols) {
                    val lon = bounds.minLon + (bounds.maxLon - bounds.minLon) * (c.toDouble() / (safeCols - 1))
                    lats.add(latStr)
                    lons.add(String.format(Locale.US, "%.4f", lon))
                }
            }
            return lats.joinToString(",") to lons.joinToString(",")
        }
    }
}
