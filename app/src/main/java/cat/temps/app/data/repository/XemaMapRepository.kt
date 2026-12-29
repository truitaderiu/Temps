package cat.temps.app.data.repository

import cat.temps.app.data.local.dao.XemaStationDao
import cat.temps.app.data.local.entity.toDomain
import cat.temps.app.data.local.entity.toEntity
import cat.temps.app.data.remote.MeteocatXemaApi
import cat.temps.app.data.remote.XemaMapStation
import cat.temps.app.data.remote.XemaParser
import cat.temps.app.data.remote.XemaStation
import cat.temps.app.data.remote.XemaStationHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

class XemaMapRepository(
    private val xemaApi: MeteocatXemaApi,
    private val xemaStationDao: XemaStationDao,
    private val clock: () -> Long = { Instant.now().epochSecond },
) {
    private val mapMutex = Mutex()
    private val historyMutex = Mutex()

    private var cachedMapStations: List<XemaMapStation> = emptyList()
    private var cachedMapAtEpoch: Long = 0L
    private val historyCache = HashMap<String, Pair<XemaStationHistory, Long>>()

    suspend fun getLiveMapStations(forceRefresh: Boolean = false): Result<List<XemaMapStation>> =
        withContext(Dispatchers.IO) {
            val now = clock()
            mapMutex.withLock {
                if (!forceRefresh && cachedMapStations.isNotEmpty() &&
                    (now - cachedMapAtEpoch) < MAP_CACHE_TTL_SECONDS
                ) {
                    return@withLock Result.success(cachedMapStations)
                }

                try {
                    val stations = loadNormalizedStations(now)
                    if (stations.isEmpty()) {
                        return@withLock Result.failure(IllegalStateException("Cap estació XEMA disponible"))
                    }
                    val readings = xemaApi.fetchAllLatestObservations(Instant.ofEpochSecond(now))
                    val merged = XemaParser.parseAllLatestObservations(readings, stations)
                    if (merged.isEmpty() && cachedMapStations.isNotEmpty()) {
                        return@withLock Result.success(cachedMapStations)
                    }
                    cachedMapStations = merged
                    cachedMapAtEpoch = now
                    Result.success(merged)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    if (cachedMapStations.isNotEmpty()) {
                        Result.success(cachedMapStations)
                    } else {
                        Result.failure(t)
                    }
                }
            }
        }

    suspend fun getStationHistory24h(
        stationCode: String,
        forceRefresh: Boolean = false,
    ): Result<XemaStationHistory> = withContext(Dispatchers.IO) {
        val now = clock()
        historyMutex.withLock {
            val entry = historyCache[stationCode]
            if (!forceRefresh && entry != null && (now - entry.second) < HISTORY_CACHE_TTL_SECONDS) {
                return@withLock Result.success(entry.first)
            }
            try {
                val rows = xemaApi.fetchStationHistory24h(stationCode, Instant.ofEpochSecond(now))
                val history = XemaParser.parseStationHistory24h(stationCode, rows)
                historyCache[stationCode] = history to now
                Result.success(history)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (entry != null) Result.success(entry.first) else Result.failure(t)
            }
        }
    }

    private suspend fun loadNormalizedStations(nowEpoch: Long): List<XemaStation> {
        val latestCachedAt = xemaStationDao.getLatestCachedAt()
        if (latestCachedAt != null && (nowEpoch - latestCachedAt) < STATIONS_TTL_SECONDS) {
            val room = xemaStationDao.getAll().map { it.toDomain() }
            if (room.isNotEmpty()) {
                val (normalized, changed) = XemaParser.normalizeCachedStations(room)
                if (changed) {
                    xemaStationDao.replaceAll(normalized.map { it.toEntity(latestCachedAt) })
                }
                return normalized
            }
        }
        val fetched = runCatching { xemaApi.fetchActiveStations() }.getOrNull()
        if (!fetched.isNullOrEmpty()) {
            xemaStationDao.replaceAll(fetched.map { it.toEntity(nowEpoch) })
            return fetched
        }
        val stale = xemaStationDao.getAll().map { it.toDomain() }
        if (stale.isNotEmpty()) {
            val (normalized, changed) = XemaParser.normalizeCachedStations(stale)
            if (changed) {
                xemaStationDao.replaceAll(normalized.map { it.toEntity(latestCachedAt ?: nowEpoch) })
            }
            return normalized
        }
        return emptyList()
    }

    companion object {
        private const val STATIONS_TTL_SECONDS = 24L * 3600L
        private const val MAP_CACHE_TTL_SECONDS = 5L * 60L
        private const val HISTORY_CACHE_TTL_SECONDS = 10L * 60L
    }
}
