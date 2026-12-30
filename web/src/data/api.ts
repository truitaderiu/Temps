import type {
  CitySearchResult,
  ClimateAverages,
  GeoBounds,
  MonthlyClimateNormal,
  RadarTimeline,
  SpatialGridData,
  WeatherMapLayer,
  XemaHistoryPoint,
  XemaMapObservation,
  XemaMapStation,
  XemaMatch,
  XemaObservation,
  XemaStation,
  XemaStationHistory,
} from '../domain/models';

const OPEN_METEO_FORECAST_URL = 'https://api.open-meteo.com/v1/forecast';
const OPEN_METEO_AQI_URL = 'https://air-quality-api.open-meteo.com/v1/air-quality';
const OPEN_METEO_GEO_URL = 'https://geocoding-api.open-meteo.com/v1/search';
const OPEN_METEO_ARCHIVE_URL = 'https://archive-api.open-meteo.com/v1/archive';
const XEMA_STATIONS_URL = 'https://analisi.transparenciacatalunya.cat/resource/yqwd-vj5e.json';
const XEMA_READINGS_URL = 'https://analisi.transparenciacatalunya.cat/resource/nzvn-apee.json';
const RAINVIEWER_URL = 'https://api.rainviewer.com/public/weather-maps.json';

const FORECAST_MODELS = 'best_match,meteofrance_arome_france_hd,icon_eu,ecmwf_ifs025';
const CURRENT_VARS =
  'temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,weather_code,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,cloud_cover,is_day,uv_index,visibility';
const HOURLY_VARS =
  'temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,precipitation_probability,weather_code,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility,cloud_cover,is_day';
const DAILY_VARS =
  'weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max';

async function fetchJson<T>(url: string, timeoutMs = 15000): Promise<T> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return (await res.json()) as T;
  } finally {
    clearTimeout(timer);
  }
}

export async function fetchOpenMeteoForecast(lat: number, lon: number): Promise<any> {
  const params = new URLSearchParams({
    latitude: lat.toFixed(5),
    longitude: lon.toFixed(5),
    models: FORECAST_MODELS,
    current: CURRENT_VARS,
    hourly: HOURLY_VARS,
    daily: DAILY_VARS,
    past_days: '1',
    forecast_days: '10',
    timezone: 'auto',
    timeformat: 'unixtime',
  });
  return fetchJson(`${OPEN_METEO_FORECAST_URL}?${params.toString()}`);
}

export async function fetchPinPreview(lat: number, lon: number): Promise<{
  elevation?: number;
  timezone?: string;
  current?: { temperature_2m?: number; weather_code?: number; is_day?: number };
}> {
  const params = new URLSearchParams({
    latitude: lat.toFixed(5),
    longitude: lon.toFixed(5),
    current: 'temperature_2m,weather_code,is_day',
    timezone: 'auto',
    timeformat: 'unixtime',
  });
  return fetchJson(`${OPEN_METEO_FORECAST_URL}?${params.toString()}`, 10000);
}

export async function fetchOpenMeteoAirQuality(lat: number, lon: number): Promise<any | null> {
  try {
    const params = new URLSearchParams({
      latitude: lat.toFixed(4),
      longitude: lon.toFixed(4),
      current: 'european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide',
      hourly: 'european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide',
      forecast_days: '5',
      timezone: 'auto',
      timeformat: 'unixtime',
    });
    return await fetchJson(`${OPEN_METEO_AQI_URL}?${params.toString()}`, 12000);
  } catch {
    return null;
  }
}

export async function searchCities(query: string): Promise<CitySearchResult[]> {
  const trimmed = query.trim();
  if (trimmed.length < 2) return [];
  const params = new URLSearchParams({
    name: trimmed,
    count: '10',
    language: 'ca',
    format: 'json',
  });
  const data = await fetchJson<{ results?: any[] }>(`${OPEN_METEO_GEO_URL}?${params.toString()}`, 10000);
  return (data.results ?? []).map((r) => ({
    id: `om_${r.id ?? `${r.latitude}_${r.longitude}`}`,
    name: r.name ?? '',
    admin1: r.admin1 ?? null,
    country: r.country ?? '',
    countryCode: r.country_code ?? '',
    latitude: Number(r.latitude),
    longitude: Number(r.longitude),
    timezone: r.timezone ?? 'auto',
  }));
}

export async function reverseGeocode(lat: number, lon: number): Promise<{
  name: string;
  region: string;
  country: string;
}> {
  try {
    const url = `https://nominatim.openstreetmap.org/reverse?lat=${lat.toFixed(5)}&lon=${lon.toFixed(5)}&format=json&accept-language=ca`;
    const data = await fetchJson<any>(url, 8000);
    const addr = data?.address ?? {};
    const name =
      addr.city ||
      addr.town ||
      addr.village ||
      addr.municipality ||
      addr.hamlet ||
      addr.suburb ||
      data?.name ||
      `${lat.toFixed(2)}°, ${lon.toFixed(2)}°`;
    const region = addr.state || addr.county || addr.province || '';
    const country = addr.country || '';
    return { name, region, country };
  } catch {
    return {
      name: `${lat.toFixed(2)}°, ${lon.toFixed(2)}°`,
      region: '',
      country: '',
    };
  }
}

// --- Meteocat XEMA ---
export const MAX_VALID_CATALONIA_ALTITUDE_METERS = 3200;
const MAX_XEMA_ELEVATION_DIFF_METERS = 300;
const MAX_SCALED_10X_ALTITUDE_METERS = 32000;
const SCALED_10X_MULTIPLE_OF_TEN_RATIO = 0.8;
const NAMED_ALTITUDE_REGEX = /\((\d+)\.(\d{3})\s*m\)/;
const XEMA_STATIONS_CACHE_KEY = 'temps_xema_stations_v1';
const XEMA_CACHE_TTL_MS = 24 * 3600 * 1000;
let memXemaStations: XemaStation[] | null = null;

function normalizeRawAltitude(rawAlt: number, stationName: string, isScaledByTen: boolean): number {
  if (rawAlt > MAX_SCALED_10X_ALTITUDE_METERS) {
    const match = stationName.match(NAMED_ALTITUDE_REGEX);
    return match ? parseInt(`${match[1]}${match[2]}`, 10) : 0;
  }
  if (isScaledByTen || rawAlt > MAX_VALID_CATALONIA_ALTITUDE_METERS) {
    return Math.max(0, Math.round(rawAlt / 10));
  }
  return Math.max(0, Math.round(rawAlt));
}

function parseActiveXemaStations(dtos: any[]): XemaStation[] {
  const candidates: Array<{
    code: string;
    name: string;
    municipality: string;
    latitude: number;
    longitude: number;
    rawAltStr: string;
    rawAltNum: number;
  }> = [];

  for (const d of dtos) {
    const code = d.codi_estacio?.trim();
    const name = d.nom_estacio?.trim();
    const lat = parseFloat(d.latitud);
    const lon = parseFloat(d.longitud);
    if (!code || !name || Number.isNaN(lat) || Number.isNaN(lon)) continue;
    const rawAltStr = String(d.altitud ?? '').trim();
    const parsedAlt = parseFloat(rawAltStr);
    candidates.push({
      code,
      name,
      municipality: d.nom_municipi?.trim() || name,
      latitude: lat,
      longitude: lon,
      rawAltStr,
      rawAltNum: Number.isFinite(parsedAlt) ? parsedAlt : 0,
    });
  }
  if (candidates.length === 0) return [];

  const hasDecimalSeparator = candidates.some((c) => c.rawAltStr.includes('.') || c.rawAltStr.includes(','));
  const hasImpossible10xValue = candidates.some(
    (c) => c.rawAltNum > MAX_VALID_CATALONIA_ALTITUDE_METERS && c.rawAltNum <= MAX_SCALED_10X_ALTITUDE_METERS,
  );
  const positiveInRange = candidates.filter(
    (c) => c.rawAltNum > 0 && c.rawAltNum <= MAX_SCALED_10X_ALTITUDE_METERS,
  );
  const multipleOfTenRatio =
    positiveInRange.length === 0
      ? 0
      : positiveInRange.filter((c) => Math.round(c.rawAltNum) % 10 === 0).length / positiveInRange.length;
  const isScaledByTen =
    !hasDecimalSeparator && hasImpossible10xValue && multipleOfTenRatio >= SCALED_10X_MULTIPLE_OF_TEN_RATIO;

  return candidates.map((c) => ({
    code: c.code,
    name: c.name,
    municipality: c.municipality,
    latitude: c.latitude,
    longitude: c.longitude,
    altitudeMeters: normalizeRawAltitude(c.rawAltNum, c.name, isScaledByTen),
  }));
}

export function normalizeXemaStations(stations: XemaStation[]): {
  stations: XemaStation[];
  changed: boolean;
} {
  if (stations.length === 0) return { stations, changed: false };
  const hasImpossible10xValue = stations.some(
    (s) => s.altitudeMeters > MAX_VALID_CATALONIA_ALTITUDE_METERS && s.altitudeMeters <= MAX_SCALED_10X_ALTITUDE_METERS,
  );
  const hasCorruptOverflow = stations.some(
    (s) => s.altitudeMeters > MAX_SCALED_10X_ALTITUDE_METERS || s.altitudeMeters < 0,
  );
  if (!hasImpossible10xValue && !hasCorruptOverflow) {
    return { stations, changed: false };
  }
  const positiveInRange = stations.filter(
    (s) => s.altitudeMeters > 0 && s.altitudeMeters <= MAX_SCALED_10X_ALTITUDE_METERS,
  );
  const multipleOfTenRatio =
    positiveInRange.length === 0
      ? 0
      : positiveInRange.filter((s) => s.altitudeMeters % 10 === 0).length / positiveInRange.length;
  const isScaledByTen = hasImpossible10xValue && multipleOfTenRatio >= SCALED_10X_MULTIPLE_OF_TEN_RATIO;

  let changed = false;
  const normalized = stations.map((s) => {
    const fixedAlt = normalizeRawAltitude(s.altitudeMeters, s.name, isScaledByTen);
    if (fixedAlt !== s.altitudeMeters) {
      changed = true;
      return { ...s, altitudeMeters: fixedAlt };
    }
    return s;
  });
  return { stations: normalized, changed };
}

function haversineKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const R = 6371.0088;
  const dLat = ((lat2 - lat1) * Math.PI) / 180;
  const dLon = ((lon2 - lon1) * Math.PI) / 180;
  const r1 = (lat1 * Math.PI) / 180;
  const r2 = (lat2 * Math.PI) / 180;
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(r1) * Math.cos(r2) * Math.sin(dLon / 2) ** 2;
  return R * 2 * Math.asin(Math.sqrt(Math.min(1, Math.max(0, a))));
}

async function getActiveXemaStations(): Promise<XemaStation[]> {
  if (memXemaStations) return memXemaStations;
  try {
    const raw = localStorage.getItem(XEMA_STATIONS_CACHE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as { ts: number; stations: XemaStation[] };
      if (Date.now() - parsed.ts < XEMA_CACHE_TTL_MS && parsed.stations.length > 0) {
        const { stations, changed } = normalizeXemaStations(parsed.stations);
        if (changed) {
          try {
            localStorage.setItem(XEMA_STATIONS_CACHE_KEY, JSON.stringify({ ts: parsed.ts, stations }));
          } catch {
            // ignore storage error
          }
        }
        memXemaStations = stations;
        return stations;
      }
    }
  } catch {
    // ignore storage error
  }
  try {
    const url = `${XEMA_STATIONS_URL}?$where=${encodeURIComponent("codi_estat_ema='2'")}&$limit=500`;
    const dtos = await fetchJson<any[]>(url, 12000);
    const stations = parseActiveXemaStations(dtos);
    memXemaStations = stations;
    try {
      localStorage.setItem(XEMA_STATIONS_CACHE_KEY, JSON.stringify({ ts: Date.now(), stations }));
    } catch {
      // ignore
    }
    return stations;
  } catch {
    return [];
  }
}

export async function fetchNearestXemaMatch(
  lat: number,
  lon: number,
  locationElevationMeters: number | null,
): Promise<XemaMatch | null> {
  // Quick Catalonia bounding box pre-check to avoid unnecessary requests outside Catalonia
  if (lat < 40.3 || lat > 43.0 || lon < -0.1 || lon > 3.5) return null;
  const stations = await getActiveXemaStations();
  if (stations.length === 0) return null;

  const candidates: Array<{ station: XemaStation; horiz: number }> = [];
  for (const st of stations) {
    const horiz = haversineKm(lat, lon, st.latitude, st.longitude);
    if (horiz <= 15.0) {
      candidates.push({ station: st, horiz });
    }
  }
  if (candidates.length === 0) return null;

  let chosen: { station: XemaStation; horiz: number };
  if (locationElevationMeters === null) {
    chosen = candidates.reduce((a, b) => (b.horiz < a.horiz ? b : a));
  } else {
    const compatible = candidates.filter(
      (c) => Math.abs(c.station.altitudeMeters - locationElevationMeters) <= MAX_XEMA_ELEVATION_DIFF_METERS,
    );
    if (compatible.length > 0) {
      chosen = compatible.reduce((a, b) => {
        const effA = a.horiz + (Math.abs(a.station.altitudeMeters - locationElevationMeters) / 100) * 4.0;
        const effB = b.horiz + (Math.abs(b.station.altitudeMeters - locationElevationMeters) / 100) * 4.0;
        if (effB < effA) return b;
        if (effB === effA && b.horiz < a.horiz) return b;
        return a;
      });
    } else {
      chosen = candidates.reduce((a, b) => {
        if (b.horiz < a.horiz) return b;
        if (b.horiz === a.horiz) {
          const dA = Math.abs(a.station.altitudeMeters - locationElevationMeters);
          const dB = Math.abs(b.station.altitudeMeters - locationElevationMeters);
          if (dB < dA) return b;
        }
        return a;
      });
    }
  }
  const best = chosen.station;
  const bestHoriz = chosen.horiz;

  const queryWindow = async (hoursBack: number): Promise<XemaObservation | null> => {
    const since = new Date(Date.now() - hoursBack * 3600 * 1000).toISOString().slice(0, 23);
    const where = `codi_estacio='${best!.code}' AND codi_variable in('30','31','32','33','34','35','46','47','48','49','50','51','53','56') AND data_lectura >= '${since}'`;
    const url = `${XEMA_READINGS_URL}?$where=${encodeURIComponent(where)}&$order=${encodeURIComponent('data_lectura DESC')}&$limit=60`;
    const rows = await fetchJson<any[]>(url, 10000);
    if (!Array.isArray(rows) || rows.length === 0) return null;

    const parsed: Array<{ epoch: number; variable: string; value: number }> = [];
    for (const r of rows) {
      const status = r.codi_estat?.trim();
      if (status && status !== 'V' && status !== 'T') continue;
      const rawTs = r.data_lectura?.trim();
      if (!rawTs) continue;
      const iso = rawTs.endsWith('Z') ? rawTs : `${rawTs}Z`;
      const ms = Date.parse(iso);
      if (Number.isNaN(ms)) continue;
      const val = parseFloat(r.valor_lectura);
      if (Number.isNaN(val)) continue;
      parsed.push({ epoch: Math.floor(ms / 1000), variable: String(r.codi_variable).trim(), value: val });
    }
    if (parsed.length === 0) return null;

    const latestEpoch = Math.max(...parsed.map((p) => p.epoch));
    const vars: Record<string, number> = {};
    for (const p of parsed) {
      if (p.epoch === latestEpoch && vars[p.variable] === undefined) {
        vars[p.variable] = p.value;
      }
    }

    let wsMs: number | null = null;
    let wdRaw: number | null = null;
    let wgMs: number | null = null;
    if (vars['30'] !== undefined || vars['50'] !== undefined) {
      wsMs = vars['30'] ?? null;
      wdRaw = vars['31'] ?? vars['51'] ?? null;
      wgMs = vars['50'] ?? null;
    } else if (vars['48'] !== undefined || vars['53'] !== undefined) {
      wsMs = vars['48'] ?? null;
      wdRaw = vars['49'] ?? null;
      wgMs = vars['53'] ?? null;
    } else if (vars['46'] !== undefined || vars['56'] !== undefined) {
      wsMs = vars['46'] ?? null;
      wdRaw = vars['47'] ?? null;
      wgMs = vars['56'] ?? null;
    }

    return {
      observationEpochSeconds: latestEpoch,
      temperatureC: vars['32'] ?? null,
      humidityPercent: vars['33'] !== undefined ? Math.max(0, Math.min(100, Math.round(vars['33']))) : null,
      precipitationMm: vars['35'] !== undefined ? Math.max(0, vars['35']) : null,
      windSpeedKmh: wsMs !== null ? Math.max(0, wsMs) * 3.6 : null,
      windGustsKmh: wgMs !== null ? Math.max(0, wgMs) * 3.6 : null,
      windDirectionDeg: wdRaw !== null ? ((Math.round(wdRaw) % 360) + 360) % 360 : null,
      stationPressureQfeHpa: vars['34'] ?? null,
    };
  };

  try {
    const obs = (await queryWindow(3)) ?? (await queryWindow(6));
    if (!obs) return null;
    return { station: best, distanceKm: bestHoriz, observation: obs };
  } catch {
    return null;
  }
}

// --- Bulk XEMA Live Map Overlay (all 188 stations in 1 Socrata call) & 24h Station History ---
const XEMA_BULK_VARS =
  "'30','31','32','33','34','35','36','38','40','42','46','47','48','49','50','51','53','54','56','57','72'";
const XEMA_HISTORY_VARS = "'30','32','33','35','46','48','50','53','56'";
const XEMA_MAP_CACHE_TTL_MS = 5 * 60 * 1000;
const XEMA_HISTORY_CACHE_TTL_MS = 10 * 60 * 1000;

let memXemaMapStations: { ts: number; data: XemaMapStation[] } | null = null;
const memXemaHistory = new Map<string, { ts: number; data: XemaStationHistory }>();

function resolveWindMast(vars: Record<string, number>): {
  speedMs: number | null;
  dirDeg: number | null;
  gustMs: number | null;
  mastMeters: number | null;
} {
  if (vars['30'] !== undefined || vars['50'] !== undefined) {
    return {
      speedMs: vars['30'] ?? null,
      dirDeg: vars['31'] ?? vars['51'] ?? null,
      gustMs: vars['50'] ?? null,
      mastMeters: 10,
    };
  }
  if (vars['48'] !== undefined || vars['53'] !== undefined) {
    return {
      speedMs: vars['48'] ?? null,
      dirDeg: vars['49'] ?? vars['54'] ?? null,
      gustMs: vars['53'] ?? null,
      mastMeters: 6,
    };
  }
  if (vars['46'] !== undefined || vars['56'] !== undefined) {
    return {
      speedMs: vars['46'] ?? null,
      dirDeg: vars['47'] ?? vars['57'] ?? null,
      gustMs: vars['56'] ?? null,
      mastMeters: 2,
    };
  }
  return { speedMs: null, dirDeg: null, gustMs: null, mastMeters: null };
}

export function computeSeaLevelPressureQnh(
  qfeHpa: number,
  altitudeMeters: number,
  tempC: number | null,
): number {
  if (altitudeMeters <= 0 || !Number.isFinite(qfeHpa)) return Math.round(qfeHpa * 10) / 10;
  const t = Math.max(-45, Math.min(50, tempC ?? 15));
  const factor = 1 - (0.0065 * altitudeMeters) / (t + 0.0065 * altitudeMeters + 273.15);
  if (factor <= 0.1) return Math.round(qfeHpa * 10) / 10;
  return Math.round(qfeHpa * Math.pow(factor, -5.257) * 10) / 10;
}

export async function fetchAllXemaMapStations(forceRefresh = false): Promise<XemaMapStation[]> {
  if (!forceRefresh && memXemaMapStations && Date.now() - memXemaMapStations.ts < XEMA_MAP_CACHE_TTL_MS) {
    return memXemaMapStations.data;
  }

  const stations = await getActiveXemaStations();
  if (stations.length === 0) return memXemaMapStations?.data ?? [];
  const stationByCode = new Map(stations.map((s) => [s.code, s]));

  const queryBulk = async (hoursBack: number): Promise<any[]> => {
    const since = new Date(Date.now() - hoursBack * 3600 * 1000).toISOString().slice(0, 23);
    const where = `codi_variable in(${XEMA_BULK_VARS}) AND data_lectura >= '${since}'`;
    const url = `${XEMA_READINGS_URL}?$select=${encodeURIComponent(
      'codi_estacio,codi_variable,data_lectura,valor_lectura,codi_estat',
    )}&$where=${encodeURIComponent(where)}&$order=${encodeURIComponent('data_lectura DESC')}&$limit=8000`;
    const rows = await fetchJson<any[]>(url, 15000);
    return Array.isArray(rows) ? rows : [];
  };

  try {
    let rows = await queryBulk(2);
    if (rows.length === 0) rows = await queryBulk(4);

    const grouped = new Map<string, Array<{ epoch: number; variable: string; value: number }>>();
    for (const r of rows) {
      const code = r.codi_estacio?.trim();
      if (!code || !stationByCode.has(code)) continue;
      const status = r.codi_estat?.trim();
      if (status && status !== 'V' && status !== 'T') continue;
      const rawTs = r.data_lectura?.trim();
      if (!rawTs) continue;
      const ms = Date.parse(rawTs.endsWith('Z') ? rawTs : `${rawTs}Z`);
      if (Number.isNaN(ms)) continue;
      const val = parseFloat(r.valor_lectura);
      if (!Number.isFinite(val)) continue;
      let list = grouped.get(code);
      if (!list) {
        list = [];
        grouped.set(code, list);
      }
      list.push({ epoch: Math.floor(ms / 1000), variable: String(r.codi_variable).trim(), value: val });
    }

    const merged: XemaMapStation[] = [];
    for (const [code, list] of grouped.entries()) {
      const station = stationByCode.get(code)!;
      const latestEpoch = Math.max(...list.map((p) => p.epoch));
      const vars: Record<string, number> = {};
      for (const p of list) {
        if (p.epoch === latestEpoch && vars[p.variable] === undefined) {
          vars[p.variable] = p.value;
        }
      }
      const temp = vars['32'] ?? null;
      const qfe = vars['34'] ?? null;
      const wind = resolveWindMast(vars);
      const obs: XemaMapObservation = {
        observationEpochSeconds: latestEpoch,
        temperatureC: temp,
        tempMax30mC: vars['40'] ?? null,
        tempMin30mC: vars['42'] ?? null,
        humidityPercent: vars['33'] !== undefined ? Math.max(0, Math.min(100, Math.round(vars['33']))) : null,
        precipitationMm: vars['35'] !== undefined ? Math.max(0, vars['35']) : null,
        precipMax1MinMm: vars['72'] !== undefined ? Math.max(0, vars['72']) : null,
        windSpeedKmh: wind.speedMs !== null ? Math.max(0, wind.speedMs) * 3.6 : null,
        windGustsKmh: wind.gustMs !== null ? Math.max(0, wind.gustMs) * 3.6 : null,
        windDirectionDeg: wind.dirDeg !== null ? ((Math.round(wind.dirDeg) % 360) + 360) % 360 : null,
        windMastMeters: wind.mastMeters,
        stationPressureQfeHpa: qfe,
        seaLevelPressureQnhHpa: qfe !== null ? computeSeaLevelPressureQnh(qfe, station.altitudeMeters, temp) : null,
        solarIrradianceWm2: vars['36'] !== undefined ? Math.max(0, vars['36']) : null,
        snowDepthCm: vars['38'] !== undefined ? Math.max(0, vars['38']) : null,
      };
      if (
        obs.temperatureC !== null ||
        obs.humidityPercent !== null ||
        obs.precipitationMm !== null ||
        obs.windSpeedKmh !== null ||
        obs.snowDepthCm !== null
      ) {
        merged.push({ station, observation: obs });
      }
    }

    if (merged.length > 0) {
      memXemaMapStations = { ts: Date.now(), data: merged };
    }
    return merged.length > 0 ? merged : memXemaMapStations?.data ?? [];
  } catch {
    return memXemaMapStations?.data ?? [];
  }
}

export async function fetchXemaStationHistory24h(stationCode: string): Promise<XemaStationHistory | null> {
  const sanitized = stationCode.replace(/[^a-zA-Z0-9]/g, '');
  if (!sanitized) return null;
  const cached = memXemaHistory.get(sanitized);
  if (cached && Date.now() - cached.ts < XEMA_HISTORY_CACHE_TTL_MS) {
    return cached.data;
  }

  try {
    const since = new Date(Date.now() - 24 * 3600 * 1000).toISOString().slice(0, 23);
    const where = `codi_estacio='${sanitized}' AND codi_variable in(${XEMA_HISTORY_VARS}) AND data_lectura >= '${since}'`;
    const url = `${XEMA_READINGS_URL}?$select=${encodeURIComponent(
      'codi_variable,data_lectura,valor_lectura,codi_estat',
    )}&$where=${encodeURIComponent(where)}&$order=${encodeURIComponent('data_lectura ASC')}&$limit=600`;
    const rows = await fetchJson<any[]>(url, 12000);
    if (!Array.isArray(rows) || rows.length === 0) return null;

    const byEpoch = new Map<number, Record<string, number>>();
    for (const r of rows) {
      const status = r.codi_estat?.trim();
      if (status && status !== 'V' && status !== 'T') continue;
      const rawTs = r.data_lectura?.trim();
      if (!rawTs) continue;
      const ms = Date.parse(rawTs.endsWith('Z') ? rawTs : `${rawTs}Z`);
      if (Number.isNaN(ms)) continue;
      const val = parseFloat(r.valor_lectura);
      if (!Number.isFinite(val)) continue;
      const epoch = Math.floor(ms / 1000);
      let map = byEpoch.get(epoch);
      if (!map) {
        map = {};
        byEpoch.set(epoch, map);
      }
      const key = String(r.codi_variable).trim();
      if (map[key] === undefined) map[key] = val;
    }

    const epochs = [...byEpoch.keys()].sort((a, b) => a - b);
    const points: XemaHistoryPoint[] = [];
    let tempMinC: number | null = null;
    let tempMaxC: number | null = null;
    let totalPrecipMm = 0;
    let maxGustKmh: number | null = null;

    for (const epoch of epochs) {
      const vars = byEpoch.get(epoch)!;
      const temp = vars['32'] ?? null;
      const hum = vars['33'] !== undefined ? Math.max(0, Math.min(100, Math.round(vars['33']))) : null;
      const precip = vars['35'] !== undefined ? Math.max(0, vars['35']) : null;
      const wind = resolveWindMast(vars);
      const speedKmh = wind.speedMs !== null ? Math.max(0, wind.speedMs) * 3.6 : null;
      const gustKmh = wind.gustMs !== null ? Math.max(0, wind.gustMs) * 3.6 : null;

      if (temp !== null) {
        if (tempMinC === null || temp < tempMinC) tempMinC = temp;
        if (tempMaxC === null || temp > tempMaxC) tempMaxC = temp;
      }
      if (precip !== null) totalPrecipMm += precip;
      if (gustKmh !== null && (maxGustKmh === null || gustKmh > maxGustKmh)) maxGustKmh = gustKmh;

      points.push({ epochSeconds: epoch, temperatureC: temp, humidityPercent: hum, precipitationMm: precip, windSpeedKmh: speedKmh, windGustsKmh: gustKmh });
    }

    const history: XemaStationHistory = {
      stationCode: sanitized,
      points,
      tempMinC,
      tempMaxC,
      totalPrecipMm: Math.round(totalPrecipMm * 10) / 10,
      maxGustKmh,
    };
    memXemaHistory.set(sanitized, { ts: Date.now(), data: history });
    return history;
  } catch {
    return cached?.data ?? null;
  }
}

// --- Climate Normals (10-year ERA5 Archive, cached 30 days in localStorage) ---
interface ClimateCachePayload {
  ts: number;
  baselineLabel: string;
  monthlyNormals: MonthlyClimateNormal[];
  dayOfYearHighs: number[];
  dayOfYearLows: number[];
}

function dayOfYearFromIso(iso: string): number {
  const [y, m, d] = iso.split('-').map(Number);
  const start = Date.UTC(y, 0, 1);
  const cur = Date.UTC(y, m - 1, d);
  return Math.max(1, Math.min(366, Math.floor((cur - start) / 86400000) + 1));
}

export async function fetchClimateAverages(
  lat: number,
  lon: number,
  todayDateIso: string,
  todayForecastHigh: number,
): Promise<ClimateAverages | null> {
  const gridKey = `temps_climate_${lat.toFixed(1)}_${lon.toFixed(1)}`;
  let payload: ClimateCachePayload | null = null;
  try {
    const raw = localStorage.getItem(gridKey);
    if (raw) {
      const parsed = JSON.parse(raw) as ClimateCachePayload;
      if (Date.now() - parsed.ts < 30 * 86400 * 1000 && parsed.monthlyNormals?.length === 12) {
        payload = parsed;
      }
    }
  } catch {
    // ignore
  }

  if (!payload) {
    try {
      const currentYear = Number(todayDateIso.slice(0, 4)) || new Date().getFullYear();
      const endYear = Math.max(2020, currentYear - 1);
      const startYear = endYear - 9;
      const params = new URLSearchParams({
        latitude: lat.toFixed(4),
        longitude: lon.toFixed(4),
        start_date: `${startYear}-01-01`,
        end_date: `${endYear}-12-31`,
        daily: 'temperature_2m_max,temperature_2m_min,precipitation_sum',
        timezone: 'auto',
      });
      const res = await fetchJson<any>(`${OPEN_METEO_ARCHIVE_URL}?${params.toString()}`, 15000);
      const daily = res?.daily;
      if (!daily?.time?.length) return null;

      const mHighSum = new Float64Array(13);
      const mHighCnt = new Int32Array(13);
      const mLowSum = new Float64Array(13);
      const mLowCnt = new Int32Array(13);
      const mPrecipSum = new Float64Array(13);
      const mYears = Array.from({ length: 13 }, () => new Set<number>());

      const doyHighSum = new Float64Array(367);
      const doyHighCnt = new Int32Array(367);
      const doyLowSum = new Float64Array(367);
      const doyLowCnt = new Int32Array(367);

      for (let i = 0; i < daily.time.length; i++) {
        const iso: string = daily.time[i];
        const y = Number(iso.slice(0, 4));
        const m = Number(iso.slice(5, 7));
        const doy = dayOfYearFromIso(iso);
        const hi = daily.temperature_2m_max?.[i];
        const lo = daily.temperature_2m_min?.[i];
        const pr = daily.precipitation_sum?.[i];
        if (typeof hi === 'number') {
          mHighSum[m] += hi;
          mHighCnt[m]++;
          doyHighSum[doy] += hi;
          doyHighCnt[doy]++;
        }
        if (typeof lo === 'number') {
          mLowSum[m] += lo;
          mLowCnt[m]++;
          doyLowSum[doy] += lo;
          doyLowCnt[doy]++;
        }
        if (typeof pr === 'number') {
          mPrecipSum[m] += Math.max(0, pr);
          mYears[m].add(y);
        }
      }

      const monthlyNormals: MonthlyClimateNormal[] = [];
      for (let m = 1; m <= 12; m++) {
        const yrs = Math.max(1, mYears[m].size);
        monthlyNormals.push({
          month: m,
          avgHigh: Math.round((mHighCnt[m] ? mHighSum[m] / mHighCnt[m] : 0) * 10) / 10,
          avgLow: Math.round((mLowCnt[m] ? mLowSum[m] / mLowCnt[m] : 0) * 10) / 10,
          avgPrecipMm: Math.round((mPrecipSum[m] / yrs) * 10) / 10,
        });
      }

      const dayOfYearHighs: number[] = [];
      const dayOfYearLows: number[] = [];
      for (let t = 1; t <= 366; t++) {
        let hs = 0, hc = 0, ls = 0, lc = 0;
        for (let c = 1; c <= 366; c++) {
          const diff = Math.abs(c - t);
          const dist = Math.min(diff, 365 - diff);
          if (dist <= 3) {
            hs += doyHighSum[c];
            hc += doyHighCnt[c];
            ls += doyLowSum[c];
            lc += doyLowCnt[c];
          }
        }
        const mFallback = Math.min(12, Math.max(1, Math.ceil((t / 366) * 12)));
        dayOfYearHighs.push(Math.round((hc ? hs / hc : monthlyNormals[mFallback - 1].avgHigh) * 10) / 10);
        dayOfYearLows.push(Math.round((lc ? ls / lc : monthlyNormals[mFallback - 1].avgLow) * 10) / 10);
      }

      payload = {
        ts: Date.now(),
        baselineLabel: `${startYear}–${endYear}`,
        monthlyNormals,
        dayOfYearHighs,
        dayOfYearLows,
      };
      try {
        localStorage.setItem(gridKey, JSON.stringify(payload));
      } catch {
        // ignore quota
      }
    } catch {
      return null;
    }
  }

  const monthIdx = Math.max(1, Math.min(12, Number(todayDateIso.slice(5, 7)) || 1));
  const doyIdx = Math.max(0, Math.min(365, dayOfYearFromIso(todayDateIso) - 1));
  const monthNormal = payload.monthlyNormals[monthIdx - 1];
  const todayNormalHigh = payload.dayOfYearHighs[doyIdx] ?? monthNormal.avgHigh;
  const todayNormalLow = payload.dayOfYearLows[doyIdx] ?? monthNormal.avgLow;

  // Optionally fetch MTD precip
  let mtdPrecip: number | null = null;
  try {
    const mtdParams = new URLSearchParams({
      latitude: lat.toFixed(4),
      longitude: lon.toFixed(4),
      daily: 'precipitation_sum',
      past_days: '31',
      forecast_days: '1',
      timezone: 'auto',
      timeformat: 'iso8601',
    });
    const mtdRes = await fetchJson<any>(`${OPEN_METEO_FORECAST_URL}?${mtdParams.toString()}`, 8000);
    const times: string[] = mtdRes?.daily?.time ?? [];
    const precs: Array<number | null> = mtdRes?.daily?.precipitation_sum ?? [];
    const ym = todayDateIso.slice(0, 7);
    let sum = 0;
    let cnt = 0;
    for (let i = 0; i < times.length; i++) {
      if (times[i].startsWith(ym) && times[i] <= todayDateIso && typeof precs[i] === 'number') {
        sum += Math.max(0, precs[i]!);
        cnt++;
      }
    }
    if (cnt > 0) mtdPrecip = Math.round(sum * 10) / 10;
  } catch {
    // ignore
  }

  return {
    todayNormalHigh,
    todayNormalLow,
    todayTempDeltaFromNormal: Math.round((todayForecastHigh - todayNormalHigh) * 10) / 10,
    currentMonthIndex: monthIdx,
    currentMonthNormalPrecipMm: monthNormal.avgPrecipMm,
    currentMonthObservedPrecipMm: mtdPrecip,
    monthlyNormals: payload.monthlyNormals,
    baselineLabel: payload.baselineLabel,
  };
}

// --- RainViewer Radar ---
export async function fetchRainViewerTimeline(): Promise<RadarTimeline | null> {
  try {
    const data = await fetchJson<any>(RAINVIEWER_URL, 10000);
    const host = data?.host ?? 'https://tilecache.rainviewer.com';
    const past = (data?.radar?.past ?? []).map((f: any) => ({
      timeEpochSeconds: Number(f.time),
      path: String(f.path),
      isNowcast: false,
    }));
    const nowcast = (data?.radar?.nowcast ?? []).map((f: any) => ({
      timeEpochSeconds: Number(f.time),
      path: String(f.path),
      isNowcast: true,
    }));
    return {
      host,
      pastFrames: past,
      nowcastFrames: nowcast,
      generatedAtEpochSeconds: Number(data?.generated ?? Math.floor(Date.now() / 1000)),
    };
  } catch {
    return null;
  }
}

// --- Multi-coordinate Spatial Grid for Temperature / Wind / AQI map layers ---
export async function fetchSpatialGrid(
  layer: WeatherMapLayer,
  bounds: GeoBounds,
  rows = 7,
  cols = 7,
): Promise<SpatialGridData | null> {
  const lats: string[] = [];
  const lons: string[] = [];
  for (let r = 0; r < rows; r++) {
    const lat = bounds.maxLat - ((bounds.maxLat - bounds.minLat) * r) / (rows - 1);
    const latStr = lat.toFixed(4);
    for (let c = 0; c < cols; c++) {
      const lon = bounds.minLon + ((bounds.maxLon - bounds.minLon) * c) / (cols - 1);
      lats.push(latStr);
      lons.push(lon.toFixed(4));
    }
  }

  const isAqi = layer === 'AIR_QUALITY';
  const baseUrl = isAqi ? OPEN_METEO_AQI_URL : OPEN_METEO_FORECAST_URL;
  const params = new URLSearchParams({
    latitude: lats.join(','),
    longitude: lons.join(','),
    hourly: isAqi ? 'european_aqi' : 'temperature_2m,precipitation,wind_speed_10m,wind_direction_10m',
    forecast_days: '2',
    timeformat: 'unixtime',
    timezone: 'GMT',
  });

  try {
    const raw = await fetchJson<any>(`${baseUrl}?${params.toString()}`, 15000);
    const list: any[] = Array.isArray(raw) ? raw : [raw];
    if (list.length !== rows * cols) return null;
    const times: number[] = list[0]?.hourly?.time ?? [];
    if (times.length === 0) return null;

    const varKey =
      layer === 'TEMPERATURE'
        ? 'temperature_2m'
        : layer === 'PRECIPITATION'
          ? 'precipitation'
          : layer === 'WIND'
            ? 'wind_speed_10m'
            : 'european_aqi';

    const values: Float32Array[] = [];
    const secondaryValues: Float32Array[] | null = layer === 'WIND' ? [] : null;

    for (let t = 0; t < times.length; t++) {
      const arr = new Float32Array(rows * cols);
      const sec = secondaryValues ? new Float32Array(rows * cols) : null;
      for (let i = 0; i < rows * cols; i++) {
        const v = list[i]?.hourly?.[varKey]?.[t];
        arr[i] = typeof v === 'number' ? v : NaN;
        if (sec) {
          const d = list[i]?.hourly?.wind_direction_10m?.[t];
          sec[i] = typeof d === 'number' ? d : 0;
        }
      }
      values.push(arr);
      if (sec && secondaryValues) secondaryValues.push(sec);
    }

    return {
      layer,
      bounds,
      rows,
      cols,
      timestampsEpochSeconds: times,
      values,
      secondaryValues,
    };
  } catch {
    return null;
  }
}
