import type { MoonData, MoonDayPoint, MoonPhaseType, SolarTwilightTimes } from '../domain/models';
import { localDateIsoInZone } from '../domain/formatting';

const SYNODIC_MONTH_DAYS = 29.530588861;
const EARTH_EQUATORIAL_RADIUS_KM = 6378.14;
const AU_IN_KM = 149_597_870.7;
const REFRACTION_DEG = 0.5667;
const DELTA_T_SECONDS = 69.2;
const DEG_TO_RAD = Math.PI / 180;
const RAD_TO_DEG = 180 / Math.PI;
const SUNRISE_ALTITUDE_DEG = -0.8333;
const CIVIL_TWILIGHT_ALTITUDE_DEG = -6.0;

function normalizeDegrees(deg: number): number {
  const m = deg % 360;
  return m < 0 ? m + 360 : m;
}

function clamp(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

function epochSecondsToJd(epochSeconds: number): number {
  return epochSeconds / 86400 + 2440587.5;
}

function jdToEpochSeconds(jd: number): number {
  return Math.round((jd - 2440587.5) * 86400);
}

function greenwichMeanSiderealTimeDeg(jd: number): number {
  const t = (jd - 2451545.0) / 36525.0;
  const gmst =
    280.46061837 +
    360.98564736629 * (jd - 2451545.0) +
    0.000387933 * t * t -
    (t * t * t) / 38_710_000.0;
  return normalizeDegrees(gmst);
}

function bisectZeroCrossing(
  startEpoch: number,
  endEpoch: number,
  rising: boolean,
  evalFn: (t: number) => number,
): number {
  let lo = startEpoch;
  let hi = endEpoch;
  for (let i = 0; i < 12; i++) {
    const mid = Math.floor(lo + (hi - lo) / 2);
    const val = evalFn(mid);
    if (rising) {
      if (val < 0) lo = mid;
      else hi = mid;
    } else {
      if (val >= 0) lo = mid;
      else hi = mid;
    }
  }
  return Math.floor(lo + (hi - lo) / 2);
}

const TABLE_47A: Array<[number, number, number, number, number, number]> = [
  [0, 0, 1, 0, 6288774, -20905355],
  [2, 0, -1, 0, 1274027, -3699111],
  [2, 0, 0, 0, 658314, -2955968],
  [0, 0, 2, 0, 213618, -569925],
  [0, 1, 0, 0, -185116, 48888],
  [0, 0, 0, 2, -114332, -3149],
  [2, 0, -2, 0, 58793, 246158],
  [2, -1, -1, 0, 57066, -152138],
  [2, 0, 1, 0, 53322, -170733],
  [2, -1, 0, 0, 45758, -204586],
  [0, 1, -1, 0, -40923, -129620],
  [1, 0, 0, 0, -34720, 108743],
  [0, 1, 1, 0, -30383, 104755],
  [2, 0, 0, -2, 15327, 10321],
  [0, 0, 1, 2, -12528, 0],
  [0, 0, 1, -2, 10980, 79661],
  [4, 0, -1, 0, 10675, -34782],
  [0, 0, 3, 0, 10034, -23210],
  [4, 0, -2, 0, 8548, -21636],
  [2, 1, -1, 0, -7888, 24208],
  [2, 1, 0, 0, -6766, 30824],
  [1, 0, -1, 0, -5163, -8379],
  [1, 1, 0, 0, 4987, -16675],
  [2, -1, 1, 0, 4036, -12831],
  [2, 0, 2, 0, 3994, -10445],
  [4, 0, 0, 0, 3861, -11650],
  [2, 0, -3, 0, 3665, 14403],
  [0, 1, -2, 0, -2689, -7003],
];

const TABLE_47B: Array<[number, number, number, number, number]> = [
  [0, 0, 0, 1, 5128122],
  [0, 0, 1, 1, 280602],
  [0, 0, 1, -1, 277693],
  [2, 0, 0, -1, 173237],
  [2, 0, -1, 1, 55413],
  [2, 0, -1, -1, 46271],
  [2, 0, 0, 1, 32573],
  [0, 0, 2, 1, 17198],
  [2, 0, 1, -1, 9266],
  [0, 0, 2, -1, 8822],
  [2, -1, 0, -1, 8216],
  [2, 0, -2, -1, 4324],
  [2, 0, 1, 1, 4200],
  [2, 1, 0, -1, -3359],
  [2, -1, -1, 1, 2463],
  [2, -1, 0, 1, 2211],
  [2, -1, -1, -1, 2065],
  [0, 1, -1, -1, -1870],
];

function computeLunarPosition(jd: number) {
  const t = (jd - 2451545.0) / 36525.0;
  const t2 = t * t;
  const t3 = t2 * t;
  const t4 = t3 * t;

  const lPrime = normalizeDegrees(
    218.3164477 + 481267.88123421 * t - 0.0015786 * t2 + t3 / 538841 - t4 / 65194000,
  );
  const d =
    normalizeDegrees(297.8501921 + 445267.1114034 * t - 0.0018819 * t2 + t3 / 545868 - t4 / 113065000) *
    DEG_TO_RAD;
  const m =
    normalizeDegrees(357.5291092 + 35999.0502909 * t - 0.0001536 * t2 + t3 / 24490000) * DEG_TO_RAD;
  const mPrime =
    normalizeDegrees(134.9633964 + 477198.8675055 * t + 0.0087414 * t2 + t3 / 69699 - t4 / 14712000) *
    DEG_TO_RAD;
  const f =
    normalizeDegrees(93.272095 + 483202.0175233 * t - 0.0036539 * t2 - t3 / 3526000 + t4 / 863310000) *
    DEG_TO_RAD;

  const a1 = normalizeDegrees(119.75 + 131.849 * t) * DEG_TO_RAD;
  const a2 = normalizeDegrees(53.09 + 479264.29 * t) * DEG_TO_RAD;
  const a3 = normalizeDegrees(313.45 + 481266.484 * t) * DEG_TO_RAD;
  const e = 1.0 - 0.002516 * t - 0.0000074 * t2;
  const e2 = e * e;

  let sumL = 0;
  let sumR = 0;
  for (const [td, tm, tmp, tf, lonC, distC] of TABLE_47A) {
    const arg = td * d + tm * m + tmp * mPrime + tf * f;
    const ef = Math.abs(tm) === 1 ? e : Math.abs(tm) === 2 ? e2 : 1;
    if (lonC !== 0) sumL += lonC * ef * Math.sin(arg);
    if (distC !== 0) sumR += distC * ef * Math.cos(arg);
  }
  sumL += 3958 * Math.sin(a1) + 1962 * Math.sin(lPrime * DEG_TO_RAD - f) + 318 * Math.sin(a2);

  let sumB = 0;
  for (const [td, tm, tmp, tf, latC] of TABLE_47B) {
    const arg = td * d + tm * m + tmp * mPrime + tf * f;
    const ef = Math.abs(tm) === 1 ? e : Math.abs(tm) === 2 ? e2 : 1;
    sumB += latC * ef * Math.sin(arg);
  }
  sumB +=
    -2235 * Math.sin(lPrime * DEG_TO_RAD) +
    382 * Math.sin(a3) +
    175 * Math.sin(a1 - f) +
    175 * Math.sin(a1 + f) +
    127 * Math.sin(lPrime * DEG_TO_RAD - mPrime) -
    115 * Math.sin(lPrime * DEG_TO_RAD + mPrime);

  return {
    longitudeDeg: normalizeDegrees(lPrime + sumL / 1_000_000),
    latitudeDeg: sumB / 1_000_000,
    distanceKm: 385_000.56 + sumR / 1000,
  };
}

function computeSolarEclipticPosition(jd: number) {
  const t = (jd - 2451545.0) / 36525.0;
  const t2 = t * t;
  const l0 = normalizeDegrees(280.46646 + 36000.76983 * t + 0.0003032 * t2);
  const mDeg = normalizeDegrees(357.52911 + 35999.05029 * t - 0.0001537 * t2);
  const mRad = mDeg * DEG_TO_RAD;
  const ecc = 0.016708634 - 0.000042037 * t - 0.0000001267 * t2;

  const eqCenter =
    (1.914602 - 0.004817 * t - 0.000014 * t2) * Math.sin(mRad) +
    (0.019993 - 0.000101 * t) * Math.sin(2 * mRad) +
    0.000289 * Math.sin(3 * mRad);

  const trueLonDeg = normalizeDegrees(l0 + eqCenter);
  const trueAnomalyRad = (mDeg + eqCenter) * DEG_TO_RAD;
  const distanceAu = (1.000001018 * (1 - ecc * ecc)) / (1 + ecc * Math.cos(trueAnomalyRad));
  const omegaRad = normalizeDegrees(125.04 - 1934.136 * t) * DEG_TO_RAD;
  const apparentLonDeg = normalizeDegrees(trueLonDeg - 0.00569 - 0.00478 * Math.sin(omegaRad));

  return { longitudeDeg: apparentLonDeg, distanceAu };
}

function classifyPhase(phaseFraction: number): MoonPhaseType {
  const p = ((phaseFraction % 1) + 1) % 1;
  if (p < 0.03 || p >= 0.97) return 'NEW_MOON';
  if (p < 0.22) return 'WAXING_CRESCENT';
  if (p < 0.28) return 'FIRST_QUARTER';
  if (p < 0.47) return 'WAXING_GIBBOUS';
  if (p < 0.53) return 'FULL_MOON';
  if (p < 0.72) return 'WANING_GIBBOUS';
  if (p < 0.78) return 'LAST_QUARTER';
  return 'WANING_CRESCENT';
}

export function computeMoonState(epochSeconds: number) {
  const jd = epochSecondsToJd(epochSeconds);
  const moon = computeLunarPosition(jd);
  const sun = computeSolarEclipticPosition(jd);
  const deltaLonDeg = normalizeDegrees(moon.longitudeDeg - sun.longitudeDeg);
  const cosPsi = clamp(
    Math.cos(moon.latitudeDeg * DEG_TO_RAD) * Math.cos(deltaLonDeg * DEG_TO_RAD),
    -1,
    1,
  );
  const psiRad = Math.acos(cosPsi);
  const sunDistKm = sun.distanceAu * AU_IN_KM;
  const phaseAngleRad = Math.atan2(sunDistKm * Math.sin(psiRad), moon.distanceKm - sunDistKm * cosPsi);
  const illuminatedFraction = clamp((1 + Math.cos(phaseAngleRad)) / 2, 0, 1);
  const illuminationPercent = clamp(Math.round(illuminatedFraction * 100), 0, 100);
  const phaseFraction = clamp(deltaLonDeg / 360, 0, 1);

  return {
    phaseType: classifyPhase(phaseFraction),
    phaseFraction: Math.round(phaseFraction * 10000) / 10000,
    illuminationPercent,
    distanceKm: moon.distanceKm,
  };
}

function computeExactMoonPhaseEpochSeconds(k: number): number {
  const t = k / 1236.85;
  const t2 = t * t;
  const t3 = t2 * t;
  const t4 = t3 * t;
  let jde =
    2451550.09766 +
    SYNODIC_MONTH_DAYS * k +
    0.00015437 * t2 -
    0.00000015 * t3 +
    0.00000000073 * t4;

  const e = 1 - 0.002516 * t - 0.0000074 * t2;
  const e2 = e * e;
  const m = normalizeDegrees(2.5534 + 29.1053567 * k - 0.0000014 * t2 - 0.00000011 * t3) * DEG_TO_RAD;
  const mp =
    normalizeDegrees(201.5643 + 385.81693528 * k + 0.0107582 * t2 + 0.00001238 * t3 - 0.000000058 * t4) *
    DEG_TO_RAD;
  const f =
    normalizeDegrees(160.7108 + 390.67050284 * k - 0.0016118 * t2 - 0.00000227 * t3 + 0.000000011 * t4) *
    DEG_TO_RAD;
  const omega = normalizeDegrees(124.7746 - 1.56375588 * k + 0.0020672 * t2 + 0.00000215 * t3) * DEG_TO_RAD;

  const frac = k - Math.floor(k);
  const isFull = frac >= 0.25 && frac <= 0.75;
  const c1 = isFull ? -0.40614 : -0.4072;
  const c2 = isFull ? 0.17302 : 0.17241;
  const c3 = isFull ? 0.01614 : 0.01608;
  const c4 = isFull ? 0.01043 : 0.01039;
  const c5 = isFull ? 0.00734 : 0.00739;
  const c6 = isFull ? -0.00515 : -0.00514;
  const c7 = isFull ? 0.00209 : 0.00208;

  const corr =
    c1 * Math.sin(mp) +
    c2 * e * Math.sin(m) +
    c3 * Math.sin(2 * mp) +
    c4 * Math.sin(2 * f) +
    c5 * e * Math.sin(mp - m) +
    c6 * e * Math.sin(mp + m) +
    c7 * e2 * Math.sin(2 * m) -
    0.00111 * Math.sin(mp - 2 * f) -
    0.00057 * Math.sin(mp + 2 * f) +
    0.00056 * e * Math.sin(2 * mp + m) -
    0.00042 * Math.sin(3 * mp) +
    0.00042 * e * Math.sin(m + 2 * f) +
    0.00038 * e * Math.sin(m - 2 * f) -
    0.00024 * e * Math.sin(2 * mp - m) -
    0.00017 * Math.sin(omega);

  jde += corr;
  return jdToEpochSeconds(jde) - Math.round(DELTA_T_SECONDS);
}

function findBracketingPhases(nowEpochSeconds: number, phaseOffset: number): [number, number] {
  const jdNow = epochSecondsToJd(nowEpochSeconds);
  let kInt = Math.floor((jdNow - 2451550.09766) / SYNODIC_MONTH_DAYS);
  let prev = computeExactMoonPhaseEpochSeconds(kInt + phaseOffset);
  while (prev > nowEpochSeconds) {
    kInt -= 1;
    prev = computeExactMoonPhaseEpochSeconds(kInt + phaseOffset);
  }
  let next = computeExactMoonPhaseEpochSeconds(kInt + 1 + phaseOffset);
  while (next <= nowEpochSeconds) {
    kInt += 1;
    prev = next;
    next = computeExactMoonPhaseEpochSeconds(kInt + 1 + phaseOffset);
  }
  return [prev, next];
}

function apparentMoonHorizonDeltaDeg(epochSeconds: number, lat: number, lon: number): number {
  const jd = epochSecondsToJd(epochSeconds);
  const t = (jd - 2451545.0) / 36525.0;
  const moon = computeLunarPosition(jd);
  const epsRad = (23.4392911 - 0.013004167 * t - 0.0000001639 * t * t) * DEG_TO_RAD;
  const lonRad = moon.longitudeDeg * DEG_TO_RAD;
  const latRad = moon.latitudeDeg * DEG_TO_RAD;

  const sinDec = clamp(
    Math.sin(latRad) * Math.cos(epsRad) + Math.cos(latRad) * Math.sin(epsRad) * Math.sin(lonRad),
    -1,
    1,
  );
  const decRad = Math.asin(sinDec);
  const raDeg = normalizeDegrees(
    Math.atan2(Math.sin(lonRad) * Math.cos(epsRad) - Math.tan(latRad) * Math.sin(epsRad), Math.cos(lonRad)) *
      RAD_TO_DEG,
  );

  const gmstDeg = greenwichMeanSiderealTimeDeg(jd);
  const hourAngleRad = normalizeDegrees(gmstDeg + lon - raDeg) * DEG_TO_RAD;
  const obsLatRad = lat * DEG_TO_RAD;
  const sinAlt = clamp(
    Math.sin(obsLatRad) * Math.sin(decRad) + Math.cos(obsLatRad) * Math.cos(decRad) * Math.cos(hourAngleRad),
    -1,
    1,
  );
  const geoAltDeg = Math.asin(sinAlt) * RAD_TO_DEG;
  const parallaxDeg = Math.asin(clamp(EARTH_EQUATORIAL_RADIUS_KM / moon.distanceKm, -1, 1)) * RAD_TO_DEG;
  const h0Deg = 0.7275 * parallaxDeg - REFRACTION_DEG;
  return geoAltDeg - h0Deg;
}

export function computeMoonriseAndMoonset(
  lat: number,
  lon: number,
  dayStartEpoch: number,
): [number | null, number | null] {
  const dayEnd = dayStartEpoch + 86400;
  let moonrise: number | null = null;
  let moonset: number | null = null;
  let tPrev = dayStartEpoch;
  let hPrev = apparentMoonHorizonDeltaDeg(tPrev, lat, lon);

  while (tPrev < dayEnd) {
    const tNext = Math.min(tPrev + 3600, dayEnd);
    const hNext = apparentMoonHorizonDeltaDeg(tNext, lat, lon);
    if (moonrise === null && hPrev < 0 && hNext >= 0) {
      moonrise = bisectZeroCrossing(tPrev, tNext, true, (t) => apparentMoonHorizonDeltaDeg(t, lat, lon));
    } else if (moonset === null && hPrev >= 0 && hNext < 0) {
      moonset = bisectZeroCrossing(tPrev, tNext, false, (t) => apparentMoonHorizonDeltaDeg(t, lat, lon));
    }
    if (moonrise !== null && moonset !== null) break;
    tPrev = tNext;
    hPrev = hNext;
  }
  return [moonrise, moonset];
}

export function computeMoonData(
  latitude: number,
  longitude: number,
  nowEpochSeconds: number,
  utcOffsetSeconds: number,
  timezone: string,
): MoonData {
  const state = computeMoonState(nowEpochSeconds);
  const [prevNewMoonEpoch, nextNewMoonEpoch] = findBracketingPhases(nowEpochSeconds, 0.0);
  const [, nextFullMoonEpoch] = findBracketingPhases(nowEpochSeconds, 0.5);

  const ageDays = clamp((nowEpochSeconds - prevNewMoonEpoch) / 86400, 0, SYNODIC_MONTH_DAYS);
  const roundedAgeDays = Math.round(ageDays * 10) / 10;

  const localNow = nowEpochSeconds + utcOffsetSeconds;
  const todayStartEpoch = Math.floor(localNow / 86400) * 86400 - utcOffsetSeconds;
  const daysUntilFull = Math.max(0, Math.round((nextFullMoonEpoch - nowEpochSeconds) / 86400));
  const daysUntilNew = Math.max(0, Math.round((nextNewMoonEpoch - nowEpochSeconds) / 86400));

  const [todayRise, todaySet] = computeMoonriseAndMoonset(latitude, longitude, todayStartEpoch);

  const upcomingDays: MoonDayPoint[] = [];
  for (let d = 0; d < 30; d++) {
    const dayStart = todayStartEpoch + d * 86400;
    const noonEpoch = dayStart + 43200;
    const dayState = d === 0 ? state : computeMoonState(noonEpoch);
    const [rise, set] = d === 0 ? [todayRise, todaySet] : computeMoonriseAndMoonset(latitude, longitude, dayStart);
    upcomingDays.push({
      dateIso: localDateIsoInZone(noonEpoch, timezone),
      epochSeconds: noonEpoch,
      phaseType: dayState.phaseType,
      phaseFraction: dayState.phaseFraction,
      illuminationPercent: dayState.illuminationPercent,
      moonriseEpochSeconds: rise,
      moonsetEpochSeconds: set,
    });
  }

  return {
    phaseType: state.phaseType,
    phaseFraction: state.phaseFraction,
    illuminationPercent: state.illuminationPercent,
    ageDays: roundedAgeDays,
    distanceKm: Math.round(state.distanceKm),
    moonriseEpochSeconds: todayRise,
    moonsetEpochSeconds: todaySet,
    nextFullMoonEpochSeconds: nextFullMoonEpoch,
    daysUntilFullMoon: daysUntilFull,
    nextNewMoonEpochSeconds: nextNewMoonEpoch,
    daysUntilNewMoon: daysUntilNew,
    upcomingDays,
  };
}

export function computeSolarAltitudeDeg(epochSeconds: number, lat: number, lon: number): number {
  const jd = epochSecondsToJd(epochSeconds);
  const t = (jd - 2451545.0) / 36525.0;
  const sun = computeSolarEclipticPosition(jd);
  const epsRad = (23.4392911 - 0.013004167 * t - 0.0000001639 * t * t) * DEG_TO_RAD;
  const lonRad = sun.longitudeDeg * DEG_TO_RAD;

  const sinDec = clamp(Math.sin(epsRad) * Math.sin(lonRad), -1, 1);
  const decRad = Math.asin(sinDec);
  const raDeg = normalizeDegrees(Math.atan2(Math.cos(epsRad) * Math.sin(lonRad), Math.cos(lonRad)) * RAD_TO_DEG);

  const gmstDeg = greenwichMeanSiderealTimeDeg(jd);
  const hourAngleRad = normalizeDegrees(gmstDeg + lon - raDeg) * DEG_TO_RAD;
  const obsLatRad = lat * DEG_TO_RAD;
  const sinAlt = clamp(
    Math.sin(obsLatRad) * Math.sin(decRad) + Math.cos(obsLatRad) * Math.cos(decRad) * Math.cos(hourAngleRad),
    -1,
    1,
  );
  return Math.asin(sinAlt) * RAD_TO_DEG;
}

function computeDaySolarEvents(lat: number, lon: number, dayStart: number) {
  const dayEnd = dayStart + 86400;
  let firstLight: number | null = null;
  let sunrise: number | null = null;
  let sunset: number | null = null;
  let lastLight: number | null = null;

  let maxAlt = -Infinity;
  let maxAltEpoch = dayStart + 43200;
  let tPrev = dayStart;
  let altPrev = computeSolarAltitudeDeg(tPrev, lat, lon);
  if (altPrev > maxAlt) {
    maxAlt = altPrev;
    maxAltEpoch = tPrev;
  }

  while (tPrev < dayEnd) {
    const tNext = Math.min(tPrev + 1800, dayEnd);
    const altNext = computeSolarAltitudeDeg(tNext, lat, lon);
    if (altNext > maxAlt) {
      maxAlt = altNext;
      maxAltEpoch = tNext;
    }

    if (firstLight === null && altPrev < CIVIL_TWILIGHT_ALTITUDE_DEG && altNext >= CIVIL_TWILIGHT_ALTITUDE_DEG) {
      firstLight = bisectZeroCrossing(
        tPrev,
        tNext,
        true,
        (t) => computeSolarAltitudeDeg(t, lat, lon) - CIVIL_TWILIGHT_ALTITUDE_DEG,
      );
    }
    if (sunrise === null && altPrev < SUNRISE_ALTITUDE_DEG && altNext >= SUNRISE_ALTITUDE_DEG) {
      sunrise = bisectZeroCrossing(
        tPrev,
        tNext,
        true,
        (t) => computeSolarAltitudeDeg(t, lat, lon) - SUNRISE_ALTITUDE_DEG,
      );
    }
    if (sunset === null && altPrev >= SUNRISE_ALTITUDE_DEG && altNext < SUNRISE_ALTITUDE_DEG) {
      sunset = bisectZeroCrossing(
        tPrev,
        tNext,
        false,
        (t) => computeSolarAltitudeDeg(t, lat, lon) - SUNRISE_ALTITUDE_DEG,
      );
    }
    if (lastLight === null && altPrev >= CIVIL_TWILIGHT_ALTITUDE_DEG && altNext < CIVIL_TWILIGHT_ALTITUDE_DEG) {
      lastLight = bisectZeroCrossing(
        tPrev,
        tNext,
        false,
        (t) => computeSolarAltitudeDeg(t, lat, lon) - CIVIL_TWILIGHT_ALTITUDE_DEG,
      );
    }

    tPrev = tNext;
    altPrev = altNext;
  }

  // Refine solar noon
  let lo = Math.max(dayStart, maxAltEpoch - 3600);
  let hi = Math.min(dayEnd, maxAltEpoch + 3600);
  const phi = 0.6180339887498949;
  for (let i = 0; i < 14; i++) {
    const m1 = hi - phi * (hi - lo);
    const m2 = lo + phi * (hi - lo);
    if (computeSolarAltitudeDeg(m1, lat, lon) < computeSolarAltitudeDeg(m2, lat, lon)) lo = m1;
    else hi = m2;
  }
  const solarNoon = Math.round((lo + hi) / 2);

  let daylightSeconds: number | null = null;
  if (sunrise !== null && sunset !== null && sunset >= sunrise) daylightSeconds = sunset - sunrise;
  else if (maxAlt >= SUNRISE_ALTITUDE_DEG && sunrise === null && sunset === null) daylightSeconds = 86400;
  else if (maxAlt < SUNRISE_ALTITUDE_DEG) daylightSeconds = 0;

  return { firstLight, sunrise, solarNoon, sunset, lastLight, daylightSeconds };
}

export function computeSolarTwilight(
  latitude: number,
  longitude: number,
  nowEpochSeconds: number,
  utcOffsetSeconds: number,
): SolarTwilightTimes {
  const localNow = nowEpochSeconds + utcOffsetSeconds;
  const todayStart = Math.floor(localNow / 86400) * 86400 - utcOffsetSeconds;
  const today = computeDaySolarEvents(latitude, longitude, todayStart);
  const yesterday = computeDaySolarEvents(latitude, longitude, todayStart - 86400);

  const deltaSeconds =
    today.daylightSeconds !== null && yesterday.daylightSeconds !== null
      ? today.daylightSeconds - yesterday.daylightSeconds
      : null;

  return {
    firstLightEpochSeconds: today.firstLight,
    sunriseEpochSeconds: today.sunrise ?? today.solarNoon,
    solarNoonEpochSeconds: today.solarNoon,
    sunsetEpochSeconds: today.sunset ?? today.solarNoon,
    lastLightEpochSeconds: today.lastLight,
    daylightDurationMinutes: Math.max(0, Math.round((today.daylightSeconds ?? 0) / 60)),
    daylightDeltaSecondsFromYesterday: deltaSeconds,
  };
}
