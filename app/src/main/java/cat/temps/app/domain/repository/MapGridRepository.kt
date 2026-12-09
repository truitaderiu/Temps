package cat.temps.app.domain.repository

import cat.temps.app.domain.model.GeoBounds
import cat.temps.app.domain.model.SpatialGridData
import cat.temps.app.domain.model.WeatherMapLayer

interface MapGridRepository {
    suspend fun getSpatialGrid(
        layer: WeatherMapLayer,
        bounds: GeoBounds,
    ): Result<SpatialGridData>
}
