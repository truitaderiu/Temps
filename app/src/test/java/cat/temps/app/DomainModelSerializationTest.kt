package cat.temps.app

import cat.temps.app.domain.model.AirQualityData
import cat.temps.app.domain.model.ClimateAverages
import cat.temps.app.domain.model.CurrentWeather
import cat.temps.app.domain.model.DailyForecast
import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.GeoBounds
import cat.temps.app.domain.model.HourlyAqiPoint
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.HourlyModelBreakdown
import cat.temps.app.domain.model.MonthlyClimateNormal
import cat.temps.app.domain.model.MoonData
import cat.temps.app.domain.model.MoonDayPoint
import cat.temps.app.domain.model.MoonPhaseType
import cat.temps.app.domain.model.PinLocationInspection
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.SolarTwilightTimes
import cat.temps.app.domain.model.SpatialGridData
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.domain.model.WeatherModelSource
import cat.temps.app.domain.model.XemaOverrideBlockedReason
import cat.temps.app.domain.model.XemaTelemetry
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DomainModelSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun weatherBundleRoundTripsCleanly() {
        val sample = WeatherBundle(
            city = SavedCity(
                id = "barcelona",
                name = "Barcelona",
                region = "Catalunya",
                country = "Espanya",
                latitude = 41.3874,
                longitude = 2.1686,
                timezone = "Europe/Madrid",
                isCurrentLocation = true,
                sortOrder = 0,
            ),
            fetchedAtEpochSeconds = 1_765_000_000L,
            current = CurrentWeather(
                temperature = 17.4,
                apparentTemperature = 16.9,
                conditionWmoCode = 2,
                isDay = true,
                humidityPercent = 64,
                dewPoint = 10.6,
                windSpeedKmh = 14.0,
                windGustsKmh = 26.0,
                windDirectionDegrees = 215,
                pressureHpa = 1018.4,
                pressureTrend = PressureTrend.STEADY,
                uvIndex = 4.2,
                visibilityMeters = 18_000.0,
                cloudCoverPercent = 35,
                precipLastHourMm = 0.0,
                isXemaOverride = true,
                sunriseEpochSeconds = 1_764_995_000L,
                sunsetEpochSeconds = 1_765_030_000L,
            ),
            hourly = listOf(
                HourlyForecast(
                    epochSeconds = 1_765_000_800L,
                    localHourLabel = "15:00",
                    temperature = 17.6,
                    apparentTemperature = 17.0,
                    precipMm = 0.0,
                    precipProbability = 10,
                    weatherCode = 2,
                    isDay = true,
                    windSpeedKmh = 15.0,
                    windGustsKmh = 24.0,
                    windDirectionDegrees = 210,
                    humidityPercent = 62,
                    dewPoint = 10.2,
                    pressureHpa = 1018.2,
                    uvIndex = 4.0,
                    visibilityMeters = 20_000.0,
                    cloudCoverPercent = 30,
                    modelBreakdown = HourlyModelBreakdown(
                        aromeTemp = 17.8,
                        ecmwfTemp = 17.3,
                        iconTemp = 17.5,
                        tempMinSpread = 17.3,
                        tempMaxSpread = 17.8,
                        tempStdDev = 0.21,
                        aromePrecip = 0.0,
                        ecmwfPrecip = 0.0,
                        iconPrecip = 0.0,
                        precipMinSpread = 0.0,
                        precipMaxSpread = 0.0,
                        primarySource = WeatherModelSource.AROME_HD,
                    ),
                    confidence = ForecastConfidence.HIGH,
                )
            ),
            daily = listOf(
                DailyForecast(
                    dateIso = "2026-12-06",
                    dayLabel = "Avui",
                    weatherCode = 2,
                    tempMin = 11.2,
                    tempMax = 18.4,
                    precipProbabilityMax = 15,
                    precipSumMm = 0.0,
                    uvIndexMax = 4.5,
                    windSpeedMaxKmh = 18.0,
                    windGustsMaxKmh = 30.0,
                    sunriseEpochSeconds = 1_764_995_000L,
                    sunsetEpochSeconds = 1_765_030_000L,
                    confidence = ForecastConfidence.HIGH,
                )
            ),
            airQuality = AirQualityData(
                europeanAqi = 24,
                pm25 = 8.1,
                pm10 = 14.2,
                ozone = 54.0,
                nitrogenDioxide = 16.5,
                hourlyAqi = listOf(
                    HourlyAqiPoint(
                        epochSeconds = 1_765_000_800L,
                        localHourLabel = "15:00",
                        europeanAqi = 24,
                    )
                ),
            ),
            xemaTelemetry = XemaTelemetry(
                stationCode = "X4",
                stationName = "Barcelona - el Raval",
                municipality = "Barcelona",
                distanceKm = 1.2,
                altitudeMeters = 33,
                observationEpochSeconds = 1_764_999_000L,
                xemaTemp = 17.4,
                xemaHumidity = 64,
                xemaWindSpeedKmh = 14.0,
                xemaWindGustsKmh = 26.0,
                xemaWindDirectionDeg = 215,
                modelComparisonTemp = 16.9,
                modelComparisonHumidity = 66,
                modelComparisonGustsKmh = 22.0,
                isActiveOverride = true,
            ),
            confidence = ForecastConfidence.HIGH,
            activeModelSummary = "AROME HD + ECMWF + XEMA",
        )

        val encoded = json.encodeToString(WeatherBundle.serializer(), sample)
        val decoded = json.decodeFromString(WeatherBundle.serializer(), encoded)
        assertEquals(sample, decoded)
    }

    @Test
    fun v2ModelsRoundTripAndLegacyV1JsonDeserializesWithSafeDefaults() {
        val moon = MoonData(
            phaseType = MoonPhaseType.WAXING_GIBBOUS,
            phaseFraction = 0.375,
            illuminationPercent = 85,
            ageDays = 11.1,
            distanceKm = 384_400,
            moonriseEpochSeconds = 1_765_020_000L,
            moonsetEpochSeconds = 1_765_060_000L,
            nextFullMoonEpochSeconds = 1_765_300_000L,
            daysUntilFullMoon = 4,
            nextNewMoonEpochSeconds = 1_766_500_000L,
            daysUntilNewMoon = 18,
            upcomingDays = listOf(
                MoonDayPoint(
                    dateIso = "2026-12-06",
                    epochSeconds = 1_765_022_400L,
                    phaseType = MoonPhaseType.WAXING_GIBBOUS,
                    phaseFraction = 0.375,
                    illuminationPercent = 85,
                    moonriseEpochSeconds = 1_765_020_000L,
                    moonsetEpochSeconds = 1_765_060_000L,
                ),
            ),
        )
        val solar = SolarTwilightTimes(
            firstLightEpochSeconds = 1_764_993_000L,
            sunriseEpochSeconds = 1_764_995_000L,
            solarNoonEpochSeconds = 1_765_012_500L,
            sunsetEpochSeconds = 1_765_030_000L,
            lastLightEpochSeconds = 1_765_032_000L,
            daylightDurationMinutes = 583,
            daylightDeltaSecondsFromYesterday = -72L,
        )
        val climate = ClimateAverages(
            todayNormalHigh = 14.5,
            todayNormalLow = 7.2,
            todayTempDeltaFromNormal = 3.9,
            currentMonthIndex = 12,
            currentMonthNormalPrecipMm = 41.2,
            currentMonthObservedPrecipMm = 12.0,
            monthlyNormals = listOf(MonthlyClimateNormal(12, 14.2, 7.0, 41.2)),
            baselineLabel = "1991–2020",
        )
        val grid = SpatialGridData(
            layer = WeatherMapLayer.WIND,
            bounds = GeoBounds(40.5, 42.8, 0.2, 3.3),
            rows = 2,
            cols = 2,
            timestampsEpochSeconds = listOf(1_765_000_000L),
            values = listOf(floatArrayOf(12f, 15f, 18f, 20f)),
            secondaryValues = listOf(floatArrayOf(90f, 120f, 180f, 270f)),
        )
        val pin = PinLocationInspection(
            latitude = 42.5019,
            longitude = 0.8406,
            elevationMeters = 1600,
            currentTemp = 4.2,
            weatherCode = 2,
            isDay = true,
            suggestedName = "Pla de l'Ermita",
            region = "Catalunya",
            country = "Espanya",
            timezone = "Europe/Madrid",
            nearbySuggestions = emptyList(),
        )

        assertEquals(moon, json.decodeFromString(MoonData.serializer(), json.encodeToString(MoonData.serializer(), moon)))
        assertEquals(solar, json.decodeFromString(SolarTwilightTimes.serializer(), json.encodeToString(SolarTwilightTimes.serializer(), solar)))
        assertEquals(climate, json.decodeFromString(ClimateAverages.serializer(), json.encodeToString(ClimateAverages.serializer(), climate)))
        assertEquals(grid, json.decodeFromString(SpatialGridData.serializer(), json.encodeToString(SpatialGridData.serializer(), grid)))
        assertEquals(pin, json.decodeFromString(PinLocationInspection.serializer(), json.encodeToString(PinLocationInspection.serializer(), pin)))

        // Verify a V1-encoded XemaTelemetry (missing V2 altitude fields) decodes cleanly
        val legacyXemaJson = """
            {
              "stationCode": "X4",
              "stationName": "Barcelona - el Raval",
              "municipality": "Barcelona",
              "distanceKm": 0.4,
              "altitudeMeters": 33,
              "observationEpochSeconds": 1764999000,
              "xemaTemp": 15.9,
              "xemaHumidity": 50,
              "xemaWindSpeedKmh": 10.4,
              "xemaWindGustsKmh": 21.9,
              "xemaWindDirectionDeg": 66,
              "modelComparisonTemp": 14.7,
              "modelComparisonHumidity": 61,
              "modelComparisonGustsKmh": 31.0,
              "isActiveOverride": true
            }
        """.trimIndent()
        val decodedXema = json.decodeFromString(XemaTelemetry.serializer(), legacyXemaJson)
        assertNull(decodedXema.locationElevationMeters)
        assertNull(decodedXema.elevationDifferenceMeters)
        assertNull(decodedXema.overrideBlockedReason)
        assertEquals(XemaOverrideBlockedReason.ALTITUDE_MISMATCH, XemaOverrideBlockedReason.valueOf("ALTITUDE_MISMATCH"))
        assertFalse(decodedXema.stationCode.isBlank())
    }
}
