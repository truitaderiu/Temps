package cat.temps.app.ui.shaders

import android.graphics.RuntimeShader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import cat.temps.app.ui.icons.WeatherVisualCondition
import kotlinx.coroutines.isActive

private const val TRANSITION_MS = 550

/**
 * Full-bleed cinematic atmospheric weather sky background powered by Android API 34+ AGSL
 * [RuntimeShader].
 *
 * Renders Apple-Weather-caliber procedural atmospherics at locked 120Hz with 0 Compose
 * recompositions per frame:
 * - Physical Rayleigh zenith-to-horizon sky gradient + dual-band golden/coral twilight glow
 * - Soft off-center solar orb, Mie scattering corona, and drifting crepuscular light shafts
 * - Editorial deep night sky: 3-scale pixel-crisp pinpoint starfield with stellar color
 *   temperatures, diagonal Milky Way dust band, subtle horizon airglow, and occasional
 *   restrained shooting star streaks on clear nights
 * - 3-plane parallax volumetric clouds (high wind-sheared cirrus, perspective-foreshortened
 *   mid cumulus with directional sunlit silver/gold Mie rim lighting and shaded bellies,
 *   low foreground drift)
 * - Multi-pulse internal sheet lightning illuminating storm cloud volumes from within
 * - 3-depth diagonal rain streaks with misty lower-viewport wash & 3-depth bokeh snowfall
 *   with sinusoidal cross-breeze sway
 *
 * Falls back cleanly to a Compose vertical gradient if [RuntimeShader] is unavailable
 * (e.g. layout preview renderers).
 */
@Composable
fun WeatherSkyBackground(
    condition: WeatherVisualCondition,
    solarElevationNormalized: Float,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val target = remember(condition, solarElevationNormalized) {
        resolveSkyVisualState(condition, solarElevationNormalized)
    }

    val animSpecColor = remember { tween<androidx.compose.ui.graphics.Color>(TRANSITION_MS) }
    val animSpecFloat = remember { tween<Float>(TRANSITION_MS) }

    val topColor by animateColorAsState(target.topColor, animSpecColor, label = "skyTop")
    val midColor by animateColorAsState(target.midColor, animSpecColor, label = "skyMid")
    val bottomColor by animateColorAsState(target.bottomColor, animSpecColor, label = "skyBottom")
    val cloudTopColor by animateColorAsState(target.cloudTopColor, animSpecColor, label = "cloudTop")
    val cloudBottomColor by animateColorAsState(target.cloudBottomColor, animSpecColor, label = "cloudBottom")

    val cloudDensity by animateFloatAsState(target.cloudDensity, animSpecFloat, label = "cloudDensity")
    val cloudSpeed by animateFloatAsState(target.cloudSpeed, animSpecFloat, label = "cloudSpeed")
    val starIntensity by animateFloatAsState(target.starIntensity, animSpecFloat, label = "starIntensity")
    val sunGlow by animateFloatAsState(target.sunGlowIntensity, animSpecFloat, label = "sunGlow")
    val sunElevation by animateFloatAsState(target.sunElevationForHalo, animSpecFloat, label = "sunElev")
    val twilightGlow by animateFloatAsState(target.twilightGlow, animSpecFloat, label = "twilightGlow")
    val fogIntensity by animateFloatAsState(target.fogIntensity, animSpecFloat, label = "fogIntensity")
    val rainIntensity by animateFloatAsState(target.rainIntensity, animSpecFloat, label = "rainIntensity")
    val snowIntensity by animateFloatAsState(target.snowIntensity, animSpecFloat, label = "snowIntensity")
    val lightningIntensity by animateFloatAsState(target.lightningIntensity, animSpecFloat, label = "lightning")

    val runtimeShader = remember {
        runCatching { RuntimeShader(WEATHER_SKY_AGSL) }.getOrNull()
    }
    val timeSeconds = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animate, runtimeShader) {
        if (!animate || runtimeShader == null) return@LaunchedEffect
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

    Canvas(modifier = modifier.fillMaxSize()) {
        if (runtimeShader == null || size.width <= 0f || size.height <= 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(topColor, midColor, bottomColor),
                ),
            )
            return@Canvas
        }

        val currentTime = timeSeconds.floatValue
        val drawn = runCatching {
            runtimeShader.setFloatUniform("uResolution", size.width, size.height)
            runtimeShader.setFloatUniform("uTime", currentTime)
            runtimeShader.setFloatUniform("uTopColor", topColor.red, topColor.green, topColor.blue)
            runtimeShader.setFloatUniform("uMidColor", midColor.red, midColor.green, midColor.blue)
            runtimeShader.setFloatUniform("uBottomColor", bottomColor.red, bottomColor.green, bottomColor.blue)
            runtimeShader.setFloatUniform("uCloudTopColor", cloudTopColor.red, cloudTopColor.green, cloudTopColor.blue)
            runtimeShader.setFloatUniform("uCloudBottomColor", cloudBottomColor.red, cloudBottomColor.green, cloudBottomColor.blue)
            runtimeShader.setFloatUniform("uCloudDensity", cloudDensity)
            runtimeShader.setFloatUniform("uCloudSpeed", cloudSpeed)
            runtimeShader.setFloatUniform("uStarIntensity", starIntensity)
            runtimeShader.setFloatUniform("uSunGlow", sunGlow)
            runtimeShader.setFloatUniform("uSunElevation", sunElevation)
            runtimeShader.setFloatUniform("uTwilightGlow", twilightGlow)
            runtimeShader.setFloatUniform("uFogIntensity", fogIntensity)
            runtimeShader.setFloatUniform("uRainIntensity", rainIntensity)
            runtimeShader.setFloatUniform("uSnowIntensity", snowIntensity)
            runtimeShader.setFloatUniform("uLightningIntensity", lightningIntensity)

            drawRect(brush = ShaderBrush(runtimeShader))
        }.isSuccess

        if (!drawn) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(topColor, midColor, bottomColor),
                ),
            )
        }
    }
}

/**
 * Pure Skia AGSL (Android Graphics Shading Language) cinematic atmospheric sky shader.
 * Strict SkSL syntax: explicit float types (`float2`, `float3`, `half4`), constant loop bounds,
 * `fract`/`floor` periodicity without `mod`, pixel-calibrated crisp stars, perspective clouds,
 * and subtle OLED dithering.
 */
private const val WEATHER_SKY_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uTopColor;
uniform float3 uMidColor;
uniform float3 uBottomColor;
uniform float3 uCloudTopColor;
uniform float3 uCloudBottomColor;
uniform float uCloudDensity;
uniform float uCloudSpeed;
uniform float uStarIntensity;
uniform float uSunGlow;
uniform float uSunElevation;
uniform float uTwilightGlow;
uniform float uFogIntensity;
uniform float uRainIntensity;
uniform float uSnowIntensity;
uniform float uLightningIntensity;

float hash21(float2 p) {
    float2 q = fract(p * float2(123.34, 456.21));
    q += dot(q, q + 45.32);
    return fract(q.x * q.y);
}

float2 hash22(float2 p) {
    float n = sin(dot(p, float2(127.1, 311.7)));
    float m = sin(dot(p, float2(269.5, 183.3)));
    return fract(float2(n, m) * 43758.5453);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);

    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));

    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm4(float2 p) {
    float sum = 0.0;
    float amp = 0.52;
    float2 shift = float2(31.7, 17.3);
    for (int i = 0; i < 4; i++) {
        sum += amp * valueNoise(p);
        p = float2(p.x * 1.66 - p.y * 1.14, p.x * 1.14 + p.y * 1.66) + shift;
        amp *= 0.50;
    }
    return sum;
}

float fbm3(float2 p) {
    float sum = 0.0;
    float amp = 0.54;
    float2 shift = float2(19.4, 41.2);
    for (int i = 0; i < 3; i++) {
        sum += amp * valueNoise(p);
        p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62) + shift;
        amp *= 0.48;
    }
    return sum;
}

/**
 * Pixel-calibrated crisp astronomical star layer (zero chunky blurry dots on any DPI).
 * Returns RGB star emission with authentic stellar color temperature and organic scintillation.
 */
float3 pinpointStarLayer(
    float2 starUv,
    float resY,
    float scale,
    float densityThreshold,
    float maxPxRadius,
    float haloStrength,
    float time,
    float seedOffset
) {
    float2 gv = starUv * scale;
    float2 id = floor(gv);
    float2 f = fract(gv) - 0.5;

    float2 rnd = hash22(id + float2(seedOffset, seedOffset * 1.73));
    if (rnd.x < densityThreshold) {
        return float3(0.0);
    }

    float rMag = fract(rnd.y * 29.71);
    float rTemp = fract(rnd.x * 53.19);
    float2 starPos = (rnd - 0.5) * 0.74;
    float distCells = length(f - starPos);
    // Convert cell distance directly to screen pixels for razor-sharp pinpoints
    float cellPx = max(resY / scale, 1.0);
    float distPx = distCells * cellPx;

    float radiusPx = mix(0.65, maxPxRadius, rMag * rMag);
    float core = 1.0 - smoothstep(0.0, radiusPx, distPx);
    core = core * core;

    float halo = exp(-distPx * 0.65) * haloStrength * rMag;

    // Multi-frequency atmospheric scintillation
    float freqA = 0.9 + fract(rnd.x * 37.1) * 2.1;
    float freqB = 2.3 + fract(rnd.y * 17.9) * 2.7;
    float phaseA = rnd.y * 6.28318;
    float phaseB = rnd.x * 6.28318;
    float twinkle = 0.66 + 0.24 * sin(time * freqA + phaseA) + 0.10 * sin(time * freqB + phaseB);

    // Realistic stellar blackbody palette: O/B ice-blue -> A/F pure white -> G/K warm gold
    float3 coolBlue = float3(0.74, 0.87, 1.00);
    float3 pureWhite = float3(0.96, 0.98, 1.00);
    float3 warmGold = float3(1.00, 0.89, 0.74);
    float3 starTint = (rTemp < 0.5)
        ? mix(coolBlue, pureWhite, rTemp * 2.0)
        : mix(pureWhite, warmGold, (rTemp - 0.5) * 2.0);

    float brightness = (0.38 + 0.62 * rMag) * twinkle;
    return starTint * (core + halo) * brightness;
}

/**
 * Restrained rare shooting star streak (~every 16.5s on clear nights, active 0.72s).
 */
float3 shootingStar(float2 uv, float aspect, float time) {
    float cycle = 16.5;
    float tCycle = time - cycle * floor(time / cycle);
    // Active window: [3.2s, 3.92s] within each 16.5s cycle
    float progress = (tCycle - 3.2) / 0.72;
    if (progress <= 0.0 || progress >= 1.0) {
        return float3(0.0);
    }

    float idx = floor(time / cycle);
    float r1 = hash21(float2(idx, 13.7));
    float r2 = hash21(float2(idx, 41.3));
    float r3 = hash21(float2(idx, 79.1));

    // Start in upper sky, streak diagonally downward
    float2 startPos = float2((0.18 + 0.64 * r1) * aspect, 0.06 + 0.22 * r2);
    float dirSign = (r1 > 0.5) ? -1.0 : 1.0;
    float2 dir = normalize(float2(dirSign * (0.78 + 0.16 * r3), 0.34 + 0.16 * r2));
    float travelLen = 0.26 + 0.12 * r3;

    float2 curPos = float2(uv.x * aspect, uv.y);
    float2 headPos = startPos + dir * (progress * travelLen);
    float2 delta = curPos - headPos;

    float along = dot(delta, dir); // negative behind head, positive ahead
    float perp = abs(dot(delta, float2(-dir.y, dir.x)));

    float tailLen = 0.11 * sin(progress * 3.14159265);
    if (along > 0.008 || along < -tailLen - 0.01) {
        return float3(0.0);
    }

    float headEnv = smoothstep(0.004, -0.003, along);
    float tailDecay = exp(along / max(tailLen * 0.38, 0.005));
    float widthMask = exp(-perp * 520.0);
    float lifeFade = sin(progress * 3.14159265);

    float intensity = headEnv * tailDecay * widthMask * lifeFade * 0.85;
    return float3(0.90, 0.95, 1.0) * intensity;
}

/**
 * Single depth plane of wind-slanted rain streaks.
 */
float rainPlane(
    float2 uv,
    float aspect,
    float cols,
    float speed,
    float slant,
    float widthScale,
    float densityCutoff,
    float time,
    float seed
) {
    float2 p = float2(uv.x * aspect + uv.y * slant, uv.y);
    float2 grid = float2(p.x * cols, p.y * (cols * 0.17) - time * speed);
    float2 id = floor(grid);
    float2 f = fract(grid);

    float r = hash21(id + float2(seed, seed * 3.17));
    if (r < densityCutoff) {
        return 0.0;
    }

    float xCenter = 0.15 + 0.70 * fract(r * 17.31);
    float dx = abs(f.x - xCenter);
    float streakW = 1.0 - smoothstep(0.0, widthScale, dx);

    float yHead = 0.12 + 0.74 * fract(r * 43.87);
    float tailDist = yHead - f.y;
    float streakLen = smoothstep(0.0, 0.045, tailDist) * (1.0 - smoothstep(0.045, 0.52, tailDist));

    return streakW * streakLen * (0.45 + 0.55 * fract(r * 11.73));
}

/**
 * Single depth plane of bokeh snowflakes with sinusoidal cross-breeze sway.
 */
float snowPlane(
    float2 uv,
    float aspect,
    float scale,
    float speed,
    float swayAmp,
    float minRadius,
    float maxRadius,
    float softness,
    float densityCutoff,
    float time,
    float seed
) {
    float2 p = float2(uv.x * aspect, uv.y);
    p.y -= time * speed;
    p.x += sin(p.y * 2.2 + time * 0.65 + seed) * swayAmp
         + cos(p.y * 1.1 - time * 0.42 + seed * 1.7) * (swayAmp * 0.45);

    float2 gv = p * scale;
    float2 id = floor(gv);
    float2 f = fract(gv) - 0.5;

    float2 rnd = hash22(id + float2(seed, seed * 2.31));
    if (rnd.x < densityCutoff) {
        return 0.0;
    }

    float2 offset = float2(
        (rnd.x - 0.5) * 0.64 + sin(time * (0.9 + rnd.y * 0.7) + rnd.y * 6.28318) * 0.09,
        (rnd.y - 0.5) * 0.64
    );
    float dist = length(f - offset);
    float size = mix(minRadius, maxRadius, fract(rnd.x * 23.17));
    float flake = 1.0 - smoothstep(size * softness, size, dist);
    return flake * flake * (0.42 + 0.58 * fract(rnd.y * 13.71));
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / res;
    float aspect = res.x / res.y;
    float2 aspectUv = float2(uv.x * aspect, uv.y);

    // 1. Physical Rayleigh Zenith-to-Horizon Atmospheric Sky Gradient
    float yClamped = clamp(uv.y, 0.0, 1.0);
    float yOptical = pow(max(yClamped, 0.0001), 0.88);
    float3 sky = mix(uTopColor, uMidColor, smoothstep(0.0, 0.50, yOptical));
    sky = mix(sky, uBottomColor, smoothstep(0.40, 1.0, yOptical));

    // Subtle atmospheric Rayleigh scattering brighten near lower horizon on daytime skies
    float horizonScatter = pow(max(yClamped, 0.0001), 2.8) * (0.10 * (1.0 - uStarIntensity * 0.85));
    sky += mix(uBottomColor, float3(0.78, 0.89, 1.0), 0.35) * horizonScatter;

    // 2. Dual-Band Golden / Rose Twilight Horizon Glow
    if (uTwilightGlow > 0.005) {
        float lb = (uv.y - 0.90) * 3.6;
        float ua = (uv.y - 0.68) * 2.7;
        float sf = (uv.x - 0.74) * 1.9;
        float lowBand = exp(-(lb * lb));
        float upperArch = exp(-(ua * ua));
        float sideFocus = 0.62 + 0.38 * exp(-(sf * sf));
        float3 peachHorizon = float3(0.98, 0.58, 0.36);
        float3 roseArch = float3(0.68, 0.40, 0.56);
        sky += (peachHorizon * lowBand * 0.30 + roseArch * upperArch * 0.14) * sideFocus * uTwilightGlow;
    }

    // 3. Solar Orb, Mie Corona & Drifting Crepuscular Light Shafts
    float elevClamped = clamp(uSunElevation, 0.0, 1.0);
    float sunX = mix(0.84, 0.74, elevClamped);
    float sunY = mix(0.56, 0.14, elevClamped);
    float2 sunPosAspect = float2(sunX * aspect, sunY);
    float2 sunDelta = aspectUv - sunPosAspect;

    if (uSunGlow > 0.005) {
        float sunDist = length(sunDelta);
        float cloudAtten = 1.0 - clamp(uCloudDensity * 0.55, 0.0, 0.55);

        float orbCore = exp(-sunDist * 15.0) * 0.42;
        float innerCorona = exp(-sunDist * 5.2) * 0.28;
        float broadMie = exp(-sunDist * 1.55) * 0.24;

        // Subtle drifting crepuscular solar rays
        float theta = atan(sunDelta.y, sunDelta.x);
        float rayWave = 0.5 + 0.28 * sin(theta * 7.0 + uTime * 0.07)
                            + 0.22 * sin(theta * 13.0 - uTime * 0.045 + 1.3);
        float rayMask = pow(max(rayWave, 0.0001), 2.4) * exp(-sunDist * 2.3) * smoothstep(0.03, 0.14, sunDist);
        float crepuscular = rayMask * 0.14 * cloudAtten;

        float3 lowSunTint = float3(1.00, 0.72, 0.44);
        float3 highSunTint = float3(1.00, 0.97, 0.89);
        float3 sunTint = mix(lowSunTint, highSunTint, clamp(elevClamped * 1.45, 0.0, 1.0));

        sky += sunTint * ((orbCore + innerCorona) * cloudAtten + broadMie + crepuscular) * uSunGlow;
    }

    // 4. Editorial Deep Night Sky: Horizon Airglow + Milky Way + 3-Scale Pinpoint Stars + Rare Meteor
    if (uStarIntensity > 0.01) {
        float upperSky = 1.0 - smoothstep(0.05, 0.80, uv.y);

        // Faint nocturnal atmospheric airglow near lower horizon
        float ag = (uv.y - 0.96) * 4.2;
        float airglow = exp(-(ag * ag));
        sky += float3(0.06, 0.12, 0.22) * airglow * uStarIntensity * 0.55;

        // Ultra-subtle diagonal Milky Way galactic dust band with central dark rift
        float mwCoord = (uv.x * 0.82 + uv.y * 0.58) - 0.64;
        float mwEnvelope = exp(-mwCoord * mwCoord * 15.0) * upperSky;
        float mwGlowNoise = fbm3(aspectUv * 3.4 + float2(1.6, 0.9));
        float mwRift = exp(-mwCoord * mwCoord * 110.0) * valueNoise(aspectUv * 7.2 + float2(3.1, 2.2));
        float mwFinal = max(mwEnvelope * (0.45 + 0.75 * mwGlowNoise) - mwRift * 0.28, 0.0);
        sky += float3(0.15, 0.22, 0.39) * mwFinal * uStarIntensity * 0.34;

        // 3 depth scales of razor-sharp pixel-calibrated pinpoint stars
        float3 starsHero = pinpointStarLayer(aspectUv, res.y, 10.5, 0.88, 2.05, 0.34, uTime, 1.7);
        float3 starsMid  = pinpointStarLayer(aspectUv, res.y, 22.0, 0.81, 1.35, 0.12, uTime * 0.9, 9.3);
        float3 starsDeep = pinpointStarLayer(aspectUv, res.y, 44.0, 0.77, 0.95, 0.0,  uTime * 0.7, 21.4);

        float mwBoost = 1.0 + mwEnvelope * 0.75;
        float3 totalStars = (starsHero * 1.10 + starsMid * 0.68 + starsDeep * 0.36 * mwBoost) * upperSky * uStarIntensity;
        sky += totalStars;

        // Rare, tasteful shooting star on clear nights
        if (uStarIntensity > 0.55 && uCloudDensity < 0.38) {
            sky += shootingStar(uv, aspect, uTime) * upperSky * smoothstep(0.55, 0.85, uStarIntensity);
        }
    }

    // 5. Multi-Plane Parallax Volumetric Clouds (Cirrus + Directional-Lit Perspective Cumulus + Low Drift)
    float cloudCoverMask = 0.0;
    float midCloudDensityOut = 0.0;
    if (uCloudDensity > 0.02) {
        float density = clamp(uCloudDensity, 0.0, 1.0);
        // Perspective foreshortening: distant clouds near horizon compress horizontally
        float perspScale = 1.0 + pow(max(yClamped, 0.0001), 1.35) * 1.55;
        float2 pBase = float2(aspectUv.x * (0.92 + 0.18 * yClamped), uv.y * perspScale);

        // Direction toward sun for directional silver/gold Mie rim lighting
        float sunLen = max(length(sunDelta), 0.001);
        float2 towardSun = -(sunDelta / sunLen);

        // --- Plane 1: High wispy wind-sheared cirrus ---
        float cirrusDrift = uTime * uCloudSpeed * 0.42;
        float2 cirrusUv = float2(aspectUv.x * 1.35 - cirrusDrift, uv.y * 4.4 + 0.25);
        float cirrusWarp = valueNoise(cirrusUv * 1.4 + float2(2.3, 1.1));
        float cirrusNoise = fbm3(cirrusUv + float2(cirrusWarp * 0.65, -cirrusWarp * 0.25));
        float cirrusMask = smoothstep(0.56, 0.86, cirrusNoise)
                         * (1.0 - smoothstep(0.05, 0.56, uv.y))
                         * mix(0.28, 0.42, density);
        float3 cirrusColor = mix(uCloudTopColor, float3(0.98, 0.96, 0.94), uSunGlow * 0.35);
        sky = mix(sky, cirrusColor, cirrusMask * 0.42);

        // --- Plane 2: Mid sculptural cumulus with directional Mie rim lighting ---
        float midDrift = uTime * uCloudSpeed * 1.0;
        float2 midUv = float2(pBase.x * 1.65 - midDrift, pBase.y * 1.95 + 0.12);
        float nMid = fbm4(midUv);
        float nMidDetail = fbm3(midUv * 2.15 + float2(4.7 - midDrift * 0.35, -1.9));
        float midShapeRaw = nMid * 0.68 + nMidDetail * 0.32;

        // Directional self-shadow sample shifted slightly toward the sun
        float2 lightSampleOffset = float2(towardSun.x * 0.11, towardSun.y * 0.11 - 0.07);
        float nMidSun = fbm3(midUv + lightSampleOffset);
        float dirLight = clamp((nMid - nMidSun) * 2.6 + 0.48, 0.0, 1.0);

        float midThreshold = mix(0.73, 0.24, density);
        float midSoftness = mix(0.22, 0.38, density);
        float midShape = smoothstep(midThreshold, midThreshold + midSoftness, midShapeRaw);
        float midAltMask = (1.0 - smoothstep(0.16, 0.96, uv.y)) * smoothstep(-0.06, 0.10, uv.y);
        midCloudDensityOut = midShape * midAltMask * clamp(density * 1.14, 0.0, 0.96);

        // Vertical shading (brighter upper crests, deeper blue-gray shaded bellies)
        float verticalLight = smoothstep(0.26, 0.78, nMidDetail) * (1.0 - smoothstep(0.04, 0.76, uv.y));
        float ridgeFactor = clamp(mix(verticalLight, dirLight, 0.58), 0.0, 1.0);
        float3 midCloudCol = mix(uCloudBottomColor, uCloudTopColor, ridgeFactor);

        // Sunlit silver-gold Mie rim lighting on thin cloud edges near the sun
        float edgeBand = midShape * (1.0 - midShape) * 4.0;
        float sunProx = exp(-length(sunDelta) * 1.85);
        float3 rimTint = mix(float3(1.0, 0.84, 0.66), float3(1.0, 0.98, 0.93), clamp(elevClamped * 1.3, 0.0, 1.0));
        midCloudCol += rimTint * edgeBand * (0.16 + 0.52 * sunProx) * (uSunGlow + uTwilightGlow * 0.75);

        // Damp star visibility cleanly behind clouds
        sky = mix(sky, midCloudCol, midCloudDensityOut * 0.76);

        // --- Plane 3: Low foreground soft parallax cloud drift ---
        float lowDrift = uTime * uCloudSpeed * 1.62;
        float2 lowUv = float2(pBase.x * 2.45 - lowDrift + 5.3, pBase.y * 2.65 - 0.38);
        float nLow = fbm3(lowUv);
        float lowThreshold = mix(0.80, 0.34, density);
        float lowShape = smoothstep(lowThreshold, lowThreshold + 0.34, nLow);
        float lowAltMask = (1.0 - smoothstep(0.12, 0.88, uv.y)) * smoothstep(0.02, 0.24, uv.y);
        float lowCover = lowShape * lowAltMask * smoothstep(0.28, 0.95, density) * 0.54;

        float3 lowCloudCol = mix(uCloudBottomColor * 0.90, uCloudTopColor * 0.96, smoothstep(0.35, 0.82, nLow));
        sky = mix(sky, lowCloudCol, lowCover);

        cloudCoverMask = clamp(midCloudDensityOut + lowCover * 0.65, 0.0, 1.0);
    }

    // 6. Thunderstorm Multi-Pulse Internal Volumetric Sheet Lightning
    if (uLightningIntensity > 0.01) {
        float cycleA = 8.2;
        float tA = uTime - cycleA * floor(uTime / cycleA);
        // Realistic rapid leader + return stroke double-pulse + soft afterglow
        float b1 = (tA - 1.42) * 24.0;
        float b2 = (tA - 1.59) * 32.0;
        float b3 = (tA - 1.84) * 14.0;
        float p1 = exp(-(b1 * b1));
        float p2 = exp(-(b2 * b2)) * 0.88;
        float p3 = exp(-(b3 * b3)) * 0.35;
        float flashA = (p1 + p2 + p3) * uLightningIntensity;

        if (flashA > 0.004) {
            float idxA = floor(uTime / cycleA);
            float cx = 0.18 + 0.64 * hash21(float2(idxA, 3.71));
            float cy = 0.12 + 0.20 * hash21(float2(idxA, 8.93));
            float distA = length(float2((uv.x - cx) * aspect, uv.y - cy));
            // Volumetric internal scattering through cloud structure
            float coreGlow = exp(-distA * 4.4);
            float sheetGlow = exp(-distA * 1.9) * (0.35 + 0.65 * cloudCoverMask);
            float3 boltColor = mix(float3(0.68, 0.79, 1.0), float3(0.95, 0.97, 1.0), coreGlow);
            sky += boltColor * (sheetGlow * 0.65 + coreGlow * 0.45) * flashA;
        }

        // Secondary distant anvil flicker on an offset cycle so storms feel alive & unrepetitive
        float cycleB = 11.7;
        float tB = uTime - cycleB * floor(uTime / cycleB);
        float d1 = (tB - 6.10) * 22.0;
        float d2 = (tB - 6.26) * 28.0;
        float flashB = (exp(-(d1 * d1)) + exp(-(d2 * d2)) * 0.65)
                     * uLightningIntensity * 0.58;
        if (flashB > 0.004) {
            float idxB = floor(uTime / cycleB);
            float cxB = 0.15 + 0.70 * hash21(float2(idxB, 19.3));
            float cyB = 0.18 + 0.18 * hash21(float2(idxB, 27.1));
            float distB = length(float2((uv.x - cxB) * aspect, uv.y - cyB));
            float pocketB = exp(-distB * 2.4) * (0.40 + 0.60 * cloudCoverMask);
            sky += float3(0.70, 0.80, 1.0) * pocketB * flashB;
        }
    }

    // 7. Layered Atmospheric Fog / Mist Veil
    if (uFogIntensity > 0.01) {
        float2 fogUv1 = float2(aspectUv.x * 1.15 - uTime * 0.014, uv.y * 2.8);
        float2 fogUv2 = float2(aspectUv.x * 2.05 - uTime * 0.022 + 3.4, uv.y * 4.2);
        float mist = fbm3(fogUv1) * 0.65 + fbm3(fogUv2) * 0.35;
        float verticalFog = smoothstep(0.04, 0.86, uv.y);
        float3 fogColor = mix(uMidColor, uBottomColor, 0.68) + float3(0.08, 0.10, 0.13);
        sky = mix(sky, fogColor, verticalFog * (0.34 + 0.48 * mist) * uFogIntensity * 0.70);
    }

    // 8. 3-Depth Parallax Diagonal Rain Streaks + Lower-Viewport Mist Wash
    if (uRainIntensity > 0.01) {
        float rInt = clamp(uRainIntensity, 0.0, 1.0);
        float slant = mix(0.16, 0.23, rInt);
        float speedBoost = 1.0 + rInt * 0.45;

        // Foreground: bright, crisp, fast drops
        float rFore = rainPlane(uv, aspect, 32.0, 4.4 * speedBoost, slant * 1.08, 0.052, 0.79, uTime, 2.1);
        // Midground: medium streaks
        float rMid  = rainPlane(uv, aspect, 56.0, 3.3 * speedBoost, slant,        0.068, 0.73, uTime, 7.9);
        // Background: dense subtle rain curtain veil
        float rBack = rainPlane(uv, aspect, 92.0, 2.2 * speedBoost, slant * 0.90, 0.088, 0.66, uTime, 15.3);

        float rainAlpha = (rFore * 0.30 + rMid * 0.18 + rBack * 0.10) * rInt;
        float3 rainTint = mix(float3(0.74, 0.85, 0.97), float3(0.90, 0.95, 1.0), rFore * 0.55);
        sky = mix(sky, rainTint, clamp(rainAlpha, 0.0, 0.46));

        // Subtle misty rain spray near bottom of viewport
        float lowerMist = smoothstep(0.62, 1.0, uv.y) * rInt * 0.16;
        sky = mix(sky, uBottomColor + float3(0.08, 0.11, 0.15), lowerMist);
    }

    // 9. 3-Depth Bokeh Snowflakes with Sinusoidal Cross-Breeze Sway
    if (uSnowIntensity > 0.01) {
        float sInt = clamp(uSnowIntensity, 0.0, 1.0);
        // Foreground soft bokeh flakes (larger, gentle DOF falloff)
        float sFore = snowPlane(uv, aspect, 11.5, 0.185, 0.048, 0.065, 0.145, 0.08, 0.74, uTime, 3.7);
        // Midground crisp snow
        float sMid  = snowPlane(uv, aspect, 21.0, 0.125, 0.034, 0.045, 0.095, 0.22, 0.65, uTime, 11.4);
        // Distant delicate snowfall
        float sBack = snowPlane(uv, aspect, 38.0, 0.075, 0.020, 0.032, 0.068, 0.28, 0.58, uTime, 23.9);

        float snowAlpha = (sFore * 0.46 + sMid * 0.32 + sBack * 0.18) * sInt;
        sky = mix(sky, float3(0.95, 0.97, 1.0), clamp(snowAlpha, 0.0, 0.68));
    }

    // 10. Subtle micro-dither to prevent 8-bit OLED banding on deep twilight & midnight skies
    float dither = (hash21(fragCoord + fract(uTime) * 100.0) - 0.5) / 255.0;
    sky = clamp(sky + dither, 0.0, 1.0);

    return half4(half3(sky), 1.0);
}
"""
