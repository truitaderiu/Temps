package cat.temps.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class PinLocationInspection(
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Int?,
    val currentTemp: Double?,
    val weatherCode: Int?,
    val isDay: Boolean,
    val suggestedName: String,
    val region: String,
    val country: String,
    val timezone: String,
    val nearbySuggestions: List<CitySearchResult>,
)
