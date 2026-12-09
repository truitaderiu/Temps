package cat.temps.app.data

import cat.temps.app.data.climate.ClimateNormalsCalculator
import cat.temps.app.data.remote.HttpClientFactory
import cat.temps.app.data.remote.OpenMeteoClimateApi
import cat.temps.app.data.remote.OpenMeteoMapGridApi
import cat.temps.app.data.remote.ReverseGeocodingApi
import cat.temps.app.data.remote.dto.OpenMeteoClimateArchiveResponse
import cat.temps.app.data.remote.dto.OpenMeteoClimateDailyDto
import cat.temps.app.data.remote.dto.OpenMeteoMtdPrecipDailyDto
import cat.temps.app.data.remote.dto.OpenMeteoMtdPrecipResponse
import cat.temps.app.data.repository.MapGridRepositoryImpl
import cat.temps.app.domain.model.GeoBounds
import cat.temps.app.domain.model.WeatherMapLayer
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ClimateAndMapGridTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun climateNormalsCalculator_computesMonthlyNormalsCircularDailyWindowAndMtdPrecip() {
        // Synthetic 2-year dataset (2024 leap year + 2025 non-leap year)
        val dates = mutableListOf<String>()
        val highs = mutableListOf<Double>()
        val lows = mutableListOf<Double>()
        val precips = mutableListOf<Double>()

        var d = LocalDate.of(2024, 1, 1)
        val end = LocalDate.of(2025, 12, 31)
        while (!d.isAfter(end)) {
            dates += d.toString()
            // Make Dec & Jan clearly identifiable:
            // Jan: high=12.0, low=4.0, precip=1.0/day (31 mm/month)
            // Dec: high=14.0, low=6.0, precip=2.0/day (62 mm/month)
            // Other months: high=20.0, low=12.0, precip=0.5/day
            when (d.monthValue) {
                1 -> {
                    highs += 12.0
                    lows += 4.0
                    precips += 1.0
                }
                12 -> {
                    highs += 14.0
                    lows += 6.0
                    precips += 2.0
                }
                else -> {
                    highs += 20.0
                    lows += 12.0
                    precips += 0.5
                }
            }
            d = d.plusDays(1)
        }

        val archiveResponse = OpenMeteoClimateArchiveResponse(
            latitude = 41.3874,
            longitude = 2.1686,
            daily = OpenMeteoClimateDailyDto(
                time = dates,
                temperature2mMax = highs,
                temperature2mMin = lows,
                precipitationSum = precips,
            ),
        )

        val payload = ClimateNormalsCalculator.buildCachePayload(
            response = archiveResponse,
            startYear = 2024,
            endYear = 2025,
        )
        assertNotNull(payload)
        assertEquals("2024–2025", payload!!.baselineLabel)
        assertEquals(12, payload.monthlyNormals.size)
        assertEquals(366, payload.dayOfYearHighs.size)
        assertEquals(366, payload.dayOfYearLows.size)

        val decNormal = payload.monthlyNormals.first { it.month == 12 }
        assertEquals(14.0, decNormal.avgHigh, 0.05)
        assertEquals(6.0, decNormal.avgLow, 0.05)
        assertEquals(62.0, decNormal.avgPrecipMm, 0.05)

        val janNormal = payload.monthlyNormals.first { it.month == 1 }
        assertEquals(12.0, janNormal.avgHigh, 0.05)
        assertEquals(4.0, janNormal.avgLow, 0.05)
        assertEquals(31.0, janNormal.avgPrecipMm, 0.05)

        // Check circular year-wrap around Jan 1: ±3d includes Dec 29..31 (14°C) and Jan 1..4 (12°C) -> ~12.8..13.1°C!
        val jan1Averages = ClimateNormalsCalculator.toClimateAverages(
            payload = payload,
            todayDate = LocalDate.of(2026, 1, 1),
            todayForecastHigh = 15.0,
        )
        assertTrue(
            "Expected Jan 1 circular normal high between 12.5 and 13.5, got ${jan1Averages.todayNormalHigh}",
            jan1Averages.todayNormalHigh in 12.5..13.5,
        )
        assertEquals(1, jan1Averages.currentMonthIndex)

        // Check Dec 6 (fully inside December -> exact 14.0 / 6.0)
        val dec6Averages = ClimateNormalsCalculator.toClimateAverages(
            payload = payload,
            todayDate = LocalDate.of(2026, 12, 6),
            todayForecastHigh = 17.4,
            currentMonthObservedPrecipMm = 18.6,
        )
        assertEquals(14.0, dec6Averages.todayNormalHigh, 0.05)
        assertEquals(6.0, dec6Averages.todayNormalLow, 0.05)
        assertEquals(3.4, dec6Averages.todayTempDeltaFromNormal, 0.05)
        assertEquals(12, dec6Averages.currentMonthIndex)
        assertEquals(62.0, dec6Averages.currentMonthNormalPrecipMm, 0.05)
        assertEquals(18.6, dec6Averages.currentMonthObservedPrecipMm!!, 0.05)

        // Verify MTD precipitation sum ignores prior month (Nov) and future dates
        val mtdResp = OpenMeteoMtdPrecipResponse(
            daily = OpenMeteoMtdPrecipDailyDto(
                time = listOf("2026-11-29", "2026-11-30", "2026-12-01", "2026-12-03", "2026-12-06", "2026-12-07"),
                precipitationSum = listOf(10.0, 20.0, 5.2, 3.1, 1.7, 99.0),
            ),
        )
        val mtdSum = ClimateNormalsCalculator.sumMonthToDatePrecipMm(mtdResp, LocalDate.of(2026, 12, 6))
        assertEquals(10.0, mtdSum!!, 0.05)
    }

    @Test
    fun openMeteoClimateApi_sends10YearArchiveQueryAndParsesResponse() = runTest {
        var capturedUrl = ""
        val mockEngine = MockEngine { request ->
            capturedUrl = request.url.toString()
            respond(
                content = """
                    {
                      "latitude": 41.39,
                      "longitude": 2.17,
                      "daily": {
                        "time": ["2016-01-01", "2025-12-31"],
                        "temperature_2m_max": [14.2, 13.8],
                        "temperature_2m_min": [7.5, 6.9],
                        "precipitation_sum": [0.0, 2.4]
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val api = OpenMeteoClimateApi(HttpClientFactory.create(mockEngine))
        val (startYear, endYear) = OpenMeteoClimateApi.defaultYearRange(LocalDate.of(2026, 12, 6))
        assertEquals(2016, startYear)
        assertEquals(2025, endYear)

        val resp = api.fetchHistoricalDaily(41.3874, 2.1686, startYear, endYear)
        assertTrue(capturedUrl.contains("archive-api.open-meteo.com/v1/archive"))
        assertTrue(capturedUrl.contains("start_date=2016-01-01"))
        assertTrue(capturedUrl.contains("end_date=2025-12-31"))
        assertTrue(capturedUrl.contains("temperature_2m_max"))
        assertEquals(2, resp.daily?.time?.size)
    }

    @Test
    fun mapGridRepository_batches3ForecastLayersInOne8x8GmtCallAndCachesAqiSeparately() = runTest {
        val capturedUrls = mutableListOf<String>()
        val mockEngine = MockEngine { request ->
            val url = request.url.toString()
            capturedUrls += url
            val isAqi = url.contains("air-quality-api.open-meteo.com")

            // Build valid 64-element (8×8) JSON array in exact row-major order (2 timestamps)
            val elements = (0 until 64).joinToString(",") { idx ->
                if (isAqi) {
                    """{"latitude":41.0,"longitude":2.0,"hourly":{"time":[1796515200,1796518800],"european_aqi":[${20 + idx},${25 + idx}]}}"""
                } else {
                    """{"latitude":41.0,"longitude":2.0,"hourly":{"time":[1796515200,1796518800],"temperature_2m":[${10.0 + idx * 0.2},${11.0 + idx * 0.2}],"precipitation":[${idx * 0.1},0.0],"wind_speed_10m":[${5.0 + idx},${8.0 + idx}],"wind_direction_10m":[${(idx * 10) % 360},180]}}"""
                }
            }
            respond(content = "[$elements]", status = HttpStatusCode.OK, headers = jsonHeaders)
        }

        var now = 1_796_520_000L
        val api = OpenMeteoMapGridApi(HttpClientFactory.create(mockEngine))
        val repo = MapGridRepositoryImpl(mapGridApi = api, clock = { now })
        val cataloniaBounds = GeoBounds(minLat = 40.5, maxLat = 42.9, minLon = 0.1, maxLon = 3.3)

        // Verify coordinate CSV generator is exact 8×8 (64 pts) row-major north->south, west->east
        val (latsCsv, lonsCsv) = OpenMeteoMapGridApi.buildRowMajorCoordinateCsv(cataloniaBounds)
        val latList = latsCsv.split(",")
        val lonList = lonsCsv.split(",")
        assertEquals(64, latList.size)
        assertEquals(64, lonList.size)
        assertEquals("42.9000", latList.first()) // Row 0 = north (maxLat)
        assertEquals("40.5000", latList.last())  // Row 7 = south (minLat)
        assertEquals("0.1000", lonList.first())  // Col 0 = west (minLon)
        assertEquals("3.3000", lonList.last())   // Col 7 = east (maxLon)

        // 1. Fetch TEMPERATURE -> makes 1 HTTP call with timezone=GMT
        val tempGrid = repo.getSpatialGrid(WeatherMapLayer.TEMPERATURE, cataloniaBounds).getOrThrow()
        assertEquals(1, capturedUrls.size)
        assertTrue(capturedUrls[0].contains("timezone=GMT"))
        assertTrue(capturedUrls[0].contains("timeformat=unixtime"))
        assertTrue(capturedUrls[0].contains("forecast_days=2"))
        assertEquals(8, tempGrid.rows)
        assertEquals(8, tempGrid.cols)
        assertEquals(listOf(1796515200L, 1796518800L), tempGrid.timestampsEpochSeconds)
        assertEquals(64, tempGrid.values[0].size)
        assertEquals(10.0f, tempGrid.values[0][0], 0.001f)
        assertEquals(22.6f, tempGrid.values[0][63], 0.01f)

        // 2. Switching to PRECIPITATION & WIND uses the free 3-layer batch cache -> 0 extra HTTP calls!
        val precipGrid = repo.getSpatialGrid(WeatherMapLayer.PRECIPITATION, cataloniaBounds).getOrThrow()
        val windGrid = repo.getSpatialGrid(WeatherMapLayer.WIND, cataloniaBounds).getOrThrow()
        assertEquals(1, capturedUrls.size)
        assertEquals(0.0f, precipGrid.values[0][0], 0.001f)
        assertEquals(6.3f, precipGrid.values[0][63], 0.01f)
        assertNotNull(windGrid.secondaryValues)
        assertEquals(5.0f, windGrid.values[0][0], 0.001f)
        assertEquals(68.0f, windGrid.values[0][63], 0.001f)
        assertEquals(270.0f, windGrid.secondaryValues!![0][63], 0.001f)
        assertEquals(180.0f, windGrid.secondaryValues!![1][0], 0.001f)

        // 3. AIR_QUALITY hits air-quality-api with timezone=GMT and caches cleanly
        val aqiGrid = repo.getSpatialGrid(WeatherMapLayer.AIR_QUALITY, cataloniaBounds).getOrThrow()
        assertEquals(2, capturedUrls.size)
        assertTrue(capturedUrls[1].contains("air-quality-api.open-meteo.com"))
        assertTrue(capturedUrls[1].contains("timezone=GMT"))
        assertEquals(20.0f, aqiGrid.values[0][0], 0.001f)
        assertEquals(83.0f, aqiGrid.values[0][63], 0.001f)

        // Cache hit on AQI within 15 min -> still 2 total HTTP calls
        repo.getSpatialGrid(WeatherMapLayer.AIR_QUALITY, cataloniaBounds).getOrThrow()
        assertEquals(2, capturedUrls.size)

        // Advance clock past 15-min TTL -> triggers fresh fetch
        now += 16 * 60L
        repo.getSpatialGrid(WeatherMapLayer.AIR_QUALITY, cataloniaBounds).getOrThrow()
        assertEquals(3, capturedUrls.size)
    }

    @Test
    fun mapGridRepository_zoomAdaptiveQuantizationScalesWithViewportSpan() {
        // Deep mountain valley zoom (Vall de Boí ~0.08° span -> fine 0.01° step, preserves micro-climate!)
        val valleyBounds = GeoBounds(minLat = 42.473, maxLat = 42.553, minLon = 0.818, maxLon = 0.898)
        val qValley = MapGridRepositoryImpl.normalizeAndQuantizeBounds(valleyBounds)
        assertTrue(qValley.minLat <= valleyBounds.minLat)
        assertTrue(qValley.maxLat >= valleyBounds.maxLat)
        assertTrue(qValley.minLon <= valleyBounds.minLon)
        assertTrue(qValley.maxLon >= valleyBounds.maxLon)
        assertTrue(
            "Expected tight valley quantized lat span <= 0.12°, got ${qValley.maxLat - qValley.minLat}",
            (qValley.maxLat - qValley.minLat) <= 0.12,
        )
        assertEquals(0.01, MapGridRepositoryImpl.adaptiveQuantizationStep(0.08), 1e-6)

        // Regional zoom (Catalonia ~2.4° × 3.2° -> coarse proportional step for high cache hit rate)
        assertEquals(0.25, MapGridRepositoryImpl.adaptiveQuantizationStep(2.4), 1e-6)
        val regionBounds = GeoBounds(minLat = 40.5, maxLat = 42.9, minLon = 0.1, maxLon = 3.3)
        val qRegion = MapGridRepositoryImpl.normalizeAndQuantizeBounds(regionBounds)
        assertTrue(qRegion.minLat <= regionBounds.minLat)
        assertTrue(qRegion.maxLat >= regionBounds.maxLat)
        assertTrue(qRegion.minLon <= regionBounds.minLon)
        assertTrue(qRegion.maxLon >= regionBounds.maxLon)
    }

    @Test
    fun reverseGeocodingApi_resolvesCatalanHamletsUrbanCitiesAndSeaFallback() = runTest {
        val mockEngine = MockEngine { request ->
            val url = request.url.toString()
            val body = when {
                url.contains("nominatim") && url.contains("lat=42.51270") -> """
                    {
                      "name": "Carrer de l'Estació",
                      "address": {
                        "neighbourhood": "Pla de l'Ermita",
                        "hamlet": "Taüll",
                        "city": "la Vall de Boí",
                        "county": "Alta Ribagorça",
                        "state": "Catalunya",
                        "country": "Espanya",
                        "country_code": "es"
                      }
                    }
                """.trimIndent()
                url.contains("nominatim") && url.contains("lat=41.38740") -> """
                    {
                      "name": "Plaça de Catalunya",
                      "address": {
                        "quarter": "la Dreta de l'Eixample",
                        "suburb": "l'Eixample",
                        "city": "Barcelona",
                        "county": "Barcelonès",
                        "state": "Catalunya",
                        "country": "Espanya",
                        "country_code": "es"
                      }
                    }
                """.trimIndent()
                url.contains("nominatim") -> """{"error": "Unable to geocode"}"""
                url.contains("bigdatacloud") -> """
                    {
                      "city": "",
                      "locality": "mar Balear",
                      "principalSubdivision": "",
                      "countryName": "",
                      "countryCode": ""
                    }
                """.trimIndent()
                else -> "{}"
            }
            respond(content = body, status = HttpStatusCode.OK, headers = jsonHeaders)
        }

        val api = ReverseGeocodingApi(HttpClientFactory.create(mockEngine))

        // 1. Pla de l'Ermita mountain resort -> picks "Pla de l'Ermita" + siblings ["Taüll", "la Vall de Boí"]
        val pla = api.reverseGeocode(42.5127, 0.8595)
        assertNotNull(pla)
        assertEquals("Pla de l'Ermita", pla!!.suggestedName)
        assertEquals("Alta Ribagorça, Catalunya", pla.region)
        assertEquals("Espanya", pla.country)
        assertTrue(pla.siblingCandidateNames.contains("Taüll"))
        assertTrue(pla.siblingCandidateNames.contains("la Vall de Boí"))

        // 2. Urban Barcelona -> picks "Barcelona" (not "Plaça de Catalunya" or "la Dreta de l'Eixample")
        val bcn = api.reverseGeocode(41.3874, 2.1686)
        assertNotNull(bcn)
        assertEquals("Barcelona", bcn!!.suggestedName)
        assertEquals("Barcelonès, Catalunya", bcn.region)

        // 3. Open Mediterranean Sea -> Nominatim errors -> BigDataCloud fallback returns "mar Balear"
        val sea = api.reverseGeocode(41.0000, 2.5000)
        assertNotNull(sea)
        assertEquals("mar Balear", sea!!.suggestedName)
    }
}
