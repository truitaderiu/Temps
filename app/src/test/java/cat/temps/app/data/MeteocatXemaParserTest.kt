package cat.temps.app.data

import cat.temps.app.data.remote.HttpClientFactory
import cat.temps.app.data.remote.XemaParser
import cat.temps.app.data.remote.dto.XemaReadingDto
import cat.temps.app.data.remote.dto.XemaStationDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MeteocatXemaParserTest {

    private val json = HttpClientFactory.json

    @Test
    fun parseActiveStations_parsesStringNumbersAndFiltersInactiveStations() {
        val rawJson = """
            [
              {
                "codi_estacio": "X4",
                "nom_estacio": "Barcelona - el Raval",
                "latitud": "41.38386",
                "longitud": "2.16774",
                "altitud": "33",
                "nom_municipi": "Barcelona",
                "codi_estat_ema": "2",
                "nom_estat_ema": "Operativa"
              },
              {
                "codi_estacio": "XF",
                "nom_estacio": "Sabadell - Parc Agrari",
                "latitud": "41.56568",
                "longitud": "2.06955",
                "altitud": "259",
                "nom_municipi": "Sabadell",
                "codi_estat_ema": "2",
                "nom_estat_ema": "Operativa"
              },
              {
                "codi_estacio": "Z9",
                "nom_estacio": "Estació Baixa",
                "latitud": "41.40000",
                "longitud": "2.15000",
                "altitud": "100",
                "nom_municipi": "Barcelona",
                "codi_estat_ema": "1",
                "nom_estat_ema": "De baixa"
              }
            ]
        """.trimIndent()

        val dtos = json.decodeFromString<List<XemaStationDto>>(rawJson)
        val stations = XemaParser.parseActiveStations(dtos)

        assertEquals(2, stations.size)
        assertEquals("X4", stations[0].code)
        assertEquals(41.38386, stations[0].latitude, 0.00001)
        assertEquals(2.16774, stations[0].longitude, 0.00001)
        assertEquals(33, stations[0].altitudeMeters)
        assertEquals("Barcelona", stations[0].municipality)

        // Nearest station matching within 15 km
        val nearBarcelona = XemaParser.findNearestStation(41.3874, 2.1686, stations)
        assertNotNull(nearBarcelona)
        assertEquals("X4", nearBarcelona!!.first.code)
        assertTrue(nearBarcelona.second < 1.0)

        val nearSabadell = XemaParser.findNearestStation(41.5433, 2.1094, stations)
        assertNotNull(nearSabadell)
        assertEquals("XF", nearSabadell!!.first.code)
        assertTrue(nearSabadell.second in 3.0..5.0)

        // Madrid (> 15 km outside Catalonia) -> null
        val nearMadrid = XemaParser.findNearestStation(40.4168, -3.7038, stations)
        assertNull(nearMadrid)
    }

    @Test
    fun parseLatestObservation_handlesOmittedCodiEstatUtcTimestampAndMsToKmhConversion() {
        // Real verified Socrata payload from docs/api-contracts.md (X4 el Raval) + older 12:30 row
        val rawJson = """
            [
              {"id": "X4300612261300", "codi_estacio": "X4", "codi_variable": "30", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "2.9", "codi_base": "SH"},
              {"id": "X4310612261300", "codi_estacio": "X4", "codi_variable": "31", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "66", "codi_base": "SH"},
              {"id": "X4320612261300", "codi_estacio": "X4", "codi_variable": "32", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "15.9", "codi_base": "SH"},
              {"id": "X4330612261300", "codi_estacio": "X4", "codi_variable": "33", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "50", "codi_base": "SH"},
              {"id": "X4340612261300", "codi_estacio": "X4", "codi_variable": "34", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "1026.2", "codi_base": "SH"},
              {"id": "X4350612261300", "codi_estacio": "X4", "codi_variable": "35", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "0", "codi_base": "SH"},
              {"id": "X4500612261300", "codi_estacio": "X4", "codi_variable": "50", "data_lectura": "2026-12-06T13:00:00.000", "data_extrem": "2026-12-06T13:10:00.000", "valor_lectura": "6.1", "codi_base": "SH"},
              {"id": "X4320612261230", "codi_estacio": "X4", "codi_variable": "32", "data_lectura": "2026-12-06T12:30:00.000", "valor_lectura": "14.1", "codi_base": "SH"},
              {"id": "X4320612261330", "codi_estacio": "X4", "codi_variable": "32", "data_lectura": "2026-12-06T13:30:00.000", "valor_lectura": "99.9", "codi_estat": "I", "codi_base": "SH"}
            ]
        """.trimIndent()

        val dtos = json.decodeFromString<List<XemaReadingDto>>(rawJson)
        val obs = XemaParser.parseLatestObservation(dtos)
        assertNotNull(obs)

        // Must parse "2026-12-06T13:00:00.000" strictly as UTC (ignoring invalid codi_estat='I' row at 13:30!)
        val expectedUtcEpoch = Instant.parse("2026-12-06T13:00:00Z").epochSecond
        assertEquals(expectedUtcEpoch, obs!!.observationEpochSeconds)

        // Values from 13:00 UTC window (not 12:30's 14.1 °C!)
        assertEquals(15.9, obs.temperatureC!!, 0.001)
        assertEquals(50, obs.humidityPercent)
        assertEquals(0.0, obs.precipitationMm!!, 0.001)
        assertEquals(1026.2, obs.stationPressureQfeHpa!!, 0.001)

        // m/s -> km/h (* 3.6)
        assertEquals(2.9 * 3.6, obs.windSpeedKmh!!, 0.001)
        assertEquals(6.1 * 3.6, obs.windGustsKmh!!, 0.001)
        assertEquals(66, obs.windDirectionDeg)
    }

    @Test
    fun parseLatestObservation_fallsBackFrom10mTo6mTo2mWindMasts() {
        val ts = "2026-12-06T13:00:00.000"

        // 6m mast fallback (48 / 49 / 53) when 10m is absent
        val mast6mRows = listOf(
            XemaReadingDto(codiVariable = "32", dataLectura = ts, valorLectura = "12.3"),
            XemaReadingDto(codiVariable = "48", dataLectura = ts, valorLectura = "4.0"),
            XemaReadingDto(codiVariable = "49", dataLectura = ts, valorLectura = "180"),
            XemaReadingDto(codiVariable = "53", dataLectura = ts, valorLectura = "8.5"),
            // Also include 2m to ensure 6m takes priority over 2m
            XemaReadingDto(codiVariable = "46", dataLectura = ts, valorLectura = "1.5"),
        )
        val obs6m = XemaParser.parseLatestObservation(mast6mRows)
        assertNotNull(obs6m)
        assertEquals(4.0 * 3.6, obs6m!!.windSpeedKmh!!, 0.001)
        assertEquals(8.5 * 3.6, obs6m.windGustsKmh!!, 0.001)
        assertEquals(180, obs6m.windDirectionDeg)

        // 2m mast fallback (46 / 47 / 56) when 10m and 6m are absent (e.g. rural stations)
        val mast2mRows = listOf(
            XemaReadingDto(codiVariable = "32", dataLectura = ts, valorLectura = "11.0", codiEstat = "T"),
            XemaReadingDto(codiVariable = "46", dataLectura = ts, valorLectura = "2.5"),
            XemaReadingDto(codiVariable = "47", dataLectura = ts, valorLectura = "270"),
            XemaReadingDto(codiVariable = "56", dataLectura = ts, valorLectura = "5.0"),
        )
        val obs2m = XemaParser.parseLatestObservation(mast2mRows)
        assertNotNull(obs2m)
        assertEquals(2.5 * 3.6, obs2m!!.windSpeedKmh!!, 0.001)
        assertEquals(5.0 * 3.6, obs2m.windGustsKmh!!, 0.001)
        assertEquals(270, obs2m.windDirectionDeg)
    }

    @Test
    fun findNearestStation_3dMountainRankingPrefersValleyStationOverCloserMountaintop() {
        // Pla de l'Ermita (42.5019, 0.8406) at 1600 m elevation
        val plaLat = 42.5019
        val plaLon = 0.8406

        val stations = listOf(
            // Boí high-mountain station (~4.9 km away, 2537 m -> +937 m delta -> effective ~42.4 km!)
            cat.temps.app.data.remote.XemaStation(
                code = "Z2",
                name = "Boí (2.537 m)",
                municipality = "la Vall de Boí",
                latitude = 42.4630,
                longitude = 0.8700,
                altitudeMeters = 2537,
            ),
            // Valley station (~9.0 km away, 1600 m -> 0 m delta -> effective ~9.0 km!)
            cat.temps.app.data.remote.XemaStation(
                code = "V9",
                name = "El Pont de Suert - Vall",
                municipality = "el Pont de Suert",
                latitude = 42.4250,
                longitude = 0.8050,
                altitudeMeters = 1600,
            ),
        )

        // Without elevation (2D fallback), Boí is horizontally closer (~4.9 km vs ~9.0 km)
        val match2d = XemaParser.findNearestStation(plaLat, plaLon, stations, locationElevationMeters = null)
        assertNotNull(match2d)
        assertEquals("Z2", match2d!!.first.code)

        // With 1600 m Copernicus DEM elevation (3D mountain ranking), valley station wins easily!
        val match3d = XemaParser.findNearestStation(plaLat, plaLon, stations, locationElevationMeters = 1600)
        assertNotNull(match3d)
        assertEquals("V9", match3d!!.first.code)
        // Returned distance is still true horizontal km (~9 km)
        assertTrue(match3d.second in 8.0..10.5)
    }
}
