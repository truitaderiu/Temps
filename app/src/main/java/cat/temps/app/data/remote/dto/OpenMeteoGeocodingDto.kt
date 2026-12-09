package cat.temps.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Open-Meteo Geocoding API response.
 * CRITICAL: `results` is completely omitted by the API on 0 matches or 1-char queries,
 * so it MUST default to `emptyList()`.
 */
@Serializable
data class OpenMeteoGeocodingResponse(
    val results: List<GeocodingResultDto> = emptyList(),
)

@Serializable
data class GeocodingResultDto(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val elevation: Double? = null,
    @SerialName("feature_code")
    val featureCode: String? = null,
    @SerialName("country_code")
    val countryCode: String? = null,
    val timezone: String? = null,
    val population: Long? = null,
    val country: String? = null,
    val admin1: String? = null,
    val admin2: String? = null,
    val admin3: String? = null,
)
