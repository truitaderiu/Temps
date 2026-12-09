package cat.temps.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "weather_cache")
data class WeatherCacheEntity(
    @PrimaryKey
    val cityId: String,
    val bundleJson: String,
    val fetchedAtEpochSeconds: Long,
)
