package cat.temps.app.data.repository

import cat.temps.app.data.remote.OpenMeteoMapGridApi
import cat.temps.app.data.remote.dto.OpenMeteoAqiGridPointDto
import cat.temps.app.data.remote.dto.OpenMeteoForecastGridPointDto
import cat.temps.app.domain.model.GeoBounds
import cat.temps.app.domain.model.SpatialGridData
import cat.temps.app.domain.model.WeatherMapLayer
import cat.temps.app.domain.repository.MapGridRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

/**
 * Multi-layer spatial forecast grid repository with:
 * - High-resolution `8×8` (64-point) Open-Meteo batch fetches with `timezone=GMT`.
 * - Free 3-layer batching: a single Forecast grid call populates & caches `TEMPERATURE`,
 *   `PRECIPITATION`, and `WIND` simultaneously under the zoom-adaptive quantized viewport key.
 * - Zoom-adaptive bounds quantization (~15% of current viewport span) so zooming into mountain
 *   valleys or metro areas resolves AROME ~1.5 km micro-climates while regional pans stay cached.
 * - 15-minute in-memory LRU cache keyed by `(layer, quantizedBounds)` for instant layer switching
 *   and 48h timeline scrubbing.
 */
class MapGridRepositoryImpl(
    private val mapGridApi: OpenMeteoMapGridApi,
    private val rows: Int = OpenMeteoMapGridApi.DEFAULT_ROWS,
    private val cols: Int = OpenMeteoMapGridApi.DEFAULT_COLS,
    private val clock: () -> Long = { Instant.now().epochSecond },
) : MapGridRepository {

    private val cacheMutex = Mutex()
    private val lruCache = object : LinkedHashMap<CacheKey, CacheEntry>(MAX_CACHE_ENTRIES + 4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, CacheEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    override suspend fun getSpatialGrid(
        layer: WeatherMapLayer,
        bounds: GeoBounds,
    ): Result<SpatialGridData> = withContext(Dispatchers.IO) {
        val normalizedBounds = normalizeAndQuantizeBounds(bounds)
        val cacheKey = CacheKey(layer = layer, bounds = normalizedBounds)
        val nowEpoch = clock()

        val cached = cacheMutex.withLock { lruCache[cacheKey] }
        if (cached != null && (nowEpoch - cached.fetchedAtEpochSeconds) < CACHE_TTL_SECONDS) {
            return@withContext Result.success(cached.data)
        }

        try {
            val resultGrid = when (layer) {
                WeatherMapLayer.TEMPERATURE,
                WeatherMapLayer.PRECIPITATION,
                WeatherMapLayer.WIND,
                -> {
                    val points = mapGridApi.fetchForecastGrid(
                        bounds = normalizedBounds,
                        rows = rows,
                        cols = cols,
                    )
                    val (tempGrid, precipGrid, windGrid) = transposeForecastGrid(
                        points = points,
                        bounds = normalizedBounds,
                        rows = rows,
                        cols = cols,
                    )
                    cacheMutex.withLock {
                        lruCache[CacheKey(WeatherMapLayer.TEMPERATURE, normalizedBounds)] =
                            CacheEntry(tempGrid, nowEpoch)
                        lruCache[CacheKey(WeatherMapLayer.PRECIPITATION, normalizedBounds)] =
                            CacheEntry(precipGrid, nowEpoch)
                        lruCache[CacheKey(WeatherMapLayer.WIND, normalizedBounds)] =
                            CacheEntry(windGrid, nowEpoch)
                    }
                    when (layer) {
                        WeatherMapLayer.TEMPERATURE -> tempGrid
                        WeatherMapLayer.PRECIPITATION -> precipGrid
                        WeatherMapLayer.WIND -> windGrid
                        WeatherMapLayer.AIR_QUALITY -> error("Unreachable")
                    }
                }
                WeatherMapLayer.AIR_QUALITY -> {
                    val points = mapGridApi.fetchAirQualityGrid(
                        bounds = normalizedBounds,
                        rows = rows,
                        cols = cols,
                    )
                    val aqiGrid = transposeAqiGrid(
                        points = points,
                        bounds = normalizedBounds,
                        rows = rows,
                        cols = cols,
                    )
                    cacheMutex.withLock {
                        lruCache[cacheKey] = CacheEntry(aqiGrid, nowEpoch)
                    }
                    aqiGrid
                }
            }
            Result.success(resultGrid)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (cached != null) {
                Result.success(cached.data)
            } else {
                Result.failure(t)
            }
        }
    }

    private data class CacheKey(
        val layer: WeatherMapLayer,
        val bounds: GeoBounds,
    )

    private data class CacheEntry(
        val data: SpatialGridData,
        val fetchedAtEpochSeconds: Long,
    )

    companion object {
        private const val CACHE_TTL_SECONDS = 15L * 60L
        private const val MAX_CACHE_ENTRIES = 64
        private const val ADAPTIVE_QUANTIZATION_FRACTION = 0.15
        private const val MIN_SPAN_DEG = 0.04

        // Clean discrete quantization ladder (~15% of viewport span) so small pan deltas at the
        // same zoom level snap to identical cache keys while deep zooms resolve AROME ~1.5 km detail.
        private val QUANTIZATION_STEPS_DEG = doubleArrayOf(
            0.005,
            0.01,
            0.02,
            0.05,
            0.10,
            0.25,
            0.50,
            1.00,
            2.00,
        )

        internal fun adaptiveQuantizationStep(spanDeg: Double): Double {
            val target = abs(spanDeg) * ADAPTIVE_QUANTIZATION_FRACTION
            var chosen = QUANTIZATION_STEPS_DEG.first()
            for (step in QUANTIZATION_STEPS_DEG) {
                if (step <= target) {
                    chosen = step
                } else {
                    break
                }
            }
            return chosen
        }

        internal fun normalizeAndQuantizeBounds(bounds: GeoBounds): GeoBounds {
            var minLat = minOf(bounds.minLat, bounds.maxLat).coerceIn(-85.0, 85.0)
            var maxLat = maxOf(bounds.minLat, bounds.maxLat).coerceIn(-85.0, 85.0)
            var minLon = minOf(bounds.minLon, bounds.maxLon).coerceIn(-180.0, 180.0)
            var maxLon = maxOf(bounds.minLon, bounds.maxLon).coerceIn(-180.0, 180.0)

            if (abs(maxLat - minLat) < MIN_SPAN_DEG) {
                val mid = (minLat + maxLat) / 2.0
                minLat = (mid - MIN_SPAN_DEG / 2.0).coerceAtLeast(-85.0)
                maxLat = (mid + MIN_SPAN_DEG / 2.0).coerceAtMost(85.0)
            }
            if (abs(maxLon - minLon) < MIN_SPAN_DEG) {
                val mid = (minLon + maxLon) / 2.0
                minLon = (mid - MIN_SPAN_DEG / 2.0).coerceAtLeast(-180.0)
                maxLon = (mid + MIN_SPAN_DEG / 2.0).coerceAtMost(180.0)
            }

            val latStep = adaptiveQuantizationStep(maxLat - minLat)
            val lonStep = adaptiveQuantizationStep(maxLon - minLon)

            val qMinLat = quantizeDown(minLat, latStep).coerceIn(-85.0, 85.0)
            val qMaxLat = quantizeUp(maxLat, latStep).coerceIn(-85.0, 85.0)
            val qMinLon = quantizeDown(minLon, lonStep).coerceIn(-180.0, 180.0)
            val qMaxLon = quantizeUp(maxLon, lonStep).coerceIn(-180.0, 180.0)

            return GeoBounds(
                minLat = qMinLat,
                maxLat = if (qMaxLat > qMinLat) qMaxLat else (qMinLat + latStep).coerceAtMost(85.0),
                minLon = qMinLon,
                maxLon = if (qMaxLon > qMinLon) qMaxLon else (qMinLon + lonStep).coerceAtMost(180.0),
            )
        }

        private fun quantizeDown(deg: Double, step: Double): Double {
            val snapped = floor((deg + 1e-9) / step) * step
            return round(snapped * 10_000.0) / 10_000.0
        }

        private fun quantizeUp(deg: Double, step: Double): Double {
            val snapped = ceil((deg - 1e-9) / step) * step
            return round(snapped * 10_000.0) / 10_000.0
        }

        internal fun transposeForecastGrid(
            points: List<OpenMeteoForecastGridPointDto>,
            bounds: GeoBounds,
            rows: Int,
            cols: Int,
        ): Triple<SpatialGridData, SpatialGridData, SpatialGridData> {
            val expectedCount = rows * cols
            require(points.size >= expectedCount) {
                "Expected at least $expectedCount grid points, received ${points.size}"
            }
            val timestamps = points.first().hourly?.time.orEmpty()
            val stepCount = timestamps.size

            val tempSlices = ArrayList<FloatArray>(stepCount)
            val precipSlices = ArrayList<FloatArray>(stepCount)
            val windSpeedSlices = ArrayList<FloatArray>(stepCount)
            val windDirSlices = ArrayList<FloatArray>(stepCount)

            for (t in 0 until stepCount) {
                val tempArr = FloatArray(expectedCount)
                val precipArr = FloatArray(expectedCount)
                val speedArr = FloatArray(expectedCount)
                val dirArr = FloatArray(expectedCount)

                var lastValidTemp = 0f
                for (p in 0 until expectedCount) {
                    val h = points[p].hourly
                    val rawTemp = h?.temperature2m?.getOrNull(t)
                    if (rawTemp != null) {
                        val f = rawTemp.toFloat()
                        tempArr[p] = f
                        lastValidTemp = f
                    } else {
                        tempArr[p] = lastValidTemp
                    }
                    precipArr[p] = (h?.precipitation?.getOrNull(t) ?: 0.0).coerceAtLeast(0.0).toFloat()
                    speedArr[p] = (h?.windSpeed10m?.getOrNull(t) ?: 0.0).coerceAtLeast(0.0).toFloat()
                    val dir = h?.windDirection10m?.getOrNull(t) ?: 0
                    dirArr[p] = (((dir % 360) + 360) % 360).toFloat()
                }
                tempSlices.add(tempArr)
                precipSlices.add(precipArr)
                windSpeedSlices.add(speedArr)
                windDirSlices.add(dirArr)
            }

            val tempGrid = SpatialGridData(
                layer = WeatherMapLayer.TEMPERATURE,
                bounds = bounds,
                rows = rows,
                cols = cols,
                timestampsEpochSeconds = timestamps,
                values = tempSlices,
            )
            val precipGrid = SpatialGridData(
                layer = WeatherMapLayer.PRECIPITATION,
                bounds = bounds,
                rows = rows,
                cols = cols,
                timestampsEpochSeconds = timestamps,
                values = precipSlices,
            )
            val windGrid = SpatialGridData(
                layer = WeatherMapLayer.WIND,
                bounds = bounds,
                rows = rows,
                cols = cols,
                timestampsEpochSeconds = timestamps,
                values = windSpeedSlices,
                secondaryValues = windDirSlices,
            )
            return Triple(tempGrid, precipGrid, windGrid)
        }

        internal fun transposeAqiGrid(
            points: List<OpenMeteoAqiGridPointDto>,
            bounds: GeoBounds,
            rows: Int,
            cols: Int,
        ): SpatialGridData {
            val expectedCount = rows * cols
            require(points.size >= expectedCount) {
                "Expected at least $expectedCount AQI grid points, received ${points.size}"
            }
            val timestamps = points.first().hourly?.time.orEmpty()
            val stepCount = timestamps.size

            val aqiSlices = ArrayList<FloatArray>(stepCount)
            for (t in 0 until stepCount) {
                val arr = FloatArray(expectedCount)
                for (p in 0 until expectedCount) {
                    val v = points[p].hourly?.europeanAqi?.getOrNull(t) ?: 0
                    arr[p] = v.coerceAtLeast(0).toFloat()
                }
                aqiSlices.add(arr)
            }

            return SpatialGridData(
                layer = WeatherMapLayer.AIR_QUALITY,
                bounds = bounds,
                rows = rows,
                cols = cols,
                timestampsEpochSeconds = timestamps,
                values = aqiSlices,
            )
        }
    }
}
