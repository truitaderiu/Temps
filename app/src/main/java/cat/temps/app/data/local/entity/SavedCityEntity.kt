package cat.temps.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import cat.temps.app.domain.model.SavedCity

@Entity(tableName = "saved_cities")
data class SavedCityEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val region: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
    val isCurrentLocation: Boolean,
    val sortOrder: Int,
)

fun SavedCityEntity.toDomain(): SavedCity = SavedCity(
    id = id,
    name = name,
    region = region,
    country = country,
    latitude = latitude,
    longitude = longitude,
    timezone = timezone,
    isCurrentLocation = isCurrentLocation,
    sortOrder = sortOrder,
)

fun SavedCity.toEntity(): SavedCityEntity = SavedCityEntity(
    id = id,
    name = name,
    region = region,
    country = country,
    latitude = latitude,
    longitude = longitude,
    timezone = timezone,
    isCurrentLocation = isCurrentLocation,
    sortOrder = sortOrder,
)
