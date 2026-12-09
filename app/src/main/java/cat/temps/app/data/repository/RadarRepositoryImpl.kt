package cat.temps.app.data.repository

import cat.temps.app.data.remote.RainViewerApi
import cat.temps.app.domain.model.RadarFrame
import cat.temps.app.domain.model.RadarTimeline
import cat.temps.app.domain.repository.RadarRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

class RadarRepositoryImpl(
    private val rainViewerApi: RainViewerApi,
    private val clock: () -> Long = { Instant.now().epochSecond },
) : RadarRepository {

    private val cacheMutex = Mutex()
    private var cachedTimeline: RadarTimeline? = null
    private var cachedAtEpochSeconds: Long = 0L

    override suspend fun getRadarTimeline(forceRefresh: Boolean): Result<RadarTimeline> {
        val now = clock()
        if (!forceRefresh) {
            cacheMutex.withLock {
                val cached = cachedTimeline
                if (cached != null && (now - cachedAtEpochSeconds) < TIMELINE_CACHE_TTL_SECONDS) {
                    return Result.success(cached)
                }
            }
        }

        return try {
            val response = rainViewerApi.fetchWeatherMaps()
            val past = response.radar?.past.orEmpty().map { frame ->
                RadarFrame(
                    timeEpochSeconds = frame.time,
                    path = frame.path,
                    isNowcast = false,
                )
            }
            val nowcast = response.radar?.nowcast.orEmpty().map { frame ->
                RadarFrame(
                    timeEpochSeconds = frame.time,
                    path = frame.path,
                    isNowcast = true,
                )
            }
            val timeline = RadarTimeline(
                host = response.host.ifBlank { DEFAULT_HOST },
                pastFrames = past,
                nowcastFrames = nowcast,
                generatedAtEpochSeconds = if (response.generated > 0L) response.generated else now,
            )
            cacheMutex.withLock {
                cachedTimeline = timeline
                cachedAtEpochSeconds = now
            }
            Result.success(timeline)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val fallback = cacheMutex.withLock { cachedTimeline }
            if (!forceRefresh && fallback != null) {
                Result.success(fallback)
            } else {
                Result.failure(t)
            }
        }
    }

    /**
     * Builds a RainViewer tile URL adhering strictly to empirically verified constraints:
     * - Uses opaque `framePath` (NOT Unix timestamp).
     * - Enforces `size = 512` for sharp overzooming beyond max zoom.
     * - Clamps zoom `z <= 7` (RainViewer free tier returns an error PNG at `z >= 8`).
     * - Uses Universal Blue (`colorScheme = 2`) and `smooth_snow` (`1_1`).
     */
    override fun buildTileUrl(
        host: String,
        framePath: String,
        z: Int,
        x: Int,
        y: Int,
        size: Int,
        colorScheme: Int,
        smooth: Boolean,
        snow: Boolean,
    ): String {
        val cleanHost = host.ifBlank { DEFAULT_HOST }.trimEnd('/')
        val cleanPath = if (framePath.startsWith("/")) framePath else "/$framePath"
        val effectiveSize = VERIFIED_TILE_SIZE
        val clampedZ = z.coerceIn(0, MAX_RAINVIEWER_ZOOM)
        val effectiveColor = colorScheme.coerceIn(0, 8)
        val smoothFlag = if (smooth) 1 else 0
        val snowFlag = if (snow) 1 else 0
        return "$cleanHost$cleanPath/$effectiveSize/$clampedZ/$x/$y/$effectiveColor/${smoothFlag}_${snowFlag}.png"
    }

    companion object {
        const val DEFAULT_HOST = "https://tilecache.rainviewer.com"
        const val MAX_RAINVIEWER_ZOOM = 7
        const val VERIFIED_TILE_SIZE = 512
        private const val TIMELINE_CACHE_TTL_SECONDS = 5 * 60L
    }
}
