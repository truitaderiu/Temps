package cat.temps.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class WeatherMapLayer {
    PRECIPITATION,
    TEMPERATURE,
    WIND,
    AIR_QUALITY,
}

@Serializable
data class GeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
)

/**
 * 2D gridded forecast surface for interactive map overlays.
 *
 * Each [FloatArray] in [values] (and optional [secondaryValues]) has length `rows * cols`,
 * stored in row-major order from **north to south** (row 0 = [GeoBounds.maxLat],
 * row `rows - 1` = [GeoBounds.minLat]) and **west to east** (col 0 = [GeoBounds.minLon],
 * col `cols - 1` = [GeoBounds.maxLon]).
 *
 * For [WeatherMapLayer.WIND]:
 * - [values] = 10m wind speed (km/h)
 * - [secondaryValues] = 10m wind direction (degrees 0..360)
 */
@Serializable
data class SpatialGridData(
    val layer: WeatherMapLayer,
    val bounds: GeoBounds,
    val rows: Int,
    val cols: Int,
    val timestampsEpochSeconds: List<Long>,
    val values: List<FloatArray>,
    val secondaryValues: List<FloatArray>? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SpatialGridData) return false
        if (layer != other.layer || bounds != other.bounds || rows != other.rows || cols != other.cols) return false
        if (timestampsEpochSeconds != other.timestampsEpochSeconds) return false
        if (values.size != other.values.size) return false
        for (i in values.indices) {
            if (!values[i].contentEquals(other.values[i])) return false
        }
        if ((secondaryValues == null) != (other.secondaryValues == null)) return false
        if (secondaryValues != null && other.secondaryValues != null) {
            if (secondaryValues.size != other.secondaryValues.size) return false
            for (i in secondaryValues.indices) {
                if (!secondaryValues[i].contentEquals(other.secondaryValues[i])) return false
            }
        }
        return true
    }

    override fun hashCode(): Int {
        var result = layer.hashCode()
        result = 31 * result + bounds.hashCode()
        result = 31 * result + rows
        result = 31 * result + cols
        result = 31 * result + timestampsEpochSeconds.hashCode()
        result = 31 * result + values.fold(1) { acc, arr -> 31 * acc + arr.contentHashCode() }
        result = 31 * result + (secondaryValues?.fold(1) { acc, arr -> 31 * acc + arr.contentHashCode() } ?: 0)
        return result
    }
}
