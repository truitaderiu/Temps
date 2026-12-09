package cat.temps.app.ui.radar

import cat.temps.app.domain.model.GeoBounds
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Web Mercator (EPSG:3857) slippy-tile coordinate projection utilities for the
 * 100% native Jetpack Compose radar, multi-layer forecast map, and pin-drop picker.
 */
object RadarProjection {
    const val MIN_LAT = -85.05112878
    const val MAX_LAT = 85.05112878
    const val MIN_ZOOM = 3.0f
    const val MAX_ZOOM = 17.0f
    const val PICKER_MAX_ZOOM = 17.0f
    const val MAX_BASEMAP_TILE_ZOOM = 17
    const val MAX_RADAR_TILE_ZOOM = 7

    /**
     * Converts geographic `(latitude, longitude)` into continuous fractional Web Mercator
     * tile coordinates `(tileX, tileY)` at the given [zoom].
     */
    fun latLonToTileXY(
        latitude: Double,
        longitude: Double,
        zoom: Double,
    ): Pair<Double, Double> {
        val clampedLat = latitude.coerceIn(MIN_LAT, MAX_LAT)
        val normalizedLon = normalizeLongitude(longitude)
        val n = 2.0.pow(zoom)
        val x = (normalizedLon + 180.0) / 360.0 * n
        val latRad = Math.toRadians(clampedLat)
        val mercN = ln(tan(latRad) + 1.0 / cos(latRad))
        val y = (1.0 - mercN / PI) / 2.0 * n
        return x to y
    }

    /**
     * Exact inverse of [latLonToTileXY]: converts continuous fractional tile coordinates
     * `(tileX, tileY)` at [zoom] back into `(latitude, longitude)`.
     */
    fun tileXYToLatLon(
        tileX: Double,
        tileY: Double,
        zoom: Double,
    ): Pair<Double, Double> {
        val n = 2.0.pow(zoom)
        val lon = normalizeLongitude(tileX / n * 360.0 - 180.0)
        val clampedY = tileY.coerceIn(0.0, n)
        val latRad = atan(sinh(PI * (1.0 - 2.0 * clampedY / n)))
        val lat = Math.toDegrees(latRad).coerceIn(MIN_LAT, MAX_LAT)
        return lat to lon
    }

    /**
     * Normalized Web Mercator Y coordinate in `[0.0, 1.0]` (0 = north pole bound, 1 = south pole bound).
     */
    fun latToMercatorY(latitude: Double): Double {
        val clampedLat = latitude.coerceIn(MIN_LAT, MAX_LAT)
        val latRad = Math.toRadians(clampedLat)
        val mercN = ln(tan(latRad) + 1.0 / cos(latRad))
        return (1.0 - mercN / PI) * 0.5
    }

    /**
     * Inverse of [latToMercatorY]: converts normalized Web Mercator Y `[0.0, 1.0]` back to latitude.
     */
    fun mercatorYToLat(mercY: Double): Double {
        val clampedY = mercY.coerceIn(0.0, 1.0)
        val latRad = atan(sinh(PI * (1.0 - 2.0 * clampedY)))
        return Math.toDegrees(latRad).coerceIn(MIN_LAT, MAX_LAT)
    }

    /**
     * Wraps a slippy-tile X index cleanly into `0 until (1 shl zoom)`.
     */
    fun wrapTileX(x: Int, zoom: Int): Int {
        val count = 1 shl zoom.coerceIn(0, 20)
        return ((x % count) + count) % count
    }

    /**
     * Returns true if tile Y index is within valid Web Mercator vertical bounds for [zoom].
     */
    fun isValidTileY(y: Int, zoom: Int): Boolean {
        val count = 1 shl zoom.coerceIn(0, 20)
        return y in 0 until count
    }

    /**
     * Computes the visible slippy tile range for a viewport of size `(widthPx, heightPx)`
     * centered at `(centerLat, centerLon)` at continuous [zoom] with a given [baseTileSizePx]
     * at integer zoom level `floor(zoom)`.
     */
    fun computeVisibleTiles(
        centerLat: Double,
        centerLon: Double,
        zoom: Float,
        widthPx: Float,
        heightPx: Float,
        baseTileSizePx: Float,
        paddingTiles: Int = 1,
        maxZoom: Float = MAX_ZOOM,
    ): VisibleTileViewport {
        val clampedZoom = zoom.coerceIn(MIN_ZOOM, maxZoom)
        val tileZoom = floor(clampedZoom.toDouble()).toInt().coerceIn(3, MAX_BASEMAP_TILE_ZOOM)
        val scaleFactor = 2.0.pow((clampedZoom - tileZoom).toDouble()).toFloat()
        val tileDrawSizePx = baseTileSizePx * scaleFactor

        val (centerTileX, centerTileY) = latLonToTileXY(centerLat, centerLon, tileZoom.toDouble())
        val halfTilesX = (widthPx / 2f) / tileDrawSizePx
        val halfTilesY = (heightPx / 2f) / tileDrawSizePx

        val minTileX = floor(centerTileX - halfTilesX).toInt() - paddingTiles
        val maxTileX = floor(centerTileX + halfTilesX).toInt() + paddingTiles
        val maxValid = (1 shl tileZoom) - 1
        val minTileY = (floor(centerTileY - halfTilesY).toInt() - paddingTiles).coerceIn(0, maxValid)
        val maxTileY = (floor(centerTileY + halfTilesY).toInt() + paddingTiles).coerceIn(0, maxValid)

        val tiles = ArrayList<TileSlot>(
            ((maxTileX - minTileX + 1).coerceAtLeast(0)) *
                ((maxTileY - minTileY + 1).coerceAtLeast(0)),
        )
        for (ty in minTileY..maxTileY) {
            if (!isValidTileY(ty, tileZoom)) continue
            for (tx in minTileX..maxTileX) {
                val wrappedX = wrapTileX(tx, tileZoom)
                val leftPx = (widthPx * 0.5f) + ((tx - centerTileX).toFloat() * tileDrawSizePx)
                val topPx = (heightPx * 0.5f) + ((ty - centerTileY).toFloat() * tileDrawSizePx)
                tiles.add(
                    TileSlot(
                        z = tileZoom,
                        x = wrappedX,
                        y = ty,
                        leftPx = leftPx,
                        topPx = topPx,
                        sizePx = tileDrawSizePx,
                    ),
                )
            }
        }

        return VisibleTileViewport(
            tileZoom = tileZoom,
            tileDrawSizePx = tileDrawSizePx,
            centerTileX = centerTileX,
            centerTileY = centerTileY,
            tiles = tiles,
        )
    }

    /**
     * Converts a geographic coordinate to pixel position on the given viewport canvas.
     */
    fun latLonToScreenPx(
        latitude: Double,
        longitude: Double,
        viewport: VisibleTileViewport,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): Pair<Float, Float> {
        val (tx, ty) = latLonToTileXY(latitude, longitude, viewport.tileZoom.toDouble())
        val worldCount = (1 shl viewport.tileZoom).toDouble()
        var dx = tx - viewport.centerTileX
        // Shortest horizontal wrap distance across the antimeridian
        if (dx > worldCount * 0.5) dx -= worldCount
        if (dx < -worldCount * 0.5) dx += worldCount
        val dy = ty - viewport.centerTileY
        val px = (canvasWidthPx * 0.5f) + (dx.toFloat() * viewport.tileDrawSizePx)
        val py = (canvasHeightPx * 0.5f) + (dy.toFloat() * viewport.tileDrawSizePx)
        return px to py
    }

    /**
     * Converts a screen pixel coordinate back to geographic `(latitude, longitude)`.
     */
    fun screenPxToLatLon(
        px: Float,
        py: Float,
        viewport: VisibleTileViewport,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): Pair<Double, Double> {
        val tx = viewport.centerTileX + (px - canvasWidthPx * 0.5) / viewport.tileDrawSizePx
        val ty = viewport.centerTileY + (py - canvasHeightPx * 0.5) / viewport.tileDrawSizePx
        return tileXYToLatLon(tx, ty, viewport.tileZoom.toDouble())
    }

    /**
     * Computes the visible geographic bounding box [GeoBounds] of the viewport.
     */
    fun computeVisibleGeoBounds(
        viewport: VisibleTileViewport,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): GeoBounds {
        val halfTilesX = (canvasWidthPx * 0.5) / viewport.tileDrawSizePx
        val halfTilesY = (canvasHeightPx * 0.5) / viewport.tileDrawSizePx
        val z = viewport.tileZoom.toDouble()
        val n = 2.0.pow(z)

        val topY = (viewport.centerTileY - halfTilesY).coerceIn(0.0, n)
        val bottomY = (viewport.centerTileY + halfTilesY).coerceIn(0.0, n)
        val (maxLat, _) = tileXYToLatLon(viewport.centerTileX, topY, z)
        val (minLat, _) = tileXYToLatLon(viewport.centerTileX, bottomY, z)

        val centerLon = normalizeLongitude(viewport.centerTileX / n * 360.0 - 180.0)
        val halfLonSpan = ((halfTilesX / n) * 360.0).coerceAtMost(45.0)
        val minLon = (centerLon - halfLonSpan).coerceAtLeast(-179.9)
        val maxLon = (centerLon + halfLonSpan).coerceAtMost(179.9)

        return GeoBounds(
            minLat = minOf(minLat, maxLat).coerceIn(-82.0, 82.0),
            maxLat = maxOf(minLat, maxLat).coerceIn(-82.0, 82.0),
            minLon = minOf(minLon, maxLon),
            maxLon = maxOf(minLon, maxLon),
        )
    }

    /**
     * Pads a geographic bounding box symmetrically so minor pan gestures stay within the cached grid,
     * while allowing deep zooms (`z = 11..17`) to resolve tight AROME ~1.5 km micro-climates.
     */
    fun padGeoBounds(
        bounds: GeoBounds,
        padFraction: Double = 0.40,
    ): GeoBounds {
        val rawLatSpan = (bounds.maxLat - bounds.minLat).coerceAtLeast(0.08)
        val rawLonSpan = (bounds.maxLon - bounds.minLon).coerceAtLeast(0.10)
        val padLat = rawLatSpan * padFraction
        val padLon = rawLonSpan * padFraction

        val minLat = (bounds.minLat - padLat).coerceIn(-82.0, 82.0)
        val maxLat = (bounds.maxLat + padLat).coerceIn(-82.0, 82.0)
        val minLon = (bounds.minLon - padLon).coerceIn(-179.9, 179.9)
        val maxLon = (bounds.maxLon + padLon).coerceIn(-179.9, 179.9)
        return GeoBounds(
            minLat = minOf(minLat, maxLat),
            maxLat = maxOf(minLat, maxLat),
            minLon = minOf(minLon, maxLon),
            maxLon = maxOf(minLon, maxLon),
        )
    }

    /**
     * Returns true when [cached] comfortably covers [visible] AND is not overly coarse
     * (zoomed-in more than ~2.2× finer than the cached span).
     */
    fun cachedBoundsCoversViewport(
        cached: GeoBounds,
        visible: GeoBounds,
    ): Boolean {
        val contains = cached.minLat <= visible.minLat &&
            cached.maxLat >= visible.maxLat &&
            cached.minLon <= visible.minLon &&
            cached.maxLon >= visible.maxLon
        if (!contains) return false

        val cachedLatSpan = (cached.maxLat - cached.minLat).coerceAtLeast(0.01)
        val visibleLatSpan = (visible.maxLat - visible.minLat).coerceAtLeast(0.01)
        val cachedLonSpan = (cached.maxLon - cached.minLon).coerceAtLeast(0.01)
        val visibleLonSpan = (visible.maxLon - visible.minLon).coerceAtLeast(0.01)

        // Once already zoomed tightly into ~14 km (~1.8 km node spacing on 8×8 grid), avoid redundant fetches
        if (cachedLatSpan <= 0.14 && cachedLonSpan <= 0.16) return true

        val latRatio = cachedLatSpan / visibleLatSpan
        val lonRatio = cachedLonSpan / visibleLonSpan
        return latRatio <= 2.2 && lonRatio <= 2.2
    }

    /**
     * Projects [GeoBounds] into exact screen pixel rectangle `(left, top, right, bottom)`.
     */
    fun geoBoundsToScreenRect(
        bounds: GeoBounds,
        viewport: VisibleTileViewport,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): ScreenBoundsRect {
        val (left, top) = latLonToScreenPx(
            latitude = bounds.maxLat,
            longitude = bounds.minLon,
            viewport = viewport,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
        )
        val (right, bottom) = latLonToScreenPx(
            latitude = bounds.minLat,
            longitude = bounds.maxLon,
            viewport = viewport,
            canvasWidthPx = canvasWidthPx,
            canvasHeightPx = canvasHeightPx,
        )
        return ScreenBoundsRect(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
        )
    }

    private fun normalizeLongitude(lon: Double): Double {
        var result = ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        if (result == -180.0 && lon > 0.0) result = 180.0
        return result
    }
}

data class ScreenBoundsRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

data class TileSlot(
    val z: Int,
    val x: Int,
    val y: Int,
    val leftPx: Float,
    val topPx: Float,
    val sizePx: Float,
)

data class VisibleTileViewport(
    val tileZoom: Int,
    val tileDrawSizePx: Float,
    val centerTileX: Double,
    val centerTileY: Double,
    val tiles: List<TileSlot>,
)
