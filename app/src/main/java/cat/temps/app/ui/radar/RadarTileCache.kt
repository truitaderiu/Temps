package cat.temps.app.ui.radar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * High-resolution basemap styles for the V3 Apple Weather-grade dark map engine (`z = 3..17`).
 */
enum class BasemapStyle {
    /** Esri World Imagery graded into Apple Weather's lush dark slate-indigo atmospheric relief. */
    DARK_SATELLITE,

    /** Esri World Topo Map subtly dark-muted so Pyrenees contours, peaks & ski resorts pop cleanly. */
    TOPOGRAPHIC,
}

/**
 * GPU [ColorFilter.colorMatrix] styling shared across [MiniRadarPreview], [InteractiveRadarSheet],
 * and [MapLocationPickerSheet] so base imagery keeps weather overlays and white labels crisp.
 */
internal object BasemapColorFilters {
    // Desaturated ~55% (sat = 0.45), smoothly darkened with cool deep-navy shadows so Pyrenees
    // ridges, valleys, and coastlines pop crisply behind weather layers and white place labels.
    val darkSatellite: ColorFilter = buildAtmosphericColorMatrix(
        saturation = 0.45f,
        scaleR = 0.44f,
        scaleG = 0.50f,
        scaleB = 0.62f,
        offsetR = 4f,
        offsetG = 9f,
        offsetB = 18f,
    )

    // Subtly darkened & cool-muted topographic grading so contour lines, peaks, Boí Taüll slopes,
    // and mountain valleys stay crystal clear without blinding glare in a dark-glass UI.
    val topographic: ColorFilter = buildAtmosphericColorMatrix(
        saturation = 0.58f,
        scaleR = 0.46f,
        scaleG = 0.51f,
        scaleB = 0.58f,
        offsetR = -6f,
        offsetG = -2f,
        offsetB = 6f,
    )

    fun forStyle(style: BasemapStyle): ColorFilter = when (style) {
        BasemapStyle.DARK_SATELLITE -> darkSatellite
        BasemapStyle.TOPOGRAPHIC -> topographic
    }

    private fun buildAtmosphericColorMatrix(
        saturation: Float,
        scaleR: Float,
        scaleG: Float,
        scaleB: Float,
        offsetR: Float,
        offsetG: Float,
        offsetB: Float,
    ): ColorFilter {
        val invSat = 1f - saturation
        val lr = 0.2126f * invSat
        val lg = 0.7152f * invSat
        val lb = 0.0722f * invSat
        return ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    (lr + saturation) * scaleR, lg * scaleR, lb * scaleR, 0f, offsetR,
                    lr * scaleG, (lg + saturation) * scaleG, lb * scaleG, 0f, offsetG,
                    lr * scaleB, lg * scaleB, (lb + saturation) * scaleB, 0f, offsetB,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
}

/**
 * Resolved tile bitmap plus source sub-rectangle (either full tile when exact zoom is loaded,
 * or cropped ancestor quadrant when smoothly falling back while high-zoom tiles fetch).
 */
internal data class ResolvedTile(
    val image: ImageBitmap,
    val srcOffset: IntOffset,
    val srcSize: IntSize,
    val isExact: Boolean,
)

/**
 * Multi-tier (isolated RAM LRU caches + TTL disk cache) high-resolution raster tile loader for the
 * native Compose radar, multi-layer forecast map, and pin-drop location picker (`z = 3..17`).
 *
 * Verified tile endpoints (all HTTP 200 up to `z = 17`, NOTE Esri uses `/{z}/{y}/{x}` order!):
 * - **Esri World Imagery**: `World_Imagery/MapServer/tile/{z}/{y}/{x}` (`DARK_SATELLITE`)
 * - **Esri World Topo Map**: `World_Topo_Map/MapServer/tile/{z}/{y}/{x}` (`TOPOGRAPHIC`)
 * - **Esri World Boundaries and Places**: `Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}`
 *   (drawn ALWAYS ABOVE weather overlays for crisp white borders & town/mountain labels!)
 * - **RainViewer Precipitation Tiles**: `{host}{frame.path}/512/{clampedZ}/{x}/{y}/2/1_1.png`
 *   (hard-clamped to `z <= 7`; full `512×512` `z=7` parent [Bitmap] is also cached directly for
 *   native AGSL bicubic overzoom smoothing when `z > 7`).
 *
 * Isolation guarantee: `satelliteBaseCache`, `topoBaseCache`, `boundariesRefCache`, and
 * `radarMemoryCache` live in completely separate [LruCache] instances so switching basemap styles
 * or scrubbing/playing radar frames NEVER evicts basemap tiles.
 */
class RadarTileCache(context: Context) {

    private val appContext: Context = context.applicationContext
    private val cacheRoot: File = File(appContext.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(10, 2, TimeUnit.MINUTES))
        .build()

    private val networkPermits = Semaphore(MAX_CONCURRENT_REQUESTS)
    private val maintenanceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastPruneMillis = AtomicLong(0L)

    // Dedicated in-memory LRU cache for Esri World Imagery satellite tiles (20 MB ~= 80 tiles).
    private val satelliteBaseCache: LruCache<String, ImageBitmap> = createImageBitmapLruCache(20 * 1024)

    // Dedicated in-memory LRU cache for Esri World Topo Map tiles (16 MB ~= 64 tiles).
    private val topoBaseCache: LruCache<String, ImageBitmap> = createImageBitmapLruCache(16 * 1024)

    // Dedicated in-memory LRU cache for Esri World Boundaries and Places label tiles (12 MB ~= 48 tiles).
    private val boundariesRefCache: LruCache<String, ImageBitmap> = createImageBitmapLruCache(12 * 1024)

    // Dedicated in-memory LRU cache for RainViewer radar overlay tiles (24 MB ~= 96 tiles).
    private val radarMemoryCache: LruCache<String, ImageBitmap> = createImageBitmapLruCache(24 * 1024)

    // Dedicated in-memory LRU cache of full 512×512 z=7 RainViewer parent Bitmaps used for
    // AGSL bicubic overzoom smoothing & sub-tile cropping when z > 7.
    private val rawRadarParentCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(14 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    // Coalesces simultaneous requests for the exact same (tileKey, sampleSize) pair
    private val inFlightRawRequests = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()

    fun baseTileKey(style: BasemapStyle, z: Int, x: Int, y: Int): String = when (style) {
        BasemapStyle.DARK_SATELLITE -> "esri_sat_${z}_${y}_${x}"
        BasemapStyle.TOPOGRAPHIC -> "esri_topo_${z}_${y}_${x}"
    }

    fun referenceTileKey(z: Int, x: Int, y: Int): String = "esri_bnp_${z}_${y}_${x}"

    fun radarTileKey(framePath: String, z: Int, x: Int, y: Int): String {
        val sanitizedPath = sanitizePathForKey(framePath)
        return "rv_${sanitizedPath}_${z}_${x}_${y}"
    }

    fun peekBaseTile(style: BasemapStyle, z: Int, x: Int, y: Int): ImageBitmap? =
        cacheForStyle(style).get(baseTileKey(style, z, x, y))

    /**
     * Looks up exact `(z, x, y)` basemap tile in RAM; if still fetching (e.g. while rapidly
     * zooming into `z = 16/17`), cleanly walks up ancestor zoom levels (`1..maxLevelsUp`) and
     * computes the exact sub-rectangle to draw without blank flashes.
     */
    internal fun peekBaseTileWithFallback(
        style: BasemapStyle,
        z: Int,
        x: Int,
        y: Int,
        maxLevelsUp: Int = 4,
    ): ResolvedTile? {
        val cache = cacheForStyle(style)
        cache.get(baseTileKey(style, z, x, y))?.let { exact ->
            return ResolvedTile(
                image = exact,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(exact.width, exact.height),
                isExact = true,
            )
        }
        return findAncestorTile(z = z, x = x, y = y, maxLevelsUp = maxLevelsUp) { pz, px, py ->
            cache.get(baseTileKey(style, pz, px, py))
        }
    }

    fun peekReferenceTile(z: Int, x: Int, y: Int): ImageBitmap? =
        boundariesRefCache.get(referenceTileKey(z, x, y))

    internal fun peekReferenceTileWithFallback(
        z: Int,
        x: Int,
        y: Int,
        maxLevelsUp: Int = 3,
    ): ResolvedTile? {
        boundariesRefCache.get(referenceTileKey(z, x, y))?.let { exact ->
            return ResolvedTile(
                image = exact,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(exact.width, exact.height),
                isExact = true,
            )
        }
        return findAncestorTile(z = z, x = x, y = y, maxLevelsUp = maxLevelsUp) { pz, px, py ->
            boundariesRefCache.get(referenceTileKey(pz, px, py))
        }
    }

    fun peekRadarTile(framePath: String, z: Int, x: Int, y: Int): ImageBitmap? =
        radarMemoryCache.get(radarTileKey(framePath, z, x, y))

    /**
     * Returns the cached full `512×512` `z = 7` RainViewer parent [Bitmap] if loaded in RAM,
     * used by the native AGSL bicubic smoothing shader when overzoomed past `z = 7`.
     */
    fun peekRadarParentBitmap(framePath: String, parentX: Int, parentY: Int): Bitmap? {
        val key = radarTileKey(framePath, RadarProjection.MAX_RADAR_TILE_ZOOM, parentX, parentY)
        return rawRadarParentCache.get(key)?.takeUnless { it.isRecycled }
    }

    /**
     * Loads and caches the full `512×512` `z = 7` RainViewer parent [Bitmap] for AGSL bicubic
     * overzoom rendering (`z > 7`).
     */
    suspend fun getRadarParentBitmap(
        host: String,
        framePath: String,
        parentX: Int,
        parentY: Int,
    ): Bitmap? {
        if (host.isBlank() || framePath.isBlank()) return null
        val z = RadarProjection.MAX_RADAR_TILE_ZOOM
        if (!RadarProjection.isValidTileY(parentY, z)) return null
        val wrappedX = RadarProjection.wrapTileX(parentX, z)
        val parentKey = radarTileKey(framePath, z, wrappedX, parentY)
        rawRadarParentCache.get(parentKey)?.takeUnless { it.isRecycled }?.let { return it }

        val tileUrl = buildRainViewerTileUrl(
            host = host,
            framePath = framePath,
            z = z,
            x = wrappedX,
            y = parentY,
        )
        return fetchOrLoadBitmap(
            diskSubDir = "rv",
            cacheKey = parentKey,
            url = tileUrl,
            ttlMillis = RADAR_TTL_MILLIS,
            sampleSize = 1,
            storeInRawRadarCache = true,
        )
    }

    suspend fun getBaseTile(
        style: BasemapStyle,
        z: Int,
        x: Int,
        y: Int,
    ): ImageBitmap? {
        if (z < 0 || z > RadarProjection.MAX_BASEMAP_TILE_ZOOM) return null
        if (!RadarProjection.isValidTileY(y, z)) return null
        val wrappedX = RadarProjection.wrapTileX(x, z)
        val key = baseTileKey(style, z, wrappedX, y)
        val cache = cacheForStyle(style)
        cache.get(key)?.let { return it }

        val url = when (style) {
            BasemapStyle.DARK_SATELLITE -> buildEsriSatelliteUrl(z = z, x = wrappedX, y = y)
            BasemapStyle.TOPOGRAPHIC -> buildEsriTopoUrl(z = z, x = wrappedX, y = y)
        }
        val diskSubDir = when (style) {
            BasemapStyle.DARK_SATELLITE -> "esri_sat"
            BasemapStyle.TOPOGRAPHIC -> "esri_topo"
        }

        val bitmap = fetchOrLoadBitmap(
            diskSubDir = diskSubDir,
            cacheKey = key,
            url = url,
            ttlMillis = BASEMAP_TTL_MILLIS,
            sampleSize = 1,
            storeInRawRadarCache = false,
        ) ?: return null

        val imageBitmap = bitmap.asImageBitmap()
        cache.put(key, imageBitmap)
        return imageBitmap
    }

    suspend fun getReferenceTile(z: Int, x: Int, y: Int): ImageBitmap? {
        if (z < 0 || z > RadarProjection.MAX_BASEMAP_TILE_ZOOM) return null
        if (!RadarProjection.isValidTileY(y, z)) return null
        val wrappedX = RadarProjection.wrapTileX(x, z)
        val key = referenceTileKey(z, wrappedX, y)
        boundariesRefCache.get(key)?.let { return it }

        val url = buildEsriBoundariesReferenceUrl(z = z, x = wrappedX, y = y)
        val bitmap = fetchOrLoadBitmap(
            diskSubDir = "esri_bnp",
            cacheKey = key,
            url = url,
            ttlMillis = BASEMAP_TTL_MILLIS,
            sampleSize = 1,
            storeInRawRadarCache = false,
        ) ?: return null

        val imageBitmap = bitmap.asImageBitmap()
        boundariesRefCache.put(key, imageBitmap)
        return imageBitmap
    }

    /**
     * Loads a RainViewer precipitation tile for `(framePath, z, x, y)`.
     *
     * RainViewer's public API enforces a hard maximum zoom of 7 (`z >= 8` returns a
     * `"Zoom Level Not Supported"` error PNG):
     * - When `z <= 7` (`deltaZ == 0`), decodes the full `512×512` PNG at full resolution when
     *   in `rawRadarParentCache` or `sampleSize = 1` for crisp high-DPI radar display.
     * - When `z > 7` (`deltaZ > 0`), loads the full `512×512` parent tile at `z = 7` into
     *   [rawRadarParentCache] (consumed directly by the AGSL bicubic shader) and optionally crops
     *   a sub-tile fallback.
     */
    suspend fun getRadarTile(
        host: String,
        framePath: String,
        z: Int,
        x: Int,
        y: Int,
    ): ImageBitmap? {
        if (host.isBlank() || framePath.isBlank()) return null
        if (!RadarProjection.isValidTileY(y, z)) return null
        val wrappedX = RadarProjection.wrapTileX(x, z)
        val childKey = radarTileKey(framePath, z, wrappedX, y)
        radarMemoryCache.get(childKey)?.let { return it }

        val clampedZ = z.coerceAtMost(RadarProjection.MAX_RADAR_TILE_ZOOM)
        val deltaZ = (z - clampedZ).coerceAtLeast(0)
        val parentX = wrappedX shr deltaZ
        val parentY = y shr deltaZ
        val parentKey = radarTileKey(framePath, clampedZ, parentX, parentY)
        val tileUrl = buildRainViewerTileUrl(
            host = host,
            framePath = framePath,
            z = clampedZ,
            x = parentX,
            y = parentY,
        )

        val resolvedImageBitmap = if (deltaZ == 0) {
            val cachedFullParent = rawRadarParentCache.get(parentKey)
            val displayBitmap = if (cachedFullParent != null && !cachedFullParent.isRecycled) {
                cachedFullParent
            } else {
                // Keep crisp 512×512 at z=7 so overzoom and high-DPI displays never blur prematurely
                val sampleSize = if (clampedZ == RadarProjection.MAX_RADAR_TILE_ZOOM) 1 else 2
                fetchOrLoadBitmap(
                    diskSubDir = "rv",
                    cacheKey = parentKey,
                    url = tileUrl,
                    ttlMillis = RADAR_TTL_MILLIS,
                    sampleSize = sampleSize,
                    storeInRawRadarCache = sampleSize == 1,
                )
            }
            displayBitmap?.asImageBitmap()
        } else {
            val parentBitmap = getRadarParentBitmap(
                host = host,
                framePath = framePath,
                parentX = parentX,
                parentY = parentY,
            ) ?: return null

            withContext(Dispatchers.Default) {
                cropSubTile(
                    parentBitmap = parentBitmap,
                    childX = wrappedX,
                    childY = y,
                    parentX = parentX,
                    parentY = parentY,
                    deltaZ = deltaZ,
                )?.asImageBitmap()
            }
        } ?: return null

        radarMemoryCache.put(childKey, resolvedImageBitmap)
        return resolvedImageBitmap
    }

    /**
     * Silently warms the cache for a radar frame's visible tiles so timeline playback
     * transitions smoothly without flicker (deduplicating `z = 7` parent tiles when `z > 7`).
     */
    suspend fun preloadRadarFrame(
        host: String,
        framePath: String,
        tiles: List<TileSlot>,
    ) {
        if (host.isBlank() || framePath.isBlank() || tiles.isEmpty()) return
        val firstZ = tiles.first().z
        if (firstZ > RadarProjection.MAX_RADAR_TILE_ZOOM) {
            val deltaZ = firstZ - RadarProjection.MAX_RADAR_TILE_ZOOM
            val seenParents = HashSet<Long>(8)
            for (slot in tiles) {
                val px = slot.x shr deltaZ
                val py = slot.y shr deltaZ
                val packed = (px.toLong() shl 32) or (py.toLong() and 0xFFFF_FFFFL)
                if (seenParents.add(packed) && peekRadarParentBitmap(framePath, px, py) == null) {
                    runCatching {
                        getRadarParentBitmap(host, framePath, px, py)
                    }
                }
            }
            return
        }

        for (slot in tiles) {
            if (peekRadarTile(framePath, slot.z, slot.x, slot.y) == null) {
                runCatching {
                    getRadarTile(host, framePath, slot.z, slot.x, slot.y)
                }
            }
        }
    }

    private fun cacheForStyle(style: BasemapStyle): LruCache<String, ImageBitmap> = when (style) {
        BasemapStyle.DARK_SATELLITE -> satelliteBaseCache
        BasemapStyle.TOPOGRAPHIC -> topoBaseCache
    }

    private inline fun findAncestorTile(
        z: Int,
        x: Int,
        y: Int,
        maxLevelsUp: Int,
        lookup: (pz: Int, px: Int, py: Int) -> ImageBitmap?,
    ): ResolvedTile? {
        val minZ = 3
        for (delta in 1..maxLevelsUp) {
            val pz = z - delta
            if (pz < minZ) break
            val px = x shr delta
            val py = y shr delta
            val parent = lookup(pz, px, py) ?: continue

            val divisions = 1 shl delta
            val subX = x - (px shl delta)
            val subY = y - (py shl delta)
            val srcW = (parent.width / divisions).coerceAtLeast(1)
            val srcH = (parent.height / divisions).coerceAtLeast(1)
            val srcX = ((subX * parent.width) / divisions).coerceIn(0, (parent.width - srcW).coerceAtLeast(0))
            val srcY = ((subY * parent.height) / divisions).coerceIn(0, (parent.height - srcH).coerceAtLeast(0))
            return ResolvedTile(
                image = parent,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                isExact = false,
            )
        }
        return null
    }

    private suspend fun fetchOrLoadBitmap(
        diskSubDir: String,
        cacheKey: String,
        url: String,
        ttlMillis: Long,
        sampleSize: Int,
        storeInRawRadarCache: Boolean,
    ): Bitmap? {
        if (storeInRawRadarCache && sampleSize == 1) {
            rawRadarParentCache.get(cacheKey)?.takeUnless { it.isRecycled }?.let { return it }
        }

        val inFlightKey = "${cacheKey}_s${sampleSize}"
        val existing = inFlightRawRequests[inFlightKey]
        if (existing != null) {
            return existing.await()
        }

        val deferred = CompletableDeferred<Bitmap?>()
        val raced = inFlightRawRequests.putIfAbsent(inFlightKey, deferred)
        if (raced != null) {
            return raced.await()
        }

        // Run in cache-owned IO scope so cancelling one UI frame doesn't abort sibling tile waiters
        maintenanceScope.launch {
            try {
                val diskFile = diskFileFor(diskSubDir, cacheKey)
                val now = System.currentTimeMillis()
                var bitmap: Bitmap? = null

                if (diskFile.exists() && (now - diskFile.lastModified()) <= ttlMillis) {
                    val decoded = decodeFileSampled(diskFile, sampleSize)
                    if (decoded != null) {
                        runCatching { diskFile.setLastModified(now) }
                        bitmap = decoded
                    } else {
                        runCatching { diskFile.delete() }
                    }
                }

                if (bitmap == null) {
                    val bytes = downloadBytes(url)
                    if (bytes != null) {
                        val decoded = decodeBytesSampled(bytes, sampleSize)
                        if (decoded != null) {
                            bitmap = decoded
                            runCatching {
                                diskFile.parentFile?.mkdirs()
                                val tmpFile = File(diskFile.parentFile, "${diskFile.name}.${sampleSize}.tmp")
                                tmpFile.writeBytes(bytes)
                                if (!tmpFile.renameTo(diskFile)) {
                                    diskFile.writeBytes(bytes)
                                    tmpFile.delete()
                                }
                            }
                            scheduleDiskPruneIfNeeded()
                        }
                    }
                }

                if (bitmap != null && storeInRawRadarCache && sampleSize == 1) {
                    rawRadarParentCache.put(cacheKey, bitmap)
                }
                deferred.complete(bitmap)
            } catch (_: Throwable) {
                deferred.complete(null)
            } finally {
                inFlightRawRequests.remove(inFlightKey, deferred)
            }
        }

        return deferred.await()
    }

    private fun decodeFileSampled(file: File, sampleSize: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize.coerceAtLeast(1)
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()

    private fun decodeBytesSampled(bytes: ByteArray, sampleSize: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize.coerceAtLeast(1)
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    private suspend fun downloadBytes(url: String): ByteArray? = networkPermits.withPermit {
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    val bytes = body.bytes()
                    if (bytes.isEmpty()) null else bytes
                }
            }.getOrNull()
        }
    }

    private fun cropSubTile(
        parentBitmap: Bitmap,
        childX: Int,
        childY: Int,
        parentX: Int,
        parentY: Int,
        deltaZ: Int,
    ): Bitmap? {
        if (parentBitmap.isRecycled) return null
        val subDivisions = 1 shl deltaZ
        val subX = (childX - (parentX shl deltaZ)).coerceIn(0, subDivisions - 1)
        val subY = (childY - (parentY shl deltaZ)).coerceIn(0, subDivisions - 1)

        val tileW = parentBitmap.width
        val tileH = parentBitmap.height
        val cropW = (tileW / subDivisions).coerceAtLeast(1)
        val cropH = (tileH / subDivisions).coerceAtLeast(1)
        val cropX = ((subX * tileW) / subDivisions).coerceIn(0, (tileW - cropW).coerceAtLeast(0))
        val cropY = ((subY * tileH) / subDivisions).coerceIn(0, (tileH - cropH).coerceAtLeast(0))

        return runCatching {
            Bitmap.createBitmap(parentBitmap, cropX, cropY, cropW, cropH)
        }.getOrNull()
    }

    private fun diskFileFor(subDir: String, cacheKey: String): File {
        val dir = File(cacheRoot, subDir)
        return File(dir, "$cacheKey.tile")
    }

    private fun scheduleDiskPruneIfNeeded() {
        val now = System.currentTimeMillis()
        val prev = lastPruneMillis.get()
        if (now - prev < PRUNE_INTERVAL_MILLIS) return
        if (!lastPruneMillis.compareAndSet(prev, now)) return

        maintenanceScope.launch {
            pruneDiskCache()
        }
    }

    private fun pruneDiskCache() {
        runCatching {
            val allFiles = cacheRoot.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".tile") }
                .toList()
            val now = System.currentTimeMillis()

            val surviving = mutableListOf<File>()
            var totalBytes = 0L
            for (file in allFiles) {
                val ttl = if (file.parentFile?.name == "rv") RADAR_TTL_MILLIS else BASEMAP_TTL_MILLIS
                if (now - file.lastModified() > ttl) {
                    file.delete()
                } else {
                    surviving.add(file)
                    totalBytes += file.length()
                }
            }

            if (totalBytes <= MAX_DISK_CACHE_BYTES) return@runCatching

            val sortedOldestFirst = surviving.sortedBy { it.lastModified() }
            val targetBytes = (MAX_DISK_CACHE_BYTES * 0.75).toLong()
            for (file in sortedOldestFirst) {
                if (totalBytes <= targetBytes) break
                val len = file.length()
                if (file.delete()) {
                    totalBytes -= len
                }
            }
        }
    }

    private fun createImageBitmapLruCache(maxKb: Int): LruCache<String, ImageBitmap> {
        return object : LruCache<String, ImageBitmap>(maxKb) {
            override fun sizeOf(key: String, value: ImageBitmap): Int {
                return ((value.width.toLong() * value.height.toLong() * 4L) / 1024L)
                    .toInt()
                    .coerceAtLeast(1)
            }
        }
    }

    private fun sanitizePathForKey(path: String): String =
        path.trim('/')
            .replace('/', '_')
            .replace(NON_KEY_CHAR_REGEX, "_")

    companion object {
        private const val CACHE_DIR_NAME = "radar_tiles"
        private const val USER_AGENT = "TempsAndroid/1.0"
        private const val MAX_CONCURRENT_REQUESTS = 10
        private const val BASEMAP_TTL_MILLIS = 7L * 24L * 60L * 60L * 1000L // 7 days
        private const val RADAR_TTL_MILLIS = 15L * 60L * 1000L // 15 minutes
        private const val MAX_DISK_CACHE_BYTES = 64L * 1024L * 1024L // 64 MB
        private const val PRUNE_INTERVAL_MILLIS = 60_000L
        private val NON_KEY_CHAR_REGEX = Regex("[^A-Za-z0-9_-]")

        // Verified high-resolution Esri MapServer tile endpoints (HTTP 200 up to z = 17, /{z}/{y}/{x} order!)
        private const val ESRI_WORLD_IMAGERY_PREFIX =
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile"
        private const val ESRI_WORLD_TOPO_PREFIX =
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile"
        private const val ESRI_BOUNDARIES_PLACES_PREFIX =
            "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile"

        @Volatile
        private var instance: RadarTileCache? = null

        fun getInstance(context: Context): RadarTileCache {
            return instance ?: synchronized(this) {
                instance ?: RadarTileCache(context.applicationContext).also { instance = it }
            }
        }

        fun buildEsriSatelliteUrl(z: Int, x: Int, y: Int): String =
            "$ESRI_WORLD_IMAGERY_PREFIX/$z/$y/$x"

        fun buildEsriTopoUrl(z: Int, x: Int, y: Int): String =
            "$ESRI_WORLD_TOPO_PREFIX/$z/$y/$x"

        fun buildEsriBoundariesReferenceUrl(z: Int, x: Int, y: Int): String =
            "$ESRI_BOUNDARIES_PLACES_PREFIX/$z/$y/$x"

        fun buildRainViewerTileUrl(
            host: String,
            framePath: String,
            z: Int,
            x: Int,
            y: Int,
        ): String {
            val clampedZ = z.coerceIn(0, RadarProjection.MAX_RADAR_TILE_ZOOM)
            val cleanHost = host.trimEnd('/')
            val cleanPath = if (framePath.startsWith("/")) framePath else "/$framePath"
            return "$cleanHost$cleanPath/512/$clampedZ/$x/$y/2/1_1.png"
        }
    }
}
