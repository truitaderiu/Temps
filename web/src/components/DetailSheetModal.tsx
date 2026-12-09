import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  Check,
  ChevronDown,
  ChevronRight,
  CloudRain,
  Droplets,
  Eye,
  Gauge,
  Map,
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
  WeatherBundle,
  WeatherMapLayer,
  WindUnit,
} from '../domain/models';
import {
  aqiAccentColor,
  aqiCategory,
  aqiDescription,
  compassDirection16,
  confidenceColor,
  confidenceLabel,
  convertWindFromKmh,
  formatDecimal1,
  formatFullCatalanDate,
  formatHourInZone,
  formatPrecipMm,
  formatPressureInteger,
  formatSignedTempDelta,
  formatTimeInZone,
  formatVisibilityKm,
  formatWindWithUnit,
  hourlyForDay,
  localDateIsoInZone,
  moonPhaseName,
  pressureTrendLabel,
  uvAccentColor,
  uvAdvice,
  uvCategory,
  visibilitySummary,
  windUnitLabel,
} from '../domain/formatting';
import { RealisticMoonView } from '../shaders/RealisticMoonView';
import { GlassDivider, StatusDot } from './GlassCard';

const SHEET_META: Record<
  AppleDetailSheet,
  { title: string; accent: string; showsDays: boolean; icon: React.ReactNode; mapLayer?: WeatherMapLayer }
> = {
  TEMPERATURE: { title: 'Temperatura', accent: '#FF9F0A', showsDays: true, icon: <Thermometer size={15} />, mapLayer: 'TEMPERATURE' },
  FEELS_LIKE: { title: 'Sensació tèrmica', accent: '#5AC8FA', showsDays: true, icon: <Thermometer size={15} /> },
  AIR_QUALITY: { title: "Qualitat de l'aire", accent: '#50CCAA', showsDays: true, icon: <Activity size={15} />, mapLayer: 'AIR_QUALITY' },
  WIND: { title: 'Vent', accent: '#64D2FF', showsDays: true, icon: <Wind size={15} />, mapLayer: 'WIND' },
  MOON: { title: 'Lluna', accent: '#D6E4FF', showsDays: false, icon: <Moon size={15} /> },
  SUN: { title: 'Sortida i posta de sol', accent: '#FFD60A', showsDays: true, icon: <Sunrise size={15} /> },
  UV_INDEX: { title: 'Índex UV', accent: '#FFCC00', showsDays: true, icon: <Sun size={15} /> },
  AVERAGES: { title: 'Mitjanes', accent: '#FF9F0A', showsDays: false, icon: <TrendingUp size={15} /> },
  PRECIPITATION: { title: 'Precipitació', accent: '#5AC8FA', showsDays: true, icon: <CloudRain size={15} />, mapLayer: 'PRECIPITATION' },
  VISIBILITY: { title: 'Visibilitat', accent: '#CBD5E1', showsDays: true, icon: <Eye size={15} /> },
  HUMIDITY: { title: 'Humitat', accent: '#38BDF8', showsDays: true, icon: <Droplets size={15} /> },
  PRESSURE: { title: 'Pressió', accent: '#818CF8', showsDays: true, icon: <Gauge size={15} /> },
};

const ALL_SHEETS: AppleDetailSheet[] = [
  'TEMPERATURE',
  'FEELS_LIKE',
  'AIR_QUALITY',
  'WIND',
  'MOON',
  'SUN',
  'UV_INDEX',
  'AVERAGES',
  'PRECIPITATION',
  'VISIBILITY',
  'HUMIDITY',
  'PRESSURE',
];

const MONTHS_CA = ['Gen', 'Feb', 'Mar', 'Abr', 'Mai', 'Jun', 'Jul', 'Ago', 'Set', 'Oct', 'Nov', 'Des'];

// Interactive Scrubbable SVG Line/Bar Chart
const InteractiveChart: React.FC<{
  points: Array<{ label: string; value: number; secondary?: number; min?: number; max?: number; arome?: number | null; ecmwf?: number | null; icon?: number | null }>;
  accent: string;
  unit: string;
  mode?: 'line' | 'bar';
  selectedIdx: number | null;
  onSelectIdx: (idx: number | null) => void;
  showBand?: boolean;
  showArome?: boolean;
  showEcmwf?: boolean;
  showIcon?: boolean;
}> = ({
  points,
  accent,
  unit,
  mode = 'line',
  selectedIdx,
  onSelectIdx,
  showBand = false,
  showArome = false,
  showEcmwf = false,
  showIcon = false,
}) => {
  const svgRef = useRef<SVGSVGElement | null>(null);
  if (points.length === 0) {
    return (
      <div style={{ padding: '28px 0', textAlign: 'center', fontSize: 13, color: 'rgba(255,255,255,0.55)' }}>
        No hi ha dades horàries detallades per a aquest dia.
      </div>
    );
  }

  const W = 520;
  const H = 176;
  const padL = 8;
  const padR = 38;
  const padT = 14;
  const padB = 24;
  const plotW = W - padL - padR;
  const plotH = H - padT - padB;

  const allVals: number[] = [];
  for (const p of points) {
    allVals.push(p.value);
    if (p.secondary !== undefined) allVals.push(p.secondary);
    if (showBand && p.min !== undefined && p.max !== undefined) {
      allVals.push(p.min, p.max);
    }
    if (showArome && p.arome != null) allVals.push(p.arome);
    if (showEcmwf && p.ecmwf != null) allVals.push(p.ecmwf);
    if (showIcon && p.icon != null) allVals.push(p.icon);
  }
  const rawMin = mode === 'bar' ? 0 : Math.min(...allVals);
  const rawMax = Math.max(...allVals, mode === 'bar' ? 1 : rawMin + 1);
  const margin = mode === 'bar' ? 0 : Math.max(0.5, (rawMax - rawMin) * 0.14);
  const yMin = mode === 'bar' ? 0 : rawMin - margin;
  const yMax = rawMax + margin;
  const ySpan = Math.max(0.1, yMax - yMin);

  const xAt = (i: number) => padL + (points.length === 1 ? plotW / 2 : (i / (points.length - 1)) * plotW);
  const yAt = (v: number) => padT + (1 - (v - yMin) / ySpan) * plotH;

  const buildPath = (getter: (p: (typeof points)[0]) => number | null | undefined) => {
    let d = '';
    let started = false;
    points.forEach((p, i) => {
      const val = getter(p);
      if (val === null || val === undefined || Number.isNaN(val)) {
        started = false;
        return;
      }
      const x = xAt(i);
      const y = yAt(val);
      d += started ? ` L ${x.toFixed(1)} ${y.toFixed(1)}` : `M ${x.toFixed(1)} ${y.toFixed(1)}`;
      started = true;
    });
    return d;
  };

  const mainPath = buildPath((p) => p.value);
  const areaPath =
    mainPath && points.length > 1
      ? `${mainPath} L ${xAt(points.length - 1).toFixed(1)} ${(padT + plotH).toFixed(1)} L ${xAt(0).toFixed(1)} ${(padT + plotH).toFixed(1)} Z`
      : '';

  const bandPath = useMemo(() => {
    if (!showBand || points.length < 2) return '';
    const upper = points.map((p, i) => `${i === 0 ? 'M' : 'L'} ${xAt(i).toFixed(1)} ${yAt(p.max ?? p.value).toFixed(1)}`).join(' ');
    const lower = [...points]
      .reverse()
      .map((p, ri) => {
        const i = points.length - 1 - ri;
        return `L ${xAt(i).toFixed(1)} ${yAt(p.min ?? p.value).toFixed(1)}`;
      })
      .join(' ');
    return `${upper} ${lower} Z`;
  }, [points, showBand, yMin, ySpan]);

  const handlePointer = (e: React.PointerEvent<SVGSVGElement>) => {
    const svg = svgRef.current;
    if (!svg) return;
    const rect = svg.getBoundingClientRect();
    const relX = ((e.clientX - rect.left) / rect.width) * W;
    const frac = Math.max(0, Math.min(1, (relX - padL) / plotW));
    const idx = Math.round(frac * (points.length - 1));
    onSelectIdx(idx);
  };

  const yTicks = [yMin, yMin + ySpan * 0.5, yMax];

  return (
    <svg
      ref={svgRef}
      viewBox={`0 0 ${W} ${H}`}
      style={{ width: '100%', height: 176, touchAction: 'pan-y', cursor: 'crosshair', display: 'block' }}
      onPointerDown={handlePointer}
      onPointerMove={(e) => {
        if (e.buttons === 1 || e.pointerType === 'mouse') handlePointer(e);
      }}
      onPointerLeave={() => onSelectIdx(null)}
    >
      <defs>
        <linearGradient id={`grad_${accent.replace('#', '')}`} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={accent} stopOpacity="0.34" />
          <stop offset="100%" stopColor={accent} stopOpacity="0.0" />
        </linearGradient>
      </defs>

      {/* Horizontal gridlines + right axis labels */}
      {yTicks.map((tv, idx) => {
        const y = yAt(tv);
        return (
          <g key={idx}>
            <line x1={padL} y1={y} x2={padL + plotW} y2={y} stroke="rgba(255,255,255,0.08)" strokeDasharray="3 3" />
            <text x={W - 2} y={y + 3.5} textAnchor="end" fontSize="10" fill="rgba(255,255,255,0.48)">
              {Math.round(tv)}{unit}
            </text>
          </g>
        );
      })}

      {/* Uncertainty band */}
      {showBand && bandPath && <path d={bandPath} fill="rgba(255,255,255,0.12)" />}

      {/* Bars or Area+Line */}
      {mode === 'bar' ? (
        points.map((p, i) => {
          const bw = Math.max(4, (plotW / Math.max(1, points.length)) * 0.62);
          const x = xAt(i) - bw / 2;
          const y = yAt(p.value);
          const h = Math.max(2, padT + plotH - y);
          return (
            <rect
              key={i}
              x={x}
              y={y}
              width={bw}
              height={h}
              rx={3}
              fill={selectedIdx === i ? '#FFFFFF' : accent}
              fillOpacity={selectedIdx === i ? 0.95 : 0.78}
            />
          );
        })
      ) : (
        <>
          {areaPath && <path d={areaPath} fill={`url(#grad_${accent.replace('#', '')})`} />}
          {showArome && <path d={buildPath((p) => p.arome)} fill="none" stroke="#5AC8FA" strokeWidth="1.5" strokeDasharray="4 3" />}
          {showEcmwf && <path d={buildPath((p) => p.ecmwf)} fill="none" stroke="#FFD60A" strokeWidth="1.5" strokeDasharray="4 3" />}
          {showIcon && <path d={buildPath((p) => p.icon)} fill="none" stroke="#BF5AF2" strokeWidth="1.5" strokeDasharray="4 3" />}
          <path d={mainPath} fill="none" stroke={accent} strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round" />
        </>
      )}

      {/* X axis labels every ~6 hours */}
      {points.map((p, i) => {
        const step = Math.max(1, Math.floor(points.length / 4));
        if (i % step !== 0 && i !== points.length - 1) return null;
        return (
          <text key={i} x={xAt(i)} y={H - 5} textAnchor="middle" fontSize="10" fill="rgba(255,255,255,0.5)">
            {p.label}
          </text>
        );
      })}

      {/* Scrub cursor */}
      {selectedIdx !== null && points[selectedIdx] && (
        <g>
          <line
            x1={xAt(selectedIdx)}
            y1={padT}
            x2={xAt(selectedIdx)}
            y2={padT + plotH}
            stroke="rgba(255,255,255,0.5)"
            strokeWidth="1"
          />
          <circle
            cx={xAt(selectedIdx)}
            cy={yAt(points[selectedIdx].value)}
            r="5"
            fill="#FFFFFF"
            stroke={accent}
            strokeWidth="2.5"
          />
        </g>
      )}
    </svg>
  );
};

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
  const [scrubIdx, setScrubIdx] = useState<number | null>(null);
  const [pickerOpen, setPickerOpen] = useState(false);

  // Mode Meteoròleg toggles
  const [showBand, setShowBand] = useState(true);
  const [showArome, setShowArome] = useState(false);
  const [showEcmwf, setShowEcmwf] = useState(false);
  const [showIcon, setShowIcon] = useState(false);

  useEffect(() => {
    setScrubIdx(null);
  }, [sheet, dayIdx]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const meta = SHEET_META[sheet];
  const tz = bundle.city.timezone;
  const selectedDay = bundle.daily[dayIdx] ?? bundle.daily[0];
  const dayHours: HourlyForecast[] = useMemo(
    () => (selectedDay ? hourlyForDay(bundle.hourly, selectedDay, tz) : []),
    [bundle.hourly, selectedDay, tz],
  );

  const activeHour = scrubIdx !== null ? dayHours[scrubIdx] : null;
  const hasArome = dayHours.some((h) => h.modelBreakdown.aromeTemp !== null);
  const hasEcmwf = dayHours.some((h) => h.modelBreakdown.ecmwfTemp !== null);
  const hasIcon = dayHours.some((h) => h.modelBreakdown.iconTemp !== null);

  // Build chart series for active sheet
  const chartConfig = useMemo(() => {
    if (sheet === 'TEMPERATURE') {
      return {
        unit: '°',
        mode: 'line' as const,
        headline: activeHour
          ? `${Math.round(activeHour.temperature)}°`
          : dayIdx === 0
            ? `${Math.round(bundle.current.temperature)}°`
            : `${Math.round(selectedDay?.tempMax ?? 0)}° / ${Math.round(selectedDay?.tempMin ?? 0)}°`,
        subline: activeHour
          ? `A les ${formatHourInZone(activeHour.epochSeconds, tz)}:00 · Sensació ${Math.round(activeHour.apparentTemperature)}°`
          : selectedDay
            ? `Màx. ${Math.round(selectedDay.tempMax)}° · Mín. ${Math.round(selectedDay.tempMin)}°`
            : '',
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: h.temperature,
          min: h.modelBreakdown.tempMinSpread,
          max: h.modelBreakdown.tempMaxSpread,
          arome: h.modelBreakdown.aromeTemp,
          ecmwf: h.modelBreakdown.ecmwfTemp,
          icon: h.modelBreakdown.iconTemp,
        })),
      };
    }
    if (sheet === 'FEELS_LIKE') {
      return {
        unit: '°',
        mode: 'line' as const,
        headline: activeHour
          ? `${Math.round(activeHour.apparentTemperature)}°`
          : `${Math.round(bundle.current.apparentTemperature)}°`,
        subline: activeHour
          ? `Temperatura real: ${Math.round(activeHour.temperature)}°`
          : `Temperatura real: ${Math.round(bundle.current.temperature)}°`,
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: h.apparentTemperature,
          secondary: h.temperature,
        })),
      };
    }
    if (sheet === 'PRECIPITATION') {
      return {
        unit: 'mm',
        mode: 'bar' as const,
        headline: activeHour
          ? formatPrecipMm(activeHour.precipMm)
          : formatPrecipMm(selectedDay?.precipSumMm ?? 0),
        subline: activeHour
          ? `Probabilitat ${activeHour.precipProbability}% · ${formatHourInZone(activeHour.epochSeconds, tz)}:00`
          : `Acumulació del dia · Prob. màx. ${selectedDay?.precipProbabilityMax ?? 0}%`,
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: h.precipMm,
          min: h.modelBreakdown.precipMinSpread,
          max: h.modelBreakdown.precipMaxSpread,
          arome: h.modelBreakdown.aromePrecip,
          ecmwf: h.modelBreakdown.ecmwfPrecip,
          icon: h.modelBreakdown.iconPrecip,
        })),
      };
    }
    if (sheet === 'WIND') {
      const unitStr = ` ${windUnitLabel(windUnit)}`;
      return {
        unit: '',
        mode: 'line' as const,
        headline: activeHour
          ? formatWindWithUnit(activeHour.windSpeedKmh, windUnit)
          : formatWindWithUnit(bundle.current.windSpeedKmh, windUnit),
        subline: activeHour
          ? `Ratxes ${formatWindWithUnit(activeHour.windGustsKmh, windUnit)} · ${compassDirection16(activeHour.windDirectionDegrees)}`
          : `Ratxes ${formatWindWithUnit(bundle.current.windGustsKmh, windUnit)} · ${compassDirection16(bundle.current.windDirectionDegrees)}${unitStr ? '' : ''}`,
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: convertWindFromKmh(h.windSpeedKmh, windUnit),
          secondary: convertWindFromKmh(h.windGustsKmh, windUnit),
        })),
      };
    }
    if (sheet === 'UV_INDEX') {
      const curUv = activeHour ? activeHour.uvIndex : bundle.current.uvIndex;
      return {
        unit: '',
        mode: 'bar' as const,
        headline: `${Math.round(curUv)} · ${uvCategory(curUv)}`,
        subline: uvAdvice(curUv),
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: h.uvIndex,
        })),
      };
    }
    if (sheet === 'HUMIDITY') {
      const hum = activeHour ? activeHour.humidityPercent : bundle.current.humidityPercent;
      const dp = activeHour ? activeHour.dewPoint : bundle.current.dewPoint;
      return {
        unit: '%',
        mode: 'line' as const,
        headline: `${hum}%`,
        subline: `Punt de rosada: ${Math.round(dp)}°`,
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: h.humidityPercent,
        })),
      };
    }
    if (sheet === 'PRESSURE') {
      const pr = activeHour ? activeHour.pressureHpa : bundle.current.pressureHpa;
      return {
        unit: '',
        mode: 'line' as const,
        headline: `${formatPressureInteger(pr)} hPa`,
        subline: `Tendència: ${pressureTrendLabel(bundle.current.pressureTrend)}`,
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: h.pressureHpa,
        })),
      };
    }
    if (sheet === 'VISIBILITY') {
      const vis = activeHour ? activeHour.visibilityMeters : bundle.current.visibilityMeters;
      return {
        unit: 'km',
        mode: 'line' as const,
        headline: formatVisibilityKm(vis),
        subline: visibilitySummary(vis),
        points: dayHours.map((h) => ({
          label: `${formatHourInZone(h.epochSeconds, tz)}h`,
          value: Math.round((h.visibilityMeters / 1000) * 10) / 10,
        })),
      };
    }
    if (sheet === 'AIR_QUALITY') {
      const dayAqi = (bundle.airQuality?.hourlyAqi ?? []).filter(
        (p) => !selectedDay || localDateIsoInZone(p.epochSeconds, tz) === selectedDay.dateIso,
      );
      const pt = scrubIdx !== null ? dayAqi[scrubIdx] : null;
      const eaqi = pt?.europeanAqi ?? bundle.airQuality?.europeanAqi ?? 0;
      return {
        unit: '',
        mode: 'bar' as const,
        headline: bundle.airQuality ? `${eaqi} – ${aqiCategory(eaqi)}` : '–',
        subline: bundle.airQuality ? aqiDescription(eaqi) : "Qualitat de l'aire horària disponible fins a 5 dies.",
        points: dayAqi.map((p) => ({
          label: `${p.localHourLabel}h`,
          value: p.europeanAqi,
        })),
      };
    }
    return null;
  }, [sheet, dayHours, activeHour, dayIdx, bundle, selectedDay, tz, windUnit, scrubIdx]);

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-container" onClick={(e) => e.stopPropagation()}>
        {/* Drag handle */}
        <div style={{ display: 'flex', justifyContent: 'center', padding: '10px 0 4px' }}>
          <div style={{ width: 38, height: 4, borderRadius: 999, background: 'rgba(255,255,255,0.28)' }} />
        </div>

        {/* Top bar */}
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
              color: 'rgba(255,255,255,0.88)',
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

        {/* Scrollable Sheet Body */}
        <div className="temps-scroll" style={{ flex: 1, padding: '14px 16px 28px', display: 'flex', flexDirection: 'column', gap: 14 }}>
          {/* Readout + Metric Switcher Row */}
          <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: 12 }}>
            <div>
              {chartConfig ? (
                <>
                  <div className="tnum" style={{ fontSize: 32, fontWeight: 500, lineHeight: '36px' }}>
                    {chartConfig.headline}
                  </div>
                  <div style={{ fontSize: 13, color: 'rgba(255,255,255,0.68)', marginTop: 3 }}>
                    {chartConfig.subline}
                  </div>
                </>
              ) : sheet === 'MOON' && bundle.moonData ? (
                <>
                  <div style={{ fontSize: 24, fontWeight: 600 }}>{moonPhaseName(bundle.moonData.phaseType)}</div>
                  <div className="tnum" style={{ fontSize: 13, color: 'rgba(255,255,255,0.68)', marginTop: 3 }}>
                    Il·luminació {bundle.moonData.illuminationPercent}% · Edat {formatDecimal1(bundle.moonData.ageDays)} dies
                  </div>
                </>
              ) : sheet === 'SUN' && bundle.solarTwilight ? (
                <>
                  <div className="tnum" style={{ fontSize: 28, fontWeight: 500 }}>
                    {Math.floor(bundle.solarTwilight.daylightDurationMinutes / 60)} h{' '}
                    {bundle.solarTwilight.daylightDurationMinutes % 60} min
                  </div>
                  <div style={{ fontSize: 13, color: 'rgba(255,255,255,0.68)', marginTop: 3 }}>
                    Durada de la llum diürna avui
                  </div>
                </>
              ) : sheet === 'AVERAGES' && bundle.climateAverages ? (
                <>
                  <div className="tnum" style={{ fontSize: 32, fontWeight: 500 }}>
                    {formatSignedTempDelta(bundle.climateAverages.todayTempDeltaFromNormal)}
                  </div>
                  <div style={{ fontSize: 13, color: 'rgba(255,255,255,0.68)', marginTop: 3 }}>
                    Referència ERA5 {bundle.climateAverages.baselineLabel}
                  </div>
                </>
              ) : null}
            </div>

            {/* Metric Switcher Dropdown */}
            <div style={{ position: 'relative' }}>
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
                    width: 224,
                    background: '#1C2230',
                    border: '0.5px solid rgba(255,255,255,0.14)',
                    borderRadius: 16,
                    padding: '6px 0',
                    boxShadow: '0 18px 44px rgba(0,0,0,0.55)',
                    zIndex: 30,
                    maxHeight: 360,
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
          </div>

          {/* Chart Card */}
          {chartConfig && (
            <div style={sectionCardStyle}>
              <InteractiveChart
                points={chartConfig.points}
                accent={
                  sheet === 'AIR_QUALITY' && bundle.airQuality
                    ? aqiAccentColor(bundle.airQuality.europeanAqi)
                    : sheet === 'UV_INDEX'
                      ? uvAccentColor(bundle.current.uvIndex)
                      : meta.accent
                }
                unit={chartConfig.unit}
                mode={chartConfig.mode}
                selectedIdx={scrubIdx}
                onSelectIdx={setScrubIdx}
                showBand={(sheet === 'TEMPERATURE' || sheet === 'PRECIPITATION') && showBand}
                showArome={(sheet === 'TEMPERATURE' || sheet === 'PRECIPITATION') && showArome}
                showEcmwf={(sheet === 'TEMPERATURE' || sheet === 'PRECIPITATION') && showEcmwf}
                showIcon={(sheet === 'TEMPERATURE' || sheet === 'PRECIPITATION') && showIcon}
              />
              <div style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.45)', textAlign: 'center' }}>
                Passa el cursor o el dit pel gràfic per inspeccionar cada hora
              </div>
            </div>
          )}

          {/* Mode Meteoròleg (Temperature & Precipitation) */}
          {(sheet === 'TEMPERATURE' || sheet === 'PRECIPITATION') && (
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
                    background: `${confidenceColor(bundle.confidence)}26`,
                    color: confidenceColor(bundle.confidence),
                  }}
                >
                  <StatusDot color={confidenceColor(bundle.confidence)} size={6} />
                  {confidenceLabel(bundle.confidence)}
                </span>
              </div>

              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
                <ChipToggle label="Banda d'incertesa" color="#E2E8F0" checked={showBand} onClick={() => setShowBand((v) => !v)} />
                {hasArome && <ChipToggle label="AROME HD" color="#5AC8FA" checked={showArome} onClick={() => setShowArome((v) => !v)} />}
                {hasEcmwf && <ChipToggle label="ECMWF IFS" color="#FFD60A" checked={showEcmwf} onClick={() => setShowEcmwf((v) => !v)} />}
                {hasIcon && <ChipToggle label="ICON-EU" color="#BF5AF2" checked={showIcon} onClick={() => setShowIcon((v) => !v)} />}
              </div>

              <div style={{ fontSize: 12.5, color: 'rgba(255,255,255,0.65)', lineHeight: '18px' }}>
                AROME HD (1,5 km) de 0 a 48 h · ECMWF IFS a partir de 48 h.
              </div>
            </div>
          )}

          {/* Dedicated Moon Sheet Content */}
          {sheet === 'MOON' && bundle.moonData && (
            <>
              <div style={{ ...sectionCardStyle, alignItems: 'center', padding: 20 }}>
                <RealisticMoonView phaseFraction={bundle.moonData.phaseFraction} size={172} showAtmosphericGlow />
                <div style={{ width: '100%', display: 'flex', flexDirection: 'column', gap: 8, marginTop: 8 }}>
                  <InfoRow label="Il·luminació" value={`${bundle.moonData.illuminationPercent}%`} />
                  <GlassDivider />
                  <InfoRow label="Sortida de la lluna" value={bundle.moonData.moonriseEpochSeconds ? formatTimeInZone(bundle.moonData.moonriseEpochSeconds, tz) : '--:--'} />
                  <GlassDivider />
                  <InfoRow label="Posta de la lluna" value={bundle.moonData.moonsetEpochSeconds ? formatTimeInZone(bundle.moonData.moonsetEpochSeconds, tz) : '--:--'} />
                  <GlassDivider />
                  <InfoRow label="Distància Terra–Lluna" value={`${bundle.moonData.distanceKm.toLocaleString('ca-ES')} km`} />
                  <GlassDivider />
                  <InfoRow label="Pròxima lluna plena" value={`${bundle.moonData.daysUntilFullMoon} dies`} />
                </div>
              </div>

              <div style={sectionCardStyle}>
                <div style={{ fontSize: 15, fontWeight: 600 }}>Calendari lunar (30 dies)</div>
                <div className="temps-scroll-x" style={{ display: 'flex', gap: 12, paddingBottom: 4 }}>
                  {bundle.moonData.upcomingDays.map((d) => (
                    <div key={d.dateIso} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4, minWidth: 46 }}>
                      <span className="tnum" style={{ fontSize: 11, color: 'rgba(255,255,255,0.65)' }}>
                        {d.dateIso.slice(8, 10)}/{d.dateIso.slice(5, 7)}
                      </span>
                      <RealisticMoonView phaseFraction={d.phaseFraction} size={34} showAtmosphericGlow={false} />
                      <span className="tnum" style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.55)' }}>
                        {d.illuminationPercent}%
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            </>
          )}

          {/* Dedicated Sun Sheet Content */}
          {sheet === 'SUN' && bundle.solarTwilight && (
            <div style={sectionCardStyle}>
              <div style={{ fontSize: 15, fontWeight: 600 }}>Crepuscles i hores solars</div>
              <InfoRow
                label="Primera llum (crepuscle civil)"
                value={bundle.solarTwilight.firstLightEpochSeconds ? formatTimeInZone(bundle.solarTwilight.firstLightEpochSeconds, tz) : '--:--'}
              />
              <GlassDivider />
              <InfoRow label="Sortida del sol" value={formatTimeInZone(bundle.solarTwilight.sunriseEpochSeconds, tz)} />
              <GlassDivider />
              <InfoRow label="Migdia solar" value={formatTimeInZone(bundle.solarTwilight.solarNoonEpochSeconds, tz)} />
              <GlassDivider />
              <InfoRow label="Posta del sol" value={formatTimeInZone(bundle.solarTwilight.sunsetEpochSeconds, tz)} />
              <GlassDivider />
              <InfoRow
                label="Última llum (crepuscle civil)"
                value={bundle.solarTwilight.lastLightEpochSeconds ? formatTimeInZone(bundle.solarTwilight.lastLightEpochSeconds, tz) : '--:--'}
              />
              {bundle.solarTwilight.daylightDeltaSecondsFromYesterday !== null && (
                <>
                  <GlassDivider />
                  <InfoRow
                    label="Diferència respecte ahir"
                    value={`${bundle.solarTwilight.daylightDeltaSecondsFromYesterday >= 0 ? '+' : ''}${Math.round(bundle.solarTwilight.daylightDeltaSecondsFromYesterday / 60)} min`}
                  />
                </>
              )}
            </div>
          )}

          {/* Dedicated Averages (Mitjanes) Sheet Content */}
          {sheet === 'AVERAGES' && bundle.climateAverages && (
            <div style={sectionCardStyle}>
              <div style={{ fontSize: 15, fontWeight: 600 }}>Normals mensuals ({bundle.climateAverages.baselineLabel})</div>
              {bundle.climateAverages.monthlyNormals.map((m) => {
                const isCur = m.month === bundle.climateAverages!.currentMonthIndex;
                return (
                  <div
                    key={m.month}
                    style={{
                      display: 'grid',
                      gridTemplateColumns: '44px 1fr 70px',
                      alignItems: 'center',
                      gap: 10,
                      padding: '4px 6px',
                      borderRadius: 8,
                      background: isCur ? 'rgba(255,159,10,0.14)' : 'transparent',
                    }}
                  >
                    <span style={{ fontSize: 13, fontWeight: isCur ? 700 : 500 }}>{MONTHS_CA[m.month - 1]}</span>
                    <span className="tnum" style={{ fontSize: 13, color: 'rgba(255,255,255,0.82)' }}>
                      Mín. {Math.round(m.avgLow)}° · Màx. {Math.round(m.avgHigh)}°
                    </span>
                    <span className="tnum" style={{ fontSize: 12.5, textAlign: 'right', color: '#5AC8FA' }}>
                      {formatPrecipMm(m.avgPrecipMm)}
                    </span>
                  </div>
                );
              })}
            </div>
          )}

          {/* Open Map Layer CTA */}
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
                <Map size={18} color={meta.accent} />
                Obre al mapa interactiu
              </span>
              <ChevronRight size={18} style={{ opacity: 0.4 }} />
            </button>
          )}
        </div>
      </div>
    </div>
  );
};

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
      border: `0.5px solid ${checked ? `${color}70` : 'rgba(255,255,255,0.12)'}`,
      background: checked ? `${color}26` : 'rgba(255,255,255,0.06)',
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

const InfoRow: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14 }}>
    <span style={{ color: 'rgba(238,245,255,0.78)' }}>{label}</span>
    <span className="tnum" style={{ fontWeight: 600, color: '#FFFFFF' }}>{value}</span>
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
