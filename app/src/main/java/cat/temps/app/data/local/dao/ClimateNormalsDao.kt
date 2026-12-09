package cat.temps.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import cat.temps.app.data.local.entity.ClimateNormalsEntity

@Dao
interface ClimateNormalsDao {
    @Query("SELECT * FROM climate_normals WHERE gridKey = :gridKey LIMIT 1")
    suspend fun getByGridKey(gridKey: String): ClimateNormalsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ClimateNormalsEntity)

    @Query("DELETE FROM climate_normals WHERE fetchedAtEpochSeconds < :olderThanEpochSeconds")
    suspend fun deleteExpired(olderThanEpochSeconds: Long)
}
