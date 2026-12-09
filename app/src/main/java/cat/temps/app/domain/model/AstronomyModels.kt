package cat.temps.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MoonPhaseType {
    NEW_MOON,
    WAXING_CRESCENT,
    FIRST_QUARTER,
    WAXING_GIBBOUS,
    FULL_MOON,
    WANING_GIBBOUS,
    LAST_QUARTER,
    WANING_CRESCENT,
}

@Serializable
data class MoonData(
    val phaseType: MoonPhaseType,
    val phaseFraction: Double,
    val illuminationPercent: Int,
    val ageDays: Double,
    val distanceKm: Int,
    val moonriseEpochSeconds: Long?,
    val moonsetEpochSeconds: Long?,
    val nextFullMoonEpochSeconds: Long,
    val daysUntilFullMoon: Int,
    val nextNewMoonEpochSeconds: Long,
    val daysUntilNewMoon: Int,
    val upcomingDays: List<MoonDayPoint>,
)

@Serializable
data class MoonDayPoint(
    val dateIso: String,
    val epochSeconds: Long,
    val phaseType: MoonPhaseType,
    val phaseFraction: Double,
    val illuminationPercent: Int,
    val moonriseEpochSeconds: Long?,
    val moonsetEpochSeconds: Long?,
)

@Serializable
data class SolarTwilightTimes(
    val firstLightEpochSeconds: Long?,
    val sunriseEpochSeconds: Long,
    val solarNoonEpochSeconds: Long,
    val sunsetEpochSeconds: Long,
    val lastLightEpochSeconds: Long?,
    val daylightDurationMinutes: Int,
    val daylightDeltaSecondsFromYesterday: Long?,
)
