package cat.temps.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NominatimReverseResponse(
    val error: String? = null,
    val name: String? = null,
    @SerialName("display_name")
    val displayName: String? = null,
    val address: NominatimAddressDto? = null,
)

@Serializable
data class NominatimAddressDto(
    val neighbourhood: String? = null,
    val suburb: String? = null,
    val quarter: String? = null,
    val hamlet: String? = null,
    val village: String? = null,
    val town: String? = null,
    val city: String? = null,
    val municipality: String? = null,
    val county: String? = null,
    val state: String? = null,
    val country: String? = null,
    @SerialName("country_code")
    val countryCode: String? = null,
)

@Serializable
data class BigDataCloudReverseResponse(
    val city: String? = null,
    val locality: String? = null,
    val principalSubdivision: String? = null,
    val countryName: String? = null,
    val countryCode: String? = null,
)
