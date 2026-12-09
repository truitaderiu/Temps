package cat.temps.app.data.astronomy

import cat.temps.app.domain.model.SolarTwilightTimes
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin solar astronomy & civil twilight engine implementing Jean Meeus'
 * *Astronomical Algorithms* (Chapters 12, 13, 22, 25).
 *
 * Computes:
 * - Civil twilight First Light (-6° solar depression before sunrise)
 * - Apparent Sunrise (-0.8333° accounting for refraction + solar semidiameter)
 * - True Solar Noon (upper culmination)
 * - Apparent Sunset (-0.8333°)
 * - Civil twilight Last Light (-6° solar depression after sunset)
 * - Total daylight duration (minutes) and exact delta vs yesterday (seconds)
 */
object SolarAstronomyEngine {

    private const val SUNRISE_ALTITUDE_DEG = -0.8333
    private const val CIVIL_TWILIGHT_ALTITUDE_DEG = -6.0
    private const val DEG_TO_RAD = PI / 180.0
    private const val RAD_TO_DEG = 180.0 / PI

    fun computeTwilight(
        latitude: Double,
        longitude: Double,
        date: LocalDate,
        zoneId: ZoneId,
    ): SolarTwilightTimes {
        val today = computeDaySolarEvents(latitude, longitude, date, zoneId)
        val yesterday = computeDaySolarEvents(latitude, longitude, date.minusDays(1), zoneId)

        val todayDaylightSeconds = today.daylightSeconds
        val yesterdayDaylightSeconds = yesterday.daylightSeconds
        val deltaSeconds = if (todayDaylightSeconds != null && yesterdayDaylightSeconds != null) {
            todayDaylightSeconds - yesterdayDaylightSeconds
        } else {
            null
        }

        val fallbackNoon = today.solarNoonEpochSeconds
        val resolvedSunrise = today.sunriseEpochSeconds ?: fallbackNoon
        val resolvedSunset = today.sunsetEpochSeconds ?: fallbackNoon
        val daylightMinutes = ((todayDaylightSeconds ?: 0L) / 60.0).roundToInt().coerceAtLeast(0)

        return SolarTwilightTimes(
            firstLightEpochSeconds = today.firstLightEpochSeconds,
            sunriseEpochSeconds = resolvedSunrise,
            solarNoonEpochSeconds = fallbackNoon,
            sunsetEpochSeconds = resolvedSunset,
            lastLightEpochSeconds = today.lastLightEpochSeconds,
            daylightDurationMinutes = daylightMinutes,
            daylightDeltaSecondsFromYesterday = deltaSeconds,
        )
    }

    /**
     * Solar geocentric altitude in degrees at [epochSeconds] for observer ([latitude], [longitude]).
     */
    fun computeSolarAltitudeDeg(
        epochSeconds: Long,
        latitude: Double,
        longitude: Double,
    ): Double {
        val jd = MoonAstronomyEngine.epochSecondsToJd(epochSeconds)
        val t = (jd - 2451545.0) / 36525.0
        val sun = MoonAstronomyEngine.computeSolarEclipticPosition(jd)

        val epsRad = (23.4392911 - 0.013004167 * t - 0.0000001639 * t * t) * DEG_TO_RAD
        val lonRad = sun.longitudeDeg * DEG_TO_RAD

        val sinDec = (sin(epsRad) * sin(lonRad)).coerceIn(-1.0, 1.0)
        val decRad = asin(sinDec)
        val raDeg = MoonAstronomyEngine.normalizeDegrees(
            atan2(cos(epsRad) * sin(lonRad), cos(lonRad)) * RAD_TO_DEG,
        )

        val gmstDeg = MoonAstronomyEngine.greenwichMeanSiderealTimeDeg(jd)
        val hourAngleRad = MoonAstronomyEngine.normalizeDegrees(gmstDeg + longitude - raDeg) * DEG_TO_RAD
        val obsLatRad = latitude * DEG_TO_RAD

        val sinAlt = (sin(obsLatRad) * sin(decRad) + cos(obsLatRad) * cos(decRad) * cos(hourAngleRad))
            .coerceIn(-1.0, 1.0)
        return asin(sinAlt) * RAD_TO_DEG
    }

    private fun computeDaySolarEvents(
        latitude: Double,
        longitude: Double,
        date: LocalDate,
        zoneId: ZoneId,
    ): DaySolarEvents {
        val dayStart = date.atStartOfDay(zoneId).toEpochSecond()
        val dayEnd = date.plusDays(1).atStartOfDay(zoneId).toEpochSecond()
        val stepSeconds = 1800L // 30-min scan catches twilight & daylight cleanly even near polar circles

        var firstLight: Long? = null
        var sunrise: Long? = null
        var sunset: Long? = null
        var lastLight: Long? = null

        var maxAlt = Double.NEGATIVE_INFINITY
        var maxAltEpoch = dayStart + 12 * 3600L

        var tPrev = dayStart
        var altPrev = computeSolarAltitudeDeg(tPrev, latitude, longitude)
        if (altPrev > maxAlt) {
            maxAlt = altPrev
            maxAltEpoch = tPrev
        }

        while (tPrev < dayEnd) {
            val tNext = (tPrev + stepSeconds).coerceAtMost(dayEnd)
            val altNext = computeSolarAltitudeDeg(tNext, latitude, longitude)
            if (altNext > maxAlt) {
                maxAlt = altNext
                maxAltEpoch = tNext
            }

            if (firstLight == null && altPrev < CIVIL_TWILIGHT_ALTITUDE_DEG && altNext >= CIVIL_TWILIGHT_ALTITUDE_DEG) {
                firstLight = MoonAstronomyEngine.bisectZeroCrossing(tPrev, tNext, rising = true) { t ->
                    computeSolarAltitudeDeg(t, latitude, longitude) - CIVIL_TWILIGHT_ALTITUDE_DEG
                }
            }
            if (sunrise == null && altPrev < SUNRISE_ALTITUDE_DEG && altNext >= SUNRISE_ALTITUDE_DEG) {
                sunrise = MoonAstronomyEngine.bisectZeroCrossing(tPrev, tNext, rising = true) { t ->
                    computeSolarAltitudeDeg(t, latitude, longitude) - SUNRISE_ALTITUDE_DEG
                }
            }
            if (sunset == null && altPrev >= SUNRISE_ALTITUDE_DEG && altNext < SUNRISE_ALTITUDE_DEG) {
                sunset = MoonAstronomyEngine.bisectZeroCrossing(tPrev, tNext, rising = false) { t ->
                    computeSolarAltitudeDeg(t, latitude, longitude) - SUNRISE_ALTITUDE_DEG
                }
            }
            if (lastLight == null && altPrev >= CIVIL_TWILIGHT_ALTITUDE_DEG && altNext < CIVIL_TWILIGHT_ALTITUDE_DEG) {
                lastLight = MoonAstronomyEngine.bisectZeroCrossing(tPrev, tNext, rising = false) { t ->
                    computeSolarAltitudeDeg(t, latitude, longitude) - CIVIL_TWILIGHT_ALTITUDE_DEG
                }
            }

            tPrev = tNext
            altPrev = altNext
        }

        val solarNoon = refineSolarNoon(
            approxNoon = maxAltEpoch,
            dayStart = dayStart,
            dayEnd = dayEnd,
            latitude = latitude,
            longitude = longitude,
        )

        val daylightSeconds = when {
            sunrise != null && sunset != null && sunset >= sunrise -> sunset - sunrise
            maxAlt >= SUNRISE_ALTITUDE_DEG && sunrise == null && sunset == null -> dayEnd - dayStart // Polar day (24h)
            maxAlt < SUNRISE_ALTITUDE_DEG -> 0L // Polar night (0h)
            else -> null
        }

        return DaySolarEvents(
            firstLightEpochSeconds = firstLight,
            sunriseEpochSeconds = sunrise,
            solarNoonEpochSeconds = solarNoon,
            sunsetEpochSeconds = sunset,
            lastLightEpochSeconds = lastLight,
            daylightSeconds = daylightSeconds,
        )
    }

    /**
     * Golden-section refinement for exact solar noon (maximum solar altitude) to < 5 s precision.
     */
    private fun refineSolarNoon(
        approxNoon: Long,
        dayStart: Long,
        dayEnd: Long,
        latitude: Double,
        longitude: Double,
    ): Long {
        var lo = (approxNoon - 3600L).coerceAtLeast(dayStart).toDouble()
        var hi = (approxNoon + 3600L).coerceAtMost(dayEnd).toDouble()
        val phi = 0.6180339887498949
        repeat(16) {
            val m1 = hi - phi * (hi - lo)
            val m2 = lo + phi * (hi - lo)
            val a1 = computeSolarAltitudeDeg(m1.toLong(), latitude, longitude)
            val a2 = computeSolarAltitudeDeg(m2.toLong(), latitude, longitude)
            if (a1 < a2) {
                lo = m1
            } else {
                hi = m2
            }
        }
        return ((lo + hi) / 2.0).toLong()
    }

    private data class DaySolarEvents(
        val firstLightEpochSeconds: Long?,
        val sunriseEpochSeconds: Long?,
        val solarNoonEpochSeconds: Long,
        val sunsetEpochSeconds: Long?,
        val lastLightEpochSeconds: Long?,
        val daylightSeconds: Long?,
    )
}
