package cat.temps.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Single grid node element returned in the top-level JSON array from a batch multi-coordinate
 * Open-Meteo Forecast GET (`6×6` = 36 elements in exact row-major north->south, west->east order).
 */
@Serializable
data class OpenMeteoForecastGridPointDto(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val elevation: Double? = null,
    val hourly: OpenMeteoForecastGridHourlyDto? = null,
)

@Serializable
data class OpenMeteoForecastGridHourlyDto(
    val time: List<Long> = emptyList(),
    @SerialName("temperature_2m")
    val temperature2m: List<Double?>? = null,
    val precipitation: List<Double?>? = null,
    @SerialName("wind_speed_10m")
    val windSpeed10m: List<Double?>? = null,
    @SerialName("wind_direction_10m")
    val windDirection10m: List<Int?>? = null,
)

/**
 * Single grid node element returned in the top-level JSON array from a batch multi-coordinate
 * Open-Meteo Air Quality GET (`6×6` = 36 elements).
 */
@Serializable
data class OpenMeteoAqiGridPointDto(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val hourly: OpenMeteoAqiGridHourlyDto? = null,
)

@Serializable
data class OpenMeteoAqiGridHourlyDto(
    val time: List<Long> = emptyList(),
    @SerialName("european_aqi")
    val europeanAqi: List<Int?>? = null,
)
