export type WeatherModelSource = 'AROME_HD' | 'ECMWF_IFS' | 'ICON_EU' | 'XEMA';
export type ForecastConfidence = 'HIGH' | 'MEDIUM' | 'LOW';
export type PressureTrend = 'RISING' | 'STEADY' | 'FALLING';
export type WindUnit = 'KMH' | 'MS' | 'KT';
export type WeatherMapLayer = 'PRECIPITATION' | 'TEMPERATURE' | 'WIND' | 'AIR_QUALITY';

export type WeatherVisualCondition =
  | 'CLEAR_DAY'
  | 'CLEAR_NIGHT'
  | 'PARTLY_CLOUDY_DAY'
  | 'PARTLY_CLOUDY_NIGHT'
  | 'OVERCAST'
  | 'FOG'
  | 'DRIZZLE'
  | 'RAIN'
  | 'HEAVY_RAIN'
  | 'SNOW'
  | 'THUNDERSTORM';

export type MoonPhaseType =
  | 'NEW_MOON'
  | 'WAXING_CRESCENT'
  | 'FIRST_QUARTER'
  | 'WAXING_GIBBOUS'
  | 'FULL_MOON'
  | 'WANING_GIBBOUS'
  | 'LAST_QUARTER'
  | 'WANING_CRESCENT';

export type AppleDetailSheet =
  | 'TEMPERATURE'
  | 'FEELS_LIKE'
  | 'AIR_QUALITY'
  | 'WIND'
  | 'MOON'
  | 'SUN'
  | 'UV_INDEX'
  | 'AVERAGES'
  | 'PRECIPITATION'
  | 'VISIBILITY'
  | 'HUMIDITY'
  | 'PRESSURE';

export type XemaOverrideBlockedReason =
  | 'DISABLED_BY_USER'
  | 'STALE_READING'
  | 'ALTITUDE_MISMATCH';

export interface UserSettings {
  windUnit: WindUnit;
  xemaOverrideEnabled: boolean;
}

export interface SavedCity {
  id: string;
  name: string;
  region: string;
  country: string;
  latitude: number;
  longitude: number;
  timezone: string;
  isCurrentLocation: boolean;
  sortOrder: number;
}

export interface CitySearchResult {
  id: string;
  name: string;
  admin1: string | null;
  country: string;
  countryCode: string;
  latitude: number;
  longitude: number;
  timezone: string;
}

export interface CurrentWeather {
  temperature: number;
  apparentTemperature: number;
  conditionWmoCode: number;
  isDay: boolean;
  humidityPercent: number;
  dewPoint: number;
  windSpeedKmh: number;
  windGustsKmh: number;
  windDirectionDegrees: number;
  pressureHpa: number;
  pressureTrend: PressureTrend;
  uvIndex: number;
  visibilityMeters: number;
  cloudCoverPercent: number;
  precipLastHourMm: number;
  isXemaOverride: boolean;
  sunriseEpochSeconds: number;
  sunsetEpochSeconds: number;
}

export interface HourlyModelBreakdown {
  aromeTemp: number | null;
  ecmwfTemp: number | null;
  iconTemp: number | null;
  tempMinSpread: number;
  tempMaxSpread: number;
  tempStdDev: number;
  aromePrecip: number | null;
  ecmwfPrecip: number | null;
  iconPrecip: number | null;
  precipMinSpread: number;
  precipMaxSpread: number;
  primarySource: WeatherModelSource;
}

export interface HourlyForecast {
  epochSeconds: number;
  localHourLabel: string;
  temperature: number;
  apparentTemperature: number;
  precipMm: number;
  precipProbability: number;
  weatherCode: number;
  isDay: boolean;
  windSpeedKmh: number;
  windGustsKmh: number;
  windDirectionDegrees: number;
  humidityPercent: number;
  dewPoint: number;
  pressureHpa: number;
  uvIndex: number;
  visibilityMeters: number;
  cloudCoverPercent: number;
  modelBreakdown: HourlyModelBreakdown;
  confidence: ForecastConfidence;
  isPastHour: boolean;
  isCurrentHour: boolean;
}

export interface DailyForecast {
  dateIso: string;
  dayLabel: string;
  weatherCode: number;
  tempMin: number;
  tempMax: number;
  precipProbabilityMax: number;
  precipSumMm: number;
  uvIndexMax: number;
  windSpeedMaxKmh: number;
  windGustsMaxKmh: number;
  sunriseEpochSeconds: number;
  sunsetEpochSeconds: number;
  confidence: ForecastConfidence;
}

export interface HourlyAqiPoint {
  epochSeconds: number;
  localHourLabel: string;
  europeanAqi: number;
  pm25: number | null;
  pm10: number | null;
  ozone: number | null;
  nitrogenDioxide: number | null;
}

export interface AirQualityData {
  europeanAqi: number;
  pm25: number | null;
  pm10: number | null;
  ozone: number | null;
  nitrogenDioxide: number | null;
  hourlyAqi: HourlyAqiPoint[];
  primaryPollutant: string | null;
}

export interface XemaStation {
  code: string;
  name: string;
  municipality: string;
  latitude: number;
  longitude: number;
  altitudeMeters: number;
}

export interface XemaObservation {
  observationEpochSeconds: number;
  temperatureC: number | null;
  humidityPercent: number | null;
  precipitationMm: number | null;
  windSpeedKmh: number | null;
  windGustsKmh: number | null;
  windDirectionDeg: number | null;
  stationPressureQfeHpa: number | null;
}

export interface XemaMatch {
  station: XemaStation;
  distanceKm: number;
  observation: XemaObservation;
}

export type XemaMapDisplayMode =
  | 'OFF'
  | 'DOTS'
  | 'TEMPERATURE'
  | 'PRECIPITATION'
  | 'WIND'
  | 'HUMIDITY'
  | 'SNOW';

export interface XemaMapObservation {
  observationEpochSeconds: number;
  temperatureC: number | null;
  tempMax30mC: number | null;
  tempMin30mC: number | null;
  humidityPercent: number | null;
  precipitationMm: number | null;
  precipMax1MinMm: number | null;
  windSpeedKmh: number | null;
  windGustsKmh: number | null;
  windDirectionDeg: number | null;
  windMastMeters: number | null;
  stationPressureQfeHpa: number | null;
  seaLevelPressureQnhHpa: number | null;
  solarIrradianceWm2: number | null;
  snowDepthCm: number | null;
}

export interface XemaMapStation {
  station: XemaStation;
  observation: XemaMapObservation;
}

export interface XemaHistoryPoint {
  epochSeconds: number;
  temperatureC: number | null;
  humidityPercent: number | null;
  precipitationMm: number | null;
  windSpeedKmh: number | null;
  windGustsKmh: number | null;
}

export interface XemaStationHistory {
  stationCode: string;
  points: XemaHistoryPoint[];
  tempMinC: number | null;
  tempMaxC: number | null;
  totalPrecipMm: number;
  maxGustKmh: number | null;
}

export interface XemaTelemetry {
  stationCode: string;
  stationName: string;
  municipality: string;
  distanceKm: number;
  altitudeMeters: number;
  observationEpochSeconds: number;
  xemaTemp: number | null;
  xemaHumidity: number | null;
  xemaWindSpeedKmh: number | null;
  xemaWindGustsKmh: number | null;
  xemaWindDirectionDeg: number | null;
  modelComparisonTemp: number | null;
  modelComparisonHumidity: number | null;
  modelComparisonGustsKmh: number | null;
  isActiveOverride: boolean;
  locationElevationMeters: number | null;
  elevationDifferenceMeters: number | null;
  overrideBlockedReason: XemaOverrideBlockedReason | null;
}

export interface MoonDayPoint {
  dateIso: string;
  epochSeconds: number;
  phaseType: MoonPhaseType;
  phaseFraction: number;
  illuminationPercent: number;
  moonriseEpochSeconds: number | null;
  moonsetEpochSeconds: number | null;
}

export interface MoonData {
  phaseType: MoonPhaseType;
  phaseFraction: number;
  illuminationPercent: number;
  ageDays: number;
  distanceKm: number;
  moonriseEpochSeconds: number | null;
  moonsetEpochSeconds: number | null;
  nextFullMoonEpochSeconds: number;
  daysUntilFullMoon: number;
  nextNewMoonEpochSeconds: number;
  daysUntilNewMoon: number;
  upcomingDays: MoonDayPoint[];
}

export interface SolarTwilightTimes {
  firstLightEpochSeconds: number | null;
  sunriseEpochSeconds: number;
  solarNoonEpochSeconds: number;
  sunsetEpochSeconds: number;
  lastLightEpochSeconds: number | null;
  daylightDurationMinutes: number;
  daylightDeltaSecondsFromYesterday: number | null;
}

export interface MonthlyClimateNormal {
  month: number;
  avgHigh: number;
  avgLow: number;
  avgPrecipMm: number;
}

export interface ClimateAverages {
  todayNormalHigh: number;
  todayNormalLow: number;
  todayTempDeltaFromNormal: number;
  currentMonthIndex: number;
  currentMonthNormalPrecipMm: number;
  currentMonthObservedPrecipMm: number | null;
  monthlyNormals: MonthlyClimateNormal[];
  baselineLabel: string;
}

export interface WeatherBundle {
  city: SavedCity;
  fetchedAtEpochSeconds: number;
  current: CurrentWeather;
  hourly: HourlyForecast[];
  daily: DailyForecast[];
  airQuality: AirQualityData | null;
  xemaTelemetry: XemaTelemetry | null;
  confidence: ForecastConfidence;
  activeModelSummary: string;
  locationElevationMeters: number | null;
  yesterdayTempMax: number | null;
  yesterdayTempMin: number | null;
  yesterdayHourly: HourlyForecast[];
  moonData: MoonData | null;
  solarTwilight: SolarTwilightTimes | null;
  climateAverages: ClimateAverages | null;
  precipLast24hMm: number | null;
}

export interface RadarFrame {
  timeEpochSeconds: number;
  path: string;
  isNowcast: boolean;
}

export interface RadarTimeline {
  host: string;
  pastFrames: RadarFrame[];
  nowcastFrames: RadarFrame[];
  generatedAtEpochSeconds: number;
}

export interface GeoBounds {
  minLat: number;
  maxLat: number;
  minLon: number;
  maxLon: number;
}

export interface SpatialGridData {
  layer: WeatherMapLayer;
  bounds: GeoBounds;
  rows: number;
  cols: number;
  timestampsEpochSeconds: number[];
  values: Float32Array[];
  secondaryValues: Float32Array[] | null;
}
