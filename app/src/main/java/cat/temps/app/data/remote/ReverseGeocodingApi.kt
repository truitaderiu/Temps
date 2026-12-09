package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.BigDataCloudReverseResponse
import cat.temps.app.data.remote.dto.NominatimAddressDto
import cat.temps.app.data.remote.dto.NominatimReverseResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.util.Locale

data class ReverseGeocodedPlace(
    val suggestedName: String,
    val region: String,
    val country: String,
    val countryCode: String = "",
    val siblingCandidateNames: List<String> = emptyList(),
)

/**
 * Multi-tier Catalan reverse geocoding client for map pin-drop inspection.
 *
 * Empirically verified in `docs/apple-weather-ios18-spec.md`:
 * 1. Primary: Nominatim OSM `zoom=16&accept-language=ca` (resolves Catalan hamlets/resorts
 *    like `Pla de l'Ermita`, `Taüll`, `Durro`, `Gósol` cleanly).
 * 2. Fallback: BigDataCloud free client API (`localityLanguage=ca`) which cleanly resolves
 *    open sea names (`mar Balear`) when Nominatim returns `{"error": "Unable to geocode"}`.
 */
class ReverseGeocodingApi(
    private val httpClient: HttpClient,
) {
    suspend fun reverseGeocodeNominatim(
        latitude: Double,
        longitude: Double,
    ): NominatimReverseResponse = httpClient.get(NOMINATIM_URL) {
        parameter("format", "jsonv2")
        parameter("lat", String.format(Locale.US, "%.5f", latitude))
        parameter("lon", String.format(Locale.US, "%.5f", longitude))
        parameter("accept-language", "ca")
        parameter("zoom", NOMINATIM_ZOOM)
    }.body()

    suspend fun reverseGeocodeBigDataCloud(
        latitude: Double,
        longitude: Double,
    ): BigDataCloudReverseResponse = httpClient.get(BIGDATACLOUD_URL) {
        parameter("latitude", String.format(Locale.US, "%.5f", latitude))
        parameter("longitude", String.format(Locale.US, "%.5f", longitude))
        parameter("localityLanguage", "ca")
    }.body()

    suspend fun reverseGeocode(
        latitude: Double,
        longitude: Double,
    ): ReverseGeocodedPlace? {
        val nominatim = runCatching { reverseGeocodeNominatim(latitude, longitude) }.getOrNull()
        extractFromNominatim(nominatim)?.let { return it }

        val bdc = runCatching { reverseGeocodeBigDataCloud(latitude, longitude) }.getOrNull()
        extractFromBigDataCloud(bdc)?.let { return it }

        return null
    }

    companion object {
        const val NOMINATIM_URL = "https://nominatim.openstreetmap.org/reverse"
        const val BIGDATACLOUD_URL = "https://api.bigdatacloud.net/data/reverse-geocode-client"
        const val NOMINATIM_ZOOM = 16

        fun extractFromNominatim(dto: NominatimReverseResponse?): ReverseGeocodedPlace? {
            if (dto == null || !dto.error.isNullOrBlank()) return null
            val addr: NominatimAddressDto = dto.address ?: return null

            // Verified heuristic from docs/apple-weather-ios18-spec.md:
            // Avoid street/square names from `dto.name`; distinguish big-city quarters vs mountain resorts.
            val isLargeUrban = !addr.city.isNullOrBlank() &&
                (!addr.suburb.isNullOrBlank() || !addr.quarter.isNullOrBlank()) &&
                addr.hamlet.isNullOrBlank() &&
                addr.village.isNullOrBlank()

            val suggestedName = when {
                isLargeUrban -> addr.city!!.trim()
                !addr.neighbourhood.isNullOrBlank() && addr.suburb.isNullOrBlank() && addr.quarter.isNullOrBlank() ->
                    addr.neighbourhood.trim()
                !addr.hamlet.isNullOrBlank() -> addr.hamlet.trim()
                !addr.village.isNullOrBlank() -> addr.village.trim()
                !addr.town.isNullOrBlank() -> addr.town.trim()
                !addr.city.isNullOrBlank() -> addr.city.trim()
                !addr.municipality.isNullOrBlank() -> addr.municipality.trim()
                !addr.county.isNullOrBlank() -> addr.county.trim()
                else -> null
            } ?: return null

            val region = listOfNotNull(
                addr.county?.trim()?.takeIf { it.isNotEmpty() },
                addr.state?.trim()?.takeIf { it.isNotEmpty() },
            ).distinct().joinToString(", ")

            val siblingCandidates = listOfNotNull(
                addr.neighbourhood?.trim(),
                addr.hamlet?.trim(),
                addr.village?.trim(),
                addr.town?.trim(),
                addr.city?.trim(),
                addr.municipality?.trim(),
            )
                .filter { it.isNotEmpty() && !it.equals(suggestedName, ignoreCase = true) }
                .distinct()

            return ReverseGeocodedPlace(
                suggestedName = suggestedName,
                region = region,
                country = addr.country?.trim().orEmpty(),
                countryCode = addr.countryCode?.trim()?.uppercase(Locale.US).orEmpty(),
                siblingCandidateNames = siblingCandidates,
            )
        }

        fun extractFromBigDataCloud(dto: BigDataCloudReverseResponse?): ReverseGeocodedPlace? {
            if (dto == null) return null
            val name = dto.city?.trim()?.takeIf { it.isNotEmpty() }
                ?: dto.locality?.trim()?.takeIf { it.isNotEmpty() }
                ?: dto.principalSubdivision?.trim()?.takeIf { it.isNotEmpty() }
                ?: return null

            val siblings = listOfNotNull(
                dto.locality?.trim()?.takeIf { it.isNotEmpty() },
                dto.city?.trim()?.takeIf { it.isNotEmpty() },
            ).filter { !it.equals(name, ignoreCase = true) }.distinct()

            return ReverseGeocodedPlace(
                suggestedName = name,
                region = dto.principalSubdivision?.trim().orEmpty(),
                country = dto.countryName?.trim().orEmpty(),
                countryCode = dto.countryCode?.trim()?.uppercase(Locale.US).orEmpty(),
                siblingCandidateNames = siblings,
            )
        }
    }
}
