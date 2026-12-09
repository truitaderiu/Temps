package cat.temps.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "climate_normals")
data class ClimateNormalsEntity(
    @PrimaryKey
    val gridKey: String,
    val payloadJson: String,
    val fetchedAtEpochSeconds: Long,
)
