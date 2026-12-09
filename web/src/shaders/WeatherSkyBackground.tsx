import React, { useEffect, useRef } from 'react';
import type { WeatherVisualCondition } from '../domain/models';
import { resolveSkyVisualState, rgbToCss, type SkyVisualState } from './skySolarMath';

const VERT_SRC = `
attribute vec2 aPos;
void main() {
  gl_Position = vec4(aPos, 0.0, 1.0);
}
`;

const FRAG_SRC = `
precision highp float;

uniform vec2 uResolution;
uniform float uTime;
uniform vec3 uTopColor;
uniform vec3 uMidColor;
uniform vec3 uBottomColor;
uniform vec3 uCloudTopColor;
uniform vec3 uCloudBottomColor;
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

float hash21(vec2 p) {
  vec2 q = fract(p * vec2(123.34, 456.21));
  q += dot(q, q + 45.32);
  return fract(q.x * q.y);
}

vec2 hash22(vec2 p) {
  float n = sin(dot(p, vec2(127.1, 311.7)));
  float m = sin(dot(p, vec2(269.5, 183.3)));
  return fract(vec2(n, m) * 43758.5453);
}

float valueNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm4(vec2 p) {
  float sum = 0.0;
  float amp = 0.52;
  vec2 shift = vec2(31.7, 17.3);
  for (int i = 0; i < 4; i++) {
    sum += amp * valueNoise(p);
    p = vec2(p.x * 1.66 - p.y * 1.14, p.x * 1.14 + p.y * 1.66) + shift;
    amp *= 0.50;
  }
  return sum;
}

float fbm3(vec2 p) {
  float sum = 0.0;
  float amp = 0.54;
  vec2 shift = vec2(19.4, 41.2);
  for (int i = 0; i < 3; i++) {
    sum += amp * valueNoise(p);
    p = vec2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62) + shift;
    amp *= 0.48;
  }
  return sum;
}

vec3 pinpointStarLayer(vec2 starUv, float resY, float scale, float densityThreshold, float maxPxRadius, float haloStrength, float time, float seedOffset) {
  vec2 gv = starUv * scale;
  vec2 id = floor(gv);
  vec2 f = fract(gv) - 0.5;
  vec2 rnd = hash22(id + vec2(seedOffset, seedOffset * 1.73));
  if (rnd.x < densityThreshold) return vec3(0.0);

  float rMag = fract(rnd.y * 29.71);
  float rTemp = fract(rnd.x * 53.19);
  vec2 starPos = (rnd - 0.5) * 0.74;
  float distCells = length(f - starPos);
  float cellPx = max(resY / scale, 1.0);
  float distPx = distCells * cellPx;

  float radiusPx = mix(0.65, maxPxRadius, rMag * rMag);
  float core = 1.0 - smoothstep(0.0, radiusPx, distPx);
  core = core * core;
  float halo = exp(-distPx * 0.65) * haloStrength * rMag;

  float freqA = 0.9 + fract(rnd.x * 37.1) * 2.1;
  float freqB = 2.3 + fract(rnd.y * 17.9) * 2.7;
  float twinkle = 0.66 + 0.24 * sin(time * freqA + rnd.y * 6.28318) + 0.10 * sin(time * freqB + rnd.x * 6.28318);

  vec3 coolBlue = vec3(0.74, 0.87, 1.00);
  vec3 pureWhite = vec3(0.96, 0.98, 1.00);
  vec3 warmGold = vec3(1.00, 0.89, 0.74);
  vec3 starTint = (rTemp < 0.5) ? mix(coolBlue, pureWhite, rTemp * 2.0) : mix(pureWhite, warmGold, (rTemp - 0.5) * 2.0);
  return starTint * (core + halo) * (0.38 + 0.62 * rMag) * twinkle;
}

vec3 shootingStar(vec2 uv, float aspect, float time) {
  float cycle = 16.5;
  float tCycle = time - cycle * floor(time / cycle);
  float progress = (tCycle - 3.2) / 0.72;
  if (progress <= 0.0 || progress >= 1.0) return vec3(0.0);

  float idx = floor(time / cycle);
  float r1 = hash21(vec2(idx, 13.7));
  float r2 = hash21(vec2(idx, 41.3));
  float r3 = hash21(vec2(idx, 79.1));

  vec2 startPos = vec2((0.18 + 0.64 * r1) * aspect, 0.06 + 0.22 * r2);
  float dirSign = (r1 > 0.5) ? -1.0 : 1.0;
  vec2 dir = normalize(vec2(dirSign * (0.78 + 0.16 * r3), 0.34 + 0.16 * r2));
  float travelLen = 0.26 + 0.12 * r3;

  vec2 curPos = vec2(uv.x * aspect, uv.y);
  vec2 headPos = startPos + dir * (progress * travelLen);
  vec2 delta = curPos - headPos;
  float along = dot(delta, dir);
  float perp = abs(dot(delta, vec2(-dir.y, dir.x)));
  float tailLen = 0.11 * sin(progress * 3.14159265);
  if (along > 0.008 || along < -tailLen - 0.01) return vec3(0.0);

  float headEnv = smoothstep(0.004, -0.003, along);
  float tailDecay = exp(along / max(tailLen * 0.38, 0.005));
  float widthMask = exp(-perp * 520.0);
  float lifeFade = sin(progress * 3.14159265);
  return vec3(0.90, 0.95, 1.0) * headEnv * tailDecay * widthMask * lifeFade * 0.85;
}

float rainPlane(vec2 uv, float aspect, float cols, float speed, float slant, float widthScale, float densityCutoff, float time, float seed) {
  vec2 p = vec2(uv.x * aspect + uv.y * slant, uv.y);
  vec2 grid = vec2(p.x * cols, p.y * (cols * 0.17) - time * speed);
  vec2 id = floor(grid);
  vec2 f = fract(grid);
  float r = hash21(id + vec2(seed, seed * 3.17));
  if (r < densityCutoff) return 0.0;
  float xCenter = 0.15 + 0.70 * fract(r * 17.31);
  float streakW = 1.0 - smoothstep(0.0, widthScale, abs(f.x - xCenter));
  float yHead = 0.12 + 0.74 * fract(r * 43.87);
  float tailDist = yHead - f.y;
  float streakLen = smoothstep(0.0, 0.045, tailDist) * (1.0 - smoothstep(0.045, 0.52, tailDist));
  return streakW * streakLen * (0.45 + 0.55 * fract(r * 11.73));
}

float snowPlane(vec2 uv, float aspect, float scale, float speed, float swayAmp, float minR, float maxR, float softness, float densityCutoff, float time, float seed) {
  vec2 p = vec2(uv.x * aspect, uv.y);
  p.y -= time * speed;
  p.x += sin(p.y * 2.2 + time * 0.65 + seed) * swayAmp + cos(p.y * 1.1 - time * 0.42 + seed * 1.7) * (swayAmp * 0.45);
  vec2 gv = p * scale;
  vec2 id = floor(gv);
  vec2 f = fract(gv) - 0.5;
  vec2 rnd = hash22(id + vec2(seed, seed * 2.31));
  if (rnd.x < densityCutoff) return 0.0;
  vec2 offset = vec2((rnd.x - 0.5) * 0.64 + sin(time * (0.9 + rnd.y * 0.7) + rnd.y * 6.28318) * 0.09, (rnd.y - 0.5) * 0.64);
  float dist = length(f - offset);
  float sz = mix(minR, maxR, fract(rnd.x * 23.17));
  float flake = 1.0 - smoothstep(sz * softness, sz, dist);
  return flake * flake * (0.42 + 0.58 * fract(rnd.y * 13.71));
}

void main() {
  vec2 res = max(uResolution, vec2(1.0, 1.0));
  // Flip Y so uv.y = 0 at top (matching AGSL fragCoord)
  vec2 fragCoord = vec2(gl_FragCoord.x, res.y - gl_FragCoord.y);
  vec2 uv = fragCoord / res;
  float aspect = res.x / res.y;
  vec2 aspectUv = vec2(uv.x * aspect, uv.y);

  // 1. Rayleigh zenith-to-horizon sky gradient
  float yClamped = clamp(uv.y, 0.0, 1.0);
  float yOptical = pow(max(yClamped, 0.0001), 0.88);
  vec3 sky = mix(uTopColor, uMidColor, smoothstep(0.0, 0.50, yOptical));
  sky = mix(sky, uBottomColor, smoothstep(0.40, 1.0, yOptical));
  float horizonScatter = pow(max(yClamped, 0.0001), 2.8) * (0.10 * (1.0 - uStarIntensity * 0.85));
  sky += mix(uBottomColor, vec3(0.78, 0.89, 1.0), 0.35) * horizonScatter;

  // 2. Twilight glow
  if (uTwilightGlow > 0.005) {
    float lb = (uv.y - 0.90) * 3.6;
    float ua = (uv.y - 0.68) * 2.7;
    float sf = (uv.x - 0.74) * 1.9;
    float sideFocus = 0.62 + 0.38 * exp(-(sf * sf));
    sky += (vec3(0.98, 0.58, 0.36) * exp(-(lb * lb)) * 0.30 + vec3(0.68, 0.40, 0.56) * exp(-(ua * ua)) * 0.14) * sideFocus * uTwilightGlow;
  }

  // 3. Solar orb & crepuscular rays
  float elevClamped = clamp(uSunElevation, 0.0, 1.0);
  float sunX = mix(0.84, 0.74, elevClamped);
  float sunY = mix(0.56, 0.14, elevClamped);
  vec2 sunPosAspect = vec2(sunX * aspect, sunY);
  vec2 sunDelta = aspectUv - sunPosAspect;

  if (uSunGlow > 0.005) {
    float sunDist = length(sunDelta);
    float cloudAtten = 1.0 - clamp(uCloudDensity * 0.55, 0.0, 0.55);
    float orbCore = exp(-sunDist * 15.0) * 0.42;
    float innerCorona = exp(-sunDist * 5.2) * 0.28;
    float broadMie = exp(-sunDist * 1.55) * 0.24;
    float theta = atan(sunDelta.y, sunDelta.x);
    float rayWave = 0.5 + 0.28 * sin(theta * 7.0 + uTime * 0.07) + 0.22 * sin(theta * 13.0 - uTime * 0.045 + 1.3);
    float crepuscular = pow(max(rayWave, 0.0001), 2.4) * exp(-sunDist * 2.3) * smoothstep(0.03, 0.14, sunDist) * 0.14 * cloudAtten;
    vec3 sunTint = mix(vec3(1.00, 0.72, 0.44), vec3(1.00, 0.97, 0.89), clamp(elevClamped * 1.45, 0.0, 1.0));
    sky += sunTint * ((orbCore + innerCorona) * cloudAtten + broadMie + crepuscular) * uSunGlow;
  }

  // 4. Night sky: airglow + Milky Way + pinpoint stars + shooting star
  if (uStarIntensity > 0.01) {
    float upperSky = 1.0 - smoothstep(0.05, 0.80, uv.y);
    float ag = (uv.y - 0.96) * 4.2;
    sky += vec3(0.06, 0.12, 0.22) * exp(-(ag * ag)) * uStarIntensity * 0.55;

    float mwCoord = (uv.x * 0.82 + uv.y * 0.58) - 0.64;
    float mwEnvelope = exp(-mwCoord * mwCoord * 15.0) * upperSky;
    float mwGlowNoise = fbm3(aspectUv * 3.4 + vec2(1.6, 0.9));
    float mwRift = exp(-mwCoord * mwCoord * 110.0) * valueNoise(aspectUv * 7.2 + vec2(3.1, 2.2));
    sky += vec3(0.15, 0.22, 0.39) * max(mwEnvelope * (0.45 + 0.75 * mwGlowNoise) - mwRift * 0.28, 0.0) * uStarIntensity * 0.34;

    vec3 starsHero = pinpointStarLayer(aspectUv, res.y, 10.5, 0.88, 2.05, 0.34, uTime, 1.7);
    vec3 starsMid  = pinpointStarLayer(aspectUv, res.y, 22.0, 0.81, 1.35, 0.12, uTime * 0.9, 9.3);
    vec3 starsDeep = pinpointStarLayer(aspectUv, res.y, 44.0, 0.77, 0.95, 0.0,  uTime * 0.7, 21.4);
    sky += (starsHero * 1.10 + starsMid * 0.68 + starsDeep * 0.36 * (1.0 + mwEnvelope * 0.75)) * upperSky * uStarIntensity;

    if (uStarIntensity > 0.55 && uCloudDensity < 0.38) {
      sky += shootingStar(uv, aspect, uTime) * upperSky * smoothstep(0.55, 0.85, uStarIntensity);
    }
  }

  // 5. Multi-plane parallax volumetric clouds
  float cloudCoverMask = 0.0;
  if (uCloudDensity > 0.02) {
    float density = clamp(uCloudDensity, 0.0, 1.0);
    float perspScale = 1.0 + pow(max(yClamped, 0.0001), 1.35) * 1.55;
    vec2 pBase = vec2(aspectUv.x * (0.92 + 0.18 * yClamped), uv.y * perspScale);
    vec2 towardSun = -(sunDelta / max(length(sunDelta), 0.001));

    float cirrusDrift = uTime * uCloudSpeed * 0.42;
    vec2 cirrusUv = vec2(aspectUv.x * 1.35 - cirrusDrift, uv.y * 4.4 + 0.25);
    float cirrusWarp = valueNoise(cirrusUv * 1.4 + vec2(2.3, 1.1));
    float cirrusMask = smoothstep(0.56, 0.86, fbm3(cirrusUv + vec2(cirrusWarp * 0.65, -cirrusWarp * 0.25)))
                     * (1.0 - smoothstep(0.05, 0.56, uv.y)) * mix(0.28, 0.42, density);
    sky = mix(sky, mix(uCloudTopColor, vec3(0.98, 0.96, 0.94), uSunGlow * 0.35), cirrusMask * 0.42);

    float midDrift = uTime * uCloudSpeed;
    vec2 midUv = vec2(pBase.x * 1.65 - midDrift, pBase.y * 1.95 + 0.12);
    float nMid = fbm4(midUv);
    float nMidDetail = fbm3(midUv * 2.15 + vec2(4.7 - midDrift * 0.35, -1.9));
    float midShapeRaw = nMid * 0.68 + nMidDetail * 0.32;
    float nMidSun = fbm3(midUv + vec2(towardSun.x * 0.11, towardSun.y * 0.11 - 0.07));
    float dirLight = clamp((nMid - nMidSun) * 2.6 + 0.48, 0.0, 1.0);

    float midThreshold = mix(0.73, 0.24, density);
    float midSoftness = mix(0.22, 0.38, density);
    float midShape = smoothstep(midThreshold, midThreshold + midSoftness, midShapeRaw);
    float midAltMask = (1.0 - smoothstep(0.16, 0.96, uv.y)) * smoothstep(-0.06, 0.10, uv.y);
    float midDensity = midShape * midAltMask * clamp(density * 1.14, 0.0, 0.96);

    float verticalLight = smoothstep(0.26, 0.78, nMidDetail) * (1.0 - smoothstep(0.04, 0.76, uv.y));
    vec3 midCloudCol = mix(uCloudBottomColor, uCloudTopColor, clamp(mix(verticalLight, dirLight, 0.58), 0.0, 1.0));
    float edgeBand = midShape * (1.0 - midShape) * 4.0;
    vec3 rimTint = mix(vec3(1.0, 0.84, 0.66), vec3(1.0, 0.98, 0.93), clamp(elevClamped * 1.3, 0.0, 1.0));
    midCloudCol += rimTint * edgeBand * (0.16 + 0.52 * exp(-length(sunDelta) * 1.85)) * (uSunGlow + uTwilightGlow * 0.75);
    sky = mix(sky, midCloudCol, midDensity * 0.76);

    float lowDrift = uTime * uCloudSpeed * 1.62;
    vec2 lowUv = vec2(pBase.x * 2.45 - lowDrift + 5.3, pBase.y * 2.65 - 0.38);
    float nLow = fbm3(lowUv);
    float lowThreshold = mix(0.80, 0.34, density);
    float lowCover = smoothstep(lowThreshold, lowThreshold + 0.34, nLow)
                   * (1.0 - smoothstep(0.12, 0.88, uv.y)) * smoothstep(0.02, 0.24, uv.y)
                   * smoothstep(0.28, 0.95, density) * 0.54;
    sky = mix(sky, mix(uCloudBottomColor * 0.90, uCloudTopColor * 0.96, smoothstep(0.35, 0.82, nLow)), lowCover);
    cloudCoverMask = clamp(midDensity + lowCover * 0.65, 0.0, 1.0);
  }

  // 6. Lightning
  if (uLightningIntensity > 0.01) {
    float cycleA = 8.2;
    float tA = uTime - cycleA * floor(uTime / cycleA);
    float b1 = (tA - 1.42) * 24.0;
    float b2 = (tA - 1.59) * 32.0;
    float b3 = (tA - 1.84) * 14.0;
    float flashA = (exp(-(b1 * b1)) + exp(-(b2 * b2)) * 0.88 + exp(-(b3 * b3)) * 0.35) * uLightningIntensity;
    if (flashA > 0.004) {
      float idxA = floor(uTime / cycleA);
      float cx = 0.18 + 0.64 * hash21(vec2(idxA, 3.71));
      float cy = 0.12 + 0.20 * hash21(vec2(idxA, 8.93));
      float distA = length(vec2((uv.x - cx) * aspect, uv.y - cy));
      float coreGlow = exp(-distA * 4.4);
      float sheetGlow = exp(-distA * 1.9) * (0.35 + 0.65 * cloudCoverMask);
      sky += mix(vec3(0.68, 0.79, 1.0), vec3(0.95, 0.97, 1.0), coreGlow) * (sheetGlow * 0.65 + coreGlow * 0.45) * flashA;
    }
  }

  // 7. Fog
  if (uFogIntensity > 0.01) {
    float mist = fbm3(vec2(aspectUv.x * 1.15 - uTime * 0.014, uv.y * 2.8)) * 0.65
               + fbm3(vec2(aspectUv.x * 2.05 - uTime * 0.022 + 3.4, uv.y * 4.2)) * 0.35;
    vec3 fogColor = mix(uMidColor, uBottomColor, 0.68) + vec3(0.08, 0.10, 0.13);
    sky = mix(sky, fogColor, smoothstep(0.04, 0.86, uv.y) * (0.34 + 0.48 * mist) * uFogIntensity * 0.70);
  }

  // 8. Rain
  if (uRainIntensity > 0.01) {
    float rInt = clamp(uRainIntensity, 0.0, 1.0);
    float slant = mix(0.16, 0.23, rInt);
    float sb = 1.0 + rInt * 0.45;
    float rFore = rainPlane(uv, aspect, 32.0, 4.4 * sb, slant * 1.08, 0.052, 0.79, uTime, 2.1);
    float rMid  = rainPlane(uv, aspect, 56.0, 3.3 * sb, slant,        0.068, 0.73, uTime, 7.9);
    float rBack = rainPlane(uv, aspect, 92.0, 2.2 * sb, slant * 0.90, 0.088, 0.66, uTime, 15.3);
    float rainAlpha = (rFore * 0.30 + rMid * 0.18 + rBack * 0.10) * rInt;
    sky = mix(sky, mix(vec3(0.74, 0.85, 0.97), vec3(0.90, 0.95, 1.0), rFore * 0.55), clamp(rainAlpha, 0.0, 0.46));
    sky = mix(sky, uBottomColor + vec3(0.08, 0.11, 0.15), smoothstep(0.62, 1.0, uv.y) * rInt * 0.16);
  }

  // 9. Snow
  if (uSnowIntensity > 0.01) {
    float sInt = clamp(uSnowIntensity, 0.0, 1.0);
    float sFore = snowPlane(uv, aspect, 11.5, 0.185, 0.048, 0.065, 0.145, 0.08, 0.74, uTime, 3.7);
    float sMid  = snowPlane(uv, aspect, 21.0, 0.125, 0.034, 0.045, 0.095, 0.22, 0.65, uTime, 11.4);
    float sBack = snowPlane(uv, aspect, 38.0, 0.075, 0.020, 0.032, 0.068, 0.28, 0.58, uTime, 23.9);
    sky = mix(sky, vec3(0.95, 0.97, 1.0), clamp((sFore * 0.46 + sMid * 0.32 + sBack * 0.18) * sInt, 0.0, 0.68));
  }

  // 10. Dither
  float dither = (hash21(fragCoord + fract(uTime) * 100.0) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(sky + dither, 0.0, 1.0), 1.0);
}
`;

function lerpNum(a: number, b: number, t: number) {
  return a + (b - a) * t;
}

function lerpSkyState(cur: SkyVisualState, target: SkyVisualState, t: number): SkyVisualState {
  const lc = (a: [number, number, number], b: [number, number, number]): [number, number, number] => [
    lerpNum(a[0], b[0], t),
    lerpNum(a[1], b[1], t),
    lerpNum(a[2], b[2], t),
  ];
  return {
    topColor: lc(cur.topColor, target.topColor),
    midColor: lc(cur.midColor, target.midColor),
    bottomColor: lc(cur.bottomColor, target.bottomColor),
    cloudTopColor: lc(cur.cloudTopColor, target.cloudTopColor),
    cloudBottomColor: lc(cur.cloudBottomColor, target.cloudBottomColor),
    cloudDensity: lerpNum(cur.cloudDensity, target.cloudDensity, t),
    cloudSpeed: lerpNum(cur.cloudSpeed, target.cloudSpeed, t),
    starIntensity: lerpNum(cur.starIntensity, target.starIntensity, t),
    sunGlowIntensity: lerpNum(cur.sunGlowIntensity, target.sunGlowIntensity, t),
    sunElevationForHalo: lerpNum(cur.sunElevationForHalo, target.sunElevationForHalo, t),
    twilightGlow: lerpNum(cur.twilightGlow, target.twilightGlow, t),
    fogIntensity: lerpNum(cur.fogIntensity, target.fogIntensity, t),
    rainIntensity: lerpNum(cur.rainIntensity, target.rainIntensity, t),
    snowIntensity: lerpNum(cur.snowIntensity, target.snowIntensity, t),
    lightningIntensity: lerpNum(cur.lightningIntensity, target.lightningIntensity, t),
  };
}

export const WeatherSkyBackground: React.FC<{
  condition: WeatherVisualCondition;
  solarElevationNormalized: number;
}> = ({ condition, solarElevationNormalized }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const targetRef = useRef<SkyVisualState>(resolveSkyVisualState(condition, solarElevationNormalized));
  const currentRef = useRef<SkyVisualState>(targetRef.current);

  useEffect(() => {
    targetRef.current = resolveSkyVisualState(condition, solarElevationNormalized);
  }, [condition, solarElevationNormalized]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const gl = canvas.getContext('webgl', { antialias: false, alpha: false, powerPreference: 'low-power' });
    if (!gl) return;

    const compile = (type: number, src: string) => {
      const sh = gl.createShader(type);
      if (!sh) return null;
      gl.shaderSource(sh, src);
      gl.compileShader(sh);
      if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) {
        gl.deleteShader(sh);
        return null;
      }
      return sh;
    };

    const vs = compile(gl.VERTEX_SHADER, VERT_SRC);
    const fs = compile(gl.FRAGMENT_SHADER, FRAG_SRC);
    if (!vs || !fs) return;

    const prog = gl.createProgram();
    if (!prog) return;
    gl.attachShader(prog, vs);
    gl.attachShader(prog, fs);
    gl.linkProgram(prog);
    if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) return;
    gl.useProgram(prog);

    const buf = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, buf);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
    const locPos = gl.getAttribLocation(prog, 'aPos');
    gl.enableVertexAttribArray(locPos);
    gl.vertexAttribPointer(locPos, 2, gl.FLOAT, false, 0, 0);

    const u = (name: string) => gl.getUniformLocation(prog, name);
    const locs = {
      res: u('uResolution'),
      time: u('uTime'),
      top: u('uTopColor'),
      mid: u('uMidColor'),
      bot: u('uBottomColor'),
      cTop: u('uCloudTopColor'),
      cBot: u('uCloudBottomColor'),
      cDens: u('uCloudDensity'),
      cSpd: u('uCloudSpeed'),
      star: u('uStarIntensity'),
      sunG: u('uSunGlow'),
      sunE: u('uSunElevation'),
      twi: u('uTwilightGlow'),
      fog: u('uFogIntensity'),
      rain: u('uRainIntensity'),
      snow: u('uSnowIntensity'),
      lit: u('uLightningIntensity'),
    };

    const resize = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 1.5);
      const w = Math.max(1, Math.floor(canvas.clientWidth * dpr));
      const h = Math.max(1, Math.floor(canvas.clientHeight * dpr));
      if (canvas.width !== w || canvas.height !== h) {
        canvas.width = w;
        canvas.height = h;
        gl.viewport(0, 0, w, h);
      }
    };
    resize();
    window.addEventListener('resize', resize);

    let rafId = 0;
    let elapsed = 0;
    let lastTs = performance.now();

    const frame = (ts: number) => {
      const dt = Math.min(0.05, Math.max(0, (ts - lastTs) / 1000));
      lastTs = ts;
      elapsed += dt;
      resize();

      const blend = 1 - Math.exp(-dt * 4.5);
      currentRef.current = lerpSkyState(currentRef.current, targetRef.current, blend);
      const s = currentRef.current;

      gl.uniform2f(locs.res, canvas.width, canvas.height);
      gl.uniform1f(locs.time, elapsed);
      gl.uniform3fv(locs.top, s.topColor);
      gl.uniform3fv(locs.mid, s.midColor);
      gl.uniform3fv(locs.bot, s.bottomColor);
      gl.uniform3fv(locs.cTop, s.cloudTopColor);
      gl.uniform3fv(locs.cBot, s.cloudBottomColor);
      gl.uniform1f(locs.cDens, s.cloudDensity);
      gl.uniform1f(locs.cSpd, s.cloudSpeed);
      gl.uniform1f(locs.star, s.starIntensity);
      gl.uniform1f(locs.sunG, s.sunGlowIntensity);
      gl.uniform1f(locs.sunE, s.sunElevationForHalo);
      gl.uniform1f(locs.twi, s.twilightGlow);
      gl.uniform1f(locs.fog, s.fogIntensity);
      gl.uniform1f(locs.rain, s.rainIntensity);
      gl.uniform1f(locs.snow, s.snowIntensity);
      gl.uniform1f(locs.lit, s.lightningIntensity);

      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
      rafId = requestAnimationFrame(frame);
    };
    rafId = requestAnimationFrame(frame);

    return () => {
      cancelAnimationFrame(rafId);
      window.removeEventListener('resize', resize);
    };
  }, []);

  const fallback = resolveSkyVisualState(condition, solarElevationNormalized);
  return (
    <canvas
      ref={canvasRef}
      style={{
        position: 'fixed',
        inset: 0,
        width: '100%',
        height: '100%',
        zIndex: 0,
        pointerEvents: 'none',
        background: `linear-gradient(180deg, ${rgbToCss(fallback.topColor)}, ${rgbToCss(fallback.midColor)}, ${rgbToCss(fallback.bottomColor)})`,
      }}
    />
  );
};
