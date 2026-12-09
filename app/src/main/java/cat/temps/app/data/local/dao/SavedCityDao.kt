package cat.temps.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import cat.temps.app.data.local.entity.SavedCityEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedCityDao {
    @Query("SELECT * FROM saved_cities ORDER BY isCurrentLocation DESC, sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<SavedCityEntity>>

    @Query("SELECT * FROM saved_cities ORDER BY isCurrentLocation DESC, sortOrder ASC, name ASC")
    suspend fun getAll(): List<SavedCityEntity>

    @Query("SELECT * FROM saved_cities WHERE id = :cityId LIMIT 1")
    suspend fun getById(cityId: String): SavedCityEntity?

    @Query("SELECT COUNT(*) FROM saved_cities")
    suspend fun count(): Int

    @Query("SELECT MAX(sortOrder) FROM saved_cities WHERE isCurrentLocation = 0")
    suspend fun maxRegularSortOrder(): Int?

    @Upsert
    suspend fun upsert(city: SavedCityEntity)

    @Query("DELETE FROM saved_cities WHERE id = :cityId")
    suspend fun deleteById(cityId: String)

    @Query("UPDATE saved_cities SET sortOrder = :sortOrder WHERE id = :cityId AND isCurrentLocation = 0")
    suspend fun updateSortOrder(cityId: String, sortOrder: Int)

    @Transaction
    suspend fun reorderCities(orderedCityIds: List<String>) {
        var order = 0
        for (cityId in orderedCityIds) {
            val existing = getById(cityId) ?: continue
            if (!existing.isCurrentLocation) {
                updateSortOrder(cityId = cityId, sortOrder = order)
                order++
            }
        }
    }
}
