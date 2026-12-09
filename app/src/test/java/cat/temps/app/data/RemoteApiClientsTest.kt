package cat.temps.app.data

import cat.temps.app.data.remote.HttpClientFactory
import cat.temps.app.data.remote.MeteocatXemaApi
import cat.temps.app.data.remote.OpenMeteoAirQualityApi
import cat.temps.app.data.remote.OpenMeteoForecastApi
import cat.temps.app.data.remote.OpenMeteoGeocodingApi
import cat.temps.app.data.remote.RainViewerApi
import cat.temps.app.data.repository.RadarRepositoryImpl
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RemoteApiClientsTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun openMeteoForecastApi_sendsBestMatchFirstAndParsesOmittedRegionalKeysAsNull() = runTest {
        var capturedUrl = ""
        var capturedUserAgent: String? = null

        val mockEngine = MockEngine { request ->
            capturedUrl = request.url.toString()
            capturedUserAgent = request.headers[HttpHeaders.UserAgent]
            respond(
                content = """
                    {
                      "latitude": 40.7128,
                      "longitude": -74.006,
                      "utc_offset_seconds": -18000,
                      "timezone": "America/New_York",
                      "current": {
                        "time": 1796564700,
                        "temperature_2m": 5.4,
                        "weather_code": 1,
                        "pressure_msl": 1018.2,
                        "uv_index": 1.2,
                        "visibility": 16000.0,
                        "is_day": 1
                      },
                      "hourly": {
                        "time": [1796562000, 1796565600],
                        "temperature_2m_best_match": [5.4, 5.8],
                        "temperature_2m_ecmwf_ifs025": [5.1, 5.6],
                        "uv_index_best_match": [1.2, 1.5]
                      },
                      "daily": {
                        "time": [1796533200],
                        "temperature_2m_max_best_match": [8.0],
                        "temperature_2m_min_best_match": [2.0]
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val api = OpenMeteoForecastApi(HttpClientFactory.create(mockEngine))
        val response = api.fetchForecast(40.7128, -74.0060)

        assertTrue(capturedUrl.contains("models=best_match%2Cmeteofrance_arome_france_hd%2Cicon_eu%2Cecmwf_ifs025"))
        assertTrue(capturedUrl.contains("past_days=1"))
        assertTrue(capturedUrl.contains("forecast_days=10"))
        assertTrue(capturedUrl.contains("timezone=auto"))
        assertTrue(capturedUrl.contains("timeformat=unixtime"))
        assertEquals(HttpClientFactory.USER_AGENT, capturedUserAgent)

        assertEquals("America/New_York", response.timezone)
        assertEquals(5.4, response.current?.temperature2m!!, 0.001)
        assertNull(response.hourly?.temperature2mAromeHd)
        assertNull(response.hourly?.temperature2mIconEu)
        assertEquals(listOf(5.1, 5.6), response.hourly?.temperature2mEcmwf)
    }

    @Test
    fun openMeteoAirQualityApi_sendsVerifiedQueryAndParsesTrailingNulls() = runTest {
        var capturedUrl = ""
        val mockEngine = MockEngine { request ->
            capturedUrl = request.url.toString()
            respond(
                content = """
                    {
                      "timezone": "Europe/Madrid",
                      "current": {
                        "time": 1796562000,
                        "european_aqi": 28,
                        "pm2_5": 7.1,
                        "pm10": 10.5,
                        "ozone": 75.0,
                        "nitrogen_dioxide": 6.7
                      },
                      "hourly": {
                        "time": [1796562000, 1796565600],
                        "european_aqi": [28, null],
                        "pm2_5": [7.1, null]
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        val api = OpenMeteoAirQualityApi(HttpClientFactory.create(mockEngine))
        val res = api.fetchAirQuality(41.3874, 2.1686)

        assertTrue(capturedUrl.contains("past_days=1"))
        assertTrue(capturedUrl.contains("forecast_days=5"))
        assertTrue(capturedUrl.contains("timeformat=unixtime"))
        assertTrue(capturedUrl.contains("european_aqi"))
        assertTrue(capturedUrl.contains("european_aqi_pm2_5"))
        assertEquals(28, res.current?.europeanAqi)
        assertEquals(listOf(28, null), res.hourly?.europeanAqi)
    }

    @Test
    fun openMeteoGeocodingApi_handlesOmittedResultsOnZeroMatches() = runTest {
        val capturedUrls = mutableListOf<String>()
        val mockEngine = MockEngine { request ->
            capturedUrls += request.url.toString()
            val query = request.url.parameters["name"]
            val body = if (query == "Sabadell") {
                """
                    {
                      "results": [
                        {
                          "id": 3111199,
                          "name": "Sabadell",
                          "latitude": 41.54329,
                          "longitude": 2.10942,
                          "country_code": "ES",
                          "timezone": "Europe/Madrid",
                          "country": "Espanya",
                          "admin1": "Catalunya"
                        }
                      ],
                      "generationtime_ms": 0.09
                    }
                """.trimIndent()
            } else {
                // Real Open-Meteo response on zero matches: `results` key is completely omitted!
                """{"generationtime_ms": 0.04}"""
            }
            respond(content = body, status = HttpStatusCode.OK, headers = jsonHeaders)
        }

        val api = OpenMeteoGeocodingApi(HttpClientFactory.create(mockEngine))

        val emptyResponse = api.searchCities("zzz_nonexistent_city_999")
        assertTrue(emptyResponse.results.isEmpty())
        assertTrue(capturedUrls[0].contains("language=ca"))
        assertTrue(capturedUrls[0].contains("count=12"))
        assertTrue(capturedUrls[0].contains("format=json"))

        val hitResponse = api.searchCities("Sabadell")
        assertEquals(1, hitResponse.results.size)
        assertEquals("Sabadell", hitResponse.results[0].name)
        assertEquals("Catalunya", hitResponse.results[0].admin1)
        assertEquals("Espanya", hitResponse.results[0].country)
    }

    @Test
    fun meteocatXemaApi_neverFiltersCodiEstatVAndRetriesWith6HourWindow() = runTest {
        val whereClauses = mutableListOf<String>()
        var attempt = 0
        val mockEngine = MockEngine { request ->
            whereClauses += request.url.parameters["\$where"].orEmpty()
            attempt++
            val body = if (attempt == 1) {
                "[]"
            } else {
                """
                    [
                      {"codi_estacio": "X4", "codi_variable": "32", "data_lectura": "2026-12-06T10:00:00.000", "valor_lectura": "13.4"},
                      {"codi_estacio": "X4", "codi_variable": "33", "data_lectura": "2026-12-06T10:00:00.000", "valor_lectura": "62"}
                    ]
                """.trimIndent()
            }
            respond(content = body, status = HttpStatusCode.OK, headers = jsonHeaders)
        }

        val api = MeteocatXemaApi(HttpClientFactory.create(mockEngine))
        val obs = api.fetchLatestObservation(
            stationCode = "X4",
            nowUtc = Instant.parse("2026-12-06T14:00:00Z"),
        )

        assertNotNull(obs)
        assertEquals(13.4, obs!!.temperatureC!!, 0.001)
        assertEquals(62, obs.humidityPercent)
        assertEquals(2, whereClauses.size)
        // CRITICAL: NEVER filter `codi_estat='V'`
        whereClauses.forEach { clause ->
            assertFalse(clause.contains("codi_estat"))
            assertTrue(clause.contains("codi_estacio='X4'"))
        }
        assertTrue(whereClauses[0].contains("2026-12-06T11:00:00.000"))
        assertTrue(whereClauses[1].contains("2026-12-06T08:00:00.000"))
    }

    @Test
    fun rainViewerRepository_clampsZoomTo7UsesFramePathAndHandlesEmptyNowcast() = runTest {
        var requestCount = 0
        val mockEngine = MockEngine {
            requestCount++
            respond(
                content = """
                    {
                      "version": "2.0",
                      "generated": 1796565023,
                      "host": "https://tilecache.rainviewer.com",
                      "radar": {
                        "past": [
                          {"time": 1796564400, "path": "/v2/radar/04faf7524d38"},
                          {"time": 1796565000, "path": "/v2/radar/3946877d2bb6"}
                        ],
                        "nowcast": []
                      }
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = jsonHeaders,
            )
        }

        var now = 1796565100L
        val repo = RadarRepositoryImpl(
            rainViewerApi = RainViewerApi(HttpClientFactory.create(mockEngine)),
            clock = { now },
        )

        val timeline = repo.getRadarTimeline().getOrThrow()
        assertEquals("https://tilecache.rainviewer.com", timeline.host)
        assertEquals(2, timeline.pastFrames.size)
        assertTrue(timeline.nowcastFrames.isEmpty())
        assertEquals("/v2/radar/3946877d2bb6", timeline.pastFrames.last().path)
        assertFalse(timeline.pastFrames.last().isNowcast)

        // Cached within 5 minutes -> no second HTTP request
        repo.getRadarTimeline().getOrThrow()
        assertEquals(1, requestCount)

        // Force refresh -> hits API again
        repo.getRadarTimeline(forceRefresh = true).getOrThrow()
        assertEquals(2, requestCount)

        // Verify buildTileUrl clamps z > 7 -> 7, uses framePath, size=512, color=2, 1_1
        val clampedUrl = repo.buildTileUrl(
            host = timeline.host,
            framePath = timeline.pastFrames.last().path,
            z = 10,
            x = 64,
            y = 47,
        )
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/3946877d2bb6/512/7/64/47/2/1_1.png",
            clampedUrl,
        )

        // Verify z <= 7 is preserved
        val zoom5Url = repo.buildTileUrl(
            host = "https://tilecache.rainviewer.com/",
            framePath = "v2/radar/04faf7524d38",
            z = 5,
            x = 16,
            y = 11,
            size = 256,
            colorScheme = 2,
            smooth = true,
            snow = true,
        )
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/04faf7524d38/512/5/16/11/2/1_1.png",
            zoom5Url,
        )
    }
}
