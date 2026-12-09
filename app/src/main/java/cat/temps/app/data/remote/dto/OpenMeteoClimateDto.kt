package cat.temps.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Response from `https://archive-api.open-meteo.com/v1/archive` for 10-year historical daily
 * climate normals (`temperature_2m_max`, `temperature_2m_min`, `precipitation_sum`).
 */
@Serializable
data class OpenMeteoClimateArchiveResponse(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val elevation: Double? = null,
    val timezone: String? = null,
    val daily: OpenMeteoClimateDailyDto? = null,
)

@Serializable
data class OpenMeteoClimateDailyDto(
    val time: List<String> = emptyList(),
    @SerialName("temperature_2m_max")
    val temperature2mMax: List<Double?> = emptyList(),
    @SerialName("temperature_2m_min")
    val temperature2mMin: List<Double?> = emptyList(),
    @SerialName("precipitation_sum")
    val precipitationSum: List<Double?> = emptyList(),
)

/**
 * Response from `https://api.open-meteo.com/v1/forecast?daily=precipitation_sum&past_days=31&forecast_days=1&timeformat=iso8601`.
 */
@Serializable
data class OpenMeteoMtdPrecipResponse(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val daily: OpenMeteoMtdPrecipDailyDto? = null,
)

@Serializable
data class OpenMeteoMtdPrecipDailyDto(
    val time: List<String> = emptyList(),
    @SerialName("precipitation_sum")
    val precipitationSum: List<Double?> = emptyList(),
)
