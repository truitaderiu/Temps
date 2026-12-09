package cat.temps.app.data

import cat.temps.app.data.astronomy.MoonAstronomyEngine
import cat.temps.app.data.astronomy.SolarAstronomyEngine
import cat.temps.app.domain.model.MoonPhaseType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.abs

class AstronomyEnginesTest {

    private val barcelonaLat = 41.3874
    private val barcelonaLon = 2.1686
    private val madridZone = ZoneId.of("Europe/Madrid")

    @Test
    fun moonAstronomyEngine_matchesKnownFullMoonAndNewMoonEphemeris() {
        // Known astronomical Full Moon: 2024-01-25 17:54 UTC
        val knownFullMoonUtc = Instant.parse("2024-01-25T17:54:00Z").epochSecond
        val fullMoonData = MoonAstronomyEngine.computeMoonData(
            latitude = barcelonaLat,
            longitude = barcelonaLon,
            nowEpochSeconds = knownFullMoonUtc,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(MoonPhaseType.FULL_MOON, fullMoonData.phaseType)
        assertTrue(
            "Expected >= 98% illumination at Full Moon, got ${fullMoonData.illuminationPercent}%",
            fullMoonData.illuminationPercent >= 98,
        )
        assertTrue(
            "Expected phaseFraction near 0.50, got ${fullMoonData.phaseFraction}",
            abs(fullMoonData.phaseFraction - 0.50) < 0.02,
        )
        assertTrue(
            "Expected ageDays near 14.3..15.2, got ${fullMoonData.ageDays}",
            fullMoonData.ageDays in 13.5..15.8,
        )
        assertTrue(
            "Expected realistic Earth-Moon distance, got ${fullMoonData.distanceKm} km",
            fullMoonData.distanceKm in 356_000..407_000,
        )

        // Verify next New Moon after 2024-01-25 Full Moon -> 2024-02-09 22:59 UTC (within 15 min)
        val expectedNextNewMoon = Instant.parse("2024-02-09T22:59:00Z").epochSecond
        val newMoonErrorMinutes = abs(fullMoonData.nextNewMoonEpochSeconds - expectedNextNewMoon) / 60L
        assertTrue(
            "Next New Moon error too large: $newMoonErrorMinutes min",
            newMoonErrorMinutes <= 15L,
        )
        assertEquals(15, fullMoonData.daysUntilNewMoon)

        // Verify next Full Moon after 2024-01-25 18:10 UTC (past the 17:54 peak) -> 2024-02-24 12:30 UTC (within 5 min)
        val afterFullMoonPeak = Instant.parse("2024-01-25T18:10:00Z").epochSecond
        val postFullMoonData = MoonAstronomyEngine.computeMoonData(
            latitude = barcelonaLat,
            longitude = barcelonaLon,
            nowEpochSeconds = afterFullMoonPeak,
            zoneId = ZoneOffset.UTC,
        )
        val expectedNextFullMoon = Instant.parse("2024-02-24T12:30:00Z").epochSecond
        val fullMoonErrorMinutes = abs(postFullMoonData.nextFullMoonEpochSeconds - expectedNextFullMoon) / 60L
        assertTrue(
            "Next Full Moon error too large: $fullMoonErrorMinutes min",
            fullMoonErrorMinutes <= 5L,
        )
        assertEquals(30, postFullMoonData.daysUntilFullMoon)

        // Known New Moon: 2024-02-09 22:59 UTC
        val newMoonData = MoonAstronomyEngine.computeMoonData(
            latitude = barcelonaLat,
            longitude = barcelonaLon,
            nowEpochSeconds = expectedNextNewMoon,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(MoonPhaseType.NEW_MOON, newMoonData.phaseType)
        assertTrue(
            "Expected <= 2% illumination at New Moon, got ${newMoonData.illuminationPercent}%",
            newMoonData.illuminationPercent <= 2,
        )
        assertTrue(
            "Expected ageDays near 0 or 29.5 at New Moon, got ${newMoonData.ageDays}",
            newMoonData.ageDays <= 0.5 || newMoonData.ageDays >= 29.0,
        )
    }

    @Test
    fun moonAstronomyEngine_produces30DayCalendarWithAllPhasesAndValidMoonriseMoonset() {
        val now = ZonedDateTime.of(2026, 12, 6, 14, 0, 0, 0, madridZone).toEpochSecond()
        val data = MoonAstronomyEngine.computeMoonData(
            latitude = barcelonaLat,
            longitude = barcelonaLon,
            nowEpochSeconds = now,
            zoneId = madridZone,
        )

        assertEquals(30, data.upcomingDays.size)
        assertEquals("2026-12-06", data.upcomingDays.first().dateIso)
        assertEquals("2027-01-04", data.upcomingDays.last().dateIso)

        // Over 30 consecutive days (> 1 synodic month), all 8 phase buckets must appear
        val phasesObserved = data.upcomingDays.map { it.phaseType }.toSet()
        assertTrue("Expected FULL_MOON in 30-day cycle", MoonPhaseType.FULL_MOON in phasesObserved)
        assertTrue("Expected NEW_MOON in 30-day cycle", MoonPhaseType.NEW_MOON in phasesObserved)
        assertTrue("Expected FIRST_QUARTER in 30-day cycle", MoonPhaseType.FIRST_QUARTER in phasesObserved)
        assertTrue("Expected LAST_QUARTER in 30-day cycle", MoonPhaseType.LAST_QUARTER in phasesObserved)

        // Every day's illumination is strictly in 0..100% and phaseFraction in 0..1
        data.upcomingDays.forEach { day ->
            assertTrue(day.illuminationPercent in 0..100)
            assertTrue(day.phaseFraction in 0.0..1.0)
        }

        // At least 28 of 30 days in Barcelona have both a moonrise and a moonset (~1 day/month skips each)
        val daysWithRise = data.upcomingDays.count { it.moonriseEpochSeconds != null }
        val daysWithSet = data.upcomingDays.count { it.moonsetEpochSeconds != null }
        assertTrue("Expected >= 28 days with moonrise, got $daysWithRise", daysWithRise >= 28)
        assertTrue("Expected >= 28 days with moonset, got $daysWithSet", daysWithSet >= 28)
    }

    @Test
    fun solarAstronomyEngine_computesCivilTwilightSunriseSolarNoonSunsetAndDaylightDelta() {
        // Barcelona on winter day 2026-12-06 (daylight shortening ~70s/day)
        val decDate = LocalDate.of(2026, 12, 6)
        val decTwilight = SolarAstronomyEngine.computeTwilight(
            latitude = barcelonaLat,
            longitude = barcelonaLon,
            date = decDate,
            zoneId = madridZone,
        )

        assertNotNull(decTwilight.firstLightEpochSeconds)
        assertNotNull(decTwilight.lastLightEpochSeconds)
        assertNotNull(decTwilight.daylightDeltaSecondsFromYesterday)

        // Strict chronological ordering: firstLight < sunrise < solarNoon < sunset < lastLight
        assertTrue(decTwilight.firstLightEpochSeconds!! < decTwilight.sunriseEpochSeconds)
        assertTrue(decTwilight.sunriseEpochSeconds < decTwilight.solarNoonEpochSeconds)
        assertTrue(decTwilight.solarNoonEpochSeconds < decTwilight.sunsetEpochSeconds)
        assertTrue(decTwilight.sunsetEpochSeconds < decTwilight.lastLightEpochSeconds!!)

        // Civil twilight at 41°N in December lasts ~30-35 minutes
        val morningTwilightMin = (decTwilight.sunriseEpochSeconds - decTwilight.firstLightEpochSeconds!!) / 60L
        val eveningTwilightMin = (decTwilight.lastLightEpochSeconds!! - decTwilight.sunsetEpochSeconds) / 60L
        assertTrue("Unexpected morning civil twilight: $morningTwilightMin min", morningTwilightMin in 25L..40L)
        assertTrue("Unexpected evening civil twilight: $eveningTwilightMin min", eveningTwilightMin in 25L..40L)

        // Barcelona sunrise on Dec 6 is around 08:06 CET, sunset around 17:22 CET (~9h15m = 555 min)
        val sunriseLocal = Instant.ofEpochSecond(decTwilight.sunriseEpochSeconds).atZone(madridZone)
        val sunsetLocal = Instant.ofEpochSecond(decTwilight.sunsetEpochSeconds).atZone(madridZone)
        assertEquals(8, sunriseLocal.hour)
        assertEquals(17, sunsetLocal.hour)
        assertTrue(
            "Expected ~545..570 min daylight in Dec Barcelona, got ${decTwilight.daylightDurationMinutes}",
            decTwilight.daylightDurationMinutes in 545..570,
        )
        // Before winter solstice (Dec 21), daylight is getting shorter every day (negative delta)
        assertTrue(
            "Expected negative daylight delta on Dec 6, got ${decTwilight.daylightDeltaSecondsFromYesterday}",
            decTwilight.daylightDeltaSecondsFromYesterday!! < 0L,
        )

        // Spring equinox (March 20): daylight is getting longer every day (positive delta, ~150-180s/day)
        val marTwilight = SolarAstronomyEngine.computeTwilight(
            latitude = barcelonaLat,
            longitude = barcelonaLon,
            date = LocalDate.of(2026, 3, 20),
            zoneId = madridZone,
        )
        assertTrue(
            "Expected positive daylight delta on March 20, got ${marTwilight.daylightDeltaSecondsFromYesterday}",
            marTwilight.daylightDeltaSecondsFromYesterday!! > 100L,
        )
        assertTrue(
            "Expected ~720..735 min daylight at equinox, got ${marTwilight.daylightDurationMinutes}",
            marTwilight.daylightDurationMinutes in 715..740,
        )
    }
}
