package cat.temps.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import cat.temps.app.data.remote.XemaStation

@Entity(tableName = "xema_stations")
data class XemaStationEntity(
    @PrimaryKey
    val code: String,
    val name: String,
    val municipality: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Int,
    val cachedAtEpochSeconds: Long,
)

fun XemaStationEntity.toDomain(): XemaStation = XemaStation(
    code = code,
    name = name,
    municipality = municipality,
    latitude = latitude,
    longitude = longitude,
    altitudeMeters = altitudeMeters,
)

fun XemaStation.toEntity(cachedAtEpochSeconds: Long): XemaStationEntity = XemaStationEntity(
    code = code,
    name = name,
    municipality = municipality,
    latitude = latitude,
    longitude = longitude,
    altitudeMeters = altitudeMeters,
    cachedAtEpochSeconds = cachedAtEpochSeconds,
)
