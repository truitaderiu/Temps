package cat.temps.app.ui.shaders

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import cat.temps.app.R
import kotlinx.coroutines.isActive
import java.lang.ref.SoftReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Photographic 3D NASA Lunar Reconnaissance Orbiter (LRO) Moon renderer powered by an Android
 * API 34+ AGSL [RuntimeShader].
 *
 * Projects the official equirectangular NASA LRO moon albedo (`R.drawable.moon_lro_texture`) onto
 * an orthographic 3D unit sphere centered on the Earth-facing lunar near side (Tycho, Copernicus,
 * Mare Tranquillitatis, Oceanus Procellarum, Mare Crisium), illuminated by a physically grounded
 * Lommel-Seeliger + Oren-Nayar lunar regolith reflectance model with Northern Hemisphere phase
 * orientation (waxing = right side lit, waning = left side lit), subtle cool earthshine on the
 * dark limb, and an optional radial moonlight halo.
 *
 * The decoded texture [Bitmap] is shared across instances via a process-level [SoftReference]
 * cache so 30+ mini calendar moons render smoothly at 120Hz with zero GC churn.
 *
 * @param phaseFraction Synodic lunar phase in `[0.0, 1.0)`:
 *  - `0.00` = New Moon (backlit, earthshine only)
 *  - `0.25` = First Quarter (waxing, right half illuminated)
 *  - `0.50` = Full Moon (front-lit)
 *  - `0.75` = Last Quarter (waning, left half illuminated)
 * @param modifier Compose layout modifier (caller defines dimensions).
 * @param showAtmosphericGlow When `true`, renders a delicate radial moonlight halo around the
 *  illuminated limb (recommended for hero/detail views; disable for compact calendar thumbnails).
 */
@Composable
fun RealisticMoonView(
    phaseFraction: Double,
    modifier: Modifier = Modifier,
    showAtmosphericGlow: Boolean = true,
    skyTintColor: Color? = null,
    skyBlendStrength: Float = 0f,
    oscillate: Boolean = false,
) {
    val context = LocalContext.current
    val normalizedPhase = remember(phaseFraction) {
        val raw = if (phaseFraction.isNaN() || phaseFraction.isInfinite()) 0.5 else phaseFraction
        (((raw % 1.0) + 1.0) % 1.0).toFloat()
    }
    val clampedSkyBlend = if (skyTintColor != null) skyBlendStrength.coerceIn(0f, 1f) else 0f
    val skyColor = skyTintColor ?: Color(0xFF102042)

    val timeSeconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(oscillate) {
        if (!oscillate) {
            timeSeconds.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    timeSeconds.floatValue += deltaSec
                }
                lastNanos = frameNanos
            }
        }
    }

    val moonBitmap = remember(context) {
        MoonTextureCache.getOrLoad(context.resources)
    }

    val shaderState = remember(moonBitmap) {
        if (moonBitmap == null) {
            null
        } else {
            runCatching {
                val shader = RuntimeShader(REALISTIC_MOON_AGSL)
                val bitmapShader = BitmapShader(
                    moonBitmap,
                    Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP,
                )
                shader.setInputShader("uMoonTex", bitmapShader)
                MoonShaderHolder(
                    runtimeShader = shader,
                    texWidth = moonBitmap.width.toFloat(),
                    texHeight = moonBitmap.height.toFloat(),
                )
            }.getOrNull()
        }
    }

    Canvas(modifier = modifier) {
        val minDim = min(size.width, size.height)
        if (minDim <= 0f) return@Canvas

        // Leave gentle breathing room for the moonlight halo when enabled; fill ~95% when compact.
        val diskRadius = minDim * (if (showAtmosphericGlow) 0.415f else 0.475f)
        val t = if (oscillate) timeSeconds.floatValue else 0f
        val yawRad = if (oscillate) sin(t * 0.68f) * 0.145f else 0f
        val pitchRad = if (oscillate) sin(t * 0.43f + 0.7f) * 0.068f else 0f

        val drawn = if (shaderState != null) {
            runCatching {
                val rs = shaderState.runtimeShader
                rs.setFloatUniform("uResolution", size.width, size.height)
                rs.setFloatUniform("uTexSize", shaderState.texWidth, shaderState.texHeight)
                rs.setFloatUniform("uRadius", diskRadius)
                rs.setFloatUniform("uPhase", normalizedPhase)
                rs.setFloatUniform("uShowGlow", if (showAtmosphericGlow) 1f else 0f)
                rs.setFloatUniform("uSkyColor", skyColor.red, skyColor.green, skyColor.blue)
                rs.setFloatUniform("uSkyBlend", clampedSkyBlend)
                rs.setFloatUniform("uLibration", yawRad, pitchRad)
                drawRect(brush = ShaderBrush(rs))
            }.isSuccess
        } else {
            false
        }

        if (!drawn) {
            // Preview / software fallback
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val illum = (0.5 * (1.0 - cos(normalizedPhase * 2.0 * PI))).toFloat()
            if (showAtmosphericGlow) {
                val glowTint = lerp(Color(0xFFDCE6FA), skyColor, clampedSkyBlend * 0.55f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowTint.copy(alpha = (0.22f * illum + 0.04f) * (1f - clampedSkyBlend * 0.72f)),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = minDim * 0.5f,
                    ),
                    radius = minDim * 0.5f,
                    center = center,
                )
            }
            val darkColor = lerp(Color(0xFF1F2B44), skyColor, clampedSkyBlend * 0.75f)
                .copy(alpha = 1f - clampedSkyBlend * 0.90f)
            drawCircle(
                color = darkColor,
                radius = diskRadius,
                center = center,
            )
            val litColor = lerp(Color(0xFFE5E6E1), skyColor, clampedSkyBlend * 0.25f)
                .copy(alpha = (0.25f + 0.75f * illum) * (1f - clampedSkyBlend * 0.14f))
            drawCircle(
                color = litColor,
                radius = diskRadius * (0.2f + 0.8f * illum),
                center = center,
            )
        }
    }
}

private class MoonShaderHolder(
    val runtimeShader: RuntimeShader,
    val texWidth: Float,
    val texHeight: Float,
)

/**
 * Process-wide soft cache for the decoded NASA LRO moon texture so multiple [RealisticMoonView]
 * instances (e.g. a 30-day lunar phase calendar) share a single immutable GPU-ready [Bitmap].
 */
private object MoonTextureCache {
    @Volatile
    private var cachedRef: SoftReference<Bitmap>? = null

    fun getOrLoad(resources: Resources): Bitmap? {
        cachedRef?.get()?.takeIf { !it.isRecycled }?.let { return it }
        return synchronized(this) {
            cachedRef?.get()?.takeIf { !it.isRecycled }?.let { return@synchronized it }
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            runCatching {
                BitmapFactory.decodeResource(resources, R.drawable.moon_lro_texture, opts)
            }.getOrNull()?.also { decoded ->
                cachedRef = SoftReference(decoded)
            }
        }
    }
}

/**
 * Pure Skia AGSL 3D Spherical Lunar Reflectance Shader.
 *
 * Coordinate frame (Earth Northern Hemisphere observer):
 * - `+X`: screen right (lunar East, Mare Crisium / Mare Tranquillitatis)
 * - `+Y`: screen up (lunar North Pole; inverted from top-down `fragCoord.y`)
 * - `+Z`: toward observer (Earth-facing near-side center at `lon = 0`, `lat = 0`)
 *
 * Lighting:
 * - Sun direction `L = (sin(2*pi*phase), 0, -cos(2*pi*phase))`
 *   - `0.00` (New): `(0, 0, -1)` backlit
 *   - `0.25` (First Quarter, waxing): `(+1, 0, 0)` right half lit
 *   - `0.50` (Full): `(0, 0, +1)` front-lit
 *   - `0.75` (Last Quarter, waning): `(-1, 0, 0)` left half lit
 * - Lommel-Seeliger regolith scattering blended with subtle Oren-Nayar limb roll-off, subtle
 *   terminator micro-relief from local NASA albedo gradient, and cool slate-blue earthshine.
 * - Premultiplied alpha output for crisp artifact-free compositing over dynamic sky shaders.
 */
private const val REALISTIC_MOON_AGSL = """
uniform shader uMoonTex;
uniform float2 uResolution;
uniform float2 uTexSize;
uniform float uRadius;
uniform float uPhase;
uniform float uShowGlow;
uniform float3 uSkyColor;
uniform float uSkyBlend;
uniform float2 uLibration;

float luma(float3 c) {
    return dot(c, float3(0.299, 0.587, 0.114));
}

half4 main(float2 fragCoord) {
    float2 center = uResolution * 0.5;
    float radius = max(uRadius, 1.0);
    float2 p = (fragCoord - center) / radius;
    float r2 = dot(p, p);
    float r = sqrt(r2);

    float phi = uPhase * 6.28318530718;
    float3 L = float3(sin(phi), 0.0, -cos(phi));
    float ly = uLibration.x * 0.25;
    float lx = uLibration.y * 0.25;
    float cyl = cos(ly);
    float syl = sin(ly);
    float3 lYaw = float3(L.x * cyl + L.z * syl, L.y, -L.x * syl + L.z * cyl);
    float cxl = cos(lx);
    float sxl = sin(lx);
    float3 lEff = normalize(float3(
        lYaw.x,
        lYaw.y * cxl - lYaw.z * sxl,
        lYaw.y * sxl + lYaw.z * cxl
    ));

    float illuminationFrac = 0.5 * (1.0 - cos(phi));
    float sb = clamp(uSkyBlend, 0.0, 1.0);

    // Crisp 1.35px anti-aliased sphere limb
    float aa = max(1.35 / radius, 0.008);
    float diskAlpha = 1.0 - smoothstep(1.0 - aa, 1.0 + aa, r);

    // Optional delicate radial moonlight halo outside the lunar limb
    float glowAlpha = 0.0;
    float3 glowColor = float3(0.84, 0.90, 1.0);
    if (uShowGlow > 0.5) {
        float maxCanvasR = (0.5 * min(uResolution.x, uResolution.y)) / radius;
        float distOutside = max(r - 0.98, 0.0);
        // Directional bias toward the illuminated limb for natural phase-aware bloom
        float2 dir2d = (r > 0.001) ? float2(p.x / r, -p.y / r) : float2(0.0, 0.0);
        float limbBias = mix(0.68, 1.0, clamp(dot(dir2d, lEff.xy) * 0.5 + 0.5, 0.0, 1.0));
        float directionalWeight = mix(limbBias, 1.0, illuminationFrac);

        float softAura = exp(-distOutside * 6.2) * 0.30 + exp(-distOutside * 14.0) * 0.18;
        // Fade cleanly to 0 before canvas boundary so the glow never clips to a square
        float edgeFade = 1.0 - smoothstep(max(1.02, maxCanvasR * 0.72), max(1.05, maxCanvasR - 0.01), r);
        glowAlpha = softAura * edgeFade * directionalWeight * (0.14 + 0.86 * illuminationFrac);
        glowAlpha *= (1.0 - sb * 0.72);
        glowColor = mix(glowColor, clamp(uSkyColor * 1.35 + float3(0.15), 0.0, 1.0), sb * 0.55);
    }

    float3 diskColor = float3(0.0);
    float effectiveDiskAlpha = 0.0;
    if (diskAlpha > 0.001) {
        // Clamp radially inside 0.9995 so AA edge pixels stay cleanly on the unit hemisphere
        float2 pSafe = (r > 0.9995) ? (p / r) * 0.9995 : p;
        float nz = sqrt(max(0.0, 1.0 - dot(pSafe, pSafe)));
        float3 N = normalize(float3(pSafe.x, -pSafe.y, nz));

        // Rotate surface normal for subtle 3D lunar libration in dedicated view
        float cy = cos(uLibration.x);
        float sy = sin(uLibration.x);
        float3 nYaw = float3(
            N.x * cy + N.z * sy,
            N.y,
            -N.x * sy + N.z * cy
        );
        float cx = cos(uLibration.y);
        float sx = sin(uLibration.y);
        float3 nTex = float3(
            nYaw.x,
            nYaw.y * cx - nYaw.z * sx,
            nYaw.y * sx + nYaw.z * cx
        );

        // Orthographic sphere normal -> equirectangular UV centered on Earth-facing near side
        float lon = atan(nTex.x, nTex.z);
        float lat = asin(clamp(nTex.y, -1.0, 1.0));
        float u = clamp(0.5 + lon / 6.28318530718, 0.001, 0.999);
        float v = clamp(0.5 - lat / 3.14159265359, 0.001, 0.999);
        float2 texCoord = float2(u * uTexSize.x, v * uTexSize.y);

        float3 rawAlbedo = uMoonTex.eval(texCoord).rgb;

        // Subtle photographic tonal calibration: deepen maria and crisp bright highland ejecta
        float lum = luma(rawAlbedo);
        float3 tinted = mix(float3(lum), rawAlbedo, 0.78);
        float3 albedo = pow(max(tinted, float3(0.0001)), float3(1.16)) * 1.18;
        albedo = clamp(albedo, 0.0, 1.0);

        // Delicate terminator micro-relief from local NASA surface brightness gradient
        float lRight = luma(uMoonTex.eval(clamp(texCoord + float2(1.2, 0.0), float2(0.0), uTexSize - 1.0)).rgb);
        float lLeft  = luma(uMoonTex.eval(clamp(texCoord - float2(1.2, 0.0), float2(0.0), uTexSize - 1.0)).rgb);
        float lDown  = luma(uMoonTex.eval(clamp(texCoord + float2(0.0, 1.2), float2(0.0), uTexSize - 1.0)).rgb);
        float lUp    = luma(uMoonTex.eval(clamp(texCoord - float2(0.0, 1.2), float2(0.0), uTexSize - 1.0)).rgb);

        float rawMu0 = dot(N, lEff);
        float terminatorZone = exp(-rawMu0 * rawMu0 * 14.0);
        float3 bumpN = normalize(N + float3((lLeft - lRight) * 0.42, (lDown - lUp) * 0.42, 0.0) * terminatorZone);

        float mu0 = dot(bumpN, lEff);
        float mu = max(N.z, 0.02);

        // Soft solar angular penumbra across the terminator
        float sunMask = smoothstep(-0.065, 0.095, mu0);
        float posMu0 = max(mu0, 0.0);

        // Lommel-Seeliger dusty regolith scattering (flat full-moon brilliance, zero plastic hotspot)
        float lommelSeeliger = (posMu0 / max(posMu0 + mu, 0.001)) * 2.0;
        // Mild Oren-Nayar / diffuse blend for subtle spherical curvature near the limb
        float softLambert = (posMu0 > 0.0001) ? pow(posMu0, 0.72) : 0.0;
        float sunlitIntensity = mix(lommelSeeliger, softLambert, 0.22) * sunMask;

        // Warm-neutral moonlight tint (slightly creamy ivory on sunlit regolith)
        float3 sunlit = albedo * float3(1.03, 1.01, 0.96) * (sunlitIntensity * 1.16);

        // Cool slate-blue Earthshine on the unlit lunar night side (strongest at crescent/new moon)
        float earthshineLevel = mix(0.115, 0.195, 1.0 - illuminationFrac);
        float3 earthshine = albedo * float3(0.62, 0.74, 0.95) * earthshineLevel * (0.72 + 0.28 * mu);

        // Subtle dark-limb atmospheric separation so New Moon stays legible over midnight navy sky
        float rimBase = max(1.0 - clamp(N.z, 0.0, 1.0), 0.0001);
        float rimMask = pow(rimBase, 2.8);
        float3 darkRim = float3(0.46, 0.58, 0.78) * rimMask * (0.14 * (1.0 - sunMask));

        // Gentle warm-silver limb sheen on the sunlit edge
        float3 litRim = float3(0.95, 0.97, 1.0) * rimMask * sunMask * 0.08;

        float3 darkBase = earthshine * (1.0 - sunMask * 0.75) + darkRim;
        float3 litBase = sunlit + litRim;

        // Blend unlit hemisphere seamlessly into the live sky color like Apple Weather
        float darkFadeAlpha = mix(1.0, 0.10, sb);
        float litFadeAlpha = mix(1.0, 0.88, sb * 0.62);
        effectiveDiskAlpha = diskAlpha * mix(darkFadeAlpha, litFadeAlpha, sunMask);

        float3 blendedDark = mix(darkBase, uSkyColor * 0.92, sb * 0.75);
        float3 skyVeil = clamp(uSkyColor * 1.15 + float3(0.28), 0.0, 1.0);
        float3 blendedLit = mix(litBase, mix(litBase, skyVeil, 0.30), sb);
        diskColor = clamp(blendedLit + blendedDark, 0.0, 1.0);
    }

    // Premultiplied alpha compositing: sky-blended lunar sphere over soft radial glow
    float3 outRgb = diskColor * effectiveDiskAlpha + glowColor * glowAlpha * (1.0 - effectiveDiskAlpha);
    float outAlpha = effectiveDiskAlpha + glowAlpha * (1.0 - effectiveDiskAlpha);
    return half4(half3(clamp(outRgb, 0.0, 1.0)), half(clamp(outAlpha, 0.0, 1.0)));
}
"""
