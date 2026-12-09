package cat.temps.app.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class RainViewerResponse(
    val version: String? = null,
    val generated: Long = 0L,
    val host: String = "",
    val radar: RainViewerRadarDto? = null,
)

@Serializable
data class RainViewerRadarDto(
    val past: List<RainViewerFrameDto> = emptyList(),
    val nowcast: List<RainViewerFrameDto> = emptyList(),
)

@Serializable
data class RainViewerFrameDto(
    val time: Long,
    val path: String,
)
