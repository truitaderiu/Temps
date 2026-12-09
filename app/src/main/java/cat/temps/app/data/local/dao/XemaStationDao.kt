package cat.temps.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import cat.temps.app.data.local.entity.XemaStationEntity

@Dao
interface XemaStationDao {
    @Query("SELECT * FROM xema_stations")
    suspend fun getAll(): List<XemaStationEntity>

    @Query("SELECT MAX(cachedAtEpochSeconds) FROM xema_stations")
    suspend fun getLatestCachedAt(): Long?

    @Query("DELETE FROM xema_stations")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(stations: List<XemaStationEntity>)

    @Transaction
    suspend fun replaceAll(stations: List<XemaStationEntity>) {
        clearAll()
        if (stations.isNotEmpty()) {
            insertAll(stations)
        }
    }
}
