package cat.temps.app.data

import cat.temps.app.data.fusion.WeatherFusionEngine
import cat.temps.app.data.remote.XemaMatch
import cat.temps.app.data.remote.XemaObservation
import cat.temps.app.data.remote.XemaStation
import cat.temps.app.data.remote.dto.AirQualityCurrentDto
import cat.temps.app.data.remote.dto.AirQualityHourlyDto
import cat.temps.app.data.remote.dto.OpenMeteoAirQualityResponse
import cat.temps.app.data.remote.dto.OpenMeteoCurrentDto
import cat.temps.app.data.remote.dto.OpenMeteoDailyDto
import cat.temps.app.data.remote.dto.OpenMeteoForecastResponse
import cat.temps.app.data.remote.dto.OpenMeteoHourlyDto
import cat.temps.app.domain.model.ClimateAverages
import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.MonthlyClimateNormal
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherModelSource
import cat.temps.app.domain.model.XemaOverrideBlockedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZonedDateTime
import java.time.ZoneId

class WeatherFusionEngineTest {

    private val engine = WeatherFusionEngine()

    private val barcelona = SavedCity(
        id = "default_barcelona",
        name = "Barcelona",
        region = "Catalunya",
        country = "Espanya",
        latitude = 41.3874,
        longitude = 2.1686,
        timezone = "Europe/Madrid",
    )

    private val newYork = SavedCity(
        id = "om_5128581",
        name = "New York",
        region = "New York",
        country = "Estats Units",
        latitude = 40.7128,
        longitude = -74.0060,
        timezone = "America/New_York",
    )

    private val lasPalmas = SavedCity(
        id = "om_2515270",
        name = "Las Palmas de Gran Canaria",
        region = "Illes Canàries",
        country = "Espanya",
        latitude = 28.1235,
        longitude = -15.4363,
        timezone = "Atlantic/Canary",
    )

    // Sunday 2026-12-06T14:00:00+01:00 (CET) -> epoch 1796562000
    private val bcnMidnightEpoch: Long =
        ZonedDateTime.of(2026, 12, 6, 0, 0, 0, 0, ZoneId.of("Europe/Madrid")).toEpochSecond()
    private val bcnNowEpoch: Long = bcnMidnightEpoch + 14 * 3600L + 15 * 60L // 14:15 CET

    @Test
    fun temporalSplicing_prefersAromeHdForFirst48HoursThenSplicesToEcmwf() {
        val totalHours = 240
        val times = List(totalHours) { i -> bcnMidnightEpoch + i * 3600L }
        val dailyTimes = List(10) { d -> bcnMidnightEpoch + d * 86_400L }

        val forecast = OpenMeteoForecastResponse(
            timezone = "Europe/Madrid",
            utcOffsetSeconds = 3600,
            current = OpenMeteoCurrentDto(
                time = bcnNowEpoch,
                temperature2m = 15.0,
                apparentTemperature = 14.0,
                relativeHumidity2m = 60,
                dewPoint2m = 7.3,
                precipitation = 0.0,
                weatherCode = 2,
                pressureMsl = 1025.0,
                windSpeed10m = 12.0,
                windDirection10m = 70,
                windGusts10m = 20.0,
                cloudCover = 40,
                isDay = 1,
                uvIndex = 2.1,
                visibility = 24_000.0,
            ),
            hourly = OpenMeteoHourlyDto(
                time = times,
                // AROME HD available for indices 0..61 (covering hours 0..47 from index 14!)
                temperature2mAromeHd = List(totalHours) { i -> if (i < 65) 16.5 else null },
                apparentTemperatureAromeHd = List(totalHours) { i -> if (i < 65) 15.8 else null },
                relativeHumidity2mAromeHd = List(totalHours) { i -> if (i < 65) 55 else null },
                dewPoint2mAromeHd = List(totalHours) { i -> if (i < 65) 7.5 else null },
                precipitationAromeHd = List(totalHours) { i -> if (i < 65) 0.4 else null },
                windSpeed10mAromeHd = List(totalHours) { i -> if (i < 65) 18.0 else null },
                windGusts10mAromeHd = List(totalHours) { i -> if (i < 65) 28.0 else null },
                windDirection10mAromeHd = List(totalHours) { i -> if (i < 65) 85 else null },
                // AROME omits weatherCode, pressureMsl, cloudCover, precipProb (nulls)
                weatherCodeAromeHd = List(totalHours) { null },
                pressureMslAromeHd = List(totalHours) { null },
                cloudCoverAromeHd = List(totalHours) { null },
                precipitationProbabilityAromeHd = List(totalHours) { null },

                // ICON-EU available for indices 0..127
                temperature2mIconEu = List(totalHours) { i -> if (i < 128) 15.9 else null },
                precipitationIconEu = List(totalHours) { i -> if (i < 128) 0.2 else null },
                weatherCodeIconEu = List(totalHours) { i -> if (i < 128) 3 else null },
                pressureMslIconEu = List(totalHours) { i -> if (i < 128) 1024.0 else null },
                cloudCoverIconEu = List(totalHours) { i -> if (i < 128) 75 else null },
                precipitationProbabilityIconEu = List(totalHours) { i -> if (i < 128) 35 else null },

                // ECMWF IFS available all 240h
                temperature2mEcmwf = List(totalHours) { 14.8 },
                apparentTemperatureEcmwf = List(totalHours) { 13.9 },
                relativeHumidity2mEcmwf = List(totalHours) { 68 },
                dewPoint2mEcmwf = List(totalHours) { 8.9 },
                precipitationEcmwf = List(totalHours) { 0.1 },
                weatherCodeEcmwf = List(totalHours) { 61 },
                pressureMslEcmwf = List(totalHours) { 1020.0 },
                windSpeed10mEcmwf = List(totalHours) { 10.0 },
                windGusts10mEcmwf = List(totalHours) { 16.0 },
                windDirection10mEcmwf = List(totalHours) { 120 },
                cloudCoverEcmwf = List(totalHours) { 90 },
                precipitationProbabilityEcmwf = List(totalHours) { 60 },

                // best_match supplies UV, visibility, is_day
                temperature2mBestMatch = List(totalHours) { 15.2 },
                uvIndexBestMatch = List(totalHours) { 3.5 },
                visibilityBestMatch = List(totalHours) { 18_500.0 },
                isDayBestMatch = List(totalHours) { 1 },
            ),
            daily = OpenMeteoDailyDto(
                time = dailyTimes,
                temperature2mMaxAromeHd = List(10) { d -> if (d < 2) 18.0 else null },
                temperature2mMinAromeHd = List(10) { d -> if (d < 2) 10.0 else null },
                precipitationSumAromeHd = List(10) { d -> if (d < 2) 1.5 else null },
                temperature2mMaxEcmwf = List(10) { 15.5 },
                temperature2mMinEcmwf = List(10) { 8.5 },
                precipitationSumEcmwf = List(10) { 0.3 },
                weatherCodeIconEu = List(10) { d -> if (d < 5) 2 else null },
                weatherCodeEcmwf = List(10) { 3 },
                precipitationProbabilityMaxIconEu = List(10) { d -> if (d < 5) 25 else null },
                precipitationProbabilityMaxEcmwf = List(10) { 45 },
                uvIndexMaxBestMatch = List(10) { 4.2 },
                sunriseBestMatch = dailyTimes.map { it + 8 * 3600L },
                sunsetBestMatch = dailyTimes.map { it + 17 * 3600L },
                windSpeed10mMaxEcmwf = List(10) { 20.0 },
                windGusts10mMaxEcmwf = List(10) { 32.0 },
            ),
        )

        val bundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = null,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )

        // V2: Retains full calendar day 00:00..23:59 of Avui (all 240 hours starting at 00:00)
        assertEquals(240, bundle.hourly.size)
        assertEquals("00", bundle.hourly[0].localHourLabel)
        assertTrue(bundle.hourly[0].isPastHour)
        assertFalse(bundle.hourly[0].isCurrentHour)
        assertEquals("13", bundle.hourly[13].localHourLabel)
        assertTrue(bundle.hourly[13].isPastHour)
        assertEquals("Ara", bundle.hourly[14].localHourLabel)
        assertFalse(bundle.hourly[14].isPastHour)
        assertTrue(bundle.hourly[14].isCurrentHour)
        assertEquals("15", bundle.hourly[15].localHourLabel)
        assertFalse(bundle.hourly[15].isPastHour)
        assertFalse(bundle.hourly[15].isCurrentHour)

        // Astronomy populated automatically in fuse()
        assertNotNull(bundle.moonData)
        assertNotNull(bundle.solarTwilight)

        // Current hour (idx 14) and +47h (idx 61) MUST use AROME HD as primary source
        val araHour = bundle.hourly[14]
        assertEquals(WeatherModelSource.AROME_HD, araHour.modelBreakdown.primarySource)
        assertEquals(16.5, araHour.temperature, 0.001)
        assertEquals(0.4, araHour.precipMm, 0.001)
        assertEquals(18.0, araHour.windSpeedKmh, 0.001)
        // AROME-missing fields fall back to ICON-EU (weatherCode=3, pressure=1024, cloud=75, prob=35)
        assertEquals(3, araHour.weatherCode)
        assertEquals(1024.0, araHour.pressureHpa, 0.001)
        assertEquals(75, araHour.cloudCoverPercent)
        assertEquals(35, araHour.precipProbability)
        // UV and visibility come from best_match
        assertEquals(3.5, araHour.uvIndex, 0.001)
        assertEquals(18_500.0, araHour.visibilityMeters, 0.001)

        assertEquals(WeatherModelSource.AROME_HD, bundle.hourly[14 + 47].modelBreakdown.primarySource)
        assertEquals(16.5, bundle.hourly[14 + 47].temperature, 0.001)

        // Hour +48 from now (idx 62) MUST splice seamlessly to ECMWF IFS even though AROME/ICON had values at idx 62!
        assertEquals(WeatherModelSource.ECMWF_IFS, bundle.hourly[14 + 48].modelBreakdown.primarySource)
        assertEquals(14.8, bundle.hourly[14 + 48].temperature, 0.001)
        assertEquals(61, bundle.hourly[14 + 48].weatherCode)
        assertEquals(1020.0, bundle.hourly[14 + 48].pressureHpa, 0.001)
        assertEquals(3.5, bundle.hourly[14 + 48].uvIndex, 0.001)

        // Verify Catalan daily labels (2026-12-06 is Sunday -> Avui, Dl., Dt., Dc., Dj., Dv., Ds., Dg.)
        assertEquals(10, bundle.daily.size)
        assertEquals("Avui", bundle.daily[0].dayLabel)
        assertEquals("Dl.", bundle.daily[1].dayLabel)
        assertEquals("Dt.", bundle.daily[2].dayLabel)
        assertEquals("Dc.", bundle.daily[3].dayLabel)
        assertEquals("Dj.", bundle.daily[4].dayLabel)
        assertEquals("Dv.", bundle.daily[5].dayLabel)
        assertEquals("Ds.", bundle.daily[6].dayLabel)
        assertEquals("Dg.", bundle.daily[7].dayLabel)
        // Day 0 uses AROME max/min (18.0/10.0); Day 2 splices to ECMWF (15.5/8.5)
        assertEquals(18.0, bundle.daily[0].tempMax, 0.001)
        assertEquals(15.5, bundle.daily[2].tempMax, 0.001)

        assertEquals("AROME HD 1,5 km → ECMWF", bundle.activeModelSummary)
    }

    @Test
    fun outOfDomainFallback_canaryIslandsUsesIconEuAndNewYorkUsesEcmwf() {
        val totalHours = 72
        val baseEpoch = 1796511600L
        val times = List(totalHours) { i -> baseEpoch + i * 3600L }

        // Canary Islands: AROME HD completely omitted (null), ICON-EU + ECMWF present
        val canaryForecast = OpenMeteoForecastResponse(
            timezone = "Atlantic/Canary",
            hourly = OpenMeteoHourlyDto(
                time = times,
                temperature2mAromeHd = null,
                temperature2mIconEu = List(totalHours) { 21.4 },
                temperature2mEcmwf = List(totalHours) { 20.8 },
                temperature2mBestMatch = List(totalHours) { 21.0 },
                precipitationIconEu = List(totalHours) { 0.0 },
                precipitationEcmwf = List(totalHours) { 0.0 },
                uvIndexBestMatch = List(totalHours) { 6.0 },
                visibilityBestMatch = List(totalHours) { 25_000.0 },
            ),
        )

        val canaryBundle = engine.fuse(
            city = lasPalmas,
            forecast = canaryForecast,
            airQuality = null,
            xemaMatch = null,
            xemaOverrideEnabled = true,
            nowEpochSeconds = baseEpoch,
        )

        assertEquals(WeatherModelSource.ICON_EU, canaryBundle.hourly[0].modelBreakdown.primarySource)
        assertEquals(21.4, canaryBundle.hourly[0].temperature, 0.001)
        assertNull(canaryBundle.hourly[0].modelBreakdown.aromeTemp)
        assertEquals(WeatherModelSource.ECMWF_IFS, canaryBundle.hourly[48].modelBreakdown.primarySource)
        assertEquals(20.8, canaryBundle.hourly[48].temperature, 0.001)
        assertEquals("ICON-EU 7 km → ECMWF", canaryBundle.activeModelSummary)

        // New York: BOTH AROME HD and ICON-EU completely omitted (null)
        val nyForecast = OpenMeteoForecastResponse(
            timezone = "America/New_York",
            hourly = OpenMeteoHourlyDto(
                time = times,
                temperature2mAromeHd = null,
                temperature2mIconEu = null,
                temperature2mEcmwf = List(totalHours) { 4.0 },
                temperature2mBestMatch = List(totalHours) { 6.0 },
                precipitationEcmwf = List(totalHours) { 0.2 },
                precipitationBestMatch = List(totalHours) { 0.8 },
                uvIndexBestMatch = List(totalHours) { 1.5 },
                visibilityBestMatch = List(totalHours) { 16_000.0 },
            ),
        )

        val nyBundle = engine.fuse(
            city = newYork,
            forecast = nyForecast,
            airQuality = null,
            xemaMatch = null,
            xemaOverrideEnabled = true,
            nowEpochSeconds = baseEpoch,
        )

        assertEquals(WeatherModelSource.ECMWF_IFS, nyBundle.hourly[0].modelBreakdown.primarySource)
        assertEquals(4.0, nyBundle.hourly[0].temperature, 0.001)
        // Spread should include {ecmwf=4.0, best_match=6.0} so NY still has real dispersion!
        assertEquals(4.0, nyBundle.hourly[0].modelBreakdown.tempMinSpread, 0.001)
        assertEquals(6.0, nyBundle.hourly[0].modelBreakdown.tempMaxSpread, 0.001)
        assertEquals(1.0, nyBundle.hourly[0].modelBreakdown.tempStdDev, 0.001)
        assertEquals("ECMWF IFS · Global", nyBundle.activeModelSummary)
    }

    @Test
    fun dispersionAndConfidenceClassification_computesExactStdDevAndThresholds() {
        val baseEpoch = 1796511600L
        val times = listOf(baseEpoch, baseEpoch + 3600L, baseEpoch + 7200L)

        // Hour 0: HIGH — temps [15.0, 15.5, 16.0] (stdDev ~0.408), precip [0.0, 0.2, 0.4] (spread 0.4)
        // Hour 1: MEDIUM — temps [12.0, 14.0, 16.0] (stdDev ~1.633), precip [0.0, 0.5, 1.0] (spread 1.0)
        // Hour 2: LOW — temps [10.0, 15.0, 20.0] (stdDev ~4.082), precip [0.0, 2.0, 5.0] (spread 5.0)
        val forecast = OpenMeteoForecastResponse(
            timezone = "Europe/Madrid",
            hourly = OpenMeteoHourlyDto(
                time = times,
                temperature2mAromeHd = listOf(15.0, 12.0, 10.0),
                temperature2mIconEu = listOf(15.5, 14.0, 15.0),
                temperature2mEcmwf = listOf(16.0, 16.0, 20.0),
                precipitationAromeHd = listOf(0.0, 0.0, 0.0),
                precipitationIconEu = listOf(0.2, 0.5, 2.0),
                precipitationEcmwf = listOf(0.4, 1.0, 5.0),
            ),
        )

        val bundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = null,
            xemaOverrideEnabled = false,
            nowEpochSeconds = baseEpoch,
        )

        // Hour 0 -> HIGH
        val h0 = bundle.hourly[0]
        assertEquals(15.0, h0.modelBreakdown.tempMinSpread, 0.001)
        assertEquals(16.0, h0.modelBreakdown.tempMaxSpread, 0.001)
        assertEquals(0.4082, h0.modelBreakdown.tempStdDev, 0.005)
        assertEquals(0.0, h0.modelBreakdown.precipMinSpread, 0.001)
        assertEquals(0.4, h0.modelBreakdown.precipMaxSpread, 0.001)
        assertEquals(ForecastConfidence.HIGH, h0.confidence)

        // Hour 1 -> MEDIUM
        val h1 = bundle.hourly[1]
        assertEquals(1.633, h1.modelBreakdown.tempStdDev, 0.005)
        assertEquals(ForecastConfidence.MEDIUM, h1.confidence)

        // Hour 2 -> LOW
        val h2 = bundle.hourly[2]
        assertEquals(4.082, h2.modelBreakdown.tempStdDev, 0.005)
        assertEquals(0.0, h2.modelBreakdown.precipMinSpread, 0.001)
        assertEquals(5.0, h2.modelBreakdown.precipMaxSpread, 0.001)
        assertEquals(ForecastConfidence.LOW, h2.confidence)

        // Boundary verification on helper directly
        assertEquals(ForecastConfidence.HIGH, WeatherFusionEngine.classifyConfidence(1.2, 1.0))
        assertEquals(ForecastConfidence.MEDIUM, WeatherFusionEngine.classifyConfidence(1.21, 0.0))
        assertEquals(ForecastConfidence.MEDIUM, WeatherFusionEngine.classifyConfidence(0.5, 2.0))
        assertEquals(ForecastConfidence.MEDIUM, WeatherFusionEngine.classifyConfidence(2.5, 3.5))
        assertEquals(ForecastConfidence.LOW, WeatherFusionEngine.classifyConfidence(2.51, 0.0))
        assertEquals(ForecastConfidence.LOW, WeatherFusionEngine.classifyConfidence(0.5, 3.6))
    }

    @Test
    fun pressureTrend_detectsRisingFallingAndSteadyFrom3HourDelta() {
        val baseEpoch = 1796511600L
        val times = List(6) { i -> baseEpoch + i * 3600L }
        val nowAtIdx4 = times[4]

        fun bundleWithPressures(pressures: List<Double>) = engine.fuse(
            city = barcelona,
            forecast = OpenMeteoForecastResponse(
                timezone = "Europe/Madrid",
                hourly = OpenMeteoHourlyDto(
                    time = times,
                    pressureMslEcmwf = pressures,
                    temperature2mEcmwf = List(6) { 15.0 },
                ),
            ),
            airQuality = null,
            xemaMatch = null,
            xemaOverrideEnabled = false,
            nowEpochSeconds = nowAtIdx4,
        )

        // idx 1 -> idx 4 = 1012.0 -> 1013.4 (+1.4 hPa) -> RISING
        assertEquals(
            PressureTrend.RISING,
            bundleWithPressures(listOf(1011.5, 1012.0, 1012.5, 1013.0, 1013.4, 1014.0)).current.pressureTrend,
        )
        // idx 1 -> idx 4 = 1020.0 -> 1018.8 (-1.2 hPa) -> FALLING
        assertEquals(
            PressureTrend.FALLING,
            bundleWithPressures(listOf(1020.5, 1020.0, 1019.6, 1019.2, 1018.8, 1018.0)).current.pressureTrend,
        )
        // idx 1 -> idx 4 = 1015.0 -> 1015.5 (+0.5 hPa) -> STEADY
        assertEquals(
            PressureTrend.STEADY,
            bundleWithPressures(listOf(1015.0, 1015.0, 1015.2, 1015.3, 1015.5, 1015.6)).current.pressureTrend,
        )
    }

    @Test
    fun xemaFusion_overridesCurrentWhenFreshAndEnabledButPreservesMslPressure() {
        val forecast = minimalBarcelonaForecast()
        val x4Station = XemaStation(
            code = "X4",
            name = "Barcelona - el Raval",
            municipality = "Barcelona",
            latitude = 41.38386,
            longitude = 2.16774,
            altitudeMeters = 33,
        )
        val freshObs = XemaObservation(
            observationEpochSeconds = bcnNowEpoch - 1500L, // 25 min ago (<= 60 min)
            temperatureC = 15.9,
            humidityPercent = 50,
            precipitationMm = 0.0,
            windSpeedKmh = 10.44,
            windGustsKmh = 21.96,
            windDirectionDeg = 66,
            stationPressureQfeHpa = 981.2, // QFE station pressure MUST NOT overwrite MSL 1030.4!
        )

        val match = XemaMatch(station = x4Station, distanceKm = 0.42, observation = freshObs)

        // 1. Enabled + Fresh + <= 15 km -> ACTIVE OVERRIDE
        val activeBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = sampleAirQuality(),
            xemaMatch = match,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )

        assertTrue(activeBundle.current.isXemaOverride)
        assertEquals(15.9, activeBundle.current.temperature, 0.001)
        // "Ara" hourly slot must also anchor to the live XEMA observation
        assertEquals(15.9, activeBundle.hourly.first { it.isCurrentHour }.temperature, 0.001)
        assertEquals(50, activeBundle.current.humidityPercent)
        assertEquals(10.44, activeBundle.current.windSpeedKmh, 0.001)
        assertEquals(21.96, activeBundle.current.windGustsKmh, 0.001)
        assertEquals(66, activeBundle.current.windDirectionDegrees)
        // MSL pressure preserved from Open-Meteo (NOT 981.2 QFE!)
        assertEquals(1030.4, activeBundle.current.pressureHpa, 0.001)
        assertEquals("XEMA + AROME HD · ECMWF", activeBundle.activeModelSummary)

        val telemetry = activeBundle.xemaTelemetry
        assertNotNull(telemetry)
        assertTrue(telemetry!!.isActiveOverride)
        assertEquals("X4", telemetry.stationCode)
        assertEquals(0.4, telemetry.distanceKm, 0.001)
        assertEquals(14.7, telemetry.modelComparisonTemp!!, 0.001)
        assertEquals(61, telemetry.modelComparisonHumidity)
        assertEquals(31.0, telemetry.modelComparisonGustsKmh!!, 0.001)

        // Air quality mapped properly (retains full calendar day 00:00..23:00 with "Ara" at current hour)
        assertNotNull(activeBundle.airQuality)
        assertEquals(28, activeBundle.airQuality!!.europeanAqi)
        assertEquals("PM2.5", activeBundle.airQuality!!.primaryPollutant)
        assertEquals(24, activeBundle.airQuality!!.hourlyAqi.size)
        assertEquals("00", activeBundle.airQuality!!.hourlyAqi.first().localHourLabel)
        assertEquals("Ara", activeBundle.airQuality!!.hourlyAqi[14].localHourLabel)
        assertNull(telemetry.overrideBlockedReason)

        // 2. Disabled in UserSettings -> Telemetry STILL populated, but isActiveOverride = false
        val disabledBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = match,
            xemaOverrideEnabled = false,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertFalse(disabledBundle.current.isXemaOverride)
        assertEquals(14.7, disabledBundle.current.temperature, 0.001)
        assertEquals(61, disabledBundle.current.humidityPercent)
        assertNotNull(disabledBundle.xemaTelemetry)
        assertFalse(disabledBundle.xemaTelemetry!!.isActiveOverride)
        assertEquals(XemaOverrideBlockedReason.DISABLED_BY_USER, disabledBundle.xemaTelemetry!!.overrideBlockedReason)
        assertEquals(15.9, disabledBundle.xemaTelemetry!!.xemaTemp!!, 0.001)
        assertEquals(14.7, disabledBundle.xemaTelemetry!!.modelComparisonTemp!!, 0.001)
        assertEquals("AROME HD 1,5 km → ECMWF", disabledBundle.activeModelSummary)

        // 3. Stale observation (> 90 min) -> Silent fallback to NWP model
        val staleMatch = match.copy(
            observation = freshObs.copy(observationEpochSeconds = bcnNowEpoch - 5700L), // 95 min old
        )
        val staleBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = staleMatch,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertFalse(staleBundle.current.isXemaOverride)
        assertEquals(14.7, staleBundle.current.temperature, 0.001)
        assertNotNull(staleBundle.xemaTelemetry)
        assertFalse(staleBundle.xemaTelemetry!!.isActiveOverride)
        assertEquals(XemaOverrideBlockedReason.STALE_READING, staleBundle.xemaTelemetry!!.overrideBlockedReason)

        // 4. Station > 15 km away -> xemaTelemetry omitted completely
        val farMatch = match.copy(distanceKm = 18.4)
        val farBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = farMatch,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertFalse(farBundle.current.isXemaOverride)
        assertNull(farBundle.xemaTelemetry)

        // 5. Dynamic reconciliation when user flips setting on cached bundle
        val toggledOff = engine.reconcileXemaSetting(activeBundle, xemaOverrideEnabled = false)
        assertFalse(toggledOff.current.isXemaOverride)
        assertFalse(toggledOff.xemaTelemetry!!.isActiveOverride)
        assertEquals(14.7, toggledOff.current.temperature, 0.001)
        assertEquals(61, toggledOff.current.humidityPercent)
        assertEquals(31.0, toggledOff.current.windGustsKmh, 0.001)
        assertEquals("AROME HD 1,5 km → ECMWF", toggledOff.activeModelSummary)

        val toggledBackOn = engine.reconcileXemaSetting(toggledOff, xemaOverrideEnabled = true)
        assertTrue(toggledBackOn.current.isXemaOverride)
        assertTrue(toggledBackOn.xemaTelemetry!!.isActiveOverride)
        assertEquals(15.9, toggledBackOn.current.temperature, 0.001)
        assertEquals(50, toggledBackOn.current.humidityPercent)
        assertEquals("XEMA + AROME HD · ECMWF", toggledBackOn.activeModelSummary)
    }

    @Test
    fun todayDailyMinMax_clampedToCurrentTemperatureInFuseAndReconcile() {
        val dailyTimes = listOf(bcnMidnightEpoch, bcnMidnightEpoch + 86_400L)
        val forecast = minimalBarcelonaForecast().copy(
            daily = OpenMeteoDailyDto(
                time = dailyTimes,
                temperature2mMaxAromeHd = listOf(15.0, 14.5),
                temperature2mMinAromeHd = listOf(12.0, 10.0),
                sunriseBestMatch = dailyTimes.map { it + 8 * 3600L },
                sunsetBestMatch = dailyTimes.map { it + 17 * 3600L },
            ),
        )
        val x4Station = XemaStation(
            code = "X4",
            name = "Barcelona - el Raval",
            municipality = "Barcelona",
            latitude = 41.38386,
            longitude = 2.16774,
            altitudeMeters = 33,
        )

        // 1. Live XEMA temp (15.6°C) > Open-Meteo daily[0].tempMax (15.0°C) in fuse()
        val warmMatch = XemaMatch(
            station = x4Station,
            distanceKm = 0.4,
            observation = XemaObservation(
                observationEpochSeconds = bcnNowEpoch - 900L,
                temperatureC = 15.6,
                humidityPercent = 54,
                precipitationMm = 0.0,
                windSpeedKmh = 9.0,
                windGustsKmh = 18.0,
                windDirectionDeg = 70,
                stationPressureQfeHpa = 1026.0,
            ),
        )
        val warmBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = warmMatch,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertEquals(15.6, warmBundle.current.temperature, 0.001)
        assertEquals(15.6, warmBundle.daily[0].tempMax, 0.001)
        assertEquals(12.0, warmBundle.daily[0].tempMin, 0.001)
        // Tomorrow's daily forecast must remain untouched
        assertEquals(14.5, warmBundle.daily[1].tempMax, 0.001)

        // 2. Live XEMA temp (10.4°C) < Open-Meteo daily[0].tempMin (12.0°C) in fuse()
        val coldMatch = warmMatch.copy(
            observation = warmMatch.observation.copy(temperatureC = 10.4),
        )
        val coldBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = coldMatch,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertEquals(15.0, coldBundle.daily[0].tempMax, 0.001)
        assertEquals(10.4, coldBundle.daily[0].tempMin, 0.001)

        // 3. Cached bundle fused with XEMA disabled (daily[0].tempMax=15.0), then reconciled ON -> clamps to 15.6
        val disabledWarmBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = warmMatch,
            xemaOverrideEnabled = false,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertEquals(15.0, disabledWarmBundle.daily[0].tempMax, 0.001)
        val reconciledOnWarm = engine.reconcileXemaSetting(disabledWarmBundle, xemaOverrideEnabled = true)
        assertEquals(15.6, reconciledOnWarm.current.temperature, 0.001)
        assertEquals(15.6, reconciledOnWarm.daily[0].tempMax, 0.001)

        // 4. Cached bundle fused with XEMA disabled (daily[0].tempMin=12.0), then reconciled ON (10.4°C) -> clamps to 10.4
        val disabledColdBundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = coldMatch,
            xemaOverrideEnabled = false,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertEquals(12.0, disabledColdBundle.daily[0].tempMin, 0.001)
        val reconciledOnCold = engine.reconcileXemaSetting(disabledColdBundle, xemaOverrideEnabled = true)
        assertEquals(10.4, reconciledOnCold.current.temperature, 0.001)
        assertEquals(10.4, reconciledOnCold.daily[0].tempMin, 0.001)
    }

    @Test
    fun altitudeAwareXemaFusion_blocksBoiMountaintopForPlaDeLErmitaAndAllowsSameElevationStation() {
        val plaDeLErmita = SavedCity(
            id = "pla_ermita",
            name = "Pla de l'Ermita",
            region = "Catalunya",
            country = "Espanya",
            latitude = 42.5019,
            longitude = 0.8406,
            timezone = "Europe/Madrid",
        )
        val baseForecast = minimalBarcelonaForecast()
        val forecast = baseForecast.copy(
            elevation = 1600.0,
            current = OpenMeteoCurrentDto(
                time = bcnNowEpoch,
                temperature2m = 4.2,
                apparentTemperature = 1.5,
                relativeHumidity2m = 68,
                dewPoint2m = -1.2,
                precipitation = 0.0,
                weatherCode = 2,
                pressureMsl = 1024.0,
                windSpeed10m = 11.0,
                windDirection10m = 310,
                windGusts10m = 19.0,
                cloudCover = 40,
                isDay = 1,
                uvIndex = 2.0,
                visibility = 25_000.0,
            ),
            hourly = baseForecast.hourly!!.copy(
                temperature2mAromeHd = List(72) { 4.2 },
                temperature2mIconEu = List(72) { 4.2 },
                temperature2mEcmwf = List(72) { 4.2 },
            ),
        )
        val boiStation = XemaStation(
            code = "Z2",
            name = "Boí (2.537 m)",
            municipality = "la Vall de Boí",
            latitude = 42.4780,
            longitude = 0.8700,
            altitudeMeters = 2537,
        )
        val boiObs = XemaObservation(
            observationEpochSeconds = bcnNowEpoch - 900L, // fresh (15 min old)
            temperatureC = -3.8,
            humidityPercent = 92,
            precipitationMm = 0.0,
            windSpeedKmh = 42.0,
            windGustsKmh = 68.0,
            windDirectionDeg = 325,
            stationPressureQfeHpa = 745.0,
        )
        val boiMatch = XemaMatch(station = boiStation, distanceKm = 4.9, observation = boiObs)

        // 1. Pla de l'Ermita (1600 m) vs Boí (2537 m) -> delta = +937 m > 300 m -> ALTITUDE_MISMATCH!
        val blockedBundle = engine.fuse(
            city = plaDeLErmita,
            forecast = forecast,
            airQuality = null,
            xemaMatch = boiMatch,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )

        assertEquals(1600, blockedBundle.locationElevationMeters)
        assertFalse(blockedBundle.current.isXemaOverride)
        // AROME HD / Open-Meteo values for 1600 m MUST be preserved (NOT overridden by -3.8°C at 2537 m!)
        assertEquals(4.2, blockedBundle.current.temperature, 0.001)
        assertEquals(68, blockedBundle.current.humidityPercent)
        assertEquals(11.0, blockedBundle.current.windSpeedKmh, 0.001)
        assertEquals(19.0, blockedBundle.current.windGustsKmh, 0.001)
        assertEquals("AROME HD 1,5 km → ECMWF", blockedBundle.activeModelSummary)

        val telemetry = blockedBundle.xemaTelemetry
        assertNotNull(telemetry)
        assertFalse(telemetry!!.isActiveOverride)
        assertEquals(1600, telemetry.locationElevationMeters)
        assertEquals(937, telemetry.elevationDifferenceMeters)
        assertEquals(XemaOverrideBlockedReason.ALTITUDE_MISMATCH, telemetry.overrideBlockedReason)
        assertEquals(-3.8, telemetry.xemaTemp!!, 0.001)
        assertEquals(4.2, telemetry.modelComparisonTemp!!, 0.001)

        // Reconciling XEMA ON/OFF must NEVER bypass the 300 m altitude safety guard!
        val reconciledOn = engine.reconcileXemaSetting(blockedBundle, xemaOverrideEnabled = true)
        assertFalse(reconciledOn.current.isXemaOverride)
        assertFalse(reconciledOn.xemaTelemetry!!.isActiveOverride)
        assertEquals(XemaOverrideBlockedReason.ALTITUDE_MISMATCH, reconciledOn.xemaTelemetry!!.overrideBlockedReason)
        assertEquals(4.2, reconciledOn.current.temperature, 0.001)

        // 2. Same-elevation valley station (1720 m -> delta = +120 m <= 300 m) -> ACTIVE OVERRIDE!
        val valleyStation = XemaStation(
            code = "V1",
            name = "Taüll - Vall",
            municipality = "la Vall de Boí",
            latitude = 42.5150,
            longitude = 0.8500,
            altitudeMeters = 1720,
        )
        val valleyMatch = XemaMatch(
            station = valleyStation,
            distanceKm = 2.1,
            observation = boiObs.copy(temperatureC = 3.9, humidityPercent = 71, windSpeedKmh = 9.5, windGustsKmh = 16.0),
        )
        val activeBundle = engine.fuse(
            city = plaDeLErmita,
            forecast = forecast,
            airQuality = null,
            xemaMatch = valleyMatch,
            xemaOverrideEnabled = true,
            nowEpochSeconds = bcnNowEpoch,
        )
        assertTrue(activeBundle.current.isXemaOverride)
        assertEquals(3.9, activeBundle.current.temperature, 0.001)
        assertEquals(71, activeBundle.current.humidityPercent)
        assertTrue(activeBundle.xemaTelemetry!!.isActiveOverride)
        assertEquals(1600, activeBundle.xemaTelemetry!!.locationElevationMeters)
        assertEquals(120, activeBundle.xemaTelemetry!!.elevationDifferenceMeters)
        assertNull(activeBundle.xemaTelemetry!!.overrideBlockedReason)
    }

    @Test
    fun pastDays1AndFullCalendarDay_retainsYesterdayHourlyMaxMinAndPrecipLast24h() {
        val yesterdayMidnight = bcnMidnightEpoch - 86_400L
        // 3 full days: yesterday (0..23), today (24..47), tomorrow (48..71)
        val times = List(72) { i -> yesterdayMidnight + i * 3600L }
        val dailyTimes = listOf(yesterdayMidnight, bcnMidnightEpoch, bcnMidnightEpoch + 86_400L)

        // Put 0.5 mm rain at each hour in the 24h window ending at today 14:00 (indices 15..38 -> 24 * 0.5 = 12.0 mm)
        val precips = List(72) { i -> if (i in 15..38) 0.5 else 0.0 }
        val temps = List(72) { i -> if (i < 24) 11.0 + (i % 6) else 15.0 }

        val forecast = OpenMeteoForecastResponse(
            timezone = "Europe/Madrid",
            elevation = 18.0,
            hourly = OpenMeteoHourlyDto(
                time = times,
                temperature2mAromeHd = temps,
                temperature2mEcmwf = temps,
                precipitationAromeHd = precips,
                precipitationEcmwf = precips,
            ),
            daily = OpenMeteoDailyDto(
                time = dailyTimes,
                temperature2mMaxBestMatch = listOf(16.2, 18.5, 17.0),
                temperature2mMinBestMatch = listOf(9.4, 11.2, 10.5),
                sunriseBestMatch = dailyTimes.map { it + 8 * 3600L },
                sunsetBestMatch = dailyTimes.map { it + 17 * 3600L },
            ),
        )

        val climateInput = ClimateAverages(
            todayNormalHigh = 14.8,
            todayNormalLow = 6.1,
            todayTempDeltaFromNormal = 0.0,
            currentMonthIndex = 12,
            currentMonthNormalPrecipMm = 40.7,
            currentMonthObservedPrecipMm = 12.4,
            monthlyNormals = listOf(MonthlyClimateNormal(12, 14.5, 6.2, 40.7)),
            baselineLabel = "2016–2025",
        )

        val bundle = engine.fuse(
            city = barcelona,
            forecast = forecast,
            airQuality = null,
            xemaMatch = null,
            xemaOverrideEnabled = false,
            nowEpochSeconds = bcnNowEpoch, // Today 14:15 -> currentHourIndex = 38
            climateAverages = climateInput,
        )

        // Yesterday hourly retained separately (24 hours, all isPastHour=true)
        assertEquals(24, bundle.yesterdayHourly.size)
        assertTrue(bundle.yesterdayHourly.all { it.isPastHour && !it.isCurrentHour })
        assertEquals("00", bundle.yesterdayHourly.first().localHourLabel)
        assertEquals("23", bundle.yesterdayHourly.last().localHourLabel)

        // Yesterday high/low extracted & excluded from bundle.daily (daily[0] MUST be "Avui")
        assertEquals(16.2, bundle.yesterdayTempMax!!, 0.001)
        assertEquals(9.4, bundle.yesterdayTempMin!!, 0.001)
        assertEquals(2, bundle.daily.size)
        assertEquals("Avui", bundle.daily[0].dayLabel)
        assertEquals("Dl.", bundle.daily[1].dayLabel)

        // Today's 24h retained in bundle.hourly (48 hours total: today + tomorrow)
        assertEquals(48, bundle.hourly.size)
        assertEquals("00", bundle.hourly[0].localHourLabel)
        assertTrue(bundle.hourly[0].isPastHour)
        assertEquals("Ara", bundle.hourly[14].localHourLabel)
        assertTrue(bundle.hourly[14].isCurrentHour)
        assertFalse(bundle.hourly[14].isPastHour)
        assertEquals("23", bundle.hourly[23].localHourLabel)
        assertFalse(bundle.hourly[23].isPastHour)

        // Last 24h precipitation sum = 24 slots * 0.5 mm = 12.0 mm
        assertEquals(12.0, bundle.precipLast24hMm!!, 0.01)
        assertEquals(18, bundle.locationElevationMeters)
        // Climate averages delta dynamically computed against today's fused high (18.5 - 14.8 = +3.7°C)
        assertNotNull(bundle.climateAverages)
        assertEquals(3.7, bundle.climateAverages!!.todayTempDeltaFromNormal, 0.05)
    }

    private fun minimalBarcelonaForecast(): OpenMeteoForecastResponse {
        val times = List(72) { i -> bcnMidnightEpoch + i * 3600L }
        return OpenMeteoForecastResponse(
            timezone = "Europe/Madrid",
            current = OpenMeteoCurrentDto(
                time = bcnNowEpoch,
                temperature2m = 14.7,
                apparentTemperature = 11.2,
                relativeHumidity2m = 61,
                dewPoint2m = 7.3,
                precipitation = 0.0,
                weatherCode = 3,
                pressureMsl = 1030.4,
                windSpeed10m = 19.7,
                windDirection10m = 66,
                windGusts10m = 31.0,
                cloudCover = 99,
                isDay = 1,
                uvIndex = 1.75,
                visibility = 49_240.0,
            ),
            hourly = OpenMeteoHourlyDto(
                time = times,
                temperature2mAromeHd = List(72) { 14.7 },
                temperature2mIconEu = List(72) { 14.6 },
                temperature2mEcmwf = List(72) { 14.5 },
                precipitationAromeHd = List(72) { 0.0 },
                precipitationIconEu = List(72) { 0.0 },
                precipitationEcmwf = List(72) { 0.0 },
                pressureMslEcmwf = List(72) { 1030.4 },
            ),
        )
    }

    private fun sampleAirQuality(): OpenMeteoAirQualityResponse {
        val currentHourEpoch = bcnMidnightEpoch + 14 * 3600L
        val times = List(24) { i -> bcnMidnightEpoch + i * 3600L }
        return OpenMeteoAirQualityResponse(
            timezone = "Europe/Madrid",
            current = AirQualityCurrentDto(
                time = currentHourEpoch,
                europeanAqi = 28,
                europeanAqiPm25 = 28,
                europeanAqiPm10 = 17,
                europeanAqiNitrogenDioxide = 21,
                europeanAqiOzone = 24,
                pm25 = 7.1,
                pm10 = 10.5,
                ozone = 75.0,
                nitrogenDioxide = 6.7,
            ),
            hourly = AirQualityHourlyDto(
                time = times,
                europeanAqi = List(24) { 28 },
                pm25 = List(24) { 7.1 },
                pm10 = List(24) { 10.5 },
                ozone = List(24) { 75.0 },
                nitrogenDioxide = List(24) { 6.7 },
            ),
        )
    }
}
