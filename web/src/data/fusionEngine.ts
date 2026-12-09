import type {
  AirQualityData,
  ClimateAverages,
  CurrentWeather,
  DailyForecast,
  ForecastConfidence,
  HourlyAqiPoint,
  HourlyForecast,
  PressureTrend,
  SavedCity,
  WeatherBundle,
  WeatherModelSource,
  XemaMatch,
  XemaOverrideBlockedReason,
  XemaTelemetry,
} from '../domain/models';
import { formatHourInZone, formatShortCatalanWeekday, localDateIsoInZone } from '../domain/formatting';
import { computeMoonData, computeSolarTwilight } from './astronomy';

const SHORT_RANGE_HOURS = 48;
const DEFAULT_PRESSURE_HPA = 1013.25;
const DEFAULT_VISIBILITY_METERS = 20_000;
const MAX_XEMA_ELEVATION_DIFF_METERS = 300;
// XEMA publishes 30-min intervals with ~25–45 min Socrata ingestion delay; 90 min avoids false cutoffs
const FRESHNESS_MAX_AGE_SECONDS = 5400;
const MAX_CLOCK_SKEW_SECONDS = 600;

function firstNum(...vals: Array<number | null | undefined>): number | null {
  for (const v of vals) {
    if (typeof v === 'number' && !Number.isNaN(v)) return v;
  }
  return null;
}

function at(arr: Array<number | null> | undefined, idx: number): number | null {
  if (!arr || idx < 0 || idx >= arr.length) return null;
  const v = arr[idx];
  return typeof v === 'number' && !Number.isNaN(v) ? v : null;
}

function computeDewPointCelsius(tempC: number, humidityPercent: number): number {
  const rh = Math.max(1, Math.min(100, humidityPercent));
  const a = 17.625;
  const b = 243.04;
  const gamma = Math.log(rh / 100) + (a * tempC) / (b + tempC);
  return Math.round(((b * gamma) / (a - gamma)) * 10) / 10;
}

function populationStdDev(samples: number[]): number {
  if (samples.length <= 1) return 0;
  const mean = samples.reduce((a, b) => a + b, 0) / samples.length;
  const variance = samples.reduce((acc, v) => acc + (v - mean) ** 2, 0) / samples.length;
  return Math.sqrt(variance);
}

function classifyConfidence(tempStdDev: number, precipSpread: number): ForecastConfidence {
  if (tempStdDev < 1.2 && precipSpread < 1.5) return 'HIGH';
  if (tempStdDev <= 2.5 && precipSpread <= 4.0) return 'MEDIUM';
  return 'LOW';
}

function buildEnsembleSamples(
  arome: number | null,
  icon: number | null,
  ecmwf: number | null,
  best: number | null,
): number[] {
  const primary = [arome, icon, ecmwf].filter((v): v is number => v !== null);
  if (primary.length >= 2) return primary;
  if (best !== null && !primary.includes(best)) return [...primary, best];
  return primary;
}

function buildActiveModelSummary(isXemaActive: boolean, hasArome: boolean, hasIcon: boolean): string {
  const parts: string[] = [];
  if (isXemaActive) parts.push('XEMA');
  if (hasArome) parts.push('AROME HD');
  else if (hasIcon) parts.push('ICON-EU');
  parts.push('ECMWF');
  return parts.join(' + ');
}

export function fuseWeatherData(params: {
  city: SavedCity;
  forecast: any;
  airQuality: any | null;
  xemaMatch: XemaMatch | null;
  xemaOverrideEnabled: boolean;
  climateAverages?: ClimateAverages | null;
  nowEpochSeconds?: number;
}): WeatherBundle {
  const {
    city,
    forecast,
    airQuality,
    xemaMatch,
    xemaOverrideEnabled,
    climateAverages = null,
    nowEpochSeconds = Math.floor(Date.now() / 1000),
  } = params;

  const timezone: string = forecast?.timezone || city.timezone || 'Europe/Madrid';
  const utcOffsetSeconds: number = Number(forecast?.utc_offset_seconds ?? 0);
  const resolvedCity: SavedCity = { ...city, timezone };
  const locationElevationMeters =
    typeof forecast?.elevation === 'number' ? Math.round(forecast.elevation) : null;

  const h = forecast?.hourly ?? {};
  const d = forecast?.daily ?? {};
  const times: number[] = h.time ?? [];

  const todayIso = localDateIsoInZone(nowEpochSeconds, timezone);
  const yesterdayIso = localDateIsoInZone(nowEpochSeconds - 86400, timezone);

  let currentHourIdx = 0;
  for (let i = 0; i < times.length; i++) {
    if (times[i] <= nowEpochSeconds) currentHourIdx = i;
    else break;
  }
  const currentHourEpoch = times[currentHourIdx] ?? nowEpochSeconds;

  const allBuilt: HourlyForecast[] = times.map((epoch, idx) => {
    const hoursFromNow = idx - currentHourIdx;
    const isShortRange = hoursFromNow < SHORT_RANGE_HOURS;
    const isCurrentHour = idx === currentHourIdx;
    const isPastHour = idx < currentHourIdx;

    const aromeT = at(h.temperature_2m_meteofrance_arome_france_hd, idx);
    const iconT = at(h.temperature_2m_icon_eu, idx);
    const ecmwfT = at(h.temperature_2m_ecmwf_ifs025, idx);
    const bestT = at(h.temperature_2m_best_match, idx);

    const aromeP = at(h.precipitation_meteofrance_arome_france_hd, idx);
    const iconP = at(h.precipitation_icon_eu, idx);
    const ecmwfP = at(h.precipitation_ecmwf_ifs025, idx);
    const bestP = at(h.precipitation_best_match, idx);

    let primarySource: WeatherModelSource;
    let temperature: number;
    let apparentTemperature: number;
    let humidityPercent: number;
    let dewPoint: number;
    let precipMm: number;
    let windSpeedKmh: number;
    let windGustsKmh: number;
    let windDirectionDegrees: number;
    let weatherCode: number;
    let pressureHpa: number;
    let cloudCoverPercent: number;
    let precipProbability: number;

    if (isShortRange) {
      primarySource = aromeT !== null ? 'AROME_HD' : iconT !== null ? 'ICON_EU' : 'ECMWF_IFS';
      temperature = firstNum(aromeT, iconT, ecmwfT, bestT) ?? 0;
      apparentTemperature =
        firstNum(
          at(h.apparent_temperature_meteofrance_arome_france_hd, idx),
          at(h.apparent_temperature_icon_eu, idx),
          at(h.apparent_temperature_ecmwf_ifs025, idx),
          at(h.apparent_temperature_best_match, idx),
        ) ?? temperature;
      humidityPercent = Math.max(
        0,
        Math.min(
          100,
          Math.round(
            firstNum(
              at(h.relative_humidity_2m_meteofrance_arome_france_hd, idx),
              at(h.relative_humidity_2m_icon_eu, idx),
              at(h.relative_humidity_2m_ecmwf_ifs025, idx),
              at(h.relative_humidity_2m_best_match, idx),
            ) ?? 50,
          ),
        ),
      );
      dewPoint =
        firstNum(
          at(h.dew_point_2m_meteofrance_arome_france_hd, idx),
          at(h.dew_point_2m_icon_eu, idx),
          at(h.dew_point_2m_ecmwf_ifs025, idx),
          at(h.dew_point_2m_best_match, idx),
        ) ?? computeDewPointCelsius(temperature, humidityPercent);
      precipMm = Math.max(0, firstNum(aromeP, iconP, ecmwfP, bestP) ?? 0);
      windSpeedKmh = Math.max(
        0,
        firstNum(
          at(h.wind_speed_10m_meteofrance_arome_france_hd, idx),
          at(h.wind_speed_10m_icon_eu, idx),
          at(h.wind_speed_10m_ecmwf_ifs025, idx),
          at(h.wind_speed_10m_best_match, idx),
        ) ?? 0,
      );
      windGustsKmh = Math.max(
        windSpeedKmh,
        firstNum(
          at(h.wind_gusts_10m_meteofrance_arome_france_hd, idx),
          at(h.wind_gusts_10m_icon_eu, idx),
          at(h.wind_gusts_10m_ecmwf_ifs025, idx),
          at(h.wind_gusts_10m_best_match, idx),
        ) ?? windSpeedKmh,
      );
      windDirectionDegrees =
        ((Math.round(
          firstNum(
            at(h.wind_direction_10m_meteofrance_arome_france_hd, idx),
            at(h.wind_direction_10m_icon_eu, idx),
            at(h.wind_direction_10m_ecmwf_ifs025, idx),
            at(h.wind_direction_10m_best_match, idx),
          ) ?? 0,
        ) %
          360) +
          360) %
        360;
      weatherCode = Math.round(
        firstNum(
          at(h.weather_code_meteofrance_arome_france_hd, idx),
          at(h.weather_code_icon_eu, idx),
          at(h.weather_code_ecmwf_ifs025, idx),
          at(h.weather_code_best_match, idx),
        ) ?? 0,
      );
      pressureHpa =
        firstNum(
          at(h.pressure_msl_meteofrance_arome_france_hd, idx),
          at(h.pressure_msl_icon_eu, idx),
          at(h.pressure_msl_ecmwf_ifs025, idx),
          at(h.pressure_msl_best_match, idx),
        ) ?? DEFAULT_PRESSURE_HPA;
      cloudCoverPercent = Math.max(
        0,
        Math.min(
          100,
          Math.round(
            firstNum(
              at(h.cloud_cover_meteofrance_arome_france_hd, idx),
              at(h.cloud_cover_icon_eu, idx),
              at(h.cloud_cover_ecmwf_ifs025, idx),
              at(h.cloud_cover_best_match, idx),
            ) ?? 0,
          ),
        ),
      );
      precipProbability = Math.max(
        0,
        Math.min(
          100,
          Math.round(
            firstNum(
              at(h.precipitation_probability_meteofrance_arome_france_hd, idx),
              at(h.precipitation_probability_icon_eu, idx),
              at(h.precipitation_probability_ecmwf_ifs025, idx),
              at(h.precipitation_probability_best_match, idx),
            ) ?? 0,
          ),
        ),
      );
    } else {
      primarySource = 'ECMWF_IFS';
      temperature = firstNum(ecmwfT, bestT, iconT) ?? 0;
      apparentTemperature =
        firstNum(
          at(h.apparent_temperature_ecmwf_ifs025, idx),
          at(h.apparent_temperature_best_match, idx),
          at(h.apparent_temperature_icon_eu, idx),
        ) ?? temperature;
      humidityPercent = Math.max(
        0,
        Math.min(
          100,
          Math.round(
            firstNum(
              at(h.relative_humidity_2m_ecmwf_ifs025, idx),
              at(h.relative_humidity_2m_best_match, idx),
              at(h.relative_humidity_2m_icon_eu, idx),
            ) ?? 50,
          ),
        ),
      );
      dewPoint =
        firstNum(
          at(h.dew_point_2m_ecmwf_ifs025, idx),
          at(h.dew_point_2m_best_match, idx),
          at(h.dew_point_2m_icon_eu, idx),
        ) ?? computeDewPointCelsius(temperature, humidityPercent);
      precipMm = Math.max(0, firstNum(ecmwfP, bestP, iconP) ?? 0);
      windSpeedKmh = Math.max(
        0,
        firstNum(
          at(h.wind_speed_10m_ecmwf_ifs025, idx),
          at(h.wind_speed_10m_best_match, idx),
          at(h.wind_speed_10m_icon_eu, idx),
        ) ?? 0,
      );
      windGustsKmh = Math.max(
        windSpeedKmh,
        firstNum(
          at(h.wind_gusts_10m_ecmwf_ifs025, idx),
          at(h.wind_gusts_10m_best_match, idx),
          at(h.wind_gusts_10m_icon_eu, idx),
        ) ?? windSpeedKmh,
      );
      windDirectionDegrees =
        ((Math.round(
          firstNum(
            at(h.wind_direction_10m_ecmwf_ifs025, idx),
            at(h.wind_direction_10m_best_match, idx),
            at(h.wind_direction_10m_icon_eu, idx),
          ) ?? 0,
        ) %
          360) +
          360) %
        360;
      weatherCode = Math.round(
        firstNum(
          at(h.weather_code_ecmwf_ifs025, idx),
          at(h.weather_code_best_match, idx),
          at(h.weather_code_icon_eu, idx),
        ) ?? 0,
      );
      pressureHpa =
        firstNum(
          at(h.pressure_msl_ecmwf_ifs025, idx),
          at(h.pressure_msl_best_match, idx),
          at(h.pressure_msl_icon_eu, idx),
        ) ?? DEFAULT_PRESSURE_HPA;
      cloudCoverPercent = Math.max(
        0,
        Math.min(
          100,
          Math.round(
            firstNum(
              at(h.cloud_cover_ecmwf_ifs025, idx),
              at(h.cloud_cover_best_match, idx),
              at(h.cloud_cover_icon_eu, idx),
            ) ?? 0,
          ),
        ),
      );
      precipProbability = Math.max(
        0,
        Math.min(
          100,
          Math.round(
            firstNum(
              at(h.precipitation_probability_ecmwf_ifs025, idx),
              at(h.precipitation_probability_best_match, idx),
              at(h.precipitation_probability_icon_eu, idx),
            ) ?? 0,
          ),
        ),
      );
    }

    const uvIndex = Math.max(0, at(h.uv_index_best_match, idx) ?? 0);
    const visibilityMeters = Math.max(0, at(h.visibility_best_match, idx) ?? DEFAULT_VISIBILITY_METERS);
    const isDay =
      (firstNum(
        at(h.is_day_best_match, idx),
        at(h.is_day_ecmwf_ifs025, idx),
        at(h.is_day_icon_eu, idx),
        at(h.is_day_meteofrance_arome_france_hd, idx),
      ) ?? 1) === 1;

    const tempSamples = buildEnsembleSamples(aromeT, iconT, ecmwfT, bestT);
    const precipSamples = buildEnsembleSamples(aromeP, iconP, ecmwfP, bestP).map((v) => Math.max(0, v));
    const tempMinSpread = tempSamples.length ? Math.min(...tempSamples) : temperature;
    const tempMaxSpread = tempSamples.length ? Math.max(...tempSamples) : temperature;
    const tempStdDev = populationStdDev(tempSamples);
    const precipMinSpread = precipSamples.length ? Math.min(...precipSamples) : precipMm;
    const precipMaxSpread = precipSamples.length ? Math.max(...precipSamples) : precipMm;

    return {
      epochSeconds: epoch,
      localHourLabel: isCurrentHour ? 'Ara' : formatHourInZone(epoch, timezone),
      temperature,
      apparentTemperature,
      precipMm,
      precipProbability,
      weatherCode,
      isDay,
      windSpeedKmh,
      windGustsKmh,
      windDirectionDegrees,
      humidityPercent,
      dewPoint,
      pressureHpa,
      uvIndex,
      visibilityMeters,
      cloudCoverPercent,
      modelBreakdown: {
        aromeTemp: aromeT,
        ecmwfTemp: ecmwfT,
        iconTemp: iconT,
        tempMinSpread,
        tempMaxSpread,
        tempStdDev,
        aromePrecip: aromeP,
        ecmwfPrecip: ecmwfP,
        iconPrecip: iconP,
        precipMinSpread,
        precipMaxSpread,
        primarySource,
      },
      confidence: classifyConfidence(tempStdDev, precipMaxSpread - precipMinSpread),
      isPastHour,
      isCurrentHour,
    };
  });

  const yesterdayHourly = allBuilt.filter((pt) => localDateIsoInZone(pt.epochSeconds, timezone) === yesterdayIso);
  const hourly = allBuilt.filter((pt) => localDateIsoInZone(pt.epochSeconds, timezone) >= todayIso);

  const windowStart = currentHourEpoch - 23 * 3600;
  const recentSlots = allBuilt.filter((pt) => pt.epochSeconds >= windowStart && pt.epochSeconds <= currentHourEpoch);
  const precipLast24hMm =
    recentSlots.length > 0
      ? Math.round(recentSlots.reduce((s, p) => s + p.precipMm, 0) * 100) / 100
      : null;

  // Daily forecasts
  const dailyTimes: number[] = d.time ?? [];
  const daily: DailyForecast[] = [];
  let yesterdayTempMin: number | null = null;
  let yesterdayTempMax: number | null = null;

  for (let i = 0; i < dailyTimes.length; i++) {
    const dayEpoch = dailyTimes[i];
    const dateIso = localDateIsoInZone(dayEpoch + 43200, timezone);
    const isShort = dateIso === todayIso || daily.length <= 1;

    const rawMax =
      (isShort
        ? firstNum(
            at(d.temperature_2m_max_meteofrance_arome_france_hd, i),
            at(d.temperature_2m_max_icon_eu, i),
            at(d.temperature_2m_max_ecmwf_ifs025, i),
            at(d.temperature_2m_max_best_match, i),
          )
        : firstNum(
            at(d.temperature_2m_max_ecmwf_ifs025, i),
            at(d.temperature_2m_max_best_match, i),
            at(d.temperature_2m_max_icon_eu, i),
          )) ?? 0;

    const rawMin =
      (isShort
        ? firstNum(
            at(d.temperature_2m_min_meteofrance_arome_france_hd, i),
            at(d.temperature_2m_min_icon_eu, i),
            at(d.temperature_2m_min_ecmwf_ifs025, i),
            at(d.temperature_2m_min_best_match, i),
          )
        : firstNum(
            at(d.temperature_2m_min_ecmwf_ifs025, i),
            at(d.temperature_2m_min_best_match, i),
            at(d.temperature_2m_min_icon_eu, i),
          )) ?? rawMax;

    const tempMin = Math.min(rawMin, rawMax);
    const tempMax = Math.max(rawMin, rawMax);

    if (dateIso === yesterdayIso) {
      yesterdayTempMin = tempMin;
      yesterdayTempMax = tempMax;
      continue;
    }
    if (dateIso < todayIso) continue;

    const weatherCode = Math.round(
      (isShort
        ? firstNum(
            at(d.weather_code_meteofrance_arome_france_hd, i),
            at(d.weather_code_icon_eu, i),
            at(d.weather_code_ecmwf_ifs025, i),
            at(d.weather_code_best_match, i),
          )
        : firstNum(
            at(d.weather_code_ecmwf_ifs025, i),
            at(d.weather_code_best_match, i),
            at(d.weather_code_icon_eu, i),
          )) ?? 0,
    );

    const precipSumMm = Math.max(
      0,
      (isShort
        ? firstNum(
            at(d.precipitation_sum_meteofrance_arome_france_hd, i),
            at(d.precipitation_sum_icon_eu, i),
            at(d.precipitation_sum_ecmwf_ifs025, i),
            at(d.precipitation_sum_best_match, i),
          )
        : firstNum(
            at(d.precipitation_sum_ecmwf_ifs025, i),
            at(d.precipitation_sum_best_match, i),
            at(d.precipitation_sum_icon_eu, i),
          )) ?? 0,
    );

    const precipProbabilityMax = Math.max(
      0,
      Math.min(
        100,
        Math.round(
          (isShort
            ? firstNum(
                at(d.precipitation_probability_max_meteofrance_arome_france_hd, i),
                at(d.precipitation_probability_max_icon_eu, i),
                at(d.precipitation_probability_max_ecmwf_ifs025, i),
                at(d.precipitation_probability_max_best_match, i),
              )
            : firstNum(
                at(d.precipitation_probability_max_ecmwf_ifs025, i),
                at(d.precipitation_probability_max_best_match, i),
                at(d.precipitation_probability_max_icon_eu, i),
              )) ?? 0,
        ),
      ),
    );

    const windSpeedMaxKmh = Math.max(
      0,
      firstNum(
        at(d.wind_speed_10m_max_ecmwf_ifs025, i),
        at(d.wind_speed_10m_max_best_match, i),
        at(d.wind_speed_10m_max_icon_eu, i),
      ) ?? 0,
    );

    const windGustsMaxKmh = Math.max(
      windSpeedMaxKmh,
      firstNum(
        at(d.wind_gusts_10m_max_ecmwf_ifs025, i),
        at(d.wind_gusts_10m_max_best_match, i),
        at(d.wind_gusts_10m_max_icon_eu, i),
      ) ?? windSpeedMaxKmh,
    );

    const uvIndexMax = Math.max(0, at(d.uv_index_max_best_match, i) ?? 0);
    const sunriseEpochSeconds =
      firstNum(
        at(d.sunrise_best_match, i),
        at(d.sunrise_ecmwf_ifs025, i),
        at(d.sunrise_icon_eu, i),
      ) ?? dayEpoch;
    const sunsetEpochSeconds =
      firstNum(
        at(d.sunset_best_match, i),
        at(d.sunset_ecmwf_ifs025, i),
        at(d.sunset_icon_eu, i),
      ) ?? dayEpoch + 43200;

    daily.push({
      dateIso,
      dayLabel: dateIso === todayIso ? 'Avui' : formatShortCatalanWeekday(dateIso),
      weatherCode,
      tempMin,
      tempMax,
      precipProbabilityMax,
      precipSumMm,
      uvIndexMax,
      windSpeedMaxKmh,
      windGustsMaxKmh,
      sunriseEpochSeconds,
      sunsetEpochSeconds,
      confidence: daily.length <= 2 ? 'HIGH' : daily.length <= 6 ? 'MEDIUM' : 'LOW',
    });
  }

  // Pressure trend over +/-3h
  const curPress = allBuilt[currentHourIdx]?.pressureHpa ?? DEFAULT_PRESSURE_HPA;
  const prevPress = allBuilt[Math.max(0, currentHourIdx - 3)]?.pressureHpa ?? curPress;
  const pressDelta = curPress - prevPress;
  const pressureTrend: PressureTrend =
    pressDelta >= 0.8 ? 'RISING' : pressDelta <= -0.8 ? 'FALLING' : 'STEADY';

  // Astronomy
  const moonData = computeMoonData(
    resolvedCity.latitude,
    resolvedCity.longitude,
    nowEpochSeconds,
    utcOffsetSeconds,
    timezone,
  );
  const solarTwilight = computeSolarTwilight(
    resolvedCity.latitude,
    resolvedCity.longitude,
    nowEpochSeconds,
    utcOffsetSeconds,
  );

  // Base current weather: prioritize our high-res fused AROME HD/ECMWF currentHourForecast
  // over Open-Meteo's raw `current` (which comes from coarse `best_match`), ensuring 100% coherence
  // between the hero thermometer and the "Ara" hourly slot.
  const curDto = forecast?.current ?? {};
  const curHour = hourly.find((x) => x.isCurrentHour) ?? hourly[0];
  const todayDaily = daily[0];
  const hasFusedHourlyTemp =
    curHour !== undefined &&
    (curHour.modelBreakdown.aromeTemp !== null ||
      curHour.modelBreakdown.iconTemp !== null ||
      curHour.modelBreakdown.ecmwfTemp !== null);

  const baseCurrent: CurrentWeather = {
    temperature: (hasFusedHourlyTemp ? curHour.temperature : firstNum(curDto.temperature_2m, curHour?.temperature)) ?? 0,
    apparentTemperature: firstNum(curDto.apparent_temperature, curHour?.apparentTemperature) ?? 0,
    conditionWmoCode: Math.round(firstNum(curDto.weather_code, curHour?.weatherCode) ?? 0),
    isDay: (firstNum(curDto.is_day) ?? (curHour?.isDay ? 1 : 0)) === 1,
    humidityPercent: Math.round(firstNum(curDto.relative_humidity_2m, curHour?.humidityPercent) ?? 50),
    dewPoint: firstNum(curDto.dew_point_2m, curHour?.dewPoint) ?? 0,
    windSpeedKmh: firstNum(curDto.wind_speed_10m, curHour?.windSpeedKmh) ?? 0,
    windGustsKmh: firstNum(curDto.wind_gusts_10m, curHour?.windGustsKmh) ?? 0,
    windDirectionDegrees:
      ((Math.round(firstNum(curDto.wind_direction_10m, curHour?.windDirectionDegrees) ?? 0) % 360) + 360) % 360,
    pressureHpa: firstNum(curDto.pressure_msl, curHour?.pressureHpa) ?? DEFAULT_PRESSURE_HPA,
    pressureTrend,
    uvIndex: Math.max(0, firstNum(curDto.uv_index, curHour?.uvIndex) ?? 0),
    visibilityMeters: Math.max(0, firstNum(curDto.visibility, curHour?.visibilityMeters) ?? DEFAULT_VISIBILITY_METERS),
    cloudCoverPercent: Math.round(firstNum(curDto.cloud_cover, curHour?.cloudCoverPercent) ?? 0),
    precipLastHourMm: Math.max(0, firstNum(curDto.precipitation, curHour?.precipMm) ?? 0),
    isXemaOverride: false,
    sunriseEpochSeconds: todayDaily?.sunriseEpochSeconds ?? solarTwilight.sunriseEpochSeconds,
    sunsetEpochSeconds: todayDaily?.sunsetEpochSeconds ?? solarTwilight.sunsetEpochSeconds,
  };

  // XEMA Fusion
  let finalCurrent = baseCurrent;
  let xemaTelemetry: XemaTelemetry | null = null;
  if (xemaMatch) {
    const obs = xemaMatch.observation;
    const ageSeconds = nowEpochSeconds - obs.observationEpochSeconds;
    const isFresh = ageSeconds >= -MAX_CLOCK_SKEW_SECONDS && ageSeconds <= FRESHNESS_MAX_AGE_SECONDS;
    const elevDiff =
      locationElevationMeters !== null ? xemaMatch.station.altitudeMeters - locationElevationMeters : null;
    const isAltOk = elevDiff === null || Math.abs(elevDiff) <= MAX_XEMA_ELEVATION_DIFF_METERS;

    let blockedReason: XemaOverrideBlockedReason | null = null;
    if (!xemaOverrideEnabled) blockedReason = 'DISABLED_BY_USER';
    else if (!isAltOk) blockedReason = 'ALTITUDE_MISMATCH';
    else if (!isFresh) blockedReason = 'STALE_READING';

    const active = xemaOverrideEnabled && isFresh && isAltOk;

    if (active) {
      const newTemp = obs.temperatureC ?? baseCurrent.temperature;
      const newHum = obs.humidityPercent ?? baseCurrent.humidityPercent;
      finalCurrent = {
        ...baseCurrent,
        temperature: newTemp,
        humidityPercent: newHum,
        dewPoint:
          obs.temperatureC !== null && obs.humidityPercent !== null
            ? computeDewPointCelsius(newTemp, newHum)
            : baseCurrent.dewPoint,
        windSpeedKmh: obs.windSpeedKmh ?? baseCurrent.windSpeedKmh,
        windGustsKmh: obs.windGustsKmh ?? baseCurrent.windGustsKmh,
        windDirectionDegrees: obs.windDirectionDeg ?? baseCurrent.windDirectionDegrees,
        isXemaOverride: true,
      };
    }

    xemaTelemetry = {
      stationCode: xemaMatch.station.code,
      stationName: xemaMatch.station.name,
      municipality: xemaMatch.station.municipality,
      distanceKm: xemaMatch.distanceKm,
      altitudeMeters: xemaMatch.station.altitudeMeters,
      observationEpochSeconds: obs.observationEpochSeconds,
      xemaTemp: obs.temperatureC,
      xemaHumidity: obs.humidityPercent,
      xemaWindSpeedKmh: obs.windSpeedKmh,
      xemaWindGustsKmh: obs.windGustsKmh,
      xemaWindDirectionDeg: obs.windDirectionDeg,
      modelComparisonTemp: baseCurrent.temperature,
      modelComparisonHumidity: baseCurrent.humidityPercent,
      modelComparisonGustsKmh: baseCurrent.windGustsKmh,
      isActiveOverride: active,
      locationElevationMeters,
      elevationDifferenceMeters: elevDiff,
      overrideBlockedReason: blockedReason,
    };
  }

  // When live XEMA observation is active, anchor the "Ara" hourly slot to ground-truth
  // while preserving raw NWP modelBreakdown curves for Meteorologist Mode verification.
  const syncedHourly = finalCurrent.isXemaOverride
    ? hourly.map((h) =>
        h.isCurrentHour
          ? {
              ...h,
              temperature: finalCurrent.temperature,
              humidityPercent: finalCurrent.humidityPercent,
              dewPoint: finalCurrent.dewPoint,
              windSpeedKmh: finalCurrent.windSpeedKmh,
              windGustsKmh: finalCurrent.windGustsKmh,
              windDirectionDegrees: finalCurrent.windDirectionDegrees,
            }
          : h,
      )
    : hourly;

  // Clamp today's daily range to current temperature
  if (daily.length > 0) {
    daily[0] = {
      ...daily[0],
      tempMax: Math.max(daily[0].tempMax, finalCurrent.temperature),
      tempMin: Math.min(daily[0].tempMin, finalCurrent.temperature),
    };
  }

  // Air quality
  let aqData: AirQualityData | null = null;
  if (airQuality?.current) {
    const c = airQuality.current;
    const ah = airQuality.hourly ?? {};
    const aTimes: number[] = ah.time ?? [];
    const hourlyAqi: HourlyAqiPoint[] = [];
    for (let i = 0; i < aTimes.length; i++) {
      const aqiVal = at(ah.european_aqi, i);
      if (aqiVal === null) continue;
      hourlyAqi.push({
        epochSeconds: aTimes[i],
        localHourLabel: formatHourInZone(aTimes[i], timezone),
        europeanAqi: Math.round(aqiVal),
        pm25: at(ah.pm2_5, i),
        pm10: at(ah.pm10, i),
        ozone: at(ah.ozone, i),
        nitrogenDioxide: at(ah.nitrogen_dioxide, i),
      });
    }

    // Determine primary pollutant
    const pm25 = typeof c.pm2_5 === 'number' ? c.pm2_5 : null;
    const pm10 = typeof c.pm10 === 'number' ? c.pm10 : null;
    const o3 = typeof c.ozone === 'number' ? c.ozone : null;
    const no2 = typeof c.nitrogen_dioxide === 'number' ? c.nitrogen_dioxide : null;
    const ratios: Array<[string, number]> = [];
    if (pm25 !== null) ratios.push(['PM2,5', pm25 / 25]);
    if (pm10 !== null) ratios.push(['PM10', pm10 / 50]);
    if (o3 !== null) ratios.push(['O₃', o3 / 100]);
    if (no2 !== null) ratios.push(['NO₂', no2 / 40]);
    ratios.sort((a, b) => b[1] - a[1]);

    aqData = {
      europeanAqi: Math.round(c.european_aqi ?? 0),
      pm25,
      pm10,
      ozone: o3,
      nitrogenDioxide: no2,
      hourlyAqi,
      primaryPollutant: ratios[0]?.[0] ?? null,
    };
  }

  const upcoming = hourly.filter((x) => !x.isPastHour);
  const shortUpcoming = upcoming.slice(0, SHORT_RANGE_HOURS);
  const hasArome = shortUpcoming.some((x) => x.modelBreakdown.primarySource === 'AROME_HD');
  const hasIcon = shortUpcoming.some((x) => x.modelBreakdown.primarySource === 'ICON_EU');
  const first24 = upcoming.slice(0, 24);
  const avgStd = first24.length
    ? first24.reduce((s, p) => s + p.modelBreakdown.tempStdDev, 0) / first24.length
    : 0;
  const maxPSpread = first24.length
    ? Math.max(...first24.map((p) => p.modelBreakdown.precipMaxSpread - p.modelBreakdown.precipMinSpread))
    : 0;

  return {
    city: resolvedCity,
    fetchedAtEpochSeconds: nowEpochSeconds,
    current: finalCurrent,
    hourly: syncedHourly,
    daily,
    airQuality: aqData,
    xemaTelemetry,
    confidence: classifyConfidence(avgStd, maxPSpread),
    activeModelSummary: buildActiveModelSummary(xemaTelemetry?.isActiveOverride === true, hasArome, hasIcon),
    locationElevationMeters,
    yesterdayTempMax,
    yesterdayTempMin,
    yesterdayHourly,
    moonData,
    solarTwilight,
    climateAverages,
    precipLast24hMm,
  };
}

export function reconcileXemaToggle(bundle: WeatherBundle, enabled: boolean): WeatherBundle {
  const t = bundle.xemaTelemetry;
  if (!t) return bundle;
  const ageSec = bundle.fetchedAtEpochSeconds - t.observationEpochSeconds;
  const isFresh = ageSec >= -MAX_CLOCK_SKEW_SECONDS && ageSec <= FRESHNESS_MAX_AGE_SECONDS;
  const isAltOk =
    t.elevationDifferenceMeters === null ||
    Math.abs(t.elevationDifferenceMeters) <= MAX_XEMA_ELEVATION_DIFF_METERS;
  const desiredActive = enabled && isFresh && isAltOk;

  let blockedReason: XemaOverrideBlockedReason | null = null;
  if (!enabled) blockedReason = 'DISABLED_BY_USER';
  else if (!isAltOk) blockedReason = 'ALTITUDE_MISMATCH';
  else if (!isFresh) blockedReason = 'STALE_READING';

  const curHour = bundle.hourly.find((h) => h.isCurrentHour) ?? bundle.hourly[0];
  const updatedCurrent: CurrentWeather = desiredActive
    ? {
        ...bundle.current,
        temperature: t.xemaTemp ?? bundle.current.temperature,
        humidityPercent: t.xemaHumidity ?? bundle.current.humidityPercent,
        dewPoint:
          t.xemaTemp !== null && t.xemaHumidity !== null
            ? computeDewPointCelsius(t.xemaTemp, t.xemaHumidity)
            : bundle.current.dewPoint,
        windSpeedKmh: t.xemaWindSpeedKmh ?? bundle.current.windSpeedKmh,
        windGustsKmh: t.xemaWindGustsKmh ?? bundle.current.windGustsKmh,
        windDirectionDegrees: t.xemaWindDirectionDeg ?? bundle.current.windDirectionDegrees,
        isXemaOverride: true,
      }
    : {
        ...bundle.current,
        temperature: t.modelComparisonTemp ?? bundle.current.temperature,
        humidityPercent: t.modelComparisonHumidity ?? bundle.current.humidityPercent,
        dewPoint: curHour?.dewPoint ?? bundle.current.dewPoint,
        windSpeedKmh: curHour?.windSpeedKmh ?? bundle.current.windSpeedKmh,
        windGustsKmh: t.modelComparisonGustsKmh ?? bundle.current.windGustsKmh,
        windDirectionDegrees: curHour?.windDirectionDegrees ?? bundle.current.windDirectionDegrees,
        isXemaOverride: false,
      };

  const updatedHourly = bundle.hourly.map((h) =>
    h.isCurrentHour
      ? {
          ...h,
          temperature: updatedCurrent.temperature,
          humidityPercent: updatedCurrent.humidityPercent,
          dewPoint: updatedCurrent.dewPoint,
          windSpeedKmh: updatedCurrent.windSpeedKmh,
          windGustsKmh: updatedCurrent.windGustsKmh,
          windDirectionDegrees: updatedCurrent.windDirectionDegrees,
        }
      : h,
  );

  const upcoming = updatedHourly.filter((h) => !h.isPastHour).slice(0, SHORT_RANGE_HOURS);
  const hasArome = upcoming.some((h) => h.modelBreakdown.primarySource === 'AROME_HD');
  const hasIcon = upcoming.some((h) => h.modelBreakdown.primarySource === 'ICON_EU');

  return {
    ...bundle,
    current: updatedCurrent,
    hourly: updatedHourly,
    xemaTelemetry: {
      ...t,
      isActiveOverride: desiredActive,
      overrideBlockedReason: blockedReason,
    },
    activeModelSummary: buildActiveModelSummary(desiredActive, hasArome, hasIcon),
  };
}
