package cat.temps.app.data.astronomy

import cat.temps.app.domain.model.MoonData
import cat.temps.app.domain.model.MoonDayPoint
import cat.temps.app.domain.model.MoonPhaseType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure-Kotlin astronomical lunar engine implementing Jean Meeus'
 * *Astronomical Algorithms* (2nd ed., Chapters 12, 13, 15, 25, 47, 48, 49).
 *
 * Computes:
 * - Lunar geocentric ecliptic coordinates (longitude, latitude, Earth–Moon distance in km)
 * - Exact illuminated fraction (0..100%), synodic phase fraction (0..1), and lunar age (0..29.53 d)
 * - Exact UTC timestamps for previous/next New Moon and next Full Moon (< 2 min error)
 * - Topocentric local moonrise and moonset times accounting for horizontal parallax & refraction
 * - 30-day lunar calendar ([MoonData.upcomingDays])
 */
object MoonAstronomyEngine {

    private const val SYNODIC_MONTH_DAYS = 29.530588861
    private const val EARTH_EQUATORIAL_RADIUS_KM = 6378.14
    private const val AU_IN_KM = 149_597_870.7
    private const val REFRACTION_DEG = 0.5667 // 34 arcminutes standard atmospheric refraction
    private const val DELTA_T_SECONDS = 69.2 // Approximate TT - UT1/UTC for 2020..2035
    private const val DEG_TO_RAD = PI / 180.0
    private const val RAD_TO_DEG = 180.0 / PI
    private const val UPCOMING_DAYS_COUNT = 30

    /**
     * Computes complete [MoonData] for the observer location and instant.
     */
    fun computeMoonData(
        latitude: Double,
        longitude: Double,
        nowEpochSeconds: Long,
        zoneId: ZoneId,
    ): MoonData {
        val todayDate = Instant.ofEpochSecond(nowEpochSeconds).atZone(zoneId).toLocalDate()
        val state = computeMoonState(nowEpochSeconds)

        val (prevNewMoonEpoch, nextNewMoonEpoch) = findBracketingPhases(
            nowEpochSeconds = nowEpochSeconds,
            phaseOffset = 0.0,
        )
        val (_, nextFullMoonEpoch) = findBracketingPhases(
            nowEpochSeconds = nowEpochSeconds,
            phaseOffset = 0.5,
        )

        val ageDays = ((nowEpochSeconds - prevNewMoonEpoch) / 86_400.0)
            .coerceIn(0.0, SYNODIC_MONTH_DAYS)
        val roundedAgeDays = round(ageDays * 10.0) / 10.0

        val nextFullDate = Instant.ofEpochSecond(nextFullMoonEpoch).atZone(zoneId).toLocalDate()
        val nextNewDate = Instant.ofEpochSecond(nextNewMoonEpoch).atZone(zoneId).toLocalDate()
        val daysUntilFull = ChronoUnit.DAYS.between(todayDate, nextFullDate).toInt().coerceAtLeast(0)
        val daysUntilNew = ChronoUnit.DAYS.between(todayDate, nextNewDate).toInt().coerceAtLeast(0)

        val (todayRise, todaySet) = computeMoonriseAndMoonset(
            latitude = latitude,
            longitude = longitude,
            date = todayDate,
            zoneId = zoneId,
        )

        val upcomingDays = List(UPCOMING_DAYS_COUNT) { dayOffset ->
            val date = todayDate.plusDays(dayOffset.toLong())
            val noonEpoch = date.atTime(12, 0).atZone(zoneId).toEpochSecond()
            val dayState = if (dayOffset == 0) state else computeMoonState(noonEpoch)
            val (rise, set) = if (dayOffset == 0) {
                todayRise to todaySet
            } else {
                computeMoonriseAndMoonset(
                    latitude = latitude,
                    longitude = longitude,
                    date = date,
                    zoneId = zoneId,
                )
            }
            MoonDayPoint(
                dateIso = date.toString(),
                epochSeconds = noonEpoch,
                phaseType = dayState.phaseType,
                phaseFraction = dayState.phaseFraction,
                illuminationPercent = dayState.illuminationPercent,
                moonriseEpochSeconds = rise,
                moonsetEpochSeconds = set,
            )
        }

        return MoonData(
            phaseType = state.phaseType,
            phaseFraction = state.phaseFraction,
            illuminationPercent = state.illuminationPercent,
            ageDays = roundedAgeDays,
            distanceKm = state.distanceKm.roundToInt(),
            moonriseEpochSeconds = todayRise,
            moonsetEpochSeconds = todaySet,
            nextFullMoonEpochSeconds = nextFullMoonEpoch,
            daysUntilFullMoon = daysUntilFull,
            nextNewMoonEpochSeconds = nextNewMoonEpoch,
            daysUntilNewMoon = daysUntilNew,
            upcomingDays = upcomingDays,
        )
    }

    /**
     * Computes instantaneous lunar phase, illumination, and distance at [epochSeconds].
     */
    internal fun computeMoonState(epochSeconds: Long): MoonInstantState {
        val jd = epochSecondsToJd(epochSeconds)
        val moon = computeLunarPosition(jd)
        val sun = computeSolarEclipticPosition(jd)

        // Geocentric elongation psi (Meeus eq. 48.1)
        val deltaLonDeg = normalizeDegrees(moon.longitudeDeg - sun.longitudeDeg)
        val cosPsi = (cos(moon.latitudeDeg * DEG_TO_RAD) * cos(deltaLonDeg * DEG_TO_RAD))
            .coerceIn(-1.0, 1.0)
        val psiRad = kotlin.math.acos(cosPsi)

        // Phase angle i (Meeus eq. 48.2)
        val sunDistKm = sun.distanceAu * AU_IN_KM
        val phaseAngleRad = atan2(
            sunDistKm * sin(psiRad),
            moon.distanceKm - sunDistKm * cosPsi,
        )

        // Illuminated fraction k (Meeus eq. 48.1)
        val illuminatedFraction = ((1.0 + cos(phaseAngleRad)) / 2.0).coerceIn(0.0, 1.0)
        val illuminationPercent = (illuminatedFraction * 100.0).roundToInt().coerceIn(0, 100)
        val phaseFraction = (deltaLonDeg / 360.0).coerceIn(0.0, 1.0)

        return MoonInstantState(
            phaseType = classifyPhase(phaseFraction),
            phaseFraction = round(phaseFraction * 10_000.0) / 10_000.0,
            illuminationPercent = illuminationPercent,
            distanceKm = moon.distanceKm,
        )
    }

    /**
     * Computes local moonrise and moonset UTC epoch seconds within the local calendar day [date].
     * Either value may be `null` on days when the Moon does not rise or does not set (~29.5 d cycle).
     */
    fun computeMoonriseAndMoonset(
        latitude: Double,
        longitude: Double,
        date: LocalDate,
        zoneId: ZoneId,
    ): Pair<Long?, Long?> {
        val dayStart = date.atStartOfDay(zoneId).toEpochSecond()
        val dayEnd = date.plusDays(1).atStartOfDay(zoneId).toEpochSecond()
        val stepSeconds = 3600L

        var moonrise: Long? = null
        var moonset: Long? = null

        var tPrev = dayStart
        var hPrev = apparentMoonHorizonDeltaDeg(tPrev, latitude, longitude)

        while (tPrev < dayEnd) {
            val tNext = (tPrev + stepSeconds).coerceAtMost(dayEnd)
            val hNext = apparentMoonHorizonDeltaDeg(tNext, latitude, longitude)

            if (moonrise == null && hPrev < 0.0 && hNext >= 0.0) {
                moonrise = bisectZeroCrossing(tPrev, tNext, rising = true) { t ->
                    apparentMoonHorizonDeltaDeg(t, latitude, longitude)
                }
            } else if (moonset == null && hPrev >= 0.0 && hNext < 0.0) {
                moonset = bisectZeroCrossing(tPrev, tNext, rising = false) { t ->
                    apparentMoonHorizonDeltaDeg(t, latitude, longitude)
                }
            }

            if (moonrise != null && moonset != null) break
            tPrev = tNext
            hPrev = hNext
        }

        return moonrise to moonset
    }

    /**
     * Exact UTC epoch seconds of a specific lunation phase using Jean Meeus Chapter 49.
     *
     * @param k Lunation index relative to J2000.0:
     *   - integer `k` -> New Moon
     *   - `k + 0.5` -> Full Moon
     */
    fun computeExactMoonPhaseEpochSeconds(k: Double): Long {
        val t = k / 1236.85
        val t2 = t * t
        val t3 = t2 * t
        val t4 = t3 * t

        // Mean phase JDE (Meeus eq. 49.1)
        var jde = 2451550.09766 +
            SYNODIC_MONTH_DAYS * k +
            0.00015437 * t2 -
            0.000000150 * t3 +
            0.00000000073 * t4

        val e = 1.0 - 0.002516 * t - 0.0000074 * t2
        val e2 = e * e

        // Sun's mean anomaly M (Meeus eq. 49.4)
        val m = normalizeDegrees(
            2.5534 + 29.10535670 * k - 0.0000014 * t2 - 0.00000011 * t3,
        ) * DEG_TO_RAD
        // Moon's mean anomaly M' (Meeus eq. 49.5)
        val mPrime = normalizeDegrees(
            201.5643 + 385.81693528 * k + 0.0107582 * t2 + 0.00001238 * t3 - 0.000000058 * t4,
        ) * DEG_TO_RAD
        // Moon's argument of latitude F (Meeus eq. 49.6)
        val f = normalizeDegrees(
            160.7108 + 390.67050284 * k - 0.0016118 * t2 - 0.00000227 * t3 + 0.000000011 * t4,
        ) * DEG_TO_RAD
        // Longitude of ascending node Omega (Meeus eq. 49.7)
        val omega = normalizeDegrees(
            124.7746 - 1.56375588 * k + 0.0020672 * t2 + 0.00000215 * t3,
        ) * DEG_TO_RAD

        val frac = k - floor(k)
        val isFullMoon = frac in 0.25..0.75

        val correction = if (!isFullMoon) {
            // New Moon periodic terms (Meeus Ch. 49, p. 351)
            -0.40720 * sin(mPrime) +
                0.17241 * e * sin(m) +
                0.01608 * sin(2.0 * mPrime) +
                0.01039 * sin(2.0 * f) +
                0.00739 * e * sin(mPrime - m) -
                0.00514 * e * sin(mPrime + m) +
                0.00208 * e2 * sin(2.0 * m) -
                0.00111 * sin(mPrime - 2.0 * f) -
                0.00057 * sin(mPrime + 2.0 * f) +
                0.00056 * e * sin(2.0 * mPrime + m) -
                0.00042 * sin(3.0 * mPrime) +
                0.00042 * e * sin(m + 2.0 * f) +
                0.00038 * e * sin(m - 2.0 * f) -
                0.00024 * e * sin(2.0 * mPrime - m) -
                0.00017 * sin(omega) -
                0.00007 * sin(mPrime + 2.0 * m) +
                0.00004 * sin(2.0 * mPrime - 2.0 * f) +
                0.00004 * sin(3.0 * m) +
                0.00003 * sin(mPrime + m - 2.0 * f) +
                0.00003 * sin(2.0 * mPrime + 2.0 * f) -
                0.00003 * sin(mPrime + m + 2.0 * f) +
                0.00003 * sin(mPrime - m + 2.0 * f) -
                0.00002 * sin(mPrime - m - 2.0 * f) -
                0.00002 * sin(3.0 * mPrime + m) +
                0.00002 * sin(4.0 * mPrime)
        } else {
            // Full Moon periodic terms (Meeus Ch. 49, p. 351)
            -0.40614 * sin(mPrime) +
                0.17302 * e * sin(m) +
                0.01614 * sin(2.0 * mPrime) +
                0.01043 * sin(2.0 * f) +
                0.00734 * e * sin(mPrime - m) -
                0.00515 * e * sin(mPrime + m) +
                0.00209 * e2 * sin(2.0 * m) -
                0.00111 * sin(mPrime - 2.0 * f) -
                0.00057 * sin(mPrime + 2.0 * f) +
                0.00056 * e * sin(2.0 * mPrime + m) -
                0.00042 * sin(3.0 * mPrime) +
                0.00042 * e * sin(m + 2.0 * f) +
                0.00038 * e * sin(m - 2.0 * f) -
                0.00024 * e * sin(2.0 * mPrime - m) -
                0.00017 * sin(omega) -
                0.00007 * sin(mPrime + 2.0 * m) +
                0.00004 * sin(2.0 * mPrime - 2.0 * f) +
                0.00004 * sin(3.0 * m) +
                0.00003 * sin(mPrime + m - 2.0 * f) +
                0.00003 * sin(2.0 * mPrime + 2.0 * f) -
                0.00003 * sin(mPrime + m + 2.0 * f) +
                0.00003 * sin(mPrime - m + 2.0 * f) -
                0.00002 * sin(mPrime - m - 2.0 * f) -
                0.00002 * sin(3.0 * mPrime + m) +
                0.00002 * sin(4.0 * mPrime)
        }

        // Planetary arguments A1..A6 (largest terms from Meeus Ch. 49)
        val a1 = normalizeDegrees(299.77 + 0.107408 * k - 0.009173 * t2) * DEG_TO_RAD
        val a2 = normalizeDegrees(251.88 + 0.016321 * k) * DEG_TO_RAD
        val a3 = normalizeDegrees(251.83 + 26.651886 * k) * DEG_TO_RAD
        val a4 = normalizeDegrees(349.42 + 36.412478 * k) * DEG_TO_RAD
        val a5 = normalizeDegrees(84.66 + 18.206239 * k) * DEG_TO_RAD
        val a6 = normalizeDegrees(141.74 + 53.303771 * k) * DEG_TO_RAD
        val planetaryCorrection =
            0.000325 * sin(a1) +
                0.000165 * sin(a2) +
                0.000164 * sin(a3) +
                0.000126 * sin(a4) +
                0.000110 * sin(a5) +
                0.000062 * sin(a6)

        jde += correction + planetaryCorrection
        return jdToEpochSeconds(jde) - DELTA_T_SECONDS.roundToInt()
    }

    private fun findBracketingPhases(
        nowEpochSeconds: Long,
        phaseOffset: Double,
    ): Pair<Long, Long> {
        val jdNow = epochSecondsToJd(nowEpochSeconds)
        var kInt = floor((jdNow - 2451550.09766) / SYNODIC_MONTH_DAYS)
        var prevEpoch = computeExactMoonPhaseEpochSeconds(kInt + phaseOffset)

        while (prevEpoch > nowEpochSeconds) {
            kInt -= 1.0
            prevEpoch = computeExactMoonPhaseEpochSeconds(kInt + phaseOffset)
        }
        var nextEpoch = computeExactMoonPhaseEpochSeconds(kInt + 1.0 + phaseOffset)
        while (nextEpoch <= nowEpochSeconds) {
            kInt += 1.0
            prevEpoch = nextEpoch
            nextEpoch = computeExactMoonPhaseEpochSeconds(kInt + 1.0 + phaseOffset)
        }
        return prevEpoch to nextEpoch
    }

    /**
     * Returns `(geocentricAltitudeDeg - h0Deg)` where `h0Deg = 0.7275 * parallax - 0.5667°`
     * (Meeus Ch. 15, p. 102) so zero crossings correspond to upper-limb apparent moonrise/moonset.
     */
    private fun apparentMoonHorizonDeltaDeg(
        epochSeconds: Long,
        latitude: Double,
        longitude: Double,
    ): Double {
        val jd = epochSecondsToJd(epochSeconds)
        val t = (jd - 2451545.0) / 36525.0
        val moon = computeLunarPosition(jd)

        // Mean obliquity of the ecliptic (Meeus eq. 22.2)
        val epsRad = (23.4392911 - 0.013004167 * t - 0.0000001639 * t * t) * DEG_TO_RAD
        val lonRad = moon.longitudeDeg * DEG_TO_RAD
        val latRad = moon.latitudeDeg * DEG_TO_RAD

        // Ecliptic -> Equatorial (Meeus eq. 13.3, 13.4)
        val sinDec = (sin(latRad) * cos(epsRad) + cos(latRad) * sin(epsRad) * sin(lonRad))
            .coerceIn(-1.0, 1.0)
        val decRad = asin(sinDec)
        val raDeg = normalizeDegrees(
            atan2(
                sin(lonRad) * cos(epsRad) - tan(latRad) * sin(epsRad),
                cos(lonRad),
            ) * RAD_TO_DEG,
        )

        // Greenwich Mean Sidereal Time (Meeus eq. 12.4)
        val gmstDeg = greenwichMeanSiderealTimeDeg(jd)
        val hourAngleRad = normalizeDegrees(gmstDeg + longitude - raDeg) * DEG_TO_RAD
        val obsLatRad = latitude * DEG_TO_RAD

        val sinAlt = (sin(obsLatRad) * sin(decRad) + cos(obsLatRad) * cos(decRad) * cos(hourAngleRad))
            .coerceIn(-1.0, 1.0)
        val geoAltDeg = asin(sinAlt) * RAD_TO_DEG

        val parallaxDeg = asin((EARTH_EQUATORIAL_RADIUS_KM / moon.distanceKm).coerceIn(-1.0, 1.0)) * RAD_TO_DEG
        val h0Deg = 0.7275 * parallaxDeg - REFRACTION_DEG

        return geoAltDeg - h0Deg
    }

    /**
     * Lunar geocentric ecliptic coordinates via Jean Meeus Chapter 47 (Tables 47.A & 47.B).
     */
    internal fun computeLunarPosition(jd: Double): LunarPosition {
        val t = (jd - 2451545.0) / 36525.0
        val t2 = t * t
        val t3 = t2 * t
        val t4 = t3 * t

        // Fundamental arguments in degrees (Meeus eq. 47.1..47.5)
        val lPrime = normalizeDegrees(
            218.3164477 + 481267.88123421 * t - 0.0015786 * t2 + t3 / 538841.0 - t4 / 65194000.0,
        )
        val d = normalizeDegrees(
            297.8501921 + 445267.1114034 * t - 0.0018819 * t2 + t3 / 545868.0 - t4 / 113065000.0,
        ) * DEG_TO_RAD
        val m = normalizeDegrees(
            357.5291092 + 35999.0502909 * t - 0.0001536 * t2 + t3 / 24490000.0,
        ) * DEG_TO_RAD
        val mPrime = normalizeDegrees(
            134.9633964 + 477198.8675055 * t + 0.0087414 * t2 + t3 / 69699.0 - t4 / 14712000.0,
        ) * DEG_TO_RAD
        val f = normalizeDegrees(
            93.2720950 + 483202.0175233 * t - 0.0036539 * t2 - t3 / 3526000.0 + t4 / 863310000.0,
        ) * DEG_TO_RAD

        val a1 = normalizeDegrees(119.75 + 131.849 * t) * DEG_TO_RAD
        val a2 = normalizeDegrees(53.09 + 479264.290 * t) * DEG_TO_RAD
        val a3 = normalizeDegrees(313.45 + 481266.484 * t) * DEG_TO_RAD
        val e = 1.0 - 0.002516 * t - 0.0000074 * t2
        val e2 = e * e

        // Principal terms for longitude (Sigma_l in 0.000001 deg) and distance (Sigma_r in 0.001 km)
        var sumL = 0.0
        var sumR = 0.0
        for (term in TABLE_47A) {
            val arg = term.d * d + term.m * m + term.mPrime * mPrime + term.f * f
            val eFactor = when (kotlin.math.abs(term.m)) {
                1 -> e
                2 -> e2
                else -> 1.0
            }
            if (term.lonCoeff != 0.0) {
                sumL += term.lonCoeff * eFactor * sin(arg)
            }
            if (term.distCoeff != 0.0) {
                sumR += term.distCoeff * eFactor * cos(arg)
            }
        }
        // Additive longitude terms (Meeus p. 338)
        sumL += 3958.0 * sin(a1) + 1962.0 * sin(lPrime * DEG_TO_RAD - f) + 318.0 * sin(a2)

        // Principal terms for latitude (Sigma_b in 0.000001 deg)
        var sumB = 0.0
        for (term in TABLE_47B) {
            val arg = term.d * d + term.m * m + term.mPrime * mPrime + term.f * f
            val eFactor = when (kotlin.math.abs(term.m)) {
                1 -> e
                2 -> e2
                else -> 1.0
            }
            sumB += term.latCoeff * eFactor * sin(arg)
        }
        // Additive latitude terms (Meeus p. 338)
        sumB += -2235.0 * sin(lPrime * DEG_TO_RAD) +
            382.0 * sin(a3) +
            175.0 * sin(a1 - f) +
            175.0 * sin(a1 + f) +
            127.0 * sin(lPrime * DEG_TO_RAD - mPrime) -
            115.0 * sin(lPrime * DEG_TO_RAD + mPrime)

        val longitudeDeg = normalizeDegrees(lPrime + sumL / 1_000_000.0)
        val latitudeDeg = sumB / 1_000_000.0
        val distanceKm = 385_000.56 + sumR / 1000.0

        return LunarPosition(
            longitudeDeg = longitudeDeg,
            latitudeDeg = latitudeDeg,
            distanceKm = distanceKm,
        )
    }

    /**
     * Solar geocentric ecliptic longitude & distance in AU (Meeus Ch. 25).
     */
    internal fun computeSolarEclipticPosition(jd: Double): SolarEclipticPosition {
        val t = (jd - 2451545.0) / 36525.0
        val t2 = t * t

        val l0 = normalizeDegrees(280.46646 + 36000.76983 * t + 0.0003032 * t2)
        val mDeg = normalizeDegrees(357.52911 + 35999.05029 * t - 0.0001537 * t2)
        val mRad = mDeg * DEG_TO_RAD
        val ecc = 0.016708634 - 0.000042037 * t - 0.0000001267 * t2

        val eqCenter = (1.914602 - 0.004817 * t - 0.000014 * t2) * sin(mRad) +
            (0.019993 - 0.000101 * t) * sin(2.0 * mRad) +
            0.000289 * sin(3.0 * mRad)

        val trueLonDeg = normalizeDegrees(l0 + eqCenter)
        val trueAnomalyRad = (mDeg + eqCenter) * DEG_TO_RAD
        val distanceAu = (1.000001018 * (1.0 - ecc * ecc)) / (1.0 + ecc * cos(trueAnomalyRad))

        // Apparent longitude correction for nutation/aberration
        val omegaRad = normalizeDegrees(125.04 - 1934.136 * t) * DEG_TO_RAD
        val apparentLonDeg = normalizeDegrees(trueLonDeg - 0.00569 - 0.00478 * sin(omegaRad))

        return SolarEclipticPosition(
            longitudeDeg = apparentLonDeg,
            distanceAu = distanceAu,
        )
    }

    internal fun greenwichMeanSiderealTimeDeg(jd: Double): Double {
        val t = (jd - 2451545.0) / 36525.0
        val gmst = 280.46061837 +
            360.98564736629 * (jd - 2451545.0) +
            0.000387933 * t * t -
            (t * t * t) / 38_710_000.0
        return normalizeDegrees(gmst)
    }

    internal fun bisectZeroCrossing(
        startEpoch: Long,
        endEpoch: Long,
        rising: Boolean,
        eval: (Long) -> Double,
    ): Long {
        var lo = startEpoch
        var hi = endEpoch
        repeat(12) {
            val mid = lo + (hi - lo) / 2L
            val value = eval(mid)
            if (rising) {
                if (value < 0.0) lo = mid else hi = mid
            } else {
                if (value >= 0.0) lo = mid else hi = mid
            }
        }
        return lo + (hi - lo) / 2L
    }

    internal fun classifyPhase(phaseFraction: Double): MoonPhaseType {
        val p = ((phaseFraction % 1.0) + 1.0) % 1.0
        return when {
            p < 0.03 || p >= 0.97 -> MoonPhaseType.NEW_MOON
            p < 0.22 -> MoonPhaseType.WAXING_CRESCENT
            p < 0.28 -> MoonPhaseType.FIRST_QUARTER
            p < 0.47 -> MoonPhaseType.WAXING_GIBBOUS
            p < 0.53 -> MoonPhaseType.FULL_MOON
            p < 0.72 -> MoonPhaseType.WANING_GIBBOUS
            p < 0.78 -> MoonPhaseType.LAST_QUARTER
            else -> MoonPhaseType.WANING_CRESCENT
        }
    }

    internal fun epochSecondsToJd(epochSeconds: Long): Double =
        epochSeconds / 86_400.0 + 2440587.5

    internal fun jdToEpochSeconds(jd: Double): Long =
        round((jd - 2440587.5) * 86_400.0).toLong()

    internal fun normalizeDegrees(deg: Double): Double {
        val mod = deg % 360.0
        return if (mod < 0.0) mod + 360.0 else mod
    }

    internal data class MoonInstantState(
        val phaseType: MoonPhaseType,
        val phaseFraction: Double,
        val illuminationPercent: Int,
        val distanceKm: Double,
    )

    internal data class LunarPosition(
        val longitudeDeg: Double,
        val latitudeDeg: Double,
        val distanceKm: Double,
    )

    internal data class SolarEclipticPosition(
        val longitudeDeg: Double,
        val distanceAu: Double,
    )

    private data class Table47ATerm(
        val d: Int,
        val m: Int,
        val mPrime: Int,
        val f: Int,
        val lonCoeff: Double,
        val distCoeff: Double,
    )

    private data class Table47BTerm(
        val d: Int,
        val m: Int,
        val mPrime: Int,
        val f: Int,
        val latCoeff: Double,
    )

    // Top 28 terms from Meeus Table 47.A (longitude & distance)
    private val TABLE_47A = arrayOf(
        Table47ATerm(0, 0, 1, 0, 6288774.0, -20905355.0),
        Table47ATerm(2, 0, -1, 0, 1274027.0, -3699111.0),
        Table47ATerm(2, 0, 0, 0, 658314.0, -2955968.0),
        Table47ATerm(0, 0, 2, 0, 213618.0, -569925.0),
        Table47ATerm(0, 1, 0, 0, -185116.0, 48888.0),
        Table47ATerm(0, 0, 0, 2, -114332.0, -3149.0),
        Table47ATerm(2, 0, -2, 0, 58793.0, 246158.0),
        Table47ATerm(2, -1, -1, 0, 57066.0, -152138.0),
        Table47ATerm(2, 0, 1, 0, 53322.0, -170733.0),
        Table47ATerm(2, -1, 0, 0, 45758.0, -204586.0),
        Table47ATerm(0, 1, -1, 0, -40923.0, -129620.0),
        Table47ATerm(1, 0, 0, 0, -34720.0, 108743.0),
        Table47ATerm(0, 1, 1, 0, -30383.0, 104755.0),
        Table47ATerm(2, 0, 0, -2, 15327.0, 10321.0),
        Table47ATerm(0, 0, 1, 2, -12528.0, 0.0),
        Table47ATerm(0, 0, 1, -2, 10980.0, 79661.0),
        Table47ATerm(4, 0, -1, 0, 10675.0, -34782.0),
        Table47ATerm(0, 0, 3, 0, 10034.0, -23210.0),
        Table47ATerm(4, 0, -2, 0, 8548.0, -21636.0),
        Table47ATerm(2, 1, -1, 0, -7888.0, 24208.0),
        Table47ATerm(2, 1, 0, 0, -6766.0, 30824.0),
        Table47ATerm(1, 0, -1, 0, -5163.0, -8379.0),
        Table47ATerm(1, 1, 0, 0, 4987.0, -16675.0),
        Table47ATerm(2, -1, 1, 0, 4036.0, -12831.0),
        Table47ATerm(2, 0, 2, 0, 3994.0, -10445.0),
        Table47ATerm(4, 0, 0, 0, 3861.0, -11650.0),
        Table47ATerm(2, 0, -3, 0, 3665.0, 14403.0),
        Table47ATerm(0, 1, -2, 0, -2689.0, -7003.0),
    )

    // Top 18 terms from Meeus Table 47.B (latitude)
    private val TABLE_47B = arrayOf(
        Table47BTerm(0, 0, 0, 1, 5128122.0),
        Table47BTerm(0, 0, 1, 1, 280602.0),
        Table47BTerm(0, 0, 1, -1, 277693.0),
        Table47BTerm(2, 0, 0, -1, 173237.0),
        Table47BTerm(2, 0, -1, 1, 55413.0),
        Table47BTerm(2, 0, -1, -1, 46271.0),
        Table47BTerm(2, 0, 0, 1, 32573.0),
        Table47BTerm(0, 0, 2, 1, 17198.0),
        Table47BTerm(2, 0, 1, -1, 9266.0),
        Table47BTerm(0, 0, 2, -1, 8822.0),
        Table47BTerm(2, -1, 0, -1, 8216.0),
        Table47BTerm(2, 0, -2, -1, 4324.0),
        Table47BTerm(2, 0, 1, 1, 4200.0),
        Table47BTerm(2, 1, 0, -1, -3359.0),
        Table47BTerm(2, -1, -1, 1, 2463.0),
        Table47BTerm(2, -1, 0, 1, 2211.0),
        Table47BTerm(2, -1, -1, -1, 2065.0),
        Table47BTerm(0, 1, -1, -1, -1870.0),
    )
}
