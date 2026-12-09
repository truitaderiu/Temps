package cat.temps.app.domain.repository

import cat.temps.app.domain.model.GeoCoordinates

interface LocationProvider {
    fun hasLocationPermission(): Boolean
    suspend fun getCurrentCoordinates(): Result<GeoCoordinates>
}
