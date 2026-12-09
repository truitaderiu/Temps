package cat.temps.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class WeatherModelSource {
    AROME_HD,
    ECMWF_IFS,
    ICON_EU,
    XEMA,
}

@Serializable
enum class ForecastConfidence {
    HIGH,
    MEDIUM,
    LOW,
}

@Serializable
enum class PressureTrend {
    RISING,
    STEADY,
    FALLING,
}

@Serializable
enum class WindUnit {
    KMH,
    MS,
    KT;

    fun convertFromKmh(kmh: Double): Double = when (this) {
        KMH -> kmh
        MS -> kmh / 3.6
        KT -> kmh / 1.852
    }
}

@Serializable
data class GeoCoordinates(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
)

@Serializable
data class UserSettings(
    val windUnit: WindUnit = WindUnit.KMH,
    val xemaOverrideEnabled: Boolean = true,
)

@Serializable
data class SavedCity(
    val id: String,
    val name: String,
    val region: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
    val isCurrentLocation: Boolean = false,
    val sortOrder: Int = 0,
)

@Serializable
data class CitySearchResult(
    val id: String,
    val name: String,
    val admin1: String?,
    val country: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
) {
    fun toSavedCity(sortOrder: Int = 0): SavedCity = SavedCity(
        id = id,
        name = name,
        region = admin1.orEmpty(),
        country = country,
        latitude = latitude,
        longitude = longitude,
        timezone = timezone,
        isCurrentLocation = false,
        sortOrder = sortOrder,
    )
}
