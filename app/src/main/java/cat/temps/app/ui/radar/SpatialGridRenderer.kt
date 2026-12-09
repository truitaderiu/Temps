package cat.temps.app.ui.radar

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import cat.temps.app.domain.model.GeoBounds
import cat.temps.app.domain.model.SpatialGridData
import cat.temps.app.domain.model.WeatherMapLayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Native-resolution AGSL bicubic weather layer engine, Mercator-accurate spatial sampling,
 * temperature grid pill extraction, and zoom-adaptive 120 fps wind flow streamline simulation.
 *
 * V3 architecture:
 * - Packs the `8×8` float grid slice into a 256-byte `8×8` 16-bit (`R = hi`, `G = lo`) data
 *   [Bitmap] bound via [RuntimeShader.setInputBuffer] (bypassing color-space transforms for
 *   bit-exact data on both sRGB and Display P3 OLED screens).
 * - Evaluates Mercator-exact Catmull-Rom bicubic interpolation + Apple Weather spectral color
 *   ramps at EVERY native display pixel (1440×3088 @ 120 fps) with zero blocky edges at any zoom.
 * - Provides a dedicated AGSL Catmull-Rom bicubic smoothing pass for RainViewer `z = 7` radar
 *   parent tiles when overzoomed (`z > 7`), eliminating pixelated blocks and sub-tile seams.
 */
internal object SpatialGridRenderer {

    // Apple Weather exact thermal spectrum (-15°C .. +35°C+) used for temperature pill accents
    private val TEMP_STOPS = arrayOf(
        ColorStop(-15f, 0x5E, 0x2A, 0x9E, 0.58f),
        ColorStop(-5f, 0x3B, 0x4C, 0xCA, 0.58f),
        ColorStop(0f, 0x2E, 0x86, 0xDE, 0.58f),
        ColorStop(8f, 0x29, 0xC7, 0xE8, 0.58f),
        ColorStop(15f, 0x4C, 0xD9, 0x64, 0.58f),
        ColorStop(22f, 0xFF, 0xD6, 0x0A, 0.58f),
        ColorStop(28f, 0xFF, 0x8C, 0x1A, 0.58f),
        ColorStop(35f, 0xE5, 0x25, 0x38, 0.58f),
    )

    /**
     * Physical encoding range `[minVal, maxVal]` for 16-bit `(hi, lo)` data-texture packing.
     * Yields ~0.001–0.003 unit precision across the full meteorological scale with zero banding.
     */
    fun encodingRangeFor(layer: WeatherMapLayer): Pair<Float, Float> = when (layer) {
        WeatherMapLayer.PRECIPITATION -> 0.0f to 50.0f
        WeatherMapLayer.TEMPERATURE -> -40.0f to 60.0f
        WeatherMapLayer.WIND -> 0.0f to 160.0f
        WeatherMapLayer.AIR_QUALITY -> 0.0f to 200.0f
    }

    fun layerTypeIndex(layer: WeatherMapLayer): Int = when (layer) {
        WeatherMapLayer.PRECIPITATION -> 0
        WeatherMapLayer.TEMPERATURE -> 1
        WeatherMapLayer.WIND -> 2
        WeatherMapLayer.AIR_QUALITY -> 3
    }

    /**
     * Packs an `8×8` (or any `rows × cols`) [SpatialGridData] slice into a tiny 16-bit split
     * `hi/lo` [BitmapShader] (`R = hi byte`, `G = lo byte`, `A = 255`) with nearest-neighbor
     * texel filtering for bit-exact GPU reads via [RuntimeShader.setInputBuffer].
     */
    fun packGridDataTexture(
        grid: SpatialGridData,
        sliceIndex: Int,
    ): PackedGridTexture? {
        val slice = grid.values.getOrNull(sliceIndex) ?: return null
        val rows = grid.rows
        val cols = grid.cols
        if (rows < 2 || cols < 2 || slice.size < rows * cols) return null

        val (minVal, maxVal) = encodingRangeFor(grid.layer)
        val invSpan = 1f / (maxVal - minVal)
        val pixels = IntArray(rows * cols)
        for (i in 0 until rows * cols) {
            val raw = slice[i]
            val safeVal = if (raw.isFinite()) raw else minVal
            val norm = ((safeVal - minVal) * invSpan).coerceIn(0f, 1f)
            val q16 = (norm * 65535f).roundToInt().coerceIn(0, 65535)
            val hi = (q16 ushr 8) and 0xFF
            val lo = q16 and 0xFF
            // A = 255 ensures zero premultiplication distortion; R = hi, G = lo, B = 0
            pixels[i] = (0xFF shl 24) or (hi shl 16) or (lo shl 8)
        }

        val bitmap = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, cols, 0, 0, cols, rows)
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_NEAREST
        }
        return PackedGridTexture(
            bitmap = bitmap,
            shader = shader,
            cols = cols,
            rows = rows,
            minVal = minVal,
            maxVal = maxVal,
            layerType = layerTypeIndex(grid.layer),
            bounds = grid.bounds,
            mercTop = RadarProjection.latToMercatorY(grid.bounds.maxLat).toFloat(),
            mercBottom = RadarProjection.latToMercatorY(grid.bounds.minLat).toFloat(),
        )
    }

    /**
     * Bilinearly samples a scalar grid value at geographic `(lat, lon)`. Returns null if outside bounds.
     */
    fun sampleScalarAt(
        grid: SpatialGridData,
        sliceIndex: Int,
        lat: Double,
        lon: Double,
    ): Float? {
        val slice = grid.values.getOrNull(sliceIndex) ?: return null
        val b = grid.bounds
        if (lat < b.minLat || lat > b.maxLat || lon < b.minLon || lon > b.maxLon) return null
        val latSpan = (b.maxLat - b.minLat).takeIf { it > 1e-6 } ?: return null
        val lonSpan = (b.maxLon - b.minLon).takeIf { it > 1e-6 } ?: return null

        val gridR = (((b.maxLat - lat) / latSpan) * (grid.rows - 1)).toFloat()
            .coerceIn(0f, (grid.rows - 1).toFloat())
        val gridC = (((lon - b.minLon) / lonSpan) * (grid.cols - 1)).toFloat()
            .coerceIn(0f, (grid.cols - 1).toFloat())

        return sampleBilinear(slice, grid.rows, grid.cols, gridR, gridC)
    }

    /**
     * Extracts well-spaced candidate temperature pill markers from the `8×8` spatial grid
     * (skipping the outer border ring so pills stay cleanly inside the map viewport).
     * Screen-space overlap pruning is applied during Canvas drawing so pills stay crisp at all zooms.
     */
    fun extractTemperaturePills(
        grid: SpatialGridData,
        sliceIndex: Int,
    ): List<GridTemperaturePill> {
        if (grid.layer != WeatherMapLayer.TEMPERATURE) return emptyList()
        val slice = grid.values.getOrNull(sliceIndex) ?: return emptyList()
        if (grid.rows < 2 || grid.cols < 2 || slice.size < grid.rows * grid.cols) return emptyList()

        val b = grid.bounds
        val latStep = (b.maxLat - b.minLat) / (grid.rows - 1)
        val lonStep = (b.maxLon - b.minLon) / (grid.cols - 1)

        val pills = ArrayList<GridTemperaturePill>(20)
        for (r in 1 until grid.rows - 1) {
            for (c in 1 until grid.cols - 1) {
                if ((r + c) % 2 != 0) continue
                val temp = slice[r * grid.cols + c]
                val lat = b.maxLat - r * latStep
                val lon = b.minLon + c * lonStep
                pills.add(
                    GridTemperaturePill(
                        latitude = lat,
                        longitude = lon,
                        tempCelsius = temp,
                        accentColor = temperatureAccentColor(temp),
                    ),
                )
            }
        }
        return pills
    }

    /**
     * Bilinearly samples the wind velocity vector `(vxEast, vyScreenDown)` in km/h-equivalent
     * units at geographic `(lat, lon)`.
     *
     * Meteorological direction `0°` = FROM North -> air moves South (`vy > 0`).
     * Interpolates `(u, v)` Cartesian components rather than raw degrees to avoid 359°/0° wrap bugs.
     */
    fun sampleWindVelocityComponents(
        grid: SpatialGridData,
        sliceIndex: Int,
        lat: Double,
        lon: Double,
        outVec: FloatArray,
    ): Boolean {
        val speeds = grid.values.getOrNull(sliceIndex) ?: return false
        val dirs = grid.secondaryValues?.getOrNull(sliceIndex) ?: return false
        val b = grid.bounds
        if (lat < b.minLat || lat > b.maxLat || lon < b.minLon || lon > b.maxLon) return false
        val latSpan = (b.maxLat - b.minLat).takeIf { it > 1e-6 } ?: return false
        val lonSpan = (b.maxLon - b.minLon).takeIf { it > 1e-6 } ?: return false

        val gridR = (((b.maxLat - lat) / latSpan) * (grid.rows - 1)).toFloat()
            .coerceIn(0f, (grid.rows - 1).toFloat())
        val gridC = (((lon - b.minLon) / lonSpan) * (grid.cols - 1)).toFloat()
            .coerceIn(0f, (grid.cols - 1).toFloat())

        val r0 = floor(gridR).toInt().coerceIn(0, grid.rows - 1)
        val c0 = floor(gridC).toInt().coerceIn(0, grid.cols - 1)
        val r1 = (r0 + 1).coerceAtMost(grid.rows - 1)
        val c1 = (c0 + 1).coerceAtMost(grid.cols - 1)
        val fr = gridR - r0
        val fc = gridC - c0

        val w00 = (1f - fr) * (1f - fc)
        val w01 = (1f - fr) * fc
        val w10 = fr * (1f - fc)
        val w11 = fr * fc

        var vx = 0f
        var vy = 0f

        fun accumulate(idx: Int, weight: Float) {
            val spd = speeds[idx].coerceAtLeast(0f)
            // Air blows TOWARD (dirFrom + 180°)
            val toRad = ((dirs[idx] + 180.0) * PI / 180.0)
            vx += (sin(toRad) * spd).toFloat() * weight
            vy += (-cos(toRad) * spd).toFloat() * weight
        }

        accumulate(r0 * grid.cols + c0, w00)
        accumulate(r0 * grid.cols + c1, w01)
        accumulate(r1 * grid.cols + c0, w10)
        accumulate(r1 * grid.cols + c1, w11)

        outVec[0] = vx
        outVec[1] = vy
        return true
    }

    fun temperatureAccentColor(tempC: Float): Color {
        val argb = evaluateColorRampArgb(tempC, TEMP_STOPS, alphaMultiplier = 1f)
        return Color(argb or (0xFF shl 24))
    }

    private fun sampleBilinear(
        values: FloatArray,
        rows: Int,
        cols: Int,
        gridR: Float,
        gridC: Float,
    ): Float {
        val r0 = floor(gridR).toInt().coerceIn(0, rows - 1)
        val c0 = floor(gridC).toInt().coerceIn(0, cols - 1)
        val r1 = (r0 + 1).coerceAtMost(rows - 1)
        val c1 = (c0 + 1).coerceAtMost(cols - 1)
        val fr = gridR - r0
        val fc = gridC - c0

        val v00 = values[r0 * cols + c0]
        val v01 = values[r0 * cols + c1]
        val v10 = values[r1 * cols + c0]
        val v11 = values[r1 * cols + c1]

        val top = v00 + (v01 - v00) * fc
        val bottom = v10 + (v11 - v10) * fc
        return top + (bottom - top) * fr
    }

    private fun evaluateColorRampArgb(
        value: Float,
        stops: Array<ColorStop>,
        alphaMultiplier: Float,
    ): Int {
        val first = stops[0]
        if (value <= first.value) {
            val a = (first.alpha * alphaMultiplier * 255f).roundToInt().coerceIn(0, 255)
            return (a shl 24) or (first.r shl 16) or (first.g shl 8) or first.b
        }
        val last = stops[stops.lastIndex]
        if (value >= last.value) {
            val a = (last.alpha * alphaMultiplier * 255f).roundToInt().coerceIn(0, 255)
            return (a shl 24) or (last.r shl 16) or (last.g shl 8) or last.b
        }
        for (i in 0 until stops.lastIndex) {
            val s0 = stops[i]
            val s1 = stops[i + 1]
            if (value <= s1.value) {
                val t = ((value - s0.value) / (s1.value - s0.value)).coerceIn(0f, 1f)
                val r = (s0.r + (s1.r - s0.r) * t).roundToInt().coerceIn(0, 255)
                val g = (s0.g + (s1.g - s0.g) * t).roundToInt().coerceIn(0, 255)
                val b = (s0.b + (s1.b - s0.b) * t).roundToInt().coerceIn(0, 255)
                val a = ((s0.alpha + (s1.alpha - s0.alpha) * t) * alphaMultiplier * 255f)
                    .roundToInt()
                    .coerceIn(0, 255)
                return (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return 0
    }

    private class ColorStop(
        val value: Float,
        val r: Int,
        val g: Int,
        val b: Int,
        val alpha: Float,
    )
}

internal data class PackedGridTexture(
    val bitmap: Bitmap,
    val shader: BitmapShader,
    val cols: Int,
    val rows: Int,
    val minVal: Float,
    val maxVal: Float,
    val layerType: Int,
    val bounds: GeoBounds,
    val mercTop: Float,
    val mercBottom: Float,
)

/**
 * Tiny in-memory LRU cache of packed `8×8` data textures (only ~256 bytes each!) so scrubbing
 * and timeline playback across 24–48 hourly slices has zero allocation overhead.
 */
internal class SpatialGridTextureCache(maxEntries: Int = 64) {
    private val cache = LruCache<TextureKey, PackedGridTexture>(maxEntries)

    fun getOrPack(grid: SpatialGridData, sliceIndex: Int): PackedGridTexture? {
        val key = TextureKey(grid.layer, grid.bounds, grid.rows, grid.cols, sliceIndex)
        cache.get(key)?.let { return it }
        val packed = SpatialGridRenderer.packGridDataTexture(grid, sliceIndex) ?: return null
        cache.put(key, packed)
        return packed
    }

    private data class TextureKey(
        val layer: WeatherMapLayer,
        val bounds: GeoBounds,
        val rows: Int,
        val cols: Int,
        val sliceIndex: Int,
    )
}

/**
 * Native screen-resolution AGSL [RuntimeShader] renderer for `8×8` spatial weather grids.
 *
 * Evaluates exact Web Mercator inverse latitude projection + 16-tap anti-ringing Catmull-Rom
 * bicubic interpolation + Apple Weather spectral color ramps on the GPU at every display pixel.
 */
internal class NativeAgslSpatialGridRenderer {
    private val runtimeShader: RuntimeShader? = runCatching {
        RuntimeShader(SPATIAL_BICUBIC_AGSL)
    }.getOrNull()

    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun drawInto(
        scope: DrawScope,
        texture: PackedGridTexture,
        rect: ScreenBoundsRect,
    ) {
        val shader = runtimeShader ?: return
        if (rect.width <= 1f || rect.height <= 1f) return

        // Clip draw bounds to the visible canvas so GPU only shades on-screen pixels
        val drawLeft = rect.left.coerceAtLeast(0f)
        val drawTop = rect.top.coerceAtLeast(0f)
        val drawRight = rect.right.coerceAtMost(scope.size.width)
        val drawBottom = rect.bottom.coerceAtMost(scope.size.height)
        if (drawRight <= drawLeft || drawBottom <= drawTop) return

        shader.setInputBuffer("uGrid", texture.shader)
        shader.setFloatUniform("uRect", rect.left, rect.top, rect.width, rect.height)
        shader.setFloatUniform("uGridSize", texture.cols.toFloat(), texture.rows.toFloat())
        shader.setFloatUniform(
            "uLatBounds",
            texture.bounds.minLat.toFloat(),
            texture.bounds.maxLat.toFloat(),
        )
        shader.setFloatUniform("uMercYBounds", texture.mercTop, texture.mercBottom)
        shader.setFloatUniform("uValueRange", texture.minVal, texture.maxVal)
        shader.setIntUniform("uLayerType", texture.layerType)

        drawPaint.shader = shader
        scope.drawContext.canvas.nativeCanvas.drawRect(
            drawLeft,
            drawTop,
            drawRight,
            drawBottom,
            drawPaint,
        )
    }

    companion object {
        private val SPATIAL_BICUBIC_AGSL = """
            uniform shader uGrid;
            uniform float4 uRect;
            uniform float2 uGridSize;
            uniform float2 uLatBounds;
            uniform float2 uMercYBounds;
            uniform float2 uValueRange;
            uniform int uLayerType;

            float fetchGrid(float col, float row) {
                float c = clamp(col, 0.0, uGridSize.x - 1.0);
                float r = clamp(row, 0.0, uGridSize.y - 1.0);
                half4 px = uGrid.eval(float2(c + 0.5, r + 0.5));
                float hi = floor(float(px.r) * 255.0 + 0.5);
                float lo = floor(float(px.g) * 255.0 + 0.5);
                float norm = (hi * 256.0 + lo) / 65535.0;
                return mix(uValueRange.x, uValueRange.y, norm);
            }

            float catmullRom(float p0, float p1, float p2, float p3, float t) {
                float t2 = t * t;
                float t3 = t2 * t;
                return 0.5 * (
                    (2.0 * p1) +
                    (-p0 + p2) * t +
                    (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2 +
                    (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3
                );
            }

            float4 evalPrecipRamp(float v) {
                float4 c0 = float4(0.392, 0.824, 1.000, 0.00);
                float4 c1 = float4(0.392, 0.824, 1.000, 0.52);
                float4 c2 = float4(0.220, 0.714, 1.000, 0.70);
                float4 c3 = float4(0.102, 0.424, 0.910, 0.80);
                float4 c4 = float4(0.961, 0.769, 0.000, 0.85);
                float4 c5 = float4(1.000, 0.420, 0.000, 0.88);
                float4 c6 = float4(0.898, 0.098, 0.216, 0.90);
                float4 c7 = float4(0.706, 0.157, 0.784, 0.91);

                if (v <= 0.08) return float4(0.0);
                if (v <= 0.20) return mix(c0, c1, (v - 0.08) / 0.12);
                if (v <= 0.55) return mix(c1, c2, (v - 0.20) / 0.35);
                if (v <= 1.50) return mix(c2, c3, (v - 0.55) / 0.95);
                if (v <= 4.00) return mix(c3, c4, (v - 1.50) / 2.50);
                if (v <= 8.00) return mix(c4, c5, (v - 4.00) / 4.00);
                if (v <= 14.0) return mix(c5, c6, (v - 8.00) / 6.00);
                if (v <= 22.0) return mix(c6, c7, (v - 14.0) / 8.00);
                return c7;
            }

            float4 evalTempRamp(float v) {
                float4 c0 = float4(0.369, 0.165, 0.620, 0.58);
                float4 c1 = float4(0.231, 0.298, 0.792, 0.58);
                float4 c2 = float4(0.180, 0.525, 0.871, 0.58);
                float4 c3 = float4(0.161, 0.780, 0.910, 0.58);
                float4 c4 = float4(0.298, 0.851, 0.392, 0.58);
                float4 c5 = float4(1.000, 0.839, 0.039, 0.58);
                float4 c6 = float4(1.000, 0.549, 0.102, 0.58);
                float4 c7 = float4(0.898, 0.145, 0.220, 0.58);

                if (v <= -15.0) return c0;
                if (v <= -5.0) return mix(c0, c1, (v + 15.0) / 10.0);
                if (v <= 0.0) return mix(c1, c2, (v + 5.0) / 5.0);
                if (v <= 8.0) return mix(c2, c3, v / 8.0);
                if (v <= 15.0) return mix(c3, c4, (v - 8.0) / 7.0);
                if (v <= 22.0) return mix(c4, c5, (v - 15.0) / 7.0);
                if (v <= 28.0) return mix(c5, c6, (v - 22.0) / 6.0);
                if (v <= 35.0) return mix(c6, c7, (v - 28.0) / 7.0);
                return c7;
            }

            float4 evalWindRamp(float v) {
                float4 c0 = float4(0.086, 0.157, 0.243, 0.28);
                float4 c1 = float4(0.106, 0.369, 0.478, 0.42);
                float4 c2 = float4(0.133, 0.722, 0.812, 0.52);
                float4 c3 = float4(0.220, 0.851, 0.663, 0.58);
                float4 c4 = float4(1.000, 0.690, 0.125, 0.65);
                float4 c5 = float4(0.902, 0.208, 0.600, 0.72);

                if (v <= 0.0) return c0;
                if (v <= 10.0) return mix(c0, c1, v / 10.0);
                if (v <= 22.0) return mix(c1, c2, (v - 10.0) / 12.0);
                if (v <= 38.0) return mix(c2, c3, (v - 22.0) / 16.0);
                if (v <= 55.0) return mix(c3, c4, (v - 38.0) / 17.0);
                if (v <= 78.0) return mix(c4, c5, (v - 55.0) / 23.0);
                return c5;
            }

            float4 evalAqiRamp(float v) {
                float4 c0 = float4(0.298, 0.902, 0.784, 0.52);
                float4 c1 = float4(0.314, 0.800, 0.667, 0.55);
                float4 c2 = float4(0.639, 0.902, 0.208, 0.56);
                float4 c3 = float4(0.980, 0.800, 0.082, 0.58);
                float4 c4 = float4(0.984, 0.573, 0.235, 0.62);
                float4 c5 = float4(0.937, 0.267, 0.267, 0.66);
                float4 c6 = float4(0.576, 0.200, 0.918, 0.70);

                if (v <= 0.0) return c0;
                if (v <= 20.0) return mix(c0, c1, v / 20.0);
                if (v <= 35.0) return mix(c1, c2, (v - 20.0) / 15.0);
                if (v <= 50.0) return mix(c2, c3, (v - 35.0) / 15.0);
                if (v <= 70.0) return mix(c3, c4, (v - 50.0) / 20.0);
                if (v <= 90.0) return mix(c4, c5, (v - 70.0) / 20.0);
                if (v <= 115.0) return mix(c5, c6, (v - 90.0) / 25.0);
                return c6;
            }

            half4 main(float2 fragCoord) {
                float u = (fragCoord.x - uRect.x) / uRect.z;
                float v = (fragCoord.y - uRect.y) / uRect.w;
                if (u < 0.0 || u > 1.0 || v < 0.0 || v > 1.0) {
                    return half4(0.0);
                }

                // Exact Web Mercator inverse Y -> latitude -> fractional grid row
                float mercY = mix(uMercYBounds.x, uMercYBounds.y, v);
                float mercArg = 3.14159265 * (1.0 - 2.0 * mercY);
                float sinhVal = 0.5 * (exp(mercArg) - exp(-mercArg));
                float latDeg = atan(sinhVal) * 57.2957795;

                float latSpan = max(uLatBounds.y - uLatBounds.x, 0.0001);
                float gridR = clamp(((uLatBounds.y - latDeg) / latSpan) * (uGridSize.y - 1.0), 0.0, uGridSize.y - 1.0);
                float gridC = clamp(u * (uGridSize.x - 1.0), 0.0, uGridSize.x - 1.0);

                float rInt = floor(gridR);
                float cInt = floor(gridC);
                float fr = gridR - rInt;
                float fc = gridC - cInt;

                float rM1 = rInt - 1.0;
                float r0 = rInt;
                float r1 = rInt + 1.0;
                float r2 = rInt + 2.0;

                float cM1 = cInt - 1.0;
                float c0 = cInt;
                float c1 = cInt + 1.0;
                float c2 = cInt + 2.0;

                float rowM1 = catmullRom(
                    fetchGrid(cM1, rM1), fetchGrid(c0, rM1), fetchGrid(c1, rM1), fetchGrid(c2, rM1), fc
                );
                float v00 = fetchGrid(c0, r0);
                float v01 = fetchGrid(c1, r0);
                float row0 = catmullRom(fetchGrid(cM1, r0), v00, v01, fetchGrid(c2, r0), fc);

                float v10 = fetchGrid(c0, r1);
                float v11 = fetchGrid(c1, r1);
                float row1 = catmullRom(fetchGrid(cM1, r1), v10, v11, fetchGrid(c2, r1), fc);

                float row2 = catmullRom(
                    fetchGrid(cM1, r2), fetchGrid(c0, r2), fetchGrid(c1, r2), fetchGrid(c2, r2), fc
                );

                float bicubic = catmullRom(rowM1, row0, row1, row2, fr);
                float localMin = min(min(v00, v01), min(v10, v11));
                float localMax = max(max(v00, v01), max(v10, v11));
                float val = clamp(bicubic, localMin, localMax);
                if (uLayerType != 1) {
                    val = max(val, 0.0);
                }

                float4 rgba;
                if (uLayerType == 0) {
                    rgba = evalPrecipRamp(val);
                } else if (uLayerType == 1) {
                    rgba = evalTempRamp(val);
                } else if (uLayerType == 2) {
                    rgba = evalWindRamp(val);
                } else {
                    rgba = evalAqiRamp(val);
                }

                if (rgba.a <= 0.001) {
                    return half4(0.0);
                }

                // Smooth boundary feather so cached grid edges melt invisibly into the dark basemap
                float edgeDist = min(min(u, 1.0 - u), min(v, 1.0 - v));
                float feather = smoothstep(0.0, 0.025, edgeDist);
                float finalAlpha = clamp(rgba.a * feather, 0.0, 1.0);
                return half4(half3(rgba.rgb * finalAlpha), half(finalAlpha));
            }
        """.trimIndent()
    }
}

/**
 * Native AGSL Catmull-Rom bicubic smoothing renderer for RainViewer `z = 7` precipitation tiles
 * when overzoomed (`z > 7`), eliminating pixelated radar blocks and sub-tile crop seams.
 */
internal class RainViewerAgslSmoothingRenderer {
    private val runtimeShader: RuntimeShader? = runCatching {
        RuntimeShader(RAINVIEWER_BICUBIC_AGSL)
    }.getOrNull()

    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Small cache of BitmapShaders keyed by Bitmap identity so drawing 1-4 parent tiles per frame
    // creates zero BitmapShader allocations.
    private val shaderCache = object : LruCache<Int, Pair<Bitmap, BitmapShader>>(12) {}

    fun drawSmoothedParentTile(
        scope: DrawScope,
        parentBitmap: Bitmap,
        tileLeft: Float,
        tileTop: Float,
        tileSizePx: Float,
        alpha: Float,
        overzoomFactor: Float,
    ) {
        val shader = runtimeShader ?: return
        if (parentBitmap.isRecycled || tileSizePx <= 1f) return

        val drawLeft = tileLeft.coerceAtLeast(0f)
        val drawTop = tileTop.coerceAtLeast(0f)
        val drawRight = (tileLeft + tileSizePx).coerceAtMost(scope.size.width)
        val drawBottom = (tileTop + tileSizePx).coerceAtMost(scope.size.height)
        if (drawRight <= drawLeft || drawBottom <= drawTop) return

        val bmpShader = getOrCreateBitmapShader(parentBitmap)
        shader.setInputShader("uRadarTex", bmpShader)
        shader.setFloatUniform("uTileRect", tileLeft, tileTop, tileSizePx, tileSizePx)
        shader.setFloatUniform("uTexSize", parentBitmap.width.toFloat(), parentBitmap.height.toFloat())
        shader.setFloatUniform("uAlpha", alpha)
        shader.setFloatUniform("uOverzoomSmooth", overzoomFactor.coerceIn(0f, 1f))

        drawPaint.shader = shader
        scope.drawContext.canvas.nativeCanvas.drawRect(
            drawLeft,
            drawTop,
            drawRight,
            drawBottom,
            drawPaint,
        )
    }

    private fun getOrCreateBitmapShader(bitmap: Bitmap): BitmapShader {
        val key = System.identityHashCode(bitmap)
        val cached = shaderCache.get(key)
        if (cached != null && cached.first === bitmap) {
            return cached.second
        }
        val created = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_NEAREST
        }
        shaderCache.put(key, bitmap to created)
        return created
    }

    companion object {
        private val RAINVIEWER_BICUBIC_AGSL = """
            uniform shader uRadarTex;
            uniform float4 uTileRect;
            uniform float2 uTexSize;
            uniform float uAlpha;
            uniform float uOverzoomSmooth;

            float4 sampleTexel(float2 coord) {
                float2 clamped = clamp(coord, float2(0.0), uTexSize - 1.0);
                return float4(uRadarTex.eval(clamped + 0.5));
            }

            float4 catmullRom4(float4 p0, float4 p1, float4 p2, float4 p3, float t) {
                float t2 = t * t;
                float t3 = t2 * t;
                return 0.5 * (
                    (2.0 * p1) +
                    (-p0 + p2) * t +
                    (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2 +
                    (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3
                );
            }

            half4 main(float2 fragCoord) {
                float2 uv = (fragCoord - uTileRect.xy) / uTileRect.zw;
                if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
                    return half4(0.0);
                }

                float2 texPos = uv * uTexSize - 0.5;
                float2 base = floor(texPos);
                float2 f = texPos - base;

                float4 rowM1 = catmullRom4(
                    sampleTexel(base + float2(-1.0, -1.0)),
                    sampleTexel(base + float2( 0.0, -1.0)),
                    sampleTexel(base + float2( 1.0, -1.0)),
                    sampleTexel(base + float2( 2.0, -1.0)),
                    f.x
                );
                float4 c00 = sampleTexel(base + float2(0.0, 0.0));
                float4 c10 = sampleTexel(base + float2(1.0, 0.0));
                float4 row0 = catmullRom4(
                    sampleTexel(base + float2(-1.0, 0.0)),
                    c00,
                    c10,
                    sampleTexel(base + float2( 2.0, 0.0)),
                    f.x
                );
                float4 c01 = sampleTexel(base + float2(0.0, 1.0));
                float4 c11 = sampleTexel(base + float2(1.0, 1.0));
                float4 row1 = catmullRom4(
                    sampleTexel(base + float2(-1.0, 1.0)),
                    c01,
                    c11,
                    sampleTexel(base + float2( 2.0, 1.0)),
                    f.x
                );
                float4 row2 = catmullRom4(
                    sampleTexel(base + float2(-1.0, 2.0)),
                    sampleTexel(base + float2( 0.0, 2.0)),
                    sampleTexel(base + float2( 1.0, 2.0)),
                    sampleTexel(base + float2( 2.0, 2.0)),
                    f.x
                );

                float4 bicubic = catmullRom4(rowM1, row0, row1, row2, f.y);
                float4 localMin = min(min(c00, c10), min(c01, c11));
                float4 localMax = max(max(c00, c10), max(c01, c11));
                float4 clamped = clamp(bicubic, localMin, localMax);

                if (clamped.a <= 0.01) {
                    return half4(0.0);
                }

                // Gentle organic alpha feathering at faint radar edges when deeply overzoomed
                float featherHi = mix(0.06, 0.16, uOverzoomSmooth);
                float edgeSmooth = smoothstep(0.015, featherHi, clamped.a);
                float scale = edgeSmooth * uAlpha;
                return half4(clamped * scale);
            }
        """.trimIndent()
    }
}

internal data class GridTemperaturePill(
    val latitude: Double,
    val longitude: Double,
    val tempCelsius: Float,
    val accentColor: Color,
)

/**
 * Zero-allocation animated wind streamline particle system for the Apple Weather / Windy style
 * `WIND` map layer. Scales active streamline density, trail length, and drift speed cleanly
 * across deep zoom (`z = 3..17`) at locked 120 fps.
 */
internal class WindStreamlineState(
    private val maxParticleCount: Int = 210,
    private val maxTrailLength: Int = 12,
) {
    private val rng = Random(42_018)
    private val posX = FloatArray(maxParticleCount)
    private val posY = FloatArray(maxParticleCount)
    private val age = FloatArray(maxParticleCount)
    private val maxAge = FloatArray(maxParticleCount)
    private val speedKmh = FloatArray(maxParticleCount)

    // Flat ring buffer: [particleIndex * maxTrailLength + slot]
    private val trailX = FloatArray(maxParticleCount * maxTrailLength)
    private val trailY = FloatArray(maxParticleCount * maxTrailLength)
    private val trailHead = IntArray(maxParticleCount)
    private val trailCount = IntArray(maxParticleCount)

    private val scratchVec = FloatArray(2)
    private var initializedWidth = 0f
    private var initializedHeight = 0f

    fun ensureInitialized(widthPx: Float, heightPx: Float) {
        if (widthPx <= 0f || heightPx <= 0f) return
        if (initializedWidth == widthPx && initializedHeight == heightPx) return
        initializedWidth = widthPx
        initializedHeight = heightPx
        for (i in 0 until maxParticleCount) {
            respawn(i, widthPx, heightPx, randomInitialAge = true)
        }
    }

    private fun activeCountForZoom(zoom: Float): Int {
        // Dense synoptic field at z=3..6 (~200 particles), sleek calm local valley ribbons at z=14..17 (~105)
        val t = ((zoom - 4f) / 13f).coerceIn(0f, 1f)
        return (maxParticleCount - (t * 100f).roundToInt()).coerceIn(95, maxParticleCount)
    }

    private fun activeTrailForZoom(zoom: Float): Int {
        // Longer flowing ribbons as user zooms closer into valleys & ridges
        val t = ((zoom - 4f) / 12f).coerceIn(0f, 1f)
        return (7 + (t * (maxTrailLength - 7)).roundToInt()).coerceIn(6, maxTrailLength)
    }

    fun step(
        dtSeconds: Float,
        grid: SpatialGridData,
        sliceIndex: Int,
        viewport: VisibleTileViewport,
        widthPx: Float,
        heightPx: Float,
        zoom: Float = 7.5f,
    ) {
        if (widthPx <= 0f || heightPx <= 0f) return
        ensureInitialized(widthPx, heightPx)

        val clampedDt = dtSeconds.coerceIn(0.001f, 0.05f)
        val activeCount = activeCountForZoom(zoom)
        val targetTrail = activeTrailForZoom(zoom)

        // Slightly gentler visual drift speed at deep street/valley zoom so flow reads calmly
        val zoomSpeedFactor = (1.06f - ((zoom - 5f) / 14f).coerceIn(0f, 1f) * 0.28f)
        val pxPerKmhPerSec = (minOf(widthPx, heightPx) / 280f).coerceIn(2.4f, 4.4f) * zoomSpeedFactor

        for (i in 0 until activeCount) {
            age[i] += clampedDt
            if (age[i] >= maxAge[i]) {
                respawn(i, widthPx, heightPx, randomInitialAge = false)
                continue
            }

            val x = posX[i]
            val y = posY[i]
            val (lat, lon) = RadarProjection.screenPxToLatLon(
                px = x,
                py = y,
                viewport = viewport,
                canvasWidthPx = widthPx,
                canvasHeightPx = heightPx,
            )

            val sampled = SpatialGridRenderer.sampleWindVelocityComponents(
                grid = grid,
                sliceIndex = sliceIndex,
                lat = lat,
                lon = lon,
                outVec = scratchVec,
            )

            if (!sampled) {
                respawn(i, widthPx, heightPx, randomInitialAge = false)
                continue
            }

            val vxKmh = scratchVec[0]
            val vyKmh = scratchVec[1]
            val spd = hypot(vxKmh.toDouble(), vyKmh.toDouble()).toFloat()
            speedKmh[i] = spd

            val effectiveScale = if (spd > 0.2f) {
                val visualSpeed = (spd * 0.85f + 5.5f).coerceAtMost(82f)
                (visualSpeed / spd) * pxPerKmhPerSec * clampedDt
            } else {
                0f
            }

            val nextX = x + vxKmh * effectiveScale
            val nextY = y + vyKmh * effectiveScale

            if (nextX < -24f || nextX > widthPx + 24f || nextY < -24f || nextY > heightPx + 24f) {
                respawn(i, widthPx, heightPx, randomInitialAge = false)
                continue
            }

            posX[i] = nextX
            posY[i] = nextY

            val head = (trailHead[i] + 1) % maxTrailLength
            trailHead[i] = head
            val base = i * maxTrailLength
            trailX[base + head] = nextX
            trailY[base + head] = nextY
            if (trailCount[i] < targetTrail) {
                trailCount[i]++
            } else if (trailCount[i] > targetTrail) {
                trailCount[i] = targetTrail
            }
        }
    }

    fun drawInto(scope: DrawScope, density: Float, zoom: Float = 7.5f) {
        val activeCount = activeCountForZoom(zoom)
        val targetTrail = activeTrailForZoom(zoom)
        val zoomStrokeScale = 0.92f + ((zoom - 4f) / 13f).coerceIn(0f, 1f) * 0.42f
        val baseStrokePx = (1.50f * density * zoomStrokeScale).coerceAtLeast(1.8f)

        for (i in 0 until activeCount) {
            val count = trailCount[i].coerceAtMost(targetTrail)
            if (count < 2) continue

            val lifeFrac = (age[i] / maxAge[i]).coerceIn(0f, 1f)
            val fadeIn = (lifeFrac / 0.16f).coerceIn(0f, 1f)
            val fadeOut = ((1f - lifeFrac) / 0.24f).coerceIn(0f, 1f)
            val lifeAlpha = fadeIn * fadeOut
            if (lifeAlpha <= 0.02f) continue

            val spd = speedKmh[i]
            val speedBoost = (0.48f + (spd / 55f).coerceIn(0f, 0.52f))
            val ribbonColor = when {
                spd >= 55f -> Color(0xFFFFE5A3)
                spd >= 30f -> Color(0xFFD7FAFF)
                else -> Color.White
            }

            val base = i * maxTrailLength
            val head = trailHead[i]

            for (stepIdx in 0 until count - 1) {
                val newerOffset = (head - stepIdx + maxTrailLength) % maxTrailLength
                val olderOffset = (head - stepIdx - 1 + maxTrailLength) % maxTrailLength

                val x1 = trailX[base + olderOffset]
                val y1 = trailY[base + olderOffset]
                val x2 = trailX[base + newerOffset]
                val y2 = trailY[base + newerOffset]

                // Skip accidental teleport jump if map panned dramatically
                if (kotlin.math.abs(x2 - x1) > 90f || kotlin.math.abs(y2 - y1) > 90f) continue

                val segmentFrac = 1f - (stepIdx.toFloat() / (count - 1).toFloat())
                val segAlpha = (lifeAlpha * speedBoost * segmentFrac * 0.86f).coerceIn(0f, 0.92f)
                val segWidth = baseStrokePx * (0.45f + 0.65f * segmentFrac)

                scope.drawLine(
                    color = ribbonColor.copy(alpha = segAlpha),
                    start = Offset(x1, y1),
                    end = Offset(x2, y2),
                    strokeWidth = segWidth,
                    cap = StrokeCap.Round,
                )
            }
        }
    }

    private fun respawn(index: Int, widthPx: Float, heightPx: Float, randomInitialAge: Boolean) {
        val x = rng.nextFloat() * widthPx
        val y = rng.nextFloat() * heightPx
        posX[index] = x
        posY[index] = y
        val life = 1.4f + rng.nextFloat() * 1.9f
        maxAge[index] = life
        age[index] = if (randomInitialAge) rng.nextFloat() * life else 0f
        speedKmh[index] = 0f

        val base = index * maxTrailLength
        trailHead[index] = 0
        trailCount[index] = 1
        trailX[base] = x
        trailY[base] = y
    }
}
