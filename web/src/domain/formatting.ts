import type {
  ForecastConfidence,
  MoonPhaseType,
  PressureTrend,
  WeatherModelSource,
  WeatherVisualCondition,
  WindUnit,
  HourlyForecast,
  DailyForecast,
} from './models';

export interface WmoWeatherInfo {
  iconFile: string;
  description: string;
  visualCondition: WeatherVisualCondition;
}

export function mapWmoWeather(wmoCode: number, isDay: boolean): WmoWeatherInfo {
  switch (wmoCode) {
    case 0:
      return {
        iconFile: isDay ? 'ic_weather_clear_day.webp' : 'ic_weather_clear_night.webp',
        description: 'Cel serè',
        visualCondition: isDay ? 'CLEAR_DAY' : 'CLEAR_NIGHT',
      };
    case 1:
      return {
        iconFile: isDay ? 'ic_weather_mainly_clear_day.webp' : 'ic_weather_mainly_clear_night.webp',
        description: 'Majoritàriament serè',
        visualCondition: isDay ? 'PARTLY_CLOUDY_DAY' : 'PARTLY_CLOUDY_NIGHT',
      };
    case 2:
      return {
        iconFile: isDay ? 'ic_weather_partly_cloudy_day.webp' : 'ic_weather_partly_cloudy_night.webp',
        description: 'Parcialment ennuvolat',
        visualCondition: isDay ? 'PARTLY_CLOUDY_DAY' : 'PARTLY_CLOUDY_NIGHT',
      };
    case 3:
      return {
        iconFile: 'ic_weather_overcast.webp',
        description: 'Cobert',
        visualCondition: 'OVERCAST',
      };
    case 45:
      return { iconFile: 'ic_weather_fog.webp', description: 'Boira', visualCondition: 'FOG' };
    case 48:
      return { iconFile: 'ic_weather_fog.webp', description: 'Boira gebradora', visualCondition: 'FOG' };
    case 51:
      return { iconFile: 'ic_weather_drizzle.webp', description: 'Plugim feble', visualCondition: 'DRIZZLE' };
    case 53:
      return { iconFile: 'ic_weather_drizzle.webp', description: 'Plugim moderat', visualCondition: 'DRIZZLE' };
    case 55:
      return { iconFile: 'ic_weather_drizzle.webp', description: 'Plugim dens', visualCondition: 'DRIZZLE' };
    case 56:
      return { iconFile: 'ic_weather_freezing_rain.webp', description: 'Plugim gelant feble', visualCondition: 'DRIZZLE' };
    case 57:
      return { iconFile: 'ic_weather_freezing_rain.webp', description: 'Plugim gelant dens', visualCondition: 'RAIN' };
    case 61:
      return { iconFile: 'ic_weather_rain_light.webp', description: 'Pluja feble', visualCondition: 'RAIN' };
    case 63:
      return { iconFile: 'ic_weather_rain_moderate.webp', description: 'Pluja moderada', visualCondition: 'RAIN' };
    case 65:
      return { iconFile: 'ic_weather_rain_heavy.webp', description: 'Pluja forta', visualCondition: 'HEAVY_RAIN' };
    case 66:
      return { iconFile: 'ic_weather_freezing_rain.webp', description: 'Pluja gelant feble', visualCondition: 'RAIN' };
    case 67:
      return { iconFile: 'ic_weather_freezing_rain.webp', description: 'Pluja gelant forta', visualCondition: 'HEAVY_RAIN' };
    case 71:
      return { iconFile: 'ic_weather_snow_light.webp', description: 'Nevada feble', visualCondition: 'SNOW' };
    case 73:
      return { iconFile: 'ic_weather_snow_heavy.webp', description: 'Nevada moderada', visualCondition: 'SNOW' };
    case 75:
      return { iconFile: 'ic_weather_snow_heavy.webp', description: 'Nevada forta', visualCondition: 'SNOW' };
    case 77:
      return { iconFile: 'ic_weather_snow_light.webp', description: 'Neu granulada', visualCondition: 'SNOW' };
    case 80:
      return {
        iconFile: isDay ? 'ic_weather_rain_sun.webp' : 'ic_weather_rain_moon.webp',
        description: 'Ruixats febles',
        visualCondition: 'RAIN',
      };
    case 81:
      return { iconFile: 'ic_weather_rain_moderate.webp', description: 'Ruixats moderats', visualCondition: 'RAIN' };
    case 82:
      return { iconFile: 'ic_weather_rain_heavy.webp', description: 'Ruixats forts', visualCondition: 'HEAVY_RAIN' };
    case 85:
      return { iconFile: 'ic_weather_snow_light.webp', description: 'Ruixats de neu febles', visualCondition: 'SNOW' };
    case 86:
      return { iconFile: 'ic_weather_snow_heavy.webp', description: 'Ruixats de neu forts', visualCondition: 'SNOW' };
    case 95:
      return { iconFile: 'ic_weather_thunderstorm.webp', description: 'Tempesta', visualCondition: 'THUNDERSTORM' };
    case 96:
      return { iconFile: 'ic_weather_thunderstorm_hail.webp', description: 'Tempesta amb calamarsa feble', visualCondition: 'THUNDERSTORM' };
    case 99:
      return { iconFile: 'ic_weather_thunderstorm_hail.webp', description: 'Tempesta amb calamarsa forta', visualCondition: 'THUNDERSTORM' };
    default:
      return {
        iconFile: isDay ? 'ic_weather_partly_cloudy_day.webp' : 'ic_weather_partly_cloudy_night.webp',
        description: 'Temps variable',
        visualCondition: isDay ? 'PARTLY_CLOUDY_DAY' : 'PARTLY_CLOUDY_NIGHT',
      };
  }
}

export function weatherIconUrl(wmoCode: number, isDay: boolean): string {
  return `./assets/icons/${mapWmoWeather(wmoCode, isDay).iconFile}`;
}

export function windUnitLabel(unit: WindUnit): string {
  switch (unit) {
    case 'KMH': return 'km/h';
    case 'MS': return 'm/s';
    case 'KT': return 'kt';
  }
}

export function convertWindFromKmh(kmh: number, unit: WindUnit): number {
  switch (unit) {
    case 'KMH': return kmh;
    case 'MS': return kmh / 3.6;
    case 'KT': return kmh / 1.852;
  }
}

export function formatDecimal1(value: number): string {
  return value.toFixed(1).replace('.', ',');
}

export function formatWindSpeedValue(kmh: number, unit: WindUnit): string {
  const val = convertWindFromKmh(kmh, unit);
  return unit === 'MS' ? formatDecimal1(val) : String(Math.round(val));
}

export function formatWindWithUnit(kmh: number, unit: WindUnit): string {
  return `${formatWindSpeedValue(kmh, unit)} ${windUnitLabel(unit)}`;
}

export function formatPrecipMm(mm: number): string {
  if (mm <= 0) return '0 mm';
  if (mm < 10) return `${formatDecimal1(mm)} mm`;
  return `${Math.round(mm)} mm`;
}

export function formatVisibilityKm(meters: number): string {
  const km = Math.max(0, meters / 1000);
  if (km < 1) return `${Math.round(meters)} m`;
  if (km < 10) return `${formatDecimal1(km)} km`;
  return `${Math.round(km)} km`;
}

export function formatPressureInteger(hpa: number): string {
  return Math.round(hpa).toLocaleString('ca-ES');
}

export function formatSignedTempDelta(deltaC: number): string {
  const rounded = Math.round(deltaC);
  if (rounded > 0) return `+${rounded}°`;
  return `${rounded}°`;
}

export function confidenceLabel(c: ForecastConfidence): string {
  switch (c) {
    case 'HIGH': return 'Confiança alta';
    case 'MEDIUM': return 'Confiança mitjana';
    case 'LOW': return 'Confiança baixa';
  }
}

export function confidenceColor(c: ForecastConfidence): string {
  switch (c) {
    case 'HIGH': return '#34C759';
    case 'MEDIUM': return '#FFD60A';
    case 'LOW': return '#FF453A';
  }
}

export function pressureTrendLabel(t: PressureTrend): string {
  switch (t) {
    case 'RISING': return 'En augment';
    case 'STEADY': return 'Estable';
    case 'FALLING': return 'En descens';
  }
}

export function pressureTrendSymbol(t: PressureTrend): string {
  switch (t) {
    case 'RISING': return '↑';
    case 'STEADY': return '=';
    case 'FALLING': return '↓';
  }
}

const COMPASS_16 = ['N', 'NNE', 'NE', 'ENE', 'E', 'ESE', 'SE', 'SSE', 'S', 'SSO', 'SO', 'OSO', 'O', 'ONO', 'NO', 'NNO'];
export function compassDirection16(degrees: number): string {
  const norm = ((degrees % 360) + 360) % 360;
  return COMPASS_16[Math.floor((norm + 11.25) / 22.5) % 16];
}

export function moonPhaseName(phase: MoonPhaseType): string {
  switch (phase) {
    case 'NEW_MOON': return 'Lluna nova';
    case 'WAXING_CRESCENT': return 'Lluna creixent';
    case 'FIRST_QUARTER': return 'Quart creixent';
    case 'WAXING_GIBBOUS': return 'Gibosa creixent';
    case 'FULL_MOON': return 'Lluna plena';
    case 'WANING_GIBBOUS': return 'Gibosa minvant';
    case 'LAST_QUARTER': return 'Quart minvant';
    case 'WANING_CRESCENT': return 'Lluna minvant';
  }
}

export function uvCategory(uv: number): string {
  if (uv < 3) return 'Baix';
  if (uv < 6) return 'Moderat';
  if (uv < 8) return 'Alt';
  if (uv < 11) return 'Molt alt';
  return 'Extrem';
}

export function uvAdvice(uv: number): string {
  if (uv < 3) return 'No cal protecció especial durant la resta del dia.';
  if (uv < 6) return 'Fes servir protecció solar a les hores centrals.';
  if (uv < 8) return 'Recomanable protecció solar, ulleres i gorra.';
  if (uv < 11) return "Evita l'exposició directa al sol al migdia.";
  return 'Risc extrem. Busca ombra i protecció màxima.';
}

export function uvAccentColor(uv: number): string {
  if (uv < 3) return '#34C759';
  if (uv < 6) return '#FFD60A';
  if (uv < 8) return '#FF9F0A';
  if (uv < 11) return '#FF453A';
  return '#BF5AF2';
}

export function aqiCategory(eaqi: number): string {
  if (eaqi <= 20) return 'Bona';
  if (eaqi <= 40) return 'Acceptable';
  if (eaqi <= 60) return 'Moderada';
  if (eaqi <= 80) return 'Dolenta';
  if (eaqi <= 100) return 'Molt dolenta';
  return 'Extremadament dolenta';
}

export function aqiDescription(eaqi: number): string {
  if (eaqi <= 20) return "La qualitat de l'aire és bona.";
  if (eaqi <= 40) return "La qualitat de l'aire és acceptable.";
  if (eaqi <= 60) return 'Qualitat moderada per a grups sensibles.';
  if (eaqi <= 80) return 'Qualitat dolenta per a activitats exteriors.';
  if (eaqi <= 100) return "Qualitat molt dolenta; limita l'esforç exterior.";
  return 'Qualitat extremadament dolenta.';
}

export function aqiAccentColor(eaqi: number): string {
  if (eaqi <= 20) return '#50F0E6';
  if (eaqi <= 40) return '#50CCAA';
  if (eaqi <= 60) return '#F0E641';
  if (eaqi <= 80) return '#FF8F24';
  if (eaqi <= 100) return '#FF453A';
  return '#960064';
}

export function visibilitySummary(meters: number): string {
  if (meters >= 16000) return 'Visibilitat completament clara.';
  if (meters >= 8000) return 'Bona visibilitat.';
  if (meters >= 3000) return 'Boirina lleugera.';
  if (meters >= 1000) return 'Visibilitat reduïda.';
  return 'Boira densa.';
}

export function feelsLikeSummary(
  actualTemp: number,
  apparentTemp: number,
  windSpeedKmh: number,
  humidityPercent: number,
): string {
  const diff = apparentTemp - actualTemp;
  if (diff <= -1.5 && windSpeedKmh >= 12) return 'El vent fa que la sensació sigui més freda.';
  if (diff >= 1.5 && humidityPercent >= 55) return 'La humitat fa que la sensació sigui més càlida.';
  if (Math.abs(diff) < 1.5) return 'Similar a la temperatura real.';
  if (diff > 0) return 'La humitat fa que se senti més calor.';
  return 'El vent fa que la sensació sigui més fresca.';
}

export function modelSourceLabel(source: WeatherModelSource): string {
  switch (source) {
    case 'AROME_HD': return 'AROME HD';
    case 'ECMWF_IFS': return 'ECMWF IFS';
    case 'ICON_EU': return 'ICON-EU';
    case 'XEMA': return 'Estació XEMA';
  }
}

export function modelSourceColor(source: WeatherModelSource): string {
  switch (source) {
    case 'AROME_HD': return '#5AC8FA';
    case 'ECMWF_IFS': return '#FFD60A';
    case 'ICON_EU': return '#BF5AF2';
    case 'XEMA': return '#34C759';
  }
}

// Timezone-aware date/time formatting helpers
export function formatTimeInZone(epochSeconds: number, timezone: string): string {
  if (!epochSeconds || epochSeconds <= 0) return '--:--';
  try {
    return new Intl.DateTimeFormat('ca-ES', {
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
      timeZone: timezone || undefined,
    }).format(new Date(epochSeconds * 1000));
  } catch {
    return new Intl.DateTimeFormat('ca-ES', {
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    }).format(new Date(epochSeconds * 1000));
  }
}

export function formatHourInZone(epochSeconds: number, timezone: string): string {
  if (!epochSeconds || epochSeconds <= 0) return '--';
  try {
    return new Intl.DateTimeFormat('ca-ES', {
      hour: '2-digit',
      hour12: false,
      timeZone: timezone || undefined,
    }).format(new Date(epochSeconds * 1000));
  } catch {
    return String(new Date(epochSeconds * 1000).getHours()).padStart(2, '0');
  }
}

export function localDateIsoInZone(epochSeconds: number, timezone: string): string {
  try {
    const parts = new Intl.DateTimeFormat('en-CA', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      timeZone: timezone || undefined,
    }).formatToParts(new Date(epochSeconds * 1000));
    const y = parts.find((p) => p.type === 'year')?.value ?? '2026';
    const m = parts.find((p) => p.type === 'month')?.value ?? '01';
    const d = parts.find((p) => p.type === 'day')?.value ?? '01';
    return `${y}-${m}-${d}`;
  } catch {
    return new Date(epochSeconds * 1000).toISOString().slice(0, 10);
  }
}

export function formatFullCatalanDate(dateIso: string): string {
  const [y, m, d] = dateIso.split('-').map(Number);
  if (!y || !m || !d) return dateIso;
  const date = new Date(Date.UTC(y, m - 1, d, 12, 0, 0));
  const raw = new Intl.DateTimeFormat('ca-ES', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(date);
  return raw.charAt(0).toUpperCase() + raw.slice(1);
}

export function formatShortCatalanWeekday(dateIso: string): string {
  const [y, m, d] = dateIso.split('-').map(Number);
  if (!y || !m || !d) return '';
  const date = new Date(Date.UTC(y, m - 1, d, 12, 0, 0));
  const dow = date.getUTCDay();
  const labels = ['dg.', 'dl.', 'dt.', 'dc.', 'dj.', 'dv.', 'ds.'];
  return labels[dow] ?? '';
}

export function dayNumberFromIso(dateIso: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(dateIso);
  if (!match) return '';
  const n = Number(match[3]);
  return Number.isFinite(n) && n > 0 ? String(n) : '';
}

export function todayHoursFor(
  hourly: HourlyForecast[],
  todayDateIso: string | undefined,
  timezone: string,
): HourlyForecast[] {
  if (hourly.length === 0) return [];
  const target = todayDateIso || localDateIsoInZone(Math.floor(Date.now() / 1000), timezone);
  const matching = hourly.filter((h) => localDateIsoInZone(h.epochSeconds, timezone) === target);
  return matching.length > 0 ? matching : hourly.slice(0, 24);
}

export function hourlyStripHours(
  hourly: HourlyForecast[],
  todayDateIso: string | undefined,
  timezone: string,
  futureHours = 24,
): HourlyForecast[] {
  if (hourly.length === 0) return [];
  let nowIdx = hourly.findIndex((h) => h.isCurrentHour);
  if (nowIdx < 0) {
    const nowSec = Math.floor(Date.now() / 1000);
    const fallbackIdx = hourly.findIndex((h) => h.epochSeconds >= nowSec - 1800);
    nowIdx = fallbackIdx >= 0 ? fallbackIdx : 0;
  }
  const target = todayDateIso || localDateIsoInZone(Math.floor(Date.now() / 1000), timezone);
  const todayStartIdx = hourly.findIndex((h) => localDateIsoInZone(h.epochSeconds, timezone) === target);
  const startIdx = todayStartIdx >= 0 && todayStartIdx <= nowIdx ? todayStartIdx : nowIdx;
  const endExclusive = Math.min(hourly.length, nowIdx + futureHours + 1);
  const slice = hourly.slice(startIdx, endExclusive);
  return slice.length > 0 ? slice : hourly.slice(0, Math.min(hourly.length, futureHours + 1));
}

export type HourlyStripSlot =
  | {
      kind: 'hour';
      epochSeconds: number;
      forecast: HourlyForecast;
      isNow: boolean;
      isPast: boolean;
      isDayBoundary: boolean;
    }
  | {
      kind: 'sun';
      epochSeconds: number;
      isSunrise: boolean;
      isPast: boolean;
    };

export function buildHourlyStripSlots(
  hourly: HourlyForecast[],
  daily: DailyForecast[],
  todayDateIso: string | undefined,
  timezone: string,
  futureHours = 24,
  nowEpochSeconds = Math.floor(Date.now() / 1000),
): HourlyStripSlot[] {
  const stripHours = hourlyStripHours(hourly, todayDateIso, timezone, futureHours);
  if (stripHours.length === 0) return [];

  const hasExplicitNow = stripHours.some((h) => h.isCurrentHour);
  const nowIdx = hasExplicitNow
    ? stripHours.findIndex((h) => h.isCurrentHour)
    : Math.max(0, stripHours.findIndex((h) => h.epochSeconds >= nowEpochSeconds - 1800));

  const seen = new Set<string>();
  const sunEvents: Array<{ epochSeconds: number; isSunrise: boolean }> = [];
  for (const day of daily.slice(0, 2)) {
    if (day.sunriseEpochSeconds > 0) {
      const key = `r_${day.sunriseEpochSeconds}`;
      if (!seen.has(key)) {
        seen.add(key);
        sunEvents.push({ epochSeconds: day.sunriseEpochSeconds, isSunrise: true });
      }
    }
    if (day.sunsetEpochSeconds > 0) {
      const key = `s_${day.sunsetEpochSeconds}`;
      if (!seen.has(key)) {
        seen.add(key);
        sunEvents.push({ epochSeconds: day.sunsetEpochSeconds, isSunrise: false });
      }
    }
  }
  sunEvents.sort((a, b) => a.epochSeconds - b.epochSeconds);

  const slots: HourlyStripSlot[] = [];
  for (let i = 0; i < stripHours.length; i++) {
    const hour = stripHours[i];
    const isNow = hasExplicitNow ? hour.isCurrentHour : i === nowIdx;
    const isPast = hour.isPastHour || (!isNow && i < nowIdx);
    const isDayBoundary =
      i > nowIdx &&
      localDateIsoInZone(stripHours[i - 1].epochSeconds, timezone) !==
        localDateIsoInZone(hour.epochSeconds, timezone);

    slots.push({
      kind: 'hour',
      epochSeconds: hour.epochSeconds,
      forecast: hour,
      isNow,
      isPast,
      isDayBoundary,
    });

    const nextEpoch = i + 1 < stripHours.length ? stripHours[i + 1].epochSeconds : null;
    if (nextEpoch !== null) {
      for (const ev of sunEvents) {
        if (ev.epochSeconds >= hour.epochSeconds && ev.epochSeconds < nextEpoch) {
          slots.push({
            kind: 'sun',
            epochSeconds: ev.epochSeconds,
            isSunrise: ev.isSunrise,
            isPast: ev.epochSeconds < nowEpochSeconds,
          });
        }
      }
    }
  }
  return slots;
}

export function upcomingHoursFor(hourly: HourlyForecast[], count = 24): HourlyForecast[] {
  if (hourly.length === 0) return [];
  let startIdx = hourly.findIndex((h) => h.isCurrentHour);
  if (startIdx < 0) startIdx = Math.max(0, hourly.findIndex((h) => !h.isPastHour));
  const slice = hourly.slice(startIdx, startIdx + count);
  return slice.length > 0 ? slice : hourly.slice(0, count);
}

export function hourlyForDay(hourly: HourlyForecast[], day: DailyForecast, timezone: string): HourlyForecast[] {
  const matching = hourly.filter((h) => localDateIsoInZone(h.epochSeconds, timezone) === day.dateIso);
  return matching.length > 0 ? matching : hourly.slice(0, 24);
}

export function dayIndexForEpoch(daily: DailyForecast[], epochSeconds: number, timezone: string): number {
  if (daily.length === 0 || epochSeconds <= 0) return 0;
  const iso = localDateIsoInZone(epochSeconds, timezone);
  const idx = daily.findIndex((d) => d.dateIso === iso);
  return idx >= 0 ? idx : 0;
}

// Continuous Apple Weather thermal spectrum
const THERMAL_STOPS: Array<[number, [number, number, number]]> = [
  [-5, [59, 130, 246]],
  [2, [56, 189, 248]],
  [9, [34, 211, 238]],
  [15, [74, 222, 128]],
  [20, [250, 204, 21]],
  [26, [251, 146, 60]],
  [33, [249, 115, 22]],
  [40, [239, 68, 68]],
];

export function tempToThermalColor(tempC: number): string {
  if (tempC <= THERMAL_STOPS[0][0]) {
    const [r, g, b] = THERMAL_STOPS[0][1];
    return `rgb(${r},${g},${b})`;
  }
  const last = THERMAL_STOPS[THERMAL_STOPS.length - 1];
  if (tempC >= last[0]) {
    const [r, g, b] = last[1];
    return `rgb(${r},${g},${b})`;
  }
  for (let i = 0; i < THERMAL_STOPS.length - 1; i++) {
    const [t0, c0] = THERMAL_STOPS[i];
    const [t1, c1] = THERMAL_STOPS[i + 1];
    if (tempC >= t0 && tempC <= t1) {
      const f = (tempC - t0) / (t1 - t0);
      const r = Math.round(c0[0] + (c1[0] - c0[0]) * f);
      const g = Math.round(c0[1] + (c1[1] - c0[1]) * f);
      const b = Math.round(c0[2] + (c1[2] - c0[2]) * f);
      return `rgb(${r},${g},${b})`;
    }
  }
  return 'rgb(250,204,21)';
}
