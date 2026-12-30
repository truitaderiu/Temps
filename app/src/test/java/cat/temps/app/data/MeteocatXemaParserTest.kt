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

    @Test
    fun findNearestStation_fallsBackToHorizontallyNearestWhenNoStationIsAltitudeCompatible() {
        // Real Taüll coordinates (1514 m elevation from Open-Meteo DEM)
        val taullLat = 42.52029
        val taullLon = 0.84745

        val stations = listOf(
            // Boí (Z2): 6.74 km horizontally, 2537 m (+1023 m delta)
            cat.temps.app.data.remote.XemaStation(
                code = "Z2",
                name = "Boí (2.537 m)",
                municipality = "La Vall de Boí",
                latitude = 42.46603,
                longitude = 0.88403,
                altitudeMeters = 2537,
            ),
            // Lac Redon (VS): 14.28 km horizontally, 2245 m (+731 m delta)
            cat.temps.app.data.remote.XemaStation(
                code = "VS",
                name = "Lac Redon (2.245 m)",
                municipality = "Vielha e Mijaran",
                latitude = 42.63836,
                longitude = 0.7789,
                altitudeMeters = 2245,
            ),
        )

        val match = XemaParser.findNearestStation(
            latitude = taullLat,
            longitude = taullLon,
            stations = stations,
            locationElevationMeters = 1514,
        )
        assertNotNull(match)
        assertEquals("Z2", match!!.first.code)
        assertTrue(match.second in 6.0..7.5)
    }

    @Test
    fun parseActiveStations_normalizesSocrata10xScaledAltitudesAndFixesPradesSelection() {
        val rawJson = """
            [
              {
                "codi_estacio": "XR",
                "nom_estacio": "Prades",
                "latitud": "41.31481",
                "longitud": "0.98161",
                "altitud": "9270",
                "nom_municipi": "Prades",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "CW",
                "nom_estacio": "l'Espluga de Francolí",
                "latitud": "41.39242",
                "longitud": "1.09895",
                "altitud": "4460",
                "nom_municipi": "L'Espluga de Francolí",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "X4",
                "nom_estacio": "Barcelona - el Raval",
                "latitud": "41.38386",
                "longitud": "2.16774",
                "altitud": "330",
                "nom_municipi": "Barcelona",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "Z2",
                "nom_estacio": "Boí (2.537 m)",
                "latitud": "42.46603",
                "longitud": "0.88403",
                "altitud": "25370",
                "nom_municipi": "La Vall de Boí",
                "codi_estat_ema": "2"
              }
            ]
        """.trimIndent()

        val dtos = json.decodeFromString<List<XemaStationDto>>(rawJson)
        val stations = XemaParser.parseActiveStations(dtos)

        assertEquals(4, stations.size)
        val byCode = stations.associateBy { it.code }
        assertEquals(927, byCode.getValue("XR").altitudeMeters)
        assertEquals(446, byCode.getValue("CW").altitudeMeters)
        assertEquals(33, byCode.getValue("X4").altitudeMeters)
        assertEquals(2537, byCode.getValue("Z2").altitudeMeters)

        val match = XemaParser.findNearestStation(
            latitude = 41.3094,
            longitude = 0.9875,
            stations = stations,
            locationElevationMeters = 951,
        )
        assertNotNull(match)
        assertEquals("XR", match!!.first.code)
        assertTrue(match.second < 1.5)
    }

    @Test
    fun parseActiveStations_sanitizesSingleOutlierAndFloat32OverflowWithoutScalingValidCatalog() {
        val rawJson = """
            [
              {
                "codi_estacio": "X4",
                "nom_estacio": "Barcelona - el Raval",
                "latitud": "41.38386",
                "longitud": "2.16774",
                "altitud": "33",
                "nom_municipi": "Barcelona",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "XF",
                "nom_estacio": "Sabadell - Parc Agrari",
                "latitud": "41.56568",
                "longitud": "2.06955",
                "altitud": "259",
                "nom_municipi": "Sabadell",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "XR",
                "nom_estacio": "Prades",
                "latitud": "41.31481",
                "longitud": "0.98161",
                "altitud": "927",
                "nom_municipi": "Prades",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "CW",
                "nom_estacio": "l'Espluga de Francolí",
                "latitud": "41.39242",
                "longitud": "1.09895",
                "altitud": "4460",
                "nom_municipi": "L'Espluga de Francolí",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "CX",
                "nom_estacio": "Vic - 1",
                "latitud": "41.93000",
                "longitud": "2.25000",
                "altitud": "49779998779296875",
                "nom_municipi": "Vic",
                "codi_estat_ema": "2"
              },
              {
                "codi_estacio": "Z7",
                "nom_estacio": "Espot (2.519 m)",
                "latitud": "42.53410",
                "longitud": "1.05474",
                "altitud": "251900000000000",
                "nom_municipi": "Espot",
                "codi_estat_ema": "2"
              }
            ]
        """.trimIndent()

        val dtos = json.decodeFromString<List<XemaStationDto>>(rawJson)
        val byCode = XemaParser.parseActiveStations(dtos).associateBy { it.code }

        assertEquals(33, byCode.getValue("X4").altitudeMeters)
        assertEquals(259, byCode.getValue("XF").altitudeMeters)
        assertEquals(927, byCode.getValue("XR").altitudeMeters)
        assertEquals(446, byCode.getValue("CW").altitudeMeters)
        assertEquals(0, byCode.getValue("CX").altitudeMeters)
        assertEquals(2519, byCode.getValue("Z7").altitudeMeters)
    }

    @Test
    fun normalizeCachedStations_healsCorruptedCacheAndLeavesCleanCacheUnchanged() {
        val corrupted = listOf(
            cat.temps.app.data.remote.XemaStation("XR", "Prades", "Prades", 41.31481, 0.98161, 9270),
            cat.temps.app.data.remote.XemaStation("CW", "l'Espluga de Francolí", "L'Espluga de Francolí", 41.39242, 1.09895, 4460),
            cat.temps.app.data.remote.XemaStation("X4", "Barcelona - el Raval", "Barcelona", 41.38386, 2.16774, 330),
        )

        val (healed, changedFirst) = XemaParser.normalizeCachedStations(corrupted)
        assertTrue(changedFirst)
        assertEquals(927, healed[0].altitudeMeters)
        assertEquals(446, healed[1].altitudeMeters)
        assertEquals(33, healed[2].altitudeMeters)

        val (rechecked, changedSecond) = XemaParser.normalizeCachedStations(healed)
        assertTrue(!changedSecond)
        assertEquals(healed, rechecked)
    }

    @Test
    fun parseAllLatestObservations_parsesAllVariablesAndComputesQnhPressure() {
        val stations = listOf(
            cat.temps.app.data.remote.XemaStation("D5", "Observatori Fabra", "Barcelona", 41.41864, 2.12379, 410),
            cat.temps.app.data.remote.XemaStation("Z2", "Boí (2.537 m)", "La Vall de Boí", 42.46603, 0.88403, 2537),
        )
        val ts = "2026-12-29T22:00:00.000"
        val readings = listOf(
            // D5: 10m wind mast + QFE pressure + irradiance + Tx/Tn + PPTx1min
            XemaReadingDto(codiEstacio = "D5", codiVariable = "32", dataLectura = ts, valorLectura = "11.5"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "40", dataLectura = ts, valorLectura = "12.0"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "42", dataLectura = ts, valorLectura = "10.9"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "33", dataLectura = ts, valorLectura = "68"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "34", dataLectura = ts, valorLectura = "981.2"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "35", dataLectura = ts, valorLectura = "1.4"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "72", dataLectura = ts, valorLectura = "0.6"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "36", dataLectura = ts, valorLectura = "120"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "30", dataLectura = ts, valorLectura = "5.0"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "31", dataLectura = ts, valorLectura = "270"),
            XemaReadingDto(codiEstacio = "D5", codiVariable = "50", dataLectura = ts, valorLectura = "9.0"),
            // Z2: 2m mast + snow depth
            XemaReadingDto(codiEstacio = "Z2", codiVariable = "32", dataLectura = ts, valorLectura = "-4.5"),
            XemaReadingDto(codiEstacio = "Z2", codiVariable = "38", dataLectura = ts, valorLectura = "85"),
            XemaReadingDto(codiEstacio = "Z2", codiVariable = "46", dataLectura = ts, valorLectura = "2.0"),
            XemaReadingDto(codiEstacio = "Z2", codiVariable = "47", dataLectura = ts, valorLectura = "180"),
            // Invalid reading must be skipped
            XemaReadingDto(codiEstacio = "Z2", codiVariable = "32", dataLectura = "2026-12-29T22:30:00.000", valorLectura = "99", codiEstat = "I"),
        )

        val result = XemaParser.parseAllLatestObservations(readings, stations).associateBy { it.station.code }
        assertEquals(2, result.size)

        val d5 = result.getValue("D5").observation
        assertEquals(11.5, d5.temperatureC!!, 0.001)
        assertEquals(12.0, d5.tempMax30mC!!, 0.001)
        assertEquals(10.9, d5.tempMin30mC!!, 0.001)
        assertEquals(68, d5.humidityPercent)
        assertEquals(1.4, d5.precipitationMm!!, 0.001)
        assertEquals(0.6, d5.precipMax1MinMm!!, 0.001)
        assertEquals(120.0, d5.solarIrradianceWm2!!, 0.001)
        assertEquals(10, d5.windMastMeters)
        assertEquals(18.0, d5.windSpeedKmh!!, 0.001)
        assertEquals(32.4, d5.windGustsKmh!!, 0.001)
        assertEquals(270, d5.windDirectionDeg)
        // Hypsometric QNH from 981.2 hPa at 410 m should be ~1030 hPa
        assertTrue(d5.seaLevelPressureQnhHpa!! in 1028.0..1033.0)

        val z2 = result.getValue("Z2").observation
        assertEquals(-4.5, z2.temperatureC!!, 0.001)
        assertEquals(85.0, z2.snowDepthCm!!, 0.001)
        assertEquals(2, z2.windMastMeters)
        assertEquals(7.2, z2.windSpeedKmh!!, 0.001)
    }

    @Test
    fun parseStationHistory24h_ordersChronologicallyAndComputesAggregates() {
        val readings = listOf(
            XemaReadingDto(codiVariable = "32", dataLectura = "2026-12-29T21:00:00.000", valorLectura = "8.0"),
            XemaReadingDto(codiVariable = "35", dataLectura = "2026-12-29T21:00:00.000", valorLectura = "1.2"),
            XemaReadingDto(codiVariable = "50", dataLectura = "2026-12-29T21:00:00.000", valorLectura = "6.0"),
            XemaReadingDto(codiVariable = "32", dataLectura = "2026-12-29T20:00:00.000", valorLectura = "5.5"),
            XemaReadingDto(codiVariable = "35", dataLectura = "2026-12-29T20:00:00.000", valorLectura = "0.8"),
            XemaReadingDto(codiVariable = "50", dataLectura = "2026-12-29T20:00:00.000", valorLectura = "4.0"),
            XemaReadingDto(codiVariable = "32", dataLectura = "2026-12-29T21:30:00.000", valorLectura = "6.2"),
        )
        val history = XemaParser.parseStationHistory24h("XR", readings)
        assertEquals("XR", history.stationCode)
        assertEquals(3, history.points.size)
        assertEquals(5.5, history.points[0].temperatureC!!, 0.001)
        assertEquals(8.0, history.points[1].temperatureC!!, 0.001)
        assertEquals(6.2, history.points[2].temperatureC!!, 0.001)
        assertEquals(5.5, history.tempMinC!!, 0.001)
        assertEquals(8.0, history.tempMaxC!!, 0.001)
        assertEquals(2.0, history.totalPrecipMm, 0.001)
        assertEquals(21.6, history.maxGustKmh!!, 0.001)
    }
}
