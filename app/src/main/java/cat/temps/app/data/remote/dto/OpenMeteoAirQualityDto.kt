package cat.temps.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OpenMeteoAirQualityResponse(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    @SerialName("utc_offset_seconds")
    val utcOffsetSeconds: Int = 0,
    val timezone: String? = null,
    val current: AirQualityCurrentDto? = null,
    val hourly: AirQualityHourlyDto? = null,
)

@Serializable
data class AirQualityCurrentDto(
    val time: Long? = null,
    @SerialName("european_aqi")
    val europeanAqi: Int? = null,
    @SerialName("european_aqi_pm2_5")
    val europeanAqiPm25: Int? = null,
    @SerialName("european_aqi_pm10")
    val europeanAqiPm10: Int? = null,
    @SerialName("european_aqi_nitrogen_dioxide")
    val europeanAqiNitrogenDioxide: Int? = null,
    @SerialName("european_aqi_ozone")
    val europeanAqiOzone: Int? = null,
    @SerialName("pm2_5")
    val pm25: Double? = null,
    val pm10: Double? = null,
    val ozone: Double? = null,
    @SerialName("nitrogen_dioxide")
    val nitrogenDioxide: Double? = null,
)

@Serializable
data class AirQualityHourlyDto(
    val time: List<Long> = emptyList(),
    @SerialName("european_aqi")
    val europeanAqi: List<Int?>? = null,
    @SerialName("pm2_5")
    val pm25: List<Double?>? = null,
    val pm10: List<Double?>? = null,
    val ozone: List<Double?>? = null,
    @SerialName("nitrogen_dioxide")
    val nitrogenDioxide: List<Double?>? = null,
)
