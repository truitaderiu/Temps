package cat.temps.app.domain.repository

import cat.temps.app.domain.model.RadarTimeline

interface RadarRepository {
    suspend fun getRadarTimeline(forceRefresh: Boolean = false): Result<RadarTimeline>

    fun buildTileUrl(
        host: String,
        framePath: String,
        z: Int,
        x: Int,
        y: Int,
        size: Int = 256,
        colorScheme: Int = 2,
        smooth: Boolean = true,
        snow: Boolean = true,
    ): String
}
