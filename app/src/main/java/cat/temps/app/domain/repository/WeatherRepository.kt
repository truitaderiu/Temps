package cat.temps.app.domain.repository

import cat.temps.app.domain.model.CitySearchResult
import cat.temps.app.domain.model.PinLocationInspection
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherBundle
import kotlinx.coroutines.flow.Flow

interface WeatherRepository {
    fun observeSavedCities(): Flow<List<SavedCity>>
    fun observeWeather(cityId: String): Flow<WeatherBundle?>
    suspend fun getWeather(city: SavedCity, forceRefresh: Boolean = false): Result<WeatherBundle>
    suspend fun refreshAllSavedCities(): Result<Unit>
    suspend fun searchCities(query: String): Result<List<CitySearchResult>>
    suspend fun saveCity(city: SavedCity)
    suspend fun deleteCity(cityId: String)
    suspend fun reorderCities(orderedCityIds: List<String>)
    suspend fun upsertCurrentLocationCity(latitude: Double, longitude: Double): Result<SavedCity>
    suspend fun inspectMapPin(latitude: Double, longitude: Double): Result<PinLocationInspection>
}
