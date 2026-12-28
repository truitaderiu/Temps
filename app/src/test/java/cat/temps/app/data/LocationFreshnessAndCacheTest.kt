package cat.temps.app.data

import cat.temps.app.data.location.FusedLocationProviderImpl
import cat.temps.app.data.repository.WeatherRepositoryImpl
import cat.temps.app.domain.model.CurrentWeather
import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationFreshnessAndCacheTest {

    private fun sampleCity(
        name: String = "Barcelona",
        latitude: Double = 41.3874,
        longitude: Double = 2.1686,
    ) = SavedCity(
        id = WeatherRepositoryImpl.CURRENT_LOCATION_ID,
        name = name,
        region = "Catalunya",
        country = "Espanya",
        latitude = latitude,
        longitude = longitude,
        timezone = "Europe/Madrid",
        isCurrentLocation = true,
        sortOrder = WeatherRepositoryImpl.CURRENT_LOCATION_SORT_ORDER,
    )

    private fun sampleBundle(
        city: SavedCity,
        fetchedAtEpochSeconds: Long,
    ) = WeatherBundle(
        city = city,
        fetchedAtEpochSeconds = fetchedAtEpochSeconds,
        current = CurrentWeather(
            temperature = 18.0,
            apparentTemperature = 17.5,
            conditionWmoCode = 1,
            isDay = true,
            humidityPercent = 60,
            dewPoint = 10.0,
            windSpeedKmh = 12.0,
            windGustsKmh = 20.0,
            windDirectionDegrees = 180,
            pressureHpa = 1015.0,
            pressureTrend = PressureTrend.STEADY,
            uvIndex = 3.0,
            visibilityMeters = 20_000.0,
            cloudCoverPercent = 20,
            precipLastHourMm = 0.0,
            isXemaOverride = false,
            sunriseEpochSeconds = fetchedAtEpochSeconds - 3_600L,
            sunsetEpochSeconds = fetchedAtEpochSeconds + 3_600L,
        ),
        hourly = emptyList(),
        daily = emptyList(),
        airQuality = null,
        xemaTelemetry = null,
        confidence = ForecastConfidence.HIGH,
        activeModelSummary = "AROME HD + ECMWF",
    )

    @Test
    fun cacheIsValidWhenFreshAndWithinOneKilometer() {
        val now = 1_765_000_000L
        val cachedCity = sampleCity(name = "Barcelona", latitude = 41.3874, longitude = 2.1686)
        // ~110 m north GPS jitter, same municipality
        val slightlyMovedCity = sampleCity(name = "Barcelona", latitude = 41.3884, longitude = 2.1686)
        val bundle = sampleBundle(city = cachedCity, fetchedAtEpochSeconds = now - 120L)

        assertTrue(WeatherRepositoryImpl.isCacheFreshForCity(bundle, slightlyMovedCity, now))
    }

    @Test
    fun cacheIsInvalidatedWhenCoordinatesMoveOverOneKilometer() {
        val now = 1_765_000_000L
        val cachedCity = sampleCity(name = "Barcelona", latitude = 41.3874, longitude = 2.1686)
        // ~2.2 km north
        val movedCity = sampleCity(name = "Barcelona", latitude = 41.4074, longitude = 2.1686)
        val bundle = sampleBundle(city = cachedCity, fetchedAtEpochSeconds = now - 60L)

        assertFalse(WeatherRepositoryImpl.isCacheFreshForCity(bundle, movedCity, now))
    }

    @Test
    fun cacheIsInvalidatedWhenCityNameChanges() {
        val now = 1_765_000_000L
        val cachedCity = sampleCity(name = "Barcelona", latitude = 41.3874, longitude = 2.1686)
        val renamedCity = sampleCity(name = "L'Hospitalet de Llobregat", latitude = 41.3874, longitude = 2.1686)
        val bundle = sampleBundle(city = cachedCity, fetchedAtEpochSeconds = now - 60L)

        assertFalse(WeatherRepositoryImpl.isCacheFreshForCity(bundle, renamedCity, now))
    }

    @Test
    fun cacheIsInvalidatedWhenTtlExpires() {
        val now = 1_765_000_000L
        val city = sampleCity()
        val bundle = sampleBundle(city = city, fetchedAtEpochSeconds = now - (15 * 60L))

        assertFalse(WeatherRepositoryImpl.isCacheFreshForCity(bundle, city, now))
    }

    @Test
    fun locationAgeUsesElapsedRealtimeNanosWhenAvailable() {
        val nowNanos = 500_000_000_000L
        val twoMinutesAgoNanos = nowNanos - 120_000_000_000L
        val ageMs = FusedLocationProviderImpl.computeLocationAgeMs(
            elapsedRealtimeNanos = twoMinutesAgoNanos,
            wallClockTimeMs = 0L,
            nowElapsedRealtimeNanos = nowNanos,
            nowWallClockMs = 1_765_000_000_000L,
        )
        assertEquals(120_000L, ageMs)
    }

    @Test
    fun locationAgeFallsBackToWallClockWhenElapsedRealtimeMissing() {
        val nowWall = 1_765_000_000_000L
        val ageMs = FusedLocationProviderImpl.computeLocationAgeMs(
            elapsedRealtimeNanos = 0L,
            wallClockTimeMs = nowWall - 45_000L,
            nowElapsedRealtimeNanos = 500_000_000_000L,
            nowWallClockMs = nowWall,
        )
        assertEquals(45_000L, ageMs)
    }
}
