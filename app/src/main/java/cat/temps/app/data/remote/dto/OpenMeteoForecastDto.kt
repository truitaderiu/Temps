package cat.temps.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OpenMeteoForecastResponse(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    @SerialName("utc_offset_seconds")
    val utcOffsetSeconds: Int = 0,
    val timezone: String? = null,
    @SerialName("timezone_abbreviation")
    val timezoneAbbreviation: String? = null,
    val elevation: Double? = null,
    val current: OpenMeteoCurrentDto? = null,
    val hourly: OpenMeteoHourlyDto? = null,
    val daily: OpenMeteoDailyDto? = null,
)

@Serializable
data class OpenMeteoCurrentDto(
    val time: Long? = null,
    val interval: Int? = null,
    @SerialName("temperature_2m")
    val temperature2m: Double? = null,
    @SerialName("apparent_temperature")
    val apparentTemperature: Double? = null,
    @SerialName("relative_humidity_2m")
    val relativeHumidity2m: Int? = null,
    @SerialName("dew_point_2m")
    val dewPoint2m: Double? = null,
    val precipitation: Double? = null,
    @SerialName("weather_code")
    val weatherCode: Int? = null,
    @SerialName("pressure_msl")
    val pressureMsl: Double? = null,
    @SerialName("wind_speed_10m")
    val windSpeed10m: Double? = null,
    @SerialName("wind_direction_10m")
    val windDirection10m: Int? = null,
    @SerialName("wind_gusts_10m")
    val windGusts10m: Double? = null,
    @SerialName("cloud_cover")
    val cloudCover: Int? = null,
    @SerialName("is_day")
    val isDay: Int? = null,
    @SerialName("uv_index")
    val uvIndex: Double? = null,
    val visibility: Double? = null,
)

/**
 * Multi-model hourly response for:
 * models=best_match,meteofrance_arome_france_hd,icon_eu,ecmwf_ifs025
 *
 * CRITICAL (verified in docs/api-contracts.md):
 * Outside a regional model's geographic domain (e.g. Canary Islands, New York),
 * Open-Meteo completely omits those JSON keys instead of returning null-padded arrays.
 * Therefore every model-suffixed list MUST be nullable with default `= null`.
 */
@Serializable
data class OpenMeteoHourlyDto(
    val time: List<Long> = emptyList(),

    // --- best_match (global 240h, sole provider of uv_index & visibility) ---
    @SerialName("temperature_2m_best_match")
    val temperature2mBestMatch: List<Double?>? = null,
    @SerialName("apparent_temperature_best_match")
    val apparentTemperatureBestMatch: List<Double?>? = null,
    @SerialName("relative_humidity_2m_best_match")
    val relativeHumidity2mBestMatch: List<Int?>? = null,
    @SerialName("dew_point_2m_best_match")
    val dewPoint2mBestMatch: List<Double?>? = null,
    @SerialName("precipitation_best_match")
    val precipitationBestMatch: List<Double?>? = null,
    @SerialName("precipitation_probability_best_match")
    val precipitationProbabilityBestMatch: List<Int?>? = null,
    @SerialName("weather_code_best_match")
    val weatherCodeBestMatch: List<Int?>? = null,
    @SerialName("pressure_msl_best_match")
    val pressureMslBestMatch: List<Double?>? = null,
    @SerialName("wind_speed_10m_best_match")
    val windSpeed10mBestMatch: List<Double?>? = null,
    @SerialName("wind_direction_10m_best_match")
    val windDirection10mBestMatch: List<Int?>? = null,
    @SerialName("wind_gusts_10m_best_match")
    val windGusts10mBestMatch: List<Double?>? = null,
    @SerialName("uv_index_best_match")
    val uvIndexBestMatch: List<Double?>? = null,
    @SerialName("visibility_best_match")
    val visibilityBestMatch: List<Double?>? = null,
    @SerialName("cloud_cover_best_match")
    val cloudCoverBestMatch: List<Int?>? = null,
    @SerialName("is_day_best_match")
    val isDayBestMatch: List<Int?>? = null,

    // --- meteofrance_arome_france_hd (1.5 km regional, ~62h horizon, Catalonia/Iberia/France) ---
    @SerialName("temperature_2m_meteofrance_arome_france_hd")
    val temperature2mAromeHd: List<Double?>? = null,
    @SerialName("apparent_temperature_meteofrance_arome_france_hd")
    val apparentTemperatureAromeHd: List<Double?>? = null,
    @SerialName("relative_humidity_2m_meteofrance_arome_france_hd")
    val relativeHumidity2mAromeHd: List<Int?>? = null,
    @SerialName("dew_point_2m_meteofrance_arome_france_hd")
    val dewPoint2mAromeHd: List<Double?>? = null,
    @SerialName("precipitation_meteofrance_arome_france_hd")
    val precipitationAromeHd: List<Double?>? = null,
    @SerialName("precipitation_probability_meteofrance_arome_france_hd")
    val precipitationProbabilityAromeHd: List<Int?>? = null,
    @SerialName("weather_code_meteofrance_arome_france_hd")
    val weatherCodeAromeHd: List<Int?>? = null,
    @SerialName("pressure_msl_meteofrance_arome_france_hd")
    val pressureMslAromeHd: List<Double?>? = null,
    @SerialName("wind_speed_10m_meteofrance_arome_france_hd")
    val windSpeed10mAromeHd: List<Double?>? = null,
    @SerialName("wind_direction_10m_meteofrance_arome_france_hd")
    val windDirection10mAromeHd: List<Int?>? = null,
    @SerialName("wind_gusts_10m_meteofrance_arome_france_hd")
    val windGusts10mAromeHd: List<Double?>? = null,
    @SerialName("cloud_cover_meteofrance_arome_france_hd")
    val cloudCoverAromeHd: List<Int?>? = null,
    @SerialName("is_day_meteofrance_arome_france_hd")
    val isDayAromeHd: List<Int?>? = null,

    // --- icon_eu (7 km European regional, ~128h horizon) ---
    @SerialName("temperature_2m_icon_eu")
    val temperature2mIconEu: List<Double?>? = null,
    @SerialName("apparent_temperature_icon_eu")
    val apparentTemperatureIconEu: List<Double?>? = null,
    @SerialName("relative_humidity_2m_icon_eu")
    val relativeHumidity2mIconEu: List<Int?>? = null,
    @SerialName("dew_point_2m_icon_eu")
    val dewPoint2mIconEu: List<Double?>? = null,
    @SerialName("precipitation_icon_eu")
    val precipitationIconEu: List<Double?>? = null,
    @SerialName("precipitation_probability_icon_eu")
    val precipitationProbabilityIconEu: List<Int?>? = null,
    @SerialName("weather_code_icon_eu")
    val weatherCodeIconEu: List<Int?>? = null,
    @SerialName("pressure_msl_icon_eu")
    val pressureMslIconEu: List<Double?>? = null,
    @SerialName("wind_speed_10m_icon_eu")
    val windSpeed10mIconEu: List<Double?>? = null,
    @SerialName("wind_direction_10m_icon_eu")
    val windDirection10mIconEu: List<Int?>? = null,
    @SerialName("wind_gusts_10m_icon_eu")
    val windGusts10mIconEu: List<Double?>? = null,
    @SerialName("cloud_cover_icon_eu")
    val cloudCoverIconEu: List<Int?>? = null,
    @SerialName("is_day_icon_eu")
    val isDayIconEu: List<Int?>? = null,

    // --- ecmwf_ifs025 (0.25 deg global, 240h horizon) ---
    @SerialName("temperature_2m_ecmwf_ifs025")
    val temperature2mEcmwf: List<Double?>? = null,
    @SerialName("apparent_temperature_ecmwf_ifs025")
    val apparentTemperatureEcmwf: List<Double?>? = null,
    @SerialName("relative_humidity_2m_ecmwf_ifs025")
    val relativeHumidity2mEcmwf: List<Int?>? = null,
    @SerialName("dew_point_2m_ecmwf_ifs025")
    val dewPoint2mEcmwf: List<Double?>? = null,
    @SerialName("precipitation_ecmwf_ifs025")
    val precipitationEcmwf: List<Double?>? = null,
    @SerialName("precipitation_probability_ecmwf_ifs025")
    val precipitationProbabilityEcmwf: List<Int?>? = null,
    @SerialName("weather_code_ecmwf_ifs025")
    val weatherCodeEcmwf: List<Int?>? = null,
    @SerialName("pressure_msl_ecmwf_ifs025")
    val pressureMslEcmwf: List<Double?>? = null,
    @SerialName("wind_speed_10m_ecmwf_ifs025")
    val windSpeed10mEcmwf: List<Double?>? = null,
    @SerialName("wind_direction_10m_ecmwf_ifs025")
    val windDirection10mEcmwf: List<Int?>? = null,
    @SerialName("wind_gusts_10m_ecmwf_ifs025")
    val windGusts10mEcmwf: List<Double?>? = null,
    @SerialName("cloud_cover_ecmwf_ifs025")
    val cloudCoverEcmwf: List<Int?>? = null,
    @SerialName("is_day_ecmwf_ifs025")
    val isDayEcmwf: List<Int?>? = null,
)

@Serializable
data class OpenMeteoDailyDto(
    val time: List<Long> = emptyList(),

    // --- best_match ---
    @SerialName("weather_code_best_match")
    val weatherCodeBestMatch: List<Int?>? = null,
    @SerialName("temperature_2m_max_best_match")
    val temperature2mMaxBestMatch: List<Double?>? = null,
    @SerialName("temperature_2m_min_best_match")
    val temperature2mMinBestMatch: List<Double?>? = null,
    @SerialName("sunrise_best_match")
    val sunriseBestMatch: List<Long?>? = null,
    @SerialName("sunset_best_match")
    val sunsetBestMatch: List<Long?>? = null,
    @SerialName("uv_index_max_best_match")
    val uvIndexMaxBestMatch: List<Double?>? = null,
    @SerialName("precipitation_sum_best_match")
    val precipitationSumBestMatch: List<Double?>? = null,
    @SerialName("precipitation_probability_max_best_match")
    val precipitationProbabilityMaxBestMatch: List<Int?>? = null,
    @SerialName("wind_speed_10m_max_best_match")
    val windSpeed10mMaxBestMatch: List<Double?>? = null,
    @SerialName("wind_gusts_10m_max_best_match")
    val windGusts10mMaxBestMatch: List<Double?>? = null,

    // --- meteofrance_arome_france_hd ---
    @SerialName("weather_code_meteofrance_arome_france_hd")
    val weatherCodeAromeHd: List<Int?>? = null,
    @SerialName("temperature_2m_max_meteofrance_arome_france_hd")
    val temperature2mMaxAromeHd: List<Double?>? = null,
    @SerialName("temperature_2m_min_meteofrance_arome_france_hd")
    val temperature2mMinAromeHd: List<Double?>? = null,
    @SerialName("sunrise_meteofrance_arome_france_hd")
    val sunriseAromeHd: List<Long?>? = null,
    @SerialName("sunset_meteofrance_arome_france_hd")
    val sunsetAromeHd: List<Long?>? = null,
    @SerialName("precipitation_sum_meteofrance_arome_france_hd")
    val precipitationSumAromeHd: List<Double?>? = null,
    @SerialName("precipitation_probability_max_meteofrance_arome_france_hd")
    val precipitationProbabilityMaxAromeHd: List<Int?>? = null,
    @SerialName("wind_speed_10m_max_meteofrance_arome_france_hd")
    val windSpeed10mMaxAromeHd: List<Double?>? = null,
    @SerialName("wind_gusts_10m_max_meteofrance_arome_france_hd")
    val windGusts10mMaxAromeHd: List<Double?>? = null,

    // --- icon_eu ---
    @SerialName("weather_code_icon_eu")
    val weatherCodeIconEu: List<Int?>? = null,
    @SerialName("temperature_2m_max_icon_eu")
    val temperature2mMaxIconEu: List<Double?>? = null,
    @SerialName("temperature_2m_min_icon_eu")
    val temperature2mMinIconEu: List<Double?>? = null,
    @SerialName("sunrise_icon_eu")
    val sunriseIconEu: List<Long?>? = null,
    @SerialName("sunset_icon_eu")
    val sunsetIconEu: List<Long?>? = null,
    @SerialName("precipitation_sum_icon_eu")
    val precipitationSumIconEu: List<Double?>? = null,
    @SerialName("precipitation_probability_max_icon_eu")
    val precipitationProbabilityMaxIconEu: List<Int?>? = null,
    @SerialName("wind_speed_10m_max_icon_eu")
    val windSpeed10mMaxIconEu: List<Double?>? = null,
    @SerialName("wind_gusts_10m_max_icon_eu")
    val windGusts10mMaxIconEu: List<Double?>? = null,

    // --- ecmwf_ifs025 ---
    @SerialName("weather_code_ecmwf_ifs025")
    val weatherCodeEcmwf: List<Int?>? = null,
    @SerialName("temperature_2m_max_ecmwf_ifs025")
    val temperature2mMaxEcmwf: List<Double?>? = null,
    @SerialName("temperature_2m_min_ecmwf_ifs025")
    val temperature2mMinEcmwf: List<Double?>? = null,
    @SerialName("sunrise_ecmwf_ifs025")
    val sunriseEcmwf: List<Long?>? = null,
    @SerialName("sunset_ecmwf_ifs025")
    val sunsetEcmwf: List<Long?>? = null,
    @SerialName("precipitation_sum_ecmwf_ifs025")
    val precipitationSumEcmwf: List<Double?>? = null,
    @SerialName("precipitation_probability_max_ecmwf_ifs025")
    val precipitationProbabilityMaxEcmwf: List<Int?>? = null,
    @SerialName("wind_speed_10m_max_ecmwf_ifs025")
    val windSpeed10mMaxEcmwf: List<Double?>? = null,
    @SerialName("wind_gusts_10m_max_ecmwf_ifs025")
    val windGusts10mMaxEcmwf: List<Double?>? = null,
)
