import React, { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  Check,
  ChevronDown,
  ChevronRight,
  CloudRain,
  Droplets,
  Eye,
  Gauge,
  Map as MapIcon,
  Moon,
  Sun,
  Sunrise,
  Thermometer,
  TrendingUp,
  Wind,
  X,
} from 'lucide-react';
import type {
  AppleDetailSheet,
  HourlyForecast,
  PressureTrend,
  WeatherBundle,
  WeatherMapLayer,
  WindUnit,
} from '../domain/models';
import {
  aqiAccentColor,
  aqiCategory,
  compassDirection16,
  confidenceColor,
  confidenceLabel,
  convertWindFromKmh,
  formatDecimal1,
  formatFullCatalanDate,
  formatHourInZone,
  formatPrecipMm,
  formatPressureInteger,
  formatTimeInZone,
  formatVisibilityKm,
  formatWindSpeedValue,
  formatWindWithUnit,
  hourlyForDay,
  localDateIsoInZone,
  mapWmoWeather,
  modelSourceLabel,
  uvAccentColor,
  uvAdvice,
  uvCategory,
  weatherIconUrl,
  windUnitLabel,
} from '../domain/formatting';
import { GlassDivider, StatusDot } from './GlassCard';
import {
  AppleWeatherChartCard,
  AROME_COLOR,
  ECMWF_COLOR,
  ICON_EU_COLOR,
  type HourlyChartPoint,
} from './AppleWeatherChart';
import {
  AveragesDetailSheetContent,
  MoonDetailSheetContent,
  SunDetailSheetContent,
  ThermalBarRow,
} from './sheets/MoonSunAveragesSheets';

const SHEET_META: Record<
  AppleDetailSheet,
  { title: string; accent: string; showsDays: boolean; icon: React.ReactNode; mapLayer?: WeatherMapLayer; mapLabel?: string }
> = {
  TEMPERATURE: { title: 'Temperatura', accent: '#FF9F0A', showsDays: true, icon: <Thermometer size={15} />, mapLayer: 'TEMPERATURE', mapLabel: 'Veure mapa de temperatura' },
  FEELS_LIKE: { title: 'Sensació tèrmica', accent: '#5AC8FA', showsDays: true, icon: <Thermometer size={15} /> },
  AIR_QUALITY: { title: "Qualitat de l'aire", accent: '#50CCAA', showsDays: true, icon: <Activity size={15} />, mapLayer: 'AIR_QUALITY', mapLabel: "Veure mapa de qualitat de l'aire" },
  WIND: { title: 'Vent', accent: '#64D2FF', showsDays: true, icon: <Wind size={15} />, mapLayer: 'WIND', mapLabel: 'Veure mapa de vent' },
  MOON: { title: 'Lluna', accent: '#D6E4FF', showsDays: false, icon: <Moon size={15} /> },
  SUN: { title: 'Sortida i posta de sol', accent: '#FFD60A', showsDays: true, icon: <Sunrise size={15} /> },
  UV_INDEX: { title: 'Índex UV', accent: '#FFCC00', showsDays: true, icon: <Sun size={15} /> },
  AVERAGES: { title: 'Mitjanes', accent: '#FF9F0A', showsDays: false, icon: <TrendingUp size={15} /> },
  PRECIPITATION: { title: 'Precipitació', accent: '#5AC8FA', showsDays: true, icon: <CloudRain size={15} />, mapLayer: 'PRECIPITATION', mapLabel: 'Veure radar i previsió' },
  VISIBILITY: { title: 'Visibilitat', accent: '#CBD5E1', showsDays: true, icon: <Eye size={15} /> },
  HUMIDITY: { title: 'Humitat', accent: '#38BDF8', showsDays: true, icon: <Droplets size={15} /> },
  PRESSURE: { title: 'Pressió', accent: '#818CF8', showsDays: true, icon: <Gauge size={15} /> },
};

const ALL_SHEETS: AppleDetailSheet[] = [
  'TEMPERATURE', 'FEELS_LIKE', 'AIR_QUALITY', 'WIND', 'MOON', 'SUN',
  'UV_INDEX', 'AVERAGES', 'PRECIPITATION', 'VISIBILITY', 'HUMIDITY', 'PRESSURE',
];

const BEAUFORT_SCALE = [
  { force: 0, maxKmh: 1, name: 'Calma', range: '< 1 km/h', color: '#5AC8FA', desc: 'El fum puja verticalment; mar com un mirall.' },
  { force: 1, maxKmh: 5, name: 'Ventolina', range: '1 – 5 km/h', color: '#5AC8FA', desc: 'El fum indica la direcció del vent.' },
  { force: 2, maxKmh: 11, name: 'Brisa molt feble', range: '6 – 11 km/h', color: '#50CCAA', desc: 'Es nota a la cara; les fulles remoregen.' },
  { force: 3, maxKmh: 19, name: 'Brisa feble', range: '12 – 19 km/h', color: '#34C759', desc: 'Fulles i branquetes en moviment constant.' },
  { force: 4, maxKmh: 28, name: 'Brisa moderada', range: '20 – 28 km/h', color: '#84CC16', desc: 'Aixeca pols i mou branques petites.' },
  { force: 5, maxKmh: 38, name: 'Brisa fresca', range: '29 – 38 km/h', color: '#FACC15', desc: 'Els arbres petits amb fulles balancegen.' },
  { force: 6, maxKmh: 49, name: 'Vent fortet', range: '39 – 49 km/h', color: '#FFD60A', desc: 'Es mouen branques grans; costa fer servir paraigua.' },
  { force: 7, maxKmh: 61, name: 'Vent fort', range: '50 – 61 km/h', color: '#FF9F0A', desc: 'Arbres sencers en moviment; molèstia en caminar contra el vent.' },
  { force: 8, maxKmh: 74, name: 'Temporal', range: '62 – 74 km/h', color: '#FF6B00', desc: 'Trenca branques; dificulta avançar a peu.' },
  { force: 9, maxKmh: 88, name: 'Temporal fort', range: '75 – 88 km/h', color: '#FF453A', desc: 'Danys lleus en teulades i xemeneies.' },
  { force: 10, maxKmh: 102, name: 'Temporal molt fort', range: '89 – 102 km/h', color: '#E11D48', desc: 'Arbres arrencats i danys estructurals considerables.' },
  { force: 11, maxKmh: 117, name: 'Tempesta violenta', range: '103 – 117 km/h', color: '#BF5AF2', desc: 'Danys generalitzats greus; molt poc freqüent.' },
  { force: 12, maxKmh: 999, name: 'Huracà', range: '≥ 118 km/h', color: '#9333EA', desc: 'Força destructiva extrema.' },
];

function beaufortFor(kmh: number) {
  return BEAUFORT_SCALE.find((b) => kmh <= b.maxKmh) ?? BEAUFORT_SCALE[BEAUFORT_SCALE.length - 1];
}

function dewPointComfort(dp: number): { label: string; color: string } {
  if (dp < 10) return { label: 'Ambient sec', color: '#5AC8FA' };
  if (dp < 15) return { label: 'Confortable', color: '#34C759' };
  if (dp < 19) return { label: 'Lleugerament humit', color: '#FFD60A' };
  if (dp < 23) return { label: 'Xafogós', color: '#FF9F0A' };
  return { label: 'Molt xafogós', color: '#FF453A' };
}

function visibilityCategory(meters: number): { label: string; color: string } {
  if (meters >= 20000) return { label: 'Excel·lent', color: '#34C759' };
  if (meters >= 12000) return { label: 'Molt bona', color: '#50CCAA' };
  if (meters >= 6000) return { label: 'Bona', color: '#5AC8FA' };
  if (meters >= 2000) return { label: 'Moderada / Boirina', color: '#FFD60A' };
  return { label: 'Boira / Reduïda', color: '#FF9F0A' };
}

function aqiHealthAdvice(eaqi: number): string {
  if (eaqi <= 20) return "La qualitat de l'aire és excel·lent. Condicions ideals per practicar esport i activitats a l'aire lliure.";
  if (eaqi <= 40) return "La qualitat de l'aire és acceptable per a la majoria de persones. Persones extremadament sensibles poden moderar esforços prolongats.";
  if (eaqi <= 60) return "Qualitat moderada. Els grups sensibles haurien de reduir l'exercici intens a l'exterior.";
  if (eaqi <= 80) return "Qualitat dolenta. Es recomana reduir l'activitat física intensa a l'aire lliure, especialment en grups sensibles i infants.";
  if (eaqi <= 100) return "Qualitat molt dolenta. Evita l'exercici intens a l'exterior i mantén les finestres tancades en hores punta.";
  return "Nivell extremadament dolent. Evita activitats a l'exterior i segueix les recomanacions sanitàries oficials.";
}

export const DetailSheetModal: React.FC<{
  sheet: AppleDetailSheet;
  bundle: WeatherBundle;
  windUnit: WindUnit;
  initialDayIndex: number;
  onSwitchSheet: (sheet: AppleDetailSheet) => void;
  onOpenMapLayer: (layer: WeatherMapLayer) => void;
  onClose: () => void;
}> = ({
  sheet,
  bundle,
  windUnit,
  initialDayIndex,
  onSwitchSheet,
  onOpenMapLayer,
  onClose,
}) => {
  const [dayIdx, setDayIdx] = useState(Math.max(0, Math.min(bundle.daily.length - 1, initialDayIndex)));
  const [pickerOpen, setPickerOpen] = useState(false);

  // Mode Meteoròleg + UI toggles
  const [showBand, setShowBand] = useState(true);
  const [showArome, setShowArome] = useState(false);
  const [showEcmwf, setShowEcmwf] = useState(false);
  const [showIcon, setShowIcon] = useState(false);
  const [showYesterday, setShowYesterday] = useState(true);
  const [showFullBeaufort, setShowFullBeaufort] = useState(false);

  const tz = bundle.city.timezone;
  const selectedDay = bundle.daily[dayIdx] ?? bundle.daily[0];
  const dayHours: HourlyForecast[] = useMemo(
    () => (selectedDay ? hourlyForDay(bundle.hourly, selectedDay, tz) : []),
    [bundle.hourly, selectedDay, tz],
  );

  const defaultHourIdx = useMemo(() => {
    if (dayHours.length === 0) return 0;
    if (dayIdx === 0) {
      const cur = dayHours.findIndex((h) => h.isCurrentHour);
      if (cur >= 0) return cur;
    }
    return Math.min(12, dayHours.length - 1);
  }, [dayHours, dayIdx]);

  const [selectedIdx, setSelectedIdx] = useState(defaultHourIdx);

  useEffect(() => {
    setSelectedIdx(defaultHourIdx);
  }, [sheet, dayIdx, defaultHourIdx]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const meta = SHEET_META[sheet];
  const safeIdx = Math.max(0, Math.min(Math.max(0, dayHours.length - 1), selectedIdx));
  const activeHour = dayHours[safeIdx] ?? null;

  const yesterdayByHour = useMemo(() => {
    const m = new Map<string, HourlyForecast>();
    for (const h of bundle.yesterdayHourly) {
      m.set(formatHourInZone(h.epochSeconds, tz), h);
    }
    return m;
  }, [bundle.yesterdayHourly, tz]);

  const metricSwitcher = (
    <div style={{ position: 'relative', flexShrink: 0 }}>
      <button
        type="button"
        onClick={() => setPickerOpen((o) => !o)}
        style={{
          height: 34,
          padding: '0 10px',
          borderRadius: 999,
          border: '0.5px solid rgba(255,255,255,0.12)',
          background: 'rgba(255,255,255,0.09)',
          color: '#FFFFFF',
          display: 'inline-flex',
          alignItems: 'center',
          gap: 4,
          cursor: 'pointer',
        }}
      >
        {meta.icon}
        <ChevronDown size={14} style={{ opacity: 0.6 }} />
      </button>

      {pickerOpen && (
        <div
          style={{
            position: 'absolute',
            right: 0,
            top: 40,
            width: 228,
            background: '#1C2230',
            border: '0.5px solid rgba(255,255,255,0.14)',
            borderRadius: 16,
            padding: '6px 0',
            boxShadow: '0 18px 44px rgba(0,0,0,0.58)',
            zIndex: 40,
            maxHeight: 380,
            overflowY: 'auto',
          }}
        >
          {ALL_SHEETS.map((opt) => {
            const m = SHEET_META[opt];
            const active = opt === sheet;
            return (
              <button
                key={opt}
                type="button"
                onClick={() => {
                  setPickerOpen(false);
                  onSwitchSheet(opt);
                }}
                style={{
                  width: '100%',
                  padding: '9px 14px',
                  background: 'transparent',
                  border: 'none',
                  color: active ? '#FFFFFF' : 'rgba(255,255,255,0.78)',
                  fontWeight: active ? 600 : 400,
                  fontSize: 14,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  cursor: 'pointer',
                }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 10 }}>
                  <span style={{ opacity: active ? 1 : 0.56, display: 'inline-flex' }}>{m.icon}</span>
                  {m.title}
                </span>
                {active && <Check size={15} color="#0A84FF" />}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );

  const timeHeaderLabel = activeHour
    ? activeHour.isCurrentHour
      ? `Ara · ${formatTimeInZone(activeHour.epochSeconds, tz)}`
      : formatTimeInZone(activeHour.epochSeconds, tz)
    : 'Ara';

  const hasArome = dayHours.some((h) => h.modelBreakdown.aromeTemp !== null);
  const hasEcmwf = dayHours.some((h) => h.modelBreakdown.ecmwfTemp !== null);
  const hasIcon = dayHours.some((h) => h.modelBreakdown.iconTemp !== null);

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-container" onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', justifyContent: 'center', padding: '10px 0 4px' }}>
          <div style={{ width: 38, height: 4, borderRadius: 999, background: 'rgba(255,255,255,0.28)' }} />
        </div>

        {/* Top Bar */}
        <div style={{ position: 'relative', padding: '4px 16px 8px', textAlign: 'center' }}>
          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 16, fontWeight: 600 }}>
            <span style={{ color: 'rgba(255,255,255,0.72)', display: 'inline-flex' }}>{meta.icon}</span>
            {meta.title}
          </div>
          <div style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.56)' }}>{bundle.city.name}</div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Tanca"
            style={{
              position: 'absolute',
              right: 16,
              top: '50%',
              transform: 'translateY(-50%)',
              width: 32,
              height: 32,
              borderRadius: '50%',
              border: 'none',
              background: 'rgba(255,255,255,0.11)',
              color: '#FFFFFF',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              cursor: 'pointer',
            }}
          >
            <X size={16} />
          </button>
        </div>

        {/* Day Selector Strip */}
        {meta.showsDays && bundle.daily.length > 0 && (
          <div style={{ paddingBottom: 8 }}>
            <div className="temps-scroll-x" style={{ display: 'flex', gap: 8, padding: '0 16px' }}>
              {bundle.daily.slice(0, 10).map((d, i) => {
                const isSel = i === dayIdx;
                const isToday = i === 0;
                const dayNum = d.dateIso.slice(8, 10).replace(/^0/, '');
                return (
                  <button
                    key={d.dateIso}
                    type="button"
                    onClick={() => setDayIdx(i)}
                    style={{
                      width: 44,
                      flexShrink: 0,
                      border: 'none',
                      background: 'transparent',
                      padding: '4px 0',
                      display: 'flex',
                      flexDirection: 'column',
                      alignItems: 'center',
                      gap: 5,
                      cursor: 'pointer',
                    }}
                  >
                    <span style={{ fontSize: 11, fontWeight: isSel ? 600 : 500, color: isSel ? '#FFF' : 'rgba(255,255,255,0.56)' }}>
                      {isToday ? 'Avui' : d.dayLabel.replace('.', '')}
                    </span>
                    <span
                      className="tnum"
                      style={{
                        width: 32,
                        height: 32,
                        borderRadius: '50%',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        fontSize: 15,
                        fontWeight: isSel ? 700 : 500,
                        background: isSel ? (isToday ? '#0A84FF' : '#FFFFFF') : 'transparent',
                        color: isSel ? (isToday ? '#FFFFFF' : '#0E1420') : isToday ? '#5AC8FA' : '#FFFFFF',
                      }}
                    >
                      {dayNum}
                    </span>
                  </button>
                );
              })}
            </div>
            {selectedDay && (
              <div style={{ textAlign: 'center', fontSize: 12, color: 'rgba(255,255,255,0.62)', marginTop: 4 }}>
                {formatFullCatalanDate(selectedDay.dateIso)}
              </div>
            )}
          </div>
        )}

        <div style={{ padding: '0 16px' }}>
          <GlassDivider />
        </div>

        {/* Scrollable Sheet Content */}
        <div className="temps-scroll" style={{ flex: 1, padding: '14px 16px 28px', display: 'flex', flexDirection: 'column', gap: 14 }}>
          {sheet === 'MOON' && <MoonDetailSheetContent bundle={bundle} metricSwitcher={metricSwitcher} />}
          {sheet === 'SUN' && <SunDetailSheetContent bundle={bundle} selectedDayIndex={dayIdx} metricSwitcher={metricSwitcher} />}
          {sheet === 'AVERAGES' && <AveragesDetailSheetContent bundle={bundle} metricSwitcher={metricSwitcher} />}

          {/* TEMPERATURE */}
          {sheet === 'TEMPERATURE' && (() => {
            const pts: HourlyChartPoint[] = dayHours.map((h) => {
              const hs = formatHourInZone(h.epochSeconds, tz);
              return {
                epochSeconds: h.epochSeconds,
                hourLabel: hs,
                fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
                primaryValue: h.temperature,
                ghostValue: dayIdx === 0 && showYesterday ? yesterdayByHour.get(hs)?.temperature ?? null : null,
                bandMin: h.modelBreakdown.tempMinSpread,
                bandMax: h.modelBreakdown.tempMaxSpread,
                aromeValue: h.modelBreakdown.aromeTemp,
                ecmwfValue: h.modelBreakdown.ecmwfTemp,
                iconValue: h.modelBreakdown.iconTemp,
                isPastHour: h.isPastHour,
                isCurrentHour: h.isCurrentHour,
                weatherCode: h.weatherCode,
                isDay: h.isDay,
              };
            });
            const minH = dayHours.reduce((b, h) => (!b || h.temperature < b.temperature ? h : b), dayHours[0]);
            const maxH = dayHours.reduce((b, h) => (!b || h.temperature > b.temperature ? h : b), dayHours[0]);
            const todayD = bundle.daily[0];
            const spread = activeHour?.modelBreakdown.tempStdDev ?? 0;
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <span className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</span>
                      {activeHour && (
                        <>
                          <img src={weatherIconUrl(activeHour.weatherCode, activeHour.isDay)} alt="" width={18} height={18} />
                          <span style={{ fontSize: 13, color: 'rgba(238,245,255,0.78)' }}>
                            {mapWmoWeather(activeHour.weatherCode, activeHour.isDay).description}
                          </span>
                        </>
                      )}
                    </div>
                    <div style={{ display: 'flex', alignItems: 'flex-end', gap: 12, marginTop: 2 }}>
                      <span className="tnum" style={{ fontSize: 40, fontWeight: 500, lineHeight: 1.05 }}>
                        {Math.round(activeHour?.temperature ?? bundle.current.temperature)}°
                      </span>
                      <div style={{ paddingBottom: 3 }}>
                        <div className="tnum" style={{ fontSize: 13, fontWeight: 500, color: 'rgba(238,245,255,0.82)' }}>
                          Màx.: {Math.round(selectedDay?.tempMax ?? 0)}°  Mín.: {Math.round(selectedDay?.tempMin ?? 0)}°
                        </div>
                        {activeHour && (
                          <div className="tnum" style={{ fontSize: 12, color: 'rgba(255,255,255,0.56)' }}>
                            Sensació de {Math.round(activeHour.apparentTemperature)}° · {modelSourceLabel(activeHour.modelBreakdown.primarySource)}
                          </div>
                        )}
                      </div>
                    </div>
                  </div>
                  {metricSwitcher}
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'THERMAL_CURVE',
                    primaryColor: '#FF9F0A',
                    yAxisFormatter: (v) => `${Math.round(v)}°`,
                    minYSpan: 5,
                    yPadding: 2,
                    showHighLowCallouts: true,
                    showWeatherIconsStrip: true,
                    showUncertaintyBand: showBand,
                    showArome,
                    showEcmwf,
                    showIcon,
                  }}
                  headerLegend={
                    dayIdx === 0 && yesterdayByHour.size > 0 ? (
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '0 4px' }}>
                        <div style={{ display: 'flex', gap: 12 }}>
                          <LegendDot color="#FF9F0A" label="Avui" />
                          {showYesterday && <LegendDot color="rgba(255,255,255,0.48)" label="Ahir (discontínua)" dashed />}
                        </div>
                        <ChipToggle label="Ahir" color="#CBD5E1" checked={showYesterday} onClick={() => setShowYesterday((v) => !v)} />
                      </div>
                    ) : undefined
                  }
                />

                {/* Mode Meteoròleg */}
                <ModeMeteorolegCard
                  confidence={activeHour?.confidence ?? bundle.confidence}
                  showBand={showBand}
                  onToggleBand={() => setShowBand((v) => !v)}
                  showArome={showArome}
                  onToggleArome={() => setShowArome((v) => !v)}
                  showEcmwf={showEcmwf}
                  onToggleEcmwf={() => setShowEcmwf((v) => !v)}
                  showIcon={showIcon}
                  onToggleIcon={() => setShowIcon((v) => !v)}
                  hasArome={hasArome}
                  hasEcmwf={hasEcmwf}
                  hasIcon={hasIcon}
                  spreadText={
                    spread > 0.05 && activeHour
                      ? `Dispersió a les ${formatTimeInZone(activeHour.epochSeconds, tz)}: ±${formatDecimal1(spread)}°`
                      : 'Consens molt estret entre els models actius per a aquesta hora.'
                  }
                />

                {minH && maxH && (
                  <div style={sectionCardStyle}>
                    <div style={{ fontSize: 15, fontWeight: 600 }}>Resum diari</div>
                    <div style={{ fontSize: 14, lineHeight: '20px', color: 'rgba(238,245,255,0.78)' }}>
                      {dayIdx === 0 ? 'Avui' : selectedDay?.dayLabel} les temperatures oscil·laran entre els{' '}
                      {Math.round(selectedDay?.tempMin ?? minH.temperature)}° de mínima cap a les{' '}
                      {formatTimeInZone(minH.epochSeconds, tz)} i els {Math.round(selectedDay?.tempMax ?? maxH.temperature)}° de màxima cap a les{' '}
                      {formatTimeInZone(maxH.epochSeconds, tz)}.
                    </div>
                  </div>
                )}

                {bundle.yesterdayTempMax !== null && bundle.yesterdayTempMin !== null && todayD && (() => {
                  const diff = Math.round(todayD.tempMax - bundle.yesterdayTempMax);
                  const headline =
                    diff >= 2 ? `Avui fa ${diff}° més de calor que ahir.`
                      : diff <= -2 ? `Avui fa ${Math.abs(diff)}° més fred que ahir.`
                        : diff === 1 ? 'Avui la màxima és 1° més alta que ahir.'
                          : diff === -1 ? 'Avui la màxima és 1° més baixa que ahir.'
                            : "Avui fa una temperatura molt similar a la d'ahir.";
                  const gMin = Math.min(todayD.tempMin, bundle.yesterdayTempMin) - 1;
                  const gMax = Math.max(todayD.tempMax, bundle.yesterdayTempMax) + 1;
                  const gSpan = Math.max(2, gMax - gMin);
                  return (
                    <div style={sectionCardStyle}>
                      <div style={{ fontSize: 15, fontWeight: 600 }}>Comparativa · Avui vs Ahir</div>
                      <div style={{ fontSize: 14, fontWeight: 500 }}>{headline}</div>
                      <GlassDivider />
                      <ThermalBarRow label="Avui" min={todayD.tempMin} max={todayD.tempMax} gMin={gMin} gSpan={gSpan} emphasized />
                      <ThermalBarRow label="Ahir" min={bundle.yesterdayTempMin} max={bundle.yesterdayTempMax} gMin={gMin} gSpan={gSpan} emphasized={false} />
                    </div>
                  );
                })()}

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Sobre la temperatura</div>
                  <div style={{ fontSize: 13, lineHeight: '19px', color: 'rgba(238,245,255,0.78)' }}>
                    La temperatura de l&apos;aire es mesura a 2 metres sobre el terra i a l&apos;ombra segons l&apos;estàndard meteorològic internacional.
                    {bundle.locationElevationMeters !== null
                      ? ` Les dades estan ajustades per a l'altitud d'aquesta ubicació (${bundle.locationElevationMeters.toLocaleString('ca-ES')} m sobre el nivell del mar).`
                      : ''}
                  </div>
                </div>
              </>
            );
          })()}

          {/* FEELS LIKE */}
          {sheet === 'FEELS_LIKE' && (() => {
            const feels = activeHour?.apparentTemperature ?? bundle.current.apparentTemperature;
            const real = activeHour?.temperature ?? bundle.current.temperature;
            const delta = feels - real;
            const pts: HourlyChartPoint[] = dayHours.map((h) => ({
              epochSeconds: h.epochSeconds,
              hourLabel: formatHourInZone(h.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
              primaryValue: h.apparentTemperature,
              secondaryValue: h.temperature,
              isPastHour: h.isPastHour,
              isCurrentHour: h.isCurrentHour,
            }));
            const fMin = dayHours.length ? Math.min(...dayHours.map((h) => h.apparentTemperature)) : feels;
            const fMax = dayHours.length ? Math.max(...dayHours.map((h) => h.apparentTemperature)) : feels;
            const rMin = dayHours.length ? Math.min(...dayHours.map((h) => h.temperature)) : real;
            const rMax = dayHours.length ? Math.max(...dayHours.map((h) => h.temperature)) : real;
            const gMin = Math.min(fMin, rMin) - 1;
            const gSpan = Math.max(2, Math.max(fMax, rMax) + 1 - gMin);
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</div>
                    <div style={{ display: 'flex', alignItems: 'flex-end', gap: 12, marginTop: 2 }}>
                      <span className="tnum" style={{ fontSize: 40, fontWeight: 500, lineHeight: 1.05 }}>{Math.round(feels)}°</span>
                      <div style={{ paddingBottom: 3 }}>
                        <div className="tnum" style={{ fontSize: 13, color: 'rgba(238,245,255,0.82)' }}>Temperatura real: {Math.round(real)}°</div>
                        <div className="tnum" style={{ fontSize: 12, color: delta <= -1.5 ? '#5AC8FA' : delta >= 1.5 ? '#FF9F0A' : 'rgba(255,255,255,0.6)' }}>
                          {Math.abs(delta) >= 1 ? `${delta > 0 ? '+' : ''}${Math.round(delta)}° respecte a la real` : 'Pràcticament idèntica a la real'}
                        </div>
                      </div>
                    </div>
                  </div>
                  {metricSwitcher}
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'DUAL_CURVE',
                    primaryColor: '#5AC8FA',
                    secondaryColor: 'rgba(255,255,255,0.56)',
                    yAxisFormatter: (v) => `${Math.round(v)}°`,
                    minYSpan: 5,
                    yPadding: 2,
                  }}
                  headerLegend={
                    <div style={{ display: 'flex', gap: 16, padding: '0 4px' }}>
                      <LegendDot color="#5AC8FA" label="Sensació tèrmica" />
                      <LegendDot color="rgba(255,255,255,0.62)" label="Temperatura real" dashed />
                    </div>
                  }
                />

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Comparativa del dia</div>
                  <ThermalBarRow label="Sensació" min={fMin} max={fMax} gMin={gMin} gSpan={gSpan} emphasized />
                  <ThermalBarRow label="Real" min={rMin} max={rMax} gMin={gMin} gSpan={gSpan} emphasized={false} />
                </div>

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Sobre la sensació tèrmica</div>
                  <div style={{ fontSize: 13, lineHeight: '19px', color: 'rgba(238,245,255,0.78)' }}>
                    La sensació tèrmica calcula com percep el cos humà la temperatura ambiental combinant el refredament causat pel vent (quan fa fred) i la xafogor produïda per la humitat i la radiació solar (quan fa calor).
                  </div>
                </div>
              </>
            );
          })()}

          {/* AIR QUALITY */}
          {sheet === 'AIR_QUALITY' && (() => {
            const aq = bundle.airQuality;
            const dayAqi = (aq?.hourlyAqi ?? []).filter(
              (p) => !selectedDay || localDateIsoInZone(p.epochSeconds, tz) === selectedDay.dateIso,
            );
            const curEpoch = bundle.hourly.find((h) => h.isCurrentHour)?.epochSeconds ?? 0;
            const aqiSafe = Math.max(0, Math.min(Math.max(0, dayAqi.length - 1), selectedIdx));
            const activePt = dayAqi[aqiSafe];
            const eaqi = activePt?.europeanAqi ?? aq?.europeanAqi ?? null;
            const pts: HourlyChartPoint[] = dayAqi.map((p) => ({
              epochSeconds: p.epochSeconds,
              hourLabel: formatHourInZone(p.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(p.epochSeconds, tz),
              primaryValue: p.europeanAqi,
              isPastHour: curEpoch > 0 && p.epochSeconds < curEpoch,
              isCurrentHour: curEpoch > 0 && p.epochSeconds === curEpoch,
              barColor: aqiAccentColor(p.europeanAqi),
            }));
            const pollutants = [
              { code: 'PM2,5', sub: 'Partícules fines', val: activePt?.pm25 ?? aq?.pm25 ?? null, max: 50 },
              { code: 'PM10', sub: 'Partícules gruixudes', val: activePt?.pm10 ?? aq?.pm10 ?? null, max: 100 },
              { code: 'O₃', sub: 'Ozó troposfèric', val: activePt?.ozone ?? aq?.ozone ?? null, max: 180 },
              { code: 'NO₂', sub: 'Diòxid de nitrogen', val: activePt?.nitrogenDioxide ?? aq?.nitrogenDioxide ?? null, max: 120 },
            ];
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>
                      {activePt ? formatTimeInZone(activePt.epochSeconds, tz) : 'Ara'}
                    </div>
                    {eaqi !== null && (
                      <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 4 }}>
                        <span className="tnum" style={{ fontSize: 42, fontWeight: 600, lineHeight: 1 }}>{eaqi}</span>
                        <div>
                          <span style={{ display: 'inline-block', padding: '3px 10px', borderRadius: 999, background: `${aqiAccentColor(eaqi)}29`, color: aqiAccentColor(eaqi), fontSize: 13, fontWeight: 600 }}>
                            {aqiCategory(eaqi)}
                          </span>
                          {aq?.primaryPollutant && (
                            <div style={{ fontSize: 12, color: 'rgba(238,245,255,0.72)', marginTop: 4 }}>
                              Contaminant principal: {aq.primaryPollutant}
                            </div>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                  {metricSwitcher}
                </div>

                {eaqi !== null && (
                  <div style={sectionCardStyle}>
                    <div style={{ fontSize: 15, fontWeight: 600 }}>Recomanació sanitària</div>
                    <div style={{ fontSize: 14, lineHeight: '20px', color: 'rgba(238,245,255,0.78)' }}>{aqiHealthAdvice(eaqi)}</div>
                  </div>
                )}

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={aqiSafe}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'EAQI_BARS',
                    primaryColor: '#50CCAA',
                    fixedMinY: 0,
                    minYSpan: 60,
                    yPadding: 12,
                    yAxisFormatter: (v) => `${Math.round(v)}`,
                    emptyMessage: "Qualitat de l'aire horària disponible fins a 5 dies.",
                  }}
                />

                {aq && (
                  <div style={sectionCardStyle}>
                    <div style={{ fontSize: 15, fontWeight: 600 }}>Contaminants individuals</div>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
                      {pollutants.map((p) => {
                        const frac = p.val !== null ? Math.min(1, p.val / p.max) : 0;
                        return (
                          <div key={p.code} style={{ background: 'rgba(255,255,255,0.045)', border: '0.5px solid rgba(255,255,255,0.07)', borderRadius: 14, padding: 12 }}>
                            <div style={{ fontSize: 14, fontWeight: 700 }}>{p.code}</div>
                            <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.55)' }}>{p.sub}</div>
                            <div className="tnum" style={{ fontSize: 15, fontWeight: 600, margin: '5px 0' }}>
                              {p.val !== null ? `${formatDecimal1(p.val)} µg/m³` : '–'}
                            </div>
                            <div style={{ height: 5, borderRadius: 999, background: 'rgba(255,255,255,0.12)', overflow: 'hidden' }}>
                              <div style={{ width: `${Math.max(4, frac * 100)}%`, height: '100%', background: '#50CCAA', borderRadius: 999 }} />
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  </div>
                )}

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Escala europea EAQI</div>
                  {[
                    ['0–20', 'Bona', '#50F0E6'],
                    ['21–40', 'Acceptable', '#50CCAA'],
                    ['41–60', 'Moderada', '#F0E641'],
                    ['61–80', 'Dolenta', '#FF8F24'],
                    ['81–100', 'Molt dolenta', '#FF453A'],
                    ['> 100', 'Extremadament dolenta', '#960064'],
                  ].map(([rng, lbl, col]) => (
                    <ScaleRow key={lbl} color={col} label={lbl} range={rng} />
                  ))}
                </div>
              </>
            );
          })()}

          {/* WIND */}
          {sheet === 'WIND' && (() => {
            const spd = activeHour?.windSpeedKmh ?? bundle.current.windSpeedKmh;
            const gst = activeHour?.windGustsKmh ?? bundle.current.windGustsKmh;
            const dir = activeHour?.windDirectionDegrees ?? bundle.current.windDirectionDegrees;
            const bf = beaufortFor(spd);
            const uLbl = windUnitLabel(windUnit);
            const pts: HourlyChartPoint[] = dayHours.map((h) => ({
              epochSeconds: h.epochSeconds,
              hourLabel: formatHourInZone(h.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
              primaryValue: convertWindFromKmh(h.windSpeedKmh, windUnit),
              secondaryValue: convertWindFromKmh(h.windGustsKmh, windUnit),
              isPastHour: h.isPastHour,
              isCurrentHour: h.isCurrentHour,
              windDirectionDeg: h.windDirectionDegrees,
            }));
            const visibleBf = showFullBeaufort
              ? BEAUFORT_SCALE
              : BEAUFORT_SCALE.slice(Math.max(0, bf.force - 1), Math.min(BEAUFORT_SCALE.length, Math.max(0, bf.force - 1) + 5));
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</div>
                    <div style={{ display: 'flex', alignItems: 'baseline', gap: 8, marginTop: 2 }}>
                      <span className="tnum" style={{ fontSize: 40, fontWeight: 500, lineHeight: 1.05 }}>{formatWindSpeedValue(spd, windUnit)}</span>
                      <span className="tnum" style={{ fontSize: 16, fontWeight: 600, color: 'rgba(238,245,255,0.78)' }}>
                        {uLbl} {compassDirection16(dir)} · {dir}°
                      </span>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 4, flexWrap: 'wrap' }}>
                      <span className="tnum" style={{ fontSize: 13, color: 'rgba(238,245,255,0.78)' }}>
                        Ratxes de {formatWindWithUnit(gst, windUnit)}
                      </span>
                      <span style={{ padding: '2px 9px', borderRadius: 999, background: `${bf.color}26`, color: bf.color, fontSize: 11, fontWeight: 600 }}>
                        Força {bf.force} · {bf.name}
                      </span>
                    </div>
                  </div>
                  {metricSwitcher}
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'DUAL_CURVE',
                    primaryColor: '#64D2FF',
                    secondaryColor: 'rgba(255,255,255,0.52)',
                    fixedMinY: 0,
                    minYSpan: windUnit === 'MS' ? 4 : 12,
                    yPadding: windUnit === 'MS' ? 1.5 : 4,
                    yAxisFormatter: (v) => `${Math.round(v)}`,
                    showWindArrowsStrip: true,
                  }}
                  headerLegend={
                    <div style={{ display: 'flex', gap: 16, padding: '0 4px' }}>
                      <LegendDot color="#64D2FF" label={`Vent sostingut (${uLbl})`} />
                      <LegendDot color="rgba(255,255,255,0.56)" label={`Ratxes (${uLbl})`} dashed />
                    </div>
                  }
                />

                {/* Escala de Beaufort */}
                <div style={sectionCardStyle}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <span style={{ fontSize: 15, fontWeight: 600 }}>Escala de Beaufort</span>
                    <button
                      type="button"
                      onClick={() => setShowFullBeaufort((v) => !v)}
                      style={{ background: 'transparent', border: 'none', color: '#5AC8FA', fontSize: 12, fontWeight: 600, cursor: 'pointer' }}
                    >
                      {showFullBeaufort ? 'Mostra menys' : 'Veure tots (0–12)'}
                    </button>
                  </div>
                  {visibleBf.map((lvl) => {
                    const isCur = lvl.force === bf.force;
                    return (
                      <div
                        key={lvl.force}
                        style={{
                          padding: isCur ? '8px 10px' : '4px 2px',
                          borderRadius: 12,
                          background: isCur ? `${lvl.color}1F` : 'transparent',
                          border: isCur ? `0.5px solid ${lvl.color}55` : 'none',
                        }}
                      >
                        <ScaleRow color={lvl.color} label={`F${lvl.force} · ${lvl.name}`} range={lvl.range} bold={isCur} />
                        {(isCur || showFullBeaufort) && (
                          <div style={{ fontSize: 12, color: 'rgba(238,245,255,0.72)', marginTop: 3 }}>{lvl.desc}</div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </>
            );
          })()}

          {/* PRECIPITATION */}
          {sheet === 'PRECIPITATION' && (() => {
            const mm = activeHour?.precipMm ?? bundle.current.precipLastHourMm;
            const prob = activeHour?.precipProbability ?? selectedDay?.precipProbabilityMax ?? 0;
            const dayTotal = selectedDay?.precipSumMm ?? dayHours.reduce((s, h) => s + h.precipMm, 0);
            const nowI = Math.max(0, bundle.hourly.findIndex((h) => h.isCurrentHour));
            const next24 = bundle.hourly.slice(nowI, nowI + 24).reduce((s, h) => s + h.precipMm, 0);
            const last24 = bundle.precipLast24hMm ?? bundle.current.precipLastHourMm;
            const pts: HourlyChartPoint[] = dayHours.map((h) => ({
              epochSeconds: h.epochSeconds,
              hourLabel: formatHourInZone(h.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
              primaryValue: Math.max(0, h.precipMm),
              secondaryValue: h.precipProbability,
              bandMin: h.modelBreakdown.precipMinSpread,
              bandMax: h.modelBreakdown.precipMaxSpread,
              aromeValue: h.modelBreakdown.aromePrecip,
              ecmwfValue: h.modelBreakdown.ecmwfPrecip,
              iconValue: h.modelBreakdown.iconPrecip,
              isPastHour: h.isPastHour,
              isCurrentHour: h.isCurrentHour,
            }));
            const spread = activeHour ? activeHour.modelBreakdown.precipMaxSpread - activeHour.modelBreakdown.precipMinSpread : 0;
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</div>
                    <div style={{ display: 'flex', alignItems: 'flex-end', gap: 12, marginTop: 2 }}>
                      <span className="tnum" style={{ fontSize: 38, fontWeight: 500, lineHeight: 1.05 }}>{formatPrecipMm(mm)}</span>
                      <div style={{ paddingBottom: 3 }}>
                        <div className="tnum" style={{ fontSize: 13, fontWeight: 600, color: '#5AC8FA' }}>Pluja · Probabilitat {prob}%</div>
                        <div className="tnum" style={{ fontSize: 12, color: 'rgba(238,245,255,0.72)' }}>Total previst del dia: {formatPrecipMm(dayTotal)}</div>
                      </div>
                    </div>
                  </div>
                  {metricSwitcher}
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'PRECIP_BARS_WITH_PROB',
                    primaryColor: '#5AC8FA',
                    fixedMinY: 0,
                    minYSpan: Math.max(2, Math.ceil(Math.max(0, ...pts.map((p) => p.primaryValue)) * 1.25)),
                    yPadding: 0.5,
                    yAxisFormatter: (v) => formatDecimal1(v),
                    showUncertaintyBand: showBand,
                    showArome,
                    showEcmwf,
                    showIcon,
                  }}
                  headerLegend={
                    <div style={{ display: 'flex', gap: 14, padding: '0 4px' }}>
                      <LegendDot color="#5AC8FA" label="Intensitat (mm/h)" />
                      <LegendDot color="rgba(125,211,252,0.75)" label="Probabilitat (%)" dashed />
                    </div>
                  }
                />

                <ModeMeteorolegCard
                  confidence={activeHour?.confidence ?? bundle.confidence}
                  showBand={showBand}
                  onToggleBand={() => setShowBand((v) => !v)}
                  showArome={showArome}
                  onToggleArome={() => setShowArome((v) => !v)}
                  showEcmwf={showEcmwf}
                  onToggleEcmwf={() => setShowEcmwf((v) => !v)}
                  showIcon={showIcon}
                  onToggleIcon={() => setShowIcon((v) => !v)}
                  hasArome={hasArome}
                  hasEcmwf={hasEcmwf}
                  hasIcon={hasIcon}
                  spreadText={
                    spread > 0.15 && activeHour
                      ? `Rang entre models: ${formatPrecipMm(activeHour.modelBreakdown.precipMinSpread)} – ${formatPrecipMm(activeHour.modelBreakdown.precipMaxSpread)}`
                      : 'Acord molt alt entre AROME HD, ICON-EU i ECMWF IFS per a aquesta hora.'
                  }
                />

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Totals de precipitació</div>
                  <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
                    <div style={miniTileStyle}>
                      <div style={{ fontSize: 11, fontWeight: 600, color: 'rgba(238,245,255,0.72)' }}>Últimes 24 h</div>
                      <div className="tnum" style={{ fontSize: 22, fontWeight: 600, margin: '2px 0' }}>{formatPrecipMm(last24)}</div>
                      <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.52)' }}>Acumulat recent</div>
                    </div>
                    <div style={miniTileStyle}>
                      <div style={{ fontSize: 11, fontWeight: 600, color: 'rgba(238,245,255,0.72)' }}>Pròximes 24 h</div>
                      <div className="tnum" style={{ fontSize: 22, fontWeight: 600, margin: '2px 0' }}>{formatPrecipMm(next24)}</div>
                      <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.52)' }}>Previsió immediata</div>
                    </div>
                  </div>
                </div>

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Guia d&apos;intensitat</div>
                  {[
                    ['Feble', '< 2,5 mm/h', '#5AC8FA'],
                    ['Moderada', '2,5 – 7,6 mm/h', '#0A84FF'],
                    ['Forta', '7,6 – 30 mm/h', '#5E5CE6'],
                    ['Torrencial', '> 30 mm/h', '#BF5AF2'],
                  ].map(([l, r, c]) => (
                    <ScaleRow key={l} color={c} label={l} range={r} />
                  ))}
                </div>
              </>
            );
          })()}

          {/* UV INDEX */}
          {sheet === 'UV_INDEX' && (() => {
            const uv = activeHour?.uvIndex ?? bundle.current.uvIndex;
            const peakH = dayHours.reduce((b, h) => (!b || h.uvIndex > b.uvIndex ? h : b), dayHours[0]);
            const peakUv = Math.max(peakH?.uvIndex ?? 0, selectedDay?.uvIndexMax ?? 0);
            const protHours = dayHours.filter((h) => h.uvIndex >= 3);
            const pts: HourlyChartPoint[] = dayHours.map((h) => ({
              epochSeconds: h.epochSeconds,
              hourLabel: formatHourInZone(h.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
              primaryValue: Math.max(0, h.uvIndex),
              isPastHour: h.isPastHour,
              isCurrentHour: h.isCurrentHour,
            }));
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 4 }}>
                      <span className="tnum" style={{ fontSize: 42, fontWeight: 600, lineHeight: 1 }}>{Math.round(uv)}</span>
                      <div>
                        <span style={{ display: 'inline-block', padding: '3px 10px', borderRadius: 999, background: `${uvAccentColor(uv)}29`, color: uvAccentColor(uv), fontSize: 13, fontWeight: 600 }}>
                          {uvCategory(uv)}
                        </span>
                        <div className="tnum" style={{ fontSize: 12, color: 'rgba(238,245,255,0.72)', marginTop: 4 }}>
                          Màxim del dia: {Math.round(peakUv)} ({uvCategory(peakUv)})
                          {peakH && peakH.uvIndex > 0.2 ? ` a les ${formatTimeInZone(peakH.epochSeconds, tz)}` : ''}
                        </div>
                      </div>
                    </div>
                  </div>
                  {metricSwitcher}
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'UV_SPECTRAL_CURVE',
                    primaryColor: '#FFD60A',
                    fixedMinY: 0,
                    fixedMaxY: Math.min(13, Math.max(6, Math.ceil(peakUv + 1.5))),
                    yAxisFormatter: (v) => `${Math.round(v)}`,
                  }}
                />

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Protecció solar</div>
                  <div style={{ fontSize: 14, lineHeight: '20px', color: 'rgba(238,245,255,0.78)' }}>
                    {protHours.length > 0
                      ? `Cal protecció solar entre les ${formatTimeInZone(protHours[0].epochSeconds, tz)} i les ${formatTimeInZone(protHours[protHours.length - 1].epochSeconds + 3600, tz)} (índex UV ≥ 3). ${uvAdvice(peakUv)}`
                      : "Nivell d'índex UV baix durant tota la jornada. No cal protecció solar especial."}
                  </div>
                </div>

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Escala de l&apos;Índex UV (OMS)</div>
                  {[
                    { r: '0–2', n: 'Baix', c: '#34C759', lo: 0, hi: 2.99 },
                    { r: '3–5', n: 'Moderat', c: '#FFD60A', lo: 3, hi: 5.99 },
                    { r: '6–7', n: 'Alt', c: '#FF9500', lo: 6, hi: 7.99 },
                    { r: '8–10', n: 'Molt alt', c: '#FF453A', lo: 8, hi: 10.99 },
                    { r: '11+', n: 'Extrem', c: '#AF52DE', lo: 11, hi: 99 },
                  ].map((t) => (
                    <ScaleRow key={t.n} color={t.c} label={t.n} range={t.r} bold={peakUv >= t.lo && peakUv <= t.hi} />
                  ))}
                </div>
              </>
            );
          })()}

          {/* VISIBILITY */}
          {sheet === 'VISIBILITY' && (() => {
            const vis = activeHour?.visibilityMeters ?? bundle.current.visibilityMeters;
            const cat = visibilityCategory(vis);
            const pts: HourlyChartPoint[] = dayHours.map((h) => ({
              epochSeconds: h.epochSeconds,
              hourLabel: formatHourInZone(h.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
              primaryValue: h.visibilityMeters / 1000,
              isPastHour: h.isPastHour,
              isCurrentHour: h.isCurrentHour,
            }));
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 4 }}>
                      <span className="tnum" style={{ fontSize: 40, fontWeight: 500, lineHeight: 1 }}>{formatVisibilityKm(vis)}</span>
                      <span style={{ padding: '4px 10px', borderRadius: 999, background: `${cat.color}26`, color: cat.color, fontSize: 12, fontWeight: 600 }}>
                        {cat.label}
                      </span>
                    </div>
                  </div>
                  {metricSwitcher}
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'SINGLE_AREA_CURVE',
                    primaryColor: '#CBD5E1',
                    fixedMinY: 0,
                    minYSpan: 12,
                    yPadding: 3,
                    yAxisFormatter: (v) => `${Math.round(v)} km`,
                  }}
                />

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Sobre la visibilitat</div>
                  {[
                    ['Excel·lent', '≥ 20 km', '#34C759'],
                    ['Molt bona', '12 – 20 km', '#50CCAA'],
                    ['Bona', '6 – 12 km', '#5AC8FA'],
                    ['Moderada / Boirina', '2 – 6 km', '#FFD60A'],
                    ['Boira / Reduïda', '< 2 km', '#FF9F0A'],
                  ].map(([l, r, c]) => (
                    <ScaleRow key={l} color={c} label={l} range={r} />
                  ))}
                </div>
              </>
            );
          })()}

          {/* HUMIDITY */}
          {sheet === 'HUMIDITY' && (() => {
            const hum = activeHour?.humidityPercent ?? bundle.current.humidityPercent;
            const dp = activeHour?.dewPoint ?? bundle.current.dewPoint;
            const comf = dewPointComfort(dp);
            const pts: HourlyChartPoint[] = dayHours.map((h) => ({
              epochSeconds: h.epochSeconds,
              hourLabel: formatHourInZone(h.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
              primaryValue: h.humidityPercent,
              isPastHour: h.isPastHour,
              isCurrentHour: h.isCurrentHour,
            }));
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                  <div>
                    <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 4 }}>
                      <span className="tnum" style={{ fontSize: 42, fontWeight: 500, lineHeight: 1 }}>{hum}%</span>
                      <div>
                        <div className="tnum" style={{ fontSize: 14, fontWeight: 600 }}>Punt de rosada: {Math.round(dp)}°</div>
                        <span style={{ display: 'inline-block', marginTop: 3, padding: '2px 9px', borderRadius: 999, background: `${comf.color}26`, color: comf.color, fontSize: 11, fontWeight: 600 }}>
                          {comf.label}
                        </span>
                      </div>
                    </div>
                  </div>
                  {metricSwitcher}
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'SINGLE_AREA_CURVE',
                    primaryColor: '#38BDF8',
                    fixedMinY: 0,
                    fixedMaxY: 100,
                    yAxisFormatter: (v) => `${Math.round(v)}%`,
                  }}
                />

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Sobre la humitat i el punt de rosada</div>
                  {[
                    ['Ambient sec', '< 10°', '#5AC8FA'],
                    ['Confortable', '10° – 15°', '#34C759'],
                    ['Lleugerament humit', '16° – 19°', '#FFD60A'],
                    ['Xafogós', '20° – 23°', '#FF9F0A'],
                    ['Molt xafogós / Opressiu', '≥ 24°', '#FF453A'],
                  ].map(([l, r, c]) => (
                    <ScaleRow key={l} color={c} label={l} range={r} />
                  ))}
                </div>
              </>
            );
          })()}

          {/* PRESSURE */}
          {sheet === 'PRESSURE' && (() => {
            const pr = activeHour?.pressureHpa ?? bundle.current.pressureHpa;
            const tr: PressureTrend = bundle.current.pressureTrend;
            const trMeta =
              tr === 'RISING' ? { lbl: 'En pujada', arr: '↑', col: '#34C759' }
                : tr === 'FALLING' ? { lbl: 'En baixada', arr: '↓', col: '#FF9F0A' }
                  : { lbl: 'Estable', arr: '→', col: '#5AC8FA' };
            const pts: HourlyChartPoint[] = dayHours.map((h) => ({
              epochSeconds: h.epochSeconds,
              hourLabel: formatHourInZone(h.epochSeconds, tz),
              fullTimeLabel: formatTimeInZone(h.epochSeconds, tz),
              primaryValue: h.pressureHpa,
              isPastHour: h.isPastHour,
              isCurrentHour: h.isCurrentHour,
            }));
            const normP = Math.max(0, Math.min(1, (pr - 960) / 90));
            const activeTick = Math.round(normP * 35);
            return (
              <>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>{timeHeaderLabel}</span>
                  {metricSwitcher}
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12 }}>
                  <div>
                    <div style={{ display: 'flex', alignItems: 'baseline', gap: 6 }}>
                      <span className="tnum" style={{ fontSize: 38, fontWeight: 500 }}>{formatPressureInteger(pr)}</span>
                      <span style={{ fontSize: 16, color: 'rgba(238,245,255,0.72)' }}>hPa</span>
                    </div>
                    <span style={{ display: 'inline-block', marginTop: 4, padding: '3px 10px', borderRadius: 999, background: `${trMeta.col}26`, color: trMeta.col, fontSize: 12, fontWeight: 600 }}>
                      {trMeta.lbl} {trMeta.arr}
                    </span>
                  </div>

                  {/* Radial 270° Barometer Gauge */}
                  <div style={{ position: 'relative', width: 90, height: 90, flexShrink: 0 }}>
                    <svg width={90} height={90} viewBox="0 0 90 90">
                      {Array.from({ length: 36 }, (_, i) => {
                        const rad = ((135 + (i / 35) * 270) * Math.PI) / 180;
                        const isPtr = i === activeTick;
                        const rIn = isPtr ? 30 : 33;
                        const rOut = isPtr ? 43 : 41;
                        return (
                          <line
                            key={i}
                            x1={45 + Math.cos(rad) * rIn}
                            y1={45 + Math.sin(rad) * rIn}
                            x2={45 + Math.cos(rad) * rOut}
                            y2={45 + Math.sin(rad) * rOut}
                            stroke={isPtr ? '#FFFFFF' : 'rgba(255,255,255,0.28)'}
                            strokeWidth={isPtr ? 3 : 1.4}
                            strokeLinecap="round"
                          />
                        );
                      })}
                    </svg>
                    <div style={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' }}>
                      <span style={{ fontSize: 15, fontWeight: 700, color: '#818CF8' }}>{trMeta.arr}</span>
                      <span className="tnum" style={{ fontSize: 10, color: 'rgba(255,255,255,0.5)' }}>1013</span>
                    </div>
                  </div>
                </div>

                <AppleWeatherChartCard
                  points={pts}
                  selectedIndex={safeIdx}
                  onIndexSelected={setSelectedIdx}
                  config={{
                    mode: 'SINGLE_AREA_CURVE',
                    primaryColor: '#818CF8',
                    minYSpan: 12,
                    yPadding: 4,
                    yAxisFormatter: (v) => formatPressureInteger(v),
                    referenceLineValue: 1013.25,
                    referenceLineLabel: 'Normal (1.013 hPa)',
                  }}
                />

                <div style={sectionCardStyle}>
                  <div style={{ fontSize: 15, fontWeight: 600 }}>Sobre la pressió atmosfèrica</div>
                  <div style={{ fontSize: 13, lineHeight: '19px', color: 'rgba(238,245,255,0.78)' }}>
                    La pressió es mostra normalitzada a nivell del mar (QNH), on la referència estàndard és de 1.013,25 hPa. Els valors alts (anticicló) solen portar estabilitat, mentre que els descensos ràpids o pressions baixes (borrasca) solen anunciar fronts, vent i precipitació.
                  </div>
                </div>
              </>
            );
          })()}

          {/* Open Interactive Map Layer CTA */}
          {meta.mapLayer && (
            <button
              type="button"
              onClick={() => onOpenMapLayer(meta.mapLayer!)}
              style={{
                width: '100%',
                padding: '14px 16px',
                borderRadius: 16,
                border: '0.5px solid rgba(255,255,255,0.08)',
                background: 'var(--sheet-card-bg)',
                color: '#FFFFFF',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                cursor: 'pointer',
                fontSize: 14.5,
                fontWeight: 500,
              }}
            >
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 10 }}>
                <MapIcon size={18} color={meta.accent} />
                {meta.mapLabel ?? 'Obre al mapa interactiu'}
              </span>
              <ChevronRight size={18} style={{ opacity: 0.4 }} />
            </button>
          )}
        </div>
      </div>
    </div>
  );
};

// Shared subcomponents
const ModeMeteorolegCard: React.FC<{
  confidence: WeatherBundle['confidence'];
  showBand: boolean;
  onToggleBand: () => void;
  showArome: boolean;
  onToggleArome: () => void;
  showEcmwf: boolean;
  onToggleEcmwf: () => void;
  showIcon: boolean;
  onToggleIcon: () => void;
  hasArome: boolean;
  hasEcmwf: boolean;
  hasIcon: boolean;
  spreadText: string;
}> = ({
  confidence,
  showBand,
  onToggleBand,
  showArome,
  onToggleArome,
  showEcmwf,
  onToggleEcmwf,
  showIcon,
  onToggleIcon,
  hasArome,
  hasEcmwf,
  hasIcon,
  spreadText,
}) => (
  <div style={sectionCardStyle}>
    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
      <span style={{ fontSize: 15, fontWeight: 600 }}>Mode meteoròleg</span>
      <span
        style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: 5,
          fontSize: 11,
          fontWeight: 600,
          padding: '4px 9px',
          borderRadius: 999,
          background: `${confidenceColor(confidence)}26`,
          color: confidenceColor(confidence),
        }}
      >
        <StatusDot color={confidenceColor(confidence)} size={6} />
        {confidenceLabel(confidence)}
      </span>
    </div>
    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
      <ChipToggle label="Banda d'incertesa" color={AROME_COLOR} checked={showBand} onClick={onToggleBand} />
      {hasArome && <ChipToggle label="AROME HD" color={AROME_COLOR} checked={showArome} onClick={onToggleArome} />}
      {hasEcmwf && <ChipToggle label="ECMWF IFS" color={ECMWF_COLOR} checked={showEcmwf} onClick={onToggleEcmwf} />}
      {hasIcon && <ChipToggle label="ICON-EU" color={ICON_EU_COLOR} checked={showIcon} onClick={onToggleIcon} />}
    </div>
    <div style={{ fontSize: 12.5, color: 'rgba(238,245,255,0.72)', lineHeight: '18px' }}>{spreadText}</div>
  </div>
);

const ChipToggle: React.FC<{ label: string; color: string; checked: boolean; onClick: () => void }> = ({
  label,
  color,
  checked,
  onClick,
}) => (
  <button
    type="button"
    onClick={onClick}
    style={{
      display: 'inline-flex',
      alignItems: 'center',
      gap: 6,
      padding: '6px 11px',
      borderRadius: 999,
      border: `0.5px solid ${checked ? `${color}78` : 'rgba(255,255,255,0.12)'}`,
      background: checked ? `${color}28` : 'rgba(255,255,255,0.06)',
      color: checked ? '#FFFFFF' : 'rgba(238,245,255,0.75)',
      fontSize: 11.5,
      fontWeight: checked ? 600 : 500,
      cursor: 'pointer',
    }}
  >
    <StatusDot color={checked ? color : 'rgba(255,255,255,0.3)'} size={6} />
    {label}
  </button>
);

const LegendDot: React.FC<{ color: string; label: string; dashed?: boolean }> = ({ color, label, dashed }) => (
  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 11, color: 'rgba(238,245,255,0.72)' }}>
    {dashed ? (
      <span style={{ display: 'inline-flex', gap: 2 }}>
        <span style={{ width: 5, height: 2, background: color }} />
        <span style={{ width: 5, height: 2, background: color }} />
      </span>
    ) : (
      <StatusDot color={color} size={6} />
    )}
    {label}
  </span>
);

const ScaleRow: React.FC<{ color: string; label: string; range: string; bold?: boolean }> = ({
  color,
  label,
  range,
  bold,
}) => (
  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 13 }}>
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontWeight: bold ? 700 : 500 }}>
      <StatusDot color={color} size={9} />
      {label}
    </span>
    <span className="tnum" style={{ fontSize: 12, color: bold ? color : 'rgba(238,245,255,0.72)' }}>
      {range}
    </span>
  </div>
);

const sectionCardStyle: React.CSSProperties = {
  background: 'var(--sheet-card-bg)',
  border: '0.5px solid var(--sheet-card-border)',
  borderRadius: 18,
  padding: 16,
  display: 'flex',
  flexDirection: 'column',
  gap: 10,
};

const miniTileStyle: React.CSSProperties = {
  background: 'rgba(255,255,255,0.045)',
  border: '0.5px solid rgba(255,255,255,0.06)',
  borderRadius: 14,
  padding: 12,
};
