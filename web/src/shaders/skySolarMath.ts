import type { WeatherVisualCondition } from '../domain/models';

export type Rgb = [number, number, number];

export interface SkyVisualState {
  topColor: Rgb;
  midColor: Rgb;
  bottomColor: Rgb;
  cloudTopColor: Rgb;
  cloudBottomColor: Rgb;
  cloudDensity: number;
  cloudSpeed: number;
  starIntensity: number;
  sunGlowIntensity: number;
  sunElevationForHalo: number;
  twilightGlow: number;
  fogIntensity: number;
  rainIntensity: number;
  snowIntensity: number;
  lightningIntensity: number;
}

export interface GlassPaletteCss {
  fillTop: string;
  fillBottom: string;
  borderTop: string;
  borderBottom: string;
  pillFill: string;
  navBarFill: string;
}

function hex(h: number): Rgb {
  return [((h >> 16) & 255) / 255, ((h >> 8) & 255) / 255, (h & 255) / 255];
}

export function rgbToCss(c: Rgb, alpha = 1): string {
  const r = Math.round(c[0] * 255);
  const g = Math.round(c[1] * 255);
  const b = Math.round(c[2] * 255);
  return alpha >= 1 ? `rgb(${r},${g},${b})` : `rgba(${r},${g},${b},${alpha})`;
}

function lerpRgb(a: Rgb, b: Rgb, t: number): Rgb {
  const k = Math.max(0, Math.min(1, t));
  return [a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k];
}

function smoothstep(e0: number, e1: number, x: number): number {
  if (e0 === e1) return x < e0 ? 0 : 1;
  const t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
  return t * t * (3 - 2 * t);
}

function blendTriplet(
  day: [Rgb, Rgb, Rgb],
  twilight: [Rgb, Rgb, Rgb],
  night: [Rgb, Rgb, Rgb],
  dayFactor: number,
  twilightFactor: number,
): [Rgb, Rgb, Rgb] {
  return [
    lerpRgb(lerpRgb(night[0], day[0], dayFactor), twilight[0], twilightFactor),
    lerpRgb(lerpRgb(night[1], day[1], dayFactor), twilight[1], twilightFactor),
    lerpRgb(lerpRgb(night[2], day[2], dayFactor), twilight[2], twilightFactor),
  ];
}

export function computeSolarElevationNormalized(
  nowEpochSeconds: number,
  sunriseEpochSeconds: number,
  sunsetEpochSeconds: number,
): number {
  if (sunriseEpochSeconds <= 0 || sunsetEpochSeconds <= sunriseEpochSeconds) return 0.5;
  const dayLength = Math.max(3600, Math.min(82800, sunsetEpochSeconds - sunriseEpochSeconds));
  const solarNoon = sunriseEpochSeconds + dayLength * 0.5;
  const period = 86400;
  let relNow = nowEpochSeconds;
  const delta = relNow - solarNoon;
  if (Math.abs(delta) > period * 0.5) {
    relNow -= Math.round(delta / period) * period;
  }
  let raw: number;
  if (relNow >= sunriseEpochSeconds && relNow <= sunsetEpochSeconds) {
    const phase = Math.max(0, Math.min(1, (relNow - sunriseEpochSeconds) / dayLength));
    raw = Math.sin(phase * Math.PI);
  } else {
    const nightHalf = Math.max(1800, (period - dayLength) * 0.5);
    const dist = relNow < sunriseEpochSeconds ? sunriseEpochSeconds - relNow : relNow - sunsetEpochSeconds;
    const phase = Math.max(0, Math.min(1, dist / nightHalf));
    raw = -Math.sin(phase * Math.PI * 0.5);
  }
  return Number.isFinite(raw) ? Math.max(-1, Math.min(1, raw)) : 0.5;
}

export function resolveSkyVisualState(
  condition: WeatherVisualCondition,
  solarElevationNormalized: number,
): SkyVisualState {
  const clamped = Math.max(-1, Math.min(1, solarElevationNormalized));
  const effectiveElevation =
    condition === 'CLEAR_DAY' || condition === 'PARTLY_CLOUDY_DAY'
      ? Math.max(-0.04, clamped)
      : condition === 'CLEAR_NIGHT' || condition === 'PARTLY_CLOUDY_NIGHT'
        ? Math.min(0.04, clamped)
        : clamped;

  const dayFactor = smoothstep(-0.18, 0.34, effectiveElevation);
  const nightFactor = 1 - dayFactor;
  const twi = Math.max(0, Math.min(1, 1 - Math.abs((effectiveElevation - 0.01) / 0.28)));
  const crispTwilight = twi * twi * (3 - 2 * twi);

  let triplet: [Rgb, Rgb, Rgb];
  switch (condition) {
    case 'CLEAR_DAY':
      triplet = blendTriplet(
        [hex(0x14509e), hex(0x2b75ca), hex(0x5ba3e6)],
        [hex(0x1a3168), hex(0x4c5582), hex(0xd08262)],
        [hex(0x0a1633), hex(0x102042), hex(0x15284e)],
        dayFactor,
        crispTwilight,
      );
      break;
    case 'CLEAR_NIGHT':
      triplet = blendTriplet(
        [hex(0x14509e), hex(0x2b75ca), hex(0x5ba3e6)],
        [hex(0x13244d), hex(0x273966), hex(0x5e4e6e)],
        [hex(0x0a1633), hex(0x102042), hex(0x15284e)],
        dayFactor,
        crispTwilight * 0.85,
      );
      break;
    case 'PARTLY_CLOUDY_DAY':
      triplet = blendTriplet(
        [hex(0x215a99), hex(0x3e7ab8), hex(0x72a3ce)],
        [hex(0x223663), hex(0x525a7d), hex(0xc2836b)],
        [hex(0x0c1a38), hex(0x15284c), hex(0x1e3661)],
        dayFactor,
        crispTwilight * 0.9,
      );
      break;
    case 'PARTLY_CLOUDY_NIGHT':
      triplet = blendTriplet(
        [hex(0x215a99), hex(0x3e7ab8), hex(0x72a3ce)],
        [hex(0x172850), hex(0x2b3e68), hex(0x525478)],
        [hex(0x0c1a38), hex(0x14274b), hex(0x1d345e)],
        dayFactor,
        crispTwilight * 0.7,
      );
      break;
    case 'OVERCAST':
      triplet = blendTriplet(
        [hex(0x3a4e66), hex(0x51667e), hex(0x6b8096)],
        [hex(0x28344b), hex(0x424a62), hex(0x645f70)],
        [hex(0x141f35), hex(0x1d2c47), hex(0x283b5a)],
        dayFactor,
        crispTwilight * 0.55,
      );
      break;
    case 'FOG':
      triplet = blendTriplet(
        [hex(0x4d6073), hex(0x6a7d90), hex(0x889aa9)],
        [hex(0x323e52), hex(0x4f596c), hex(0x737480)],
        [hex(0x182438), hex(0x25354b), hex(0x33465e)],
        dayFactor,
        crispTwilight * 0.4,
      );
      break;
    case 'DRIZZLE':
      triplet = blendTriplet(
        [hex(0x2d435c), hex(0x415975), hex(0x58718c)],
        [hex(0x223047), hex(0x36455e), hex(0x4f5970)],
        [hex(0x121e33), hex(0x1b2c46), hex(0x253a59)],
        dayFactor,
        crispTwilight * 0.35,
      );
      break;
    case 'RAIN':
      triplet = blendTriplet(
        [hex(0x263b54), hex(0x37506b), hex(0x4c6682)],
        [hex(0x1d2b42), hex(0x2e3f59), hex(0x44526a)],
        [hex(0x101b2e), hex(0x182942), hex(0x223654)],
        dayFactor,
        crispTwilight * 0.3,
      );
      break;
    case 'HEAVY_RAIN':
      triplet = blendTriplet(
        [hex(0x1d2e45), hex(0x2b405b), hex(0x3c536e)],
        [hex(0x17243a), hex(0x25354e), hex(0x36465e)],
        [hex(0x0d1628), hex(0x15233a), hex(0x1e304d)],
        dayFactor,
        crispTwilight * 0.2,
      );
      break;
    case 'SNOW':
      triplet = blendTriplet(
        [hex(0x496482), hex(0x6682a0), hex(0x8aa4bc)],
        [hex(0x2e405e), hex(0x4a5b7a), hex(0x747d94)],
        [hex(0x15243d), hex(0x203554), hex(0x2d476b)],
        dayFactor,
        crispTwilight * 0.4,
      );
      break;
    case 'THUNDERSTORM':
      triplet = blendTriplet(
        [hex(0x1a223b), hex(0x263152), hex(0x354268)],
        [hex(0x141b32), hex(0x212b4a), hex(0x303b5e)],
        [hex(0x0b1124), hex(0x141d38), hex(0x1f2b4d)],
        dayFactor,
        crispTwilight * 0.2,
      );
      break;
  }

  const cloudTopColor =
    condition === 'CLEAR_DAY' || condition === 'PARTLY_CLOUDY_DAY'
      ? lerpRgb(hex(0xffd8bd), hex(0xf6faff), dayFactor)
      : condition === 'CLEAR_NIGHT' || condition === 'PARTLY_CLOUDY_NIGHT'
        ? hex(0x4a6491)
        : condition === 'OVERCAST'
          ? lerpRgb(hex(0x3b4f70), hex(0xc2d0df), dayFactor)
          : condition === 'FOG'
            ? lerpRgb(hex(0x4c607b), hex(0xd5e0ea), dayFactor)
            : condition === 'DRIZZLE' || condition === 'RAIN'
              ? lerpRgb(hex(0x334766), hex(0x93a8be), dayFactor)
              : condition === 'HEAVY_RAIN'
                ? lerpRgb(hex(0x293b57), hex(0x758ba3), dayFactor)
                : condition === 'SNOW'
                  ? lerpRgb(hex(0x536c8f), hex(0xdce7f2), dayFactor)
                  : lerpRgb(hex(0x273152), hex(0x5a688a), dayFactor);

  const cloudBottomColor =
    condition === 'CLEAR_DAY' || condition === 'PARTLY_CLOUDY_DAY'
      ? lerpRgb(hex(0x6b6580), hex(0xb5cde6), dayFactor)
      : condition === 'CLEAR_NIGHT' || condition === 'PARTLY_CLOUDY_NIGHT'
        ? hex(0x1e3154)
        : condition === 'OVERCAST'
          ? lerpRgb(hex(0x1c2942), hex(0x6d8096), dayFactor)
          : condition === 'FOG'
            ? lerpRgb(hex(0x2a3b54), hex(0x9fb0c0), dayFactor)
            : condition === 'DRIZZLE' || condition === 'RAIN'
              ? lerpRgb(hex(0x18263d), hex(0x536880), dayFactor)
              : condition === 'HEAVY_RAIN'
                ? lerpRgb(hex(0x121d30), hex(0x3d5169), dayFactor)
                : condition === 'SNOW'
                  ? lerpRgb(hex(0x253957), hex(0xa6bcd1), dayFactor)
                  : lerpRgb(hex(0x111830), hex(0x2d3759), dayFactor);

  const cloudDensityMap: Record<WeatherVisualCondition, number> = {
    CLEAR_DAY: 0.1,
    CLEAR_NIGHT: 0.08,
    PARTLY_CLOUDY_DAY: 0.48,
    PARTLY_CLOUDY_NIGHT: 0.44,
    OVERCAST: 0.84,
    FOG: 0.68,
    DRIZZLE: 0.78,
    RAIN: 0.86,
    HEAVY_RAIN: 0.95,
    SNOW: 0.76,
    THUNDERSTORM: 0.98,
  };

  const cloudSpeedMap: Record<WeatherVisualCondition, number> = {
    CLEAR_DAY: 0.012,
    CLEAR_NIGHT: 0.012,
    PARTLY_CLOUDY_DAY: 0.022,
    PARTLY_CLOUDY_NIGHT: 0.022,
    FOG: 0.01,
    OVERCAST: 0.026,
    SNOW: 0.026,
    DRIZZLE: 0.036,
    RAIN: 0.036,
    HEAVY_RAIN: 0.052,
    THUNDERSTORM: 0.052,
  };

  const isNightCond = condition === 'CLEAR_NIGHT' || condition === 'PARTLY_CLOUDY_NIGHT';
  const starBase =
    condition === 'CLEAR_NIGHT'
      ? 1.0
      : condition === 'PARTLY_CLOUDY_NIGHT'
        ? 0.68
        : condition === 'CLEAR_DAY'
          ? 0.75 * smoothstep(0.02, -0.35, effectiveElevation)
          : condition === 'PARTLY_CLOUDY_DAY'
            ? 0.45 * smoothstep(0.02, -0.35, effectiveElevation)
            : 0;
  const starIntensity = Math.max(
    0,
    Math.min(1, starBase * Math.max(smoothstep(0.08, -0.25, effectiveElevation), isNightCond ? 0.55 : 0)),
  );

  const sunGlowIntensity = Math.max(
    0,
    Math.min(
      1,
      condition === 'CLEAR_DAY'
        ? (0.55 + 0.45 * dayFactor) * (1 - nightFactor * 0.85)
        : condition === 'PARTLY_CLOUDY_DAY'
          ? (0.38 + 0.3 * dayFactor) * (1 - nightFactor * 0.85)
          : condition === 'FOG'
            ? 0.18 * dayFactor
            : 0,
    ),
  );

  const twilightGlow =
    condition === 'CLEAR_DAY' ||
    condition === 'CLEAR_NIGHT' ||
    condition === 'PARTLY_CLOUDY_DAY' ||
    condition === 'PARTLY_CLOUDY_NIGHT'
      ? crispTwilight * 0.85
      : condition === 'OVERCAST' || condition === 'FOG'
        ? crispTwilight * 0.35
        : crispTwilight * 0.18;

  return {
    topColor: triplet[0],
    midColor: triplet[1],
    bottomColor: triplet[2],
    cloudTopColor,
    cloudBottomColor,
    cloudDensity: cloudDensityMap[condition],
    cloudSpeed: cloudSpeedMap[condition],
    starIntensity,
    sunGlowIntensity,
    sunElevationForHalo: Math.max(-0.2, Math.min(1, effectiveElevation)),
    twilightGlow: Math.max(0, Math.min(1, twilightGlow)),
    fogIntensity: condition === 'FOG' ? 0.85 : condition === 'DRIZZLE' ? 0.2 : condition === 'SNOW' ? 0.25 : 0,
    rainIntensity:
      condition === 'DRIZZLE'
        ? 0.38
        : condition === 'RAIN'
          ? 0.72
          : condition === 'HEAVY_RAIN'
            ? 1.0
            : condition === 'THUNDERSTORM'
              ? 0.95
              : 0,
    snowIntensity: condition === 'SNOW' ? 0.92 : 0,
    lightningIntensity: condition === 'THUNDERSTORM' ? 1.0 : 0,
  };
}

export function weatherCardGradientCss(
  condition: WeatherVisualCondition,
  solarElevationNormalized: number,
): string {
  const s = resolveSkyVisualState(condition, solarElevationNormalized);
  return `linear-gradient(180deg, ${rgbToCss(s.topColor)}, ${rgbToCss(s.midColor)}, ${rgbToCss(s.bottomColor)})`;
}

export function glassPaletteFor(
  condition: WeatherVisualCondition,
  solarElevationNormalized: number,
): GlassPaletteCss {
  const isNight =
    solarElevationNormalized < -0.08 || condition === 'CLEAR_NIGHT' || condition === 'PARTLY_CLOUDY_NIGHT';
  if (isNight) {
    return {
      fillTop: 'rgba(15, 30, 58, 0.36)',
      fillBottom: 'rgba(9, 20, 42, 0.44)',
      borderTop: 'rgba(255, 255, 255, 0.11)',
      borderBottom: 'rgba(255, 255, 255, 0.05)',
      pillFill: 'rgba(16, 33, 64, 0.42)',
      navBarFill: 'rgba(8, 18, 38, 0.80)',
    };
  }
  if (
    condition === 'OVERCAST' ||
    condition === 'FOG' ||
    condition === 'DRIZZLE' ||
    condition === 'RAIN' ||
    condition === 'HEAVY_RAIN' ||
    condition === 'THUNDERSTORM'
  ) {
    return {
      fillTop: 'rgba(25, 39, 56, 0.38)',
      fillBottom: 'rgba(18, 29, 43, 0.45)',
      borderTop: 'rgba(255, 255, 255, 0.11)',
      borderBottom: 'rgba(255, 255, 255, 0.05)',
      pillFill: 'rgba(26, 41, 61, 0.42)',
      navBarFill: 'rgba(18, 28, 42, 0.82)',
    };
  }
  if (condition === 'SNOW') {
    return {
      fillTop: 'rgba(28, 50, 76, 0.34)',
      fillBottom: 'rgba(20, 39, 62, 0.41)',
      borderTop: 'rgba(255, 255, 255, 0.13)',
      borderBottom: 'rgba(255, 255, 255, 0.06)',
      pillFill: 'rgba(26, 49, 75, 0.38)',
      navBarFill: 'rgba(20, 37, 59, 0.78)',
    };
  }
  return {
    fillTop: 'rgba(17, 53, 102, 0.30)',
    fillBottom: 'rgba(12, 41, 80, 0.37)',
    borderTop: 'rgba(255, 255, 255, 0.13)',
    borderBottom: 'rgba(255, 255, 255, 0.06)',
    pillFill: 'rgba(15, 48, 92, 0.36)',
    navBarFill: 'rgba(13, 42, 82, 0.76)',
  };
}
