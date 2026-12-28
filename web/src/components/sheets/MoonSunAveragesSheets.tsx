import React, { useMemo, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import type { WeatherBundle } from '../../domain/models';
import {
  computeMoonState,
  computeMoonriseAndMoonset,
  computeSolarAltitudeDeg,
  computeSolarTwilight,
} from '../../data/astronomy';
import {
  formatDecimal1,
  formatFullCatalanDate,
  formatPrecipMm,
  formatTimeInZone,
  localDateIsoInZone,
  moonPhaseName,
  tempToThermalColor,
} from '../../domain/formatting';
import { RealisticMoonView } from '../../shaders/RealisticMoonView';
import { GlassDivider } from '../GlassCard';

const MONTHS_FULL_CA = [
  'Gener', 'Febrer', 'Març', 'Abril', 'Maig', 'Juny',
  'Juliol', 'Agost', 'Setembre', 'Octubre', 'Novembre', 'Desembre',
];
const MONTHS_SHORT_CA = ['Gen', 'Feb', 'Mar', 'Abr', 'Mai', 'Jun', 'Jul', 'Ago', 'Set', 'Oct', 'Nov', 'Des'];
const MONTH_INITIALS_CA = ['G', 'F', 'M', 'A', 'M', 'J', 'J', 'A', 'S', 'O', 'N', 'D'];

function addDaysIso(iso: string, delta: number): string {
  const [y, m, d] = iso.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + delta, 12, 0, 0));
  return dt.toISOString().slice(0, 10);
}

function formatShortDateCa(iso: string): string {
  const [, m, d] = iso.split('-').map(Number);
  return `${d} ${MONTHS_SHORT_CA[(m || 1) - 1]?.toLowerCase() ?? ''}`;
}

function formatShortEpochDateCa(epochSec: number, tz: string): string {
  return formatShortDateCa(localDateIsoInZone(epochSec, tz));
}

function noonEpochForIso(iso: string): number {
  const [y, m, d] = iso.split('-').map(Number);
  return Math.floor(Date.UTC(y, m - 1, d, 12, 0, 0) / 1000);
}

// ============================================================================
// 1. MOON DETAIL SHEET (Interactive 30-day Scrubber + Monthly Calendar!)
// ============================================================================
export const MoonDetailSheetContent: React.FC<{
  bundle: WeatherBundle;
  metricSwitcher: React.ReactNode;
}> = ({ bundle, metricSwitcher }) => {
  const tz = bundle.city.timezone;
  const moonData = bundle.moonData;
  const todayIso = useMemo(
    () => localDateIsoInZone(bundle.fetchedAtEpochSeconds, tz),
    [bundle.fetchedAtEpochSeconds, tz],
  );

  const [selectedIso, setSelectedIso] = useState(todayIso);
  const [viewYear, setViewYear] = useState(() => Number(todayIso.slice(0, 4)));
  const [viewMonth, setViewMonth] = useState(() => Number(todayIso.slice(5, 7))); // 1..12

  const scrubberRef = useRef<SVGSVGElement | null>(null);
  const draggingRef = useRef(false);

  const upcoming = moonData?.upcomingDays ?? [];
  const upcomingMap = useMemo(() => {
    const m = new Map<string, (typeof upcoming)[0]>();
    for (const u of upcoming) m.set(u.dateIso, u);
    return m;
  }, [upcoming]);

  const selectedUpcomingIdx = upcoming.findIndex((u) => u.dateIso === selectedIso);

  const activePoint = useMemo(() => {
    const cached = upcomingMap.get(selectedIso);
    if (cached) {
      const st = selectedIso === todayIso && moonData
        ? { ageDays: moonData.ageDays, distanceKm: moonData.distanceKm }
        : {
            ageDays: Math.round(cached.phaseFraction * 29.530588861 * 10) / 10,
            distanceKm: Math.round(computeMoonState(cached.epochSeconds).distanceKm),
          };
      return { ...cached, ...st };
    }
    const noon = noonEpochForIso(selectedIso);
    const st = computeMoonState(noon);
    const [rise, set] = computeMoonriseAndMoonset(
      bundle.city.latitude,
      bundle.city.longitude,
      noon - 43200,
    );
    return {
      dateIso: selectedIso,
      epochSeconds: noon,
      phaseType: st.phaseType,
      phaseFraction: st.phaseFraction,
      illuminationPercent: st.illuminationPercent,
      moonriseEpochSeconds: rise,
      moonsetEpochSeconds: set,
      ageDays: Math.round(st.phaseFraction * 29.530588861 * 10) / 10,
      distanceKm: Math.round(st.distanceKm),
    };
  }, [selectedIso, todayIso, upcomingMap, moonData, bundle.city.latitude, bundle.city.longitude]);

  const handleScrub = (e: React.PointerEvent<SVGSVGElement>) => {
    const svg = scrubberRef.current;
    if (!svg || upcoming.length <= 1) return;
    const rect = svg.getBoundingClientRect();
    const frac = Math.max(0, Math.min(1, (e.clientX - rect.left - 10) / Math.max(1, rect.width - 20)));
    const idx = Math.round(frac * (upcoming.length - 1));
    const target = upcoming[idx];
    if (target) {
      setSelectedIso(target.dateIso);
      setViewYear(Number(target.dateIso.slice(0, 4)));
      setViewMonth(Number(target.dateIso.slice(5, 7)));
    }
  };

  // Monthly calendar days (Monday-first)
  const calendarDays = useMemo(() => {
    const daysInMonth = new Date(Date.UTC(viewYear, viewMonth, 0)).getUTCDate();
    const firstDowJs = new Date(Date.UTC(viewYear, viewMonth - 1, 1)).getUTCDay(); // 0=Sun..6=Sat
    const firstOffset = (firstDowJs + 6) % 7; // Mon=0..Sun=6
    const cells: Array<{ iso: string; dayNum: number; phaseFraction: number } | null> = [];
    for (let i = 0; i < firstOffset; i++) cells.push(null);
    for (let d = 1; d <= daysInMonth; d++) {
      const iso = `${viewYear}-${String(viewMonth).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
      const cached = upcomingMap.get(iso);
      const phaseFraction = cached ? cached.phaseFraction : computeMoonState(noonEpochForIso(iso)).phaseFraction;
      cells.push({ iso, dayNum: d, phaseFraction });
    }
    return cells;
  }, [viewYear, viewMonth, upcomingMap]);

  const shiftMonth = (delta: number) => {
    let m = viewMonth + delta;
    let y = viewYear;
    if (m < 1) { m = 12; y -= 1; }
    if (m > 12) { m = 1; y += 1; }
    setViewYear(y);
    setViewMonth(m);
  };

  const fullMoonText = !moonData
    ? '–'
    : moonData.daysUntilFullMoon === 0
      ? `Avui (${formatShortEpochDateCa(moonData.nextFullMoonEpochSeconds, tz)})`
      : moonData.daysUntilFullMoon === 1
        ? `Demà (${formatShortEpochDateCa(moonData.nextFullMoonEpochSeconds, tz)})`
        : `d'aquí a ${moonData.daysUntilFullMoon} dies (${formatShortEpochDateCa(moonData.nextFullMoonEpochSeconds, tz)})`;

  const newMoonText = !moonData
    ? '–'
    : moonData.daysUntilNewMoon === 0
      ? `Avui (${formatShortEpochDateCa(moonData.nextNewMoonEpochSeconds, tz)})`
      : moonData.daysUntilNewMoon === 1
        ? `Demà (${formatShortEpochDateCa(moonData.nextNewMoonEpochSeconds, tz)})`
        : `d'aquí a ${moonData.daysUntilNewMoon} dies (${formatShortEpochDateCa(moonData.nextNewMoonEpochSeconds, tz)})`;

  return (
    <>
      {/* Headline + Metric Switcher */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
        <div>
          <div style={{ fontSize: 24, fontWeight: 600 }}>{moonPhaseName(activePoint.phaseType)}</div>
          <div className="tnum" style={{ fontSize: 12.5, color: 'rgba(238,245,255,0.75)', marginTop: 2 }}>
            {formatFullCatalanDate(selectedIso)} · Il·luminació {activePoint.illuminationPercent}%
          </div>
        </div>
        {metricSwitcher}
      </div>

      {/* Hero Starry Moon Visual Card */}
      <div
        style={{
          position: 'relative',
          borderRadius: 22,
          background: 'linear-gradient(180deg, #070A12, #0C111E, #111726)',
          border: '0.5px solid rgba(255,255,255,0.08)',
          padding: '22px 16px',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 10,
          overflow: 'hidden',
          flexShrink: 0,
        }}
      >
        <svg
          aria-hidden="true"
          viewBox="0 0 100 100"
          preserveAspectRatio="none"
          style={{
            position: 'absolute',
            inset: 0,
            width: '100%',
            height: '100%',
            pointerEvents: 'none',
          }}
        >
          {[
            [8, 14, 0.45, 0.42], [18, 32, 0.30, 0.22], [12, 72, 0.30, 0.42], [24, 85, 0.45, 0.22],
            [86, 18, 0.30, 0.42], [92, 42, 0.30, 0.22], [80, 78, 0.45, 0.42], [74, 12, 0.30, 0.22],
            [30, 10, 0.30, 0.42], [68, 88, 0.45, 0.22], [6, 50, 0.30, 0.42], [94, 68, 0.30, 0.22],
          ].map(([cx, cy, r, a], idx) => (
            <circle key={idx} cx={cx} cy={cy} r={r} fill="#E6EEFF" fillOpacity={a} />
          ))}
        </svg>
        <div style={{ position: 'relative', zIndex: 1 }}>
          <RealisticMoonView
            phaseFraction={activePoint.phaseFraction}
            size={156}
            showAtmosphericGlow
            oscillate
          />
        </div>
        <div className="tnum" style={{ position: 'relative', zIndex: 1, fontSize: 12.5, color: 'rgba(255,255,255,0.62)' }}>
          Dia {formatDecimal1(activePoint.ageDays)} del cicle lunar · {activePoint.distanceKm.toLocaleString('ca-ES')} km
        </div>
        {selectedIso !== todayIso && (
          <button
            type="button"
            onClick={() => {
              setSelectedIso(todayIso);
              setViewYear(Number(todayIso.slice(0, 4)));
              setViewMonth(Number(todayIso.slice(5, 7)));
            }}
            style={{
              padding: '5px 12px',
              borderRadius: 999,
              border: '0.5px solid rgba(255,255,255,0.16)',
              background: 'rgba(255,255,255,0.12)',
              color: '#FFFFFF',
              fontSize: 11.5,
              fontWeight: 600,
              cursor: 'pointer',
            }}
          >
            Torna a avui
          </button>
        )}
      </div>

      {/* Interactive 30-Day Horizontal Lunar Scrubber */}
      {upcoming.length > 0 && (
        <div style={sectionCardStyle}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <span style={{ fontSize: 15, fontWeight: 600 }}>Cronologia lunar (30 dies)</span>
            <span style={{ fontSize: 11, color: '#5AC8FA', fontWeight: 500 }}>Arrossega</span>
          </div>

          <svg
            ref={scrubberRef}
            viewBox="0 0 500 58"
            style={{ width: '100%', height: 58, touchAction: 'none', cursor: 'ew-resize', display: 'block' }}
            onPointerDown={(e) => {
              draggingRef.current = true;
              (e.target as Element).setPointerCapture(e.pointerId);
              handleScrub(e);
            }}
            onPointerMove={(e) => {
              if (draggingRef.current) handleScrub(e);
            }}
            onPointerUp={() => {
              draggingRef.current = false;
            }}
          >
            <line x1="12" y1="34" x2="488" y2="34" stroke="rgba(255,255,255,0.16)" strokeWidth="1.5" />
            {upcoming.map((pt, idx) => {
              const x = 12 + (idx / Math.max(1, upcoming.length - 1)) * 476;
              const isMajor =
                pt.phaseType === 'FULL_MOON' ||
                pt.phaseType === 'NEW_MOON' ||
                pt.phaseType === 'FIRST_QUARTER' ||
                pt.phaseType === 'LAST_QUARTER' ||
                idx === 0;
              const th = isMajor ? 14 : 7;
              return (
                <g key={pt.dateIso}>
                  <line
                    x1={x}
                    y1={34 - th / 2}
                    x2={x}
                    y2={34 + th / 2}
                    stroke={isMajor ? 'rgba(255,255,255,0.62)' : 'rgba(255,255,255,0.24)'}
                    strokeWidth={isMajor ? 1.5 : 1}
                  />
                  {pt.phaseType === 'FULL_MOON' && <circle cx={x} cy={10} r={4} fill="#FFF3C4" />}
                  {pt.phaseType === 'NEW_MOON' && (
                    <circle cx={x} cy={10} r={4} fill="#28344E" stroke="rgba(255,255,255,0.55)" strokeWidth="1" />
                  )}
                </g>
              );
            })}
            {(() => {
              const safe = Math.max(0, selectedUpcomingIdx);
              const ax = 12 + (safe / Math.max(1, upcoming.length - 1)) * 476;
              return (
                <g>
                  <line x1={ax} y1={16} x2={ax} y2={52} stroke="#0A84FF" strokeWidth="2.4" />
                  <circle cx={ax} cy={34} r={10} fill="rgba(10,132,255,0.35)" />
                  <circle cx={ax} cy={34} r={5.5} fill="#FFFFFF" />
                </g>
              );
            })()}
          </svg>

          <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11, color: 'rgba(255,255,255,0.56)' }}>
            <span>Avui</span>
            <span>{upcoming[Math.floor(upcoming.length / 2)] ? formatShortDateCa(upcoming[Math.floor(upcoming.length / 2)].dateIso) : ''}</span>
            <span>{upcoming[upcoming.length - 1] ? formatShortDateCa(upcoming[upcoming.length - 1].dateIso) : ''}</span>
          </div>
        </div>
      )}

      {/* Key Lunar Telemetry */}
      <div style={sectionCardStyle}>
        <div style={{ fontSize: 15, fontWeight: 600 }}>Dades lunars</div>
        <RowKV label="Il·luminació" value={`${activePoint.illuminationPercent}%`} />
        <GlassDivider />
        <RowKV
          label="Sortida de la lluna"
          value={activePoint.moonriseEpochSeconds ? formatTimeInZone(activePoint.moonriseEpochSeconds, tz) : 'Sense sortida'}
        />
        <GlassDivider />
        <RowKV
          label="Posta de la lluna"
          value={activePoint.moonsetEpochSeconds ? formatTimeInZone(activePoint.moonsetEpochSeconds, tz) : 'Sense posta'}
        />
        <GlassDivider />
        <RowKV label="Pròxima lluna plena" value={fullMoonText} />
        <GlassDivider />
        <RowKV label="Pròxima lluna nova" value={newMoonText} />
        <GlassDivider />
        <RowKV label="Distància" value={`${activePoint.distanceKm.toLocaleString('ca-ES')} km`} />
        <GlassDivider />
        <RowKV label="Edat lunar" value={`${formatDecimal1(activePoint.ageDays)} dies`} />
      </div>

      {/* Interactive Monthly Lunar Calendar */}
      <div style={sectionCardStyle}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span style={{ fontSize: 15, fontWeight: 600 }}>Calendari lunar</span>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <button type="button" onClick={() => shiftMonth(-1)} style={miniIconBtn} aria-label="Mes anterior">
              <ChevronLeft size={16} />
            </button>
            <span style={{ fontSize: 13, fontWeight: 600, minWidth: 112, textAlign: 'center' }}>
              {MONTHS_FULL_CA[viewMonth - 1]} {viewYear}
            </span>
            <button type="button" onClick={() => shiftMonth(1)} style={miniIconBtn} aria-label="Mes següent">
              <ChevronRight size={16} />
            </button>
          </div>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, minmax(0, 1fr))', gap: 3, textAlign: 'center' }}>
          {['Dl', 'Dt', 'Dc', 'Dj', 'Dv', 'Ds', 'Dg'].map((wd) => (
            <div key={wd} style={{ fontSize: 11, fontWeight: 600, color: 'rgba(255,255,255,0.5)', paddingBottom: 4 }}>
              {wd}
            </div>
          ))}
          {calendarDays.map((cell, idx) => {
            if (!cell) return <div key={`empty_${idx}`} />;
            const isSel = cell.iso === selectedIso;
            const isToday = cell.iso === todayIso;
            return (
              <button
                key={cell.iso}
                type="button"
                onClick={() => setSelectedIso(cell.iso)}
                style={{
                  border: isSel ? '0.5px solid rgba(255,255,255,0.28)' : '0.5px solid transparent',
                  background: isSel ? 'rgba(255,255,255,0.14)' : isToday ? 'rgba(255,255,255,0.06)' : 'transparent',
                  borderRadius: 10,
                  padding: '5px 2px',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  gap: 3,
                  cursor: 'pointer',
                }}
              >
                <RealisticMoonView phaseFraction={cell.phaseFraction} size={24} showAtmosphericGlow={false} />
                <span
                  className="tnum"
                  style={{
                    fontSize: 10,
                    fontWeight: isSel || isToday ? 700 : 500,
                    color: isSel ? '#FFFFFF' : isToday ? '#5AC8FA' : 'rgba(238,245,255,0.78)',
                  }}
                >
                  {cell.dayNum}
                </span>
              </button>
            );
          })}
        </div>
      </div>
    </>
  );
};

// ============================================================================
// 2. SUN DETAIL SHEET (Interactive 97-Sample Sinusoidal Solar Horizon!)
// ============================================================================
export const SunDetailSheetContent: React.FC<{
  bundle: WeatherBundle;
  selectedDayIndex: number;
  metricSwitcher: React.ReactNode;
}> = ({ bundle, selectedDayIndex, metricSwitcher }) => {
  const tz = bundle.city.timezone;
  const selectedDay = bundle.daily[selectedDayIndex];
  const dayIso = selectedDay?.dateIso ?? localDateIsoInZone(bundle.fetchedAtEpochSeconds, tz);

  // Compute dayStart in UTC offset approximate from daily sunrise/sunset
  const dayNoon = noonEpochForIso(dayIso);
  const twilight = useMemo(() => {
    if (selectedDayIndex === 0 && bundle.solarTwilight) return bundle.solarTwilight;
    return computeSolarTwilight(bundle.city.latitude, bundle.city.longitude, dayNoon, 3600);
  }, [selectedDayIndex, bundle.solarTwilight, bundle.city.latitude, bundle.city.longitude, dayNoon]);

  const samples = useMemo(() => {
    const start = dayNoon - 43200;
    return Array.from({ length: 97 }, (_, idx) => {
      const ep = start + idx * 900;
      return {
        epochSeconds: ep,
        altitudeDeg: computeSolarAltitudeDeg(ep, bundle.city.latitude, bundle.city.longitude),
      };
    });
  }, [dayNoon, bundle.city.latitude, bundle.city.longitude]);

  const nowIdx = useMemo(() => {
    if (selectedDayIndex !== 0) return -1;
    const best = samples.reduce((b, s, i) =>
      Math.abs(s.epochSeconds - bundle.fetchedAtEpochSeconds) < Math.abs(samples[b].epochSeconds - bundle.fetchedAtEpochSeconds)
        ? i
        : b,
    0);
    return best;
  }, [selectedDayIndex, samples, bundle.fetchedAtEpochSeconds]);

  const [scrubIdx, setScrubIdx] = useState(nowIdx >= 0 ? nowIdx : 48);
  const svgRef = useRef<SVGSVGElement | null>(null);
  const draggingRef = useRef(false);

  const safeIdx = Math.max(0, Math.min(samples.length - 1, scrubIdx));
  const active = samples[safeIdx];
  const phaseStatus =
    active.altitudeDeg >= 0 ? 'Llum diürna' : active.altitudeDeg >= -6 ? 'Crepuscle civil' : 'Nit astronòmica';
  const phaseColor =
    active.altitudeDeg >= 0 ? '#FFD60A' : active.altitudeDeg >= -6 ? '#A78BFA' : '#5AC8FA';

  const now = bundle.fetchedAtEpochSeconds;
  const nextLabel =
    selectedDayIndex === 0 && now < twilight.sunriseEpochSeconds
      ? 'Sortida del sol'
      : selectedDayIndex === 0 && now < twilight.sunsetEpochSeconds
        ? 'Posta del sol'
        : 'Sortida del sol';
  const nextTime = formatTimeInZone(
    nextLabel === 'Posta del sol' ? twilight.sunsetEpochSeconds : twilight.sunriseEpochSeconds,
    tz,
  );

  const minAlt = Math.min(-30, Math.min(...samples.map((s) => s.altitudeDeg)) - 6);
  const maxAlt = Math.max(30, Math.max(...samples.map((s) => s.altitudeDeg)) + 10);
  const span = Math.max(20, maxAlt - minAlt);

  const W = 520;
  const H = 220;
  const padX = 14;
  const topP = 26;
  const botP = 24;
  const pW = W - padX * 2;
  const pH = H - topP - botP;
  const xFor = (i: number) => padX + (i / (samples.length - 1)) * pW;
  const yFor = (alt: number) => topP + pH * (1 - Math.max(0, Math.min(1, (alt - minAlt) / span)));
  const horizonY = yFor(0);
  const twilightY = yFor(-6);

  const curveD = samples
    .map((s, i) => `${i === 0 ? 'M' : 'L'} ${xFor(i).toFixed(1)} ${yFor(s.altitudeDeg).toFixed(1)}`)
    .join(' ');
  const fillAboveD = `${curveD} L ${xFor(samples.length - 1).toFixed(1)} ${horizonY.toFixed(1)} L ${xFor(0).toFixed(1)} ${horizonY.toFixed(1)} Z`;

  const handleScrub = (e: React.PointerEvent<SVGSVGElement>) => {
    const svg = svgRef.current;
    if (!svg) return;
    const rect = svg.getBoundingClientRect();
    const xSvg = ((e.clientX - rect.left) / rect.width) * W;
    const frac = Math.max(0, Math.min(1, (xSvg - padX) / pW));
    setScrubIdx(Math.round(frac * (samples.length - 1)));
  };

  const sx = xFor(safeIdx);
  const sy = yFor(active.altitudeDeg);
  const pillText = `${formatTimeInZone(active.epochSeconds, tz)} · ${formatDecimal1(active.altitudeDeg)}°`;
  const pillW = Math.max(72, pillText.length * 6.5 + 14);
  const pillX = Math.max(padX, Math.min(padX + pW - pillW, sx - pillW / 2));

  return (
    <>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
        <div>
          <div className="tnum" style={{ fontSize: 12, fontWeight: 600, color: phaseColor }}>
            {selectedDayIndex === 0 && safeIdx === nowIdx ? 'Ara · ' : ''}
            {formatTimeInZone(active.epochSeconds, tz)} · {phaseStatus}
          </div>
          <div style={{ display: 'flex', alignItems: 'baseline', gap: 10, marginTop: 2 }}>
            <span className="tnum" style={{ fontSize: 38, fontWeight: 500 }}>{nextTime}</span>
            <div>
              <div style={{ fontSize: 13, fontWeight: 600, color: 'rgba(238,245,255,0.85)' }}>{nextLabel}</div>
              <div className="tnum" style={{ fontSize: 12, color: 'rgba(255,255,255,0.6)' }}>
                Llum diürna: {Math.floor(twilight.daylightDurationMinutes / 60)} h {twilight.daylightDurationMinutes % 60} min
              </div>
            </div>
          </div>
        </div>
        {metricSwitcher}
      </div>

      {/* Interactive Sinusoidal Solar Horizon Canvas */}
      <div>
        <div style={sectionCardStyle}>
          <svg
            ref={svgRef}
            viewBox={`0 0 ${W} ${H}`}
            style={{ width: '100%', height: 215, touchAction: 'none', cursor: 'crosshair', display: 'block' }}
            onPointerDown={(e) => {
              draggingRef.current = true;
              (e.target as Element).setPointerCapture(e.pointerId);
              handleScrub(e);
            }}
            onPointerMove={(e) => {
              if (draggingRef.current) handleScrub(e);
            }}
            onPointerUp={() => {
              draggingRef.current = false;
            }}
          >
            <defs>
              <clipPath id="sun_above">
                <rect x={padX} y={topP} width={pW} height={Math.max(0, horizonY - topP)} />
              </clipPath>
              <clipPath id="sun_below">
                <rect x={padX} y={horizonY} width={pW} height={Math.max(0, topP + pH - horizonY)} />
              </clipPath>
            </defs>

            {/* Atmospheric bands: Daylight / Civil Twilight / Night */}
            <rect x={padX} y={topP} width={pW} height={Math.max(0, horizonY - topP)} fill="rgba(255,214,10,0.14)" />
            <rect x={padX} y={horizonY} width={pW} height={Math.max(0, twilightY - horizonY)} fill="rgba(94,92,230,0.22)" />
            <rect x={padX} y={twilightY} width={pW} height={Math.max(0, topP + pH - twilightY)} fill="rgba(10,17,38,0.55)" />

            {/* Vertical guides */}
            {([0, 24, 48, 72, 96] as const).map((i, k) => (
              <g key={i}>
                <line x1={xFor(i)} y1={topP} x2={xFor(i)} y2={topP + pH} stroke="rgba(255,255,255,0.12)" strokeDasharray="4 4" />
                <text x={xFor(i)} y={topP + pH + 15} textAnchor="middle" fontSize="10" fill="rgba(255,255,255,0.55)">
                  {['00h', '06h', '12h', '18h', '24h'][k]}
                </text>
              </g>
            ))}

            {/* Horizon line */}
            <line x1={padX} y1={horizonY} x2={padX + pW} y2={horizonY} stroke="rgba(255,255,255,0.52)" strokeWidth="1.2" />
            <text x={padX + 4} y={horizonY - 4} fontSize="9.5" fill="rgba(255,255,255,0.72)">Horitzó</text>

            {/* Golden curve above horizon */}
            <g clipPath="url(#sun_above)">
              <path d={fillAboveD} fill="rgba(255,214,10,0.28)" />
              <path d={curveD} fill="none" stroke="#FFD60A" strokeWidth="3" strokeLinecap="round" />
            </g>

            {/* Violet curve below horizon */}
            <g clipPath="url(#sun_below)">
              <path d={curveD} fill="none" stroke="rgba(124,140,224,0.7)" strokeWidth="2.2" strokeLinecap="round" />
            </g>

            {/* Scrub cursor + floating time/alt pill + sun orb */}
            <line x1={sx} y1={topP} x2={sx} y2={topP + pH} stroke="rgba(255,255,255,0.78)" strokeWidth="1.3" />
            <rect x={pillX} y={3} width={pillW} height={18} rx={9} fill="rgba(255,255,255,0.94)" />
            <text x={pillX + pillW / 2} y={15} textAnchor="middle" fontSize="10" fontWeight="600" fill="#0E1420">
              {pillText}
            </text>
            <circle cx={sx} cy={sy} r="13" fill={phaseColor} fillOpacity="0.35" />
            <circle cx={sx} cy={sy} r="5.5" fill="#FFFFFF" />
            <circle cx={sx} cy={sy} r="3.4" fill={phaseColor} />
          </svg>
        </div>
        <div style={{ fontSize: 11, color: 'rgba(255,255,255,0.48)', marginTop: 6, paddingLeft: 4 }}>
          Arrossega per seguir l&apos;altura del sol al llarg del dia
        </div>
      </div>

      {/* Fites solars */}
      <div style={sectionCardStyle}>
        <div style={{ fontSize: 15, fontWeight: 600 }}>Fites solars</div>
        <RowKV
          label="Primera llum (alba civil)"
          value={twilight.firstLightEpochSeconds ? formatTimeInZone(twilight.firstLightEpochSeconds, tz) : '–'}
          valueColor="#A78BFA"
        />
        <GlassDivider />
        <RowKV label="Sortida del sol" value={formatTimeInZone(twilight.sunriseEpochSeconds, tz)} valueColor="#FFD60A" />
        <GlassDivider />
        <RowKV label="Migdia solar" value={formatTimeInZone(twilight.solarNoonEpochSeconds, tz)} />
        <GlassDivider />
        <RowKV label="Posta del sol" value={formatTimeInZone(twilight.sunsetEpochSeconds, tz)} valueColor="#FF9F0A" />
        <GlassDivider />
        <RowKV
          label="Última llum (crepuscle civil)"
          value={twilight.lastLightEpochSeconds ? formatTimeInZone(twilight.lastLightEpochSeconds, tz) : '–'}
          valueColor="#A78BFA"
        />
        <GlassDivider />
        <RowKV
          label="Total de llum diürna"
          value={`${Math.floor(twilight.daylightDurationMinutes / 60)} h ${twilight.daylightDurationMinutes % 60} min`}
        />
        {twilight.daylightDeltaSecondsFromYesterday !== null && (
          <>
            <GlassDivider />
            <RowKV
              label="Variació diària"
              value={`${twilight.daylightDeltaSecondsFromYesterday >= 0 ? '+' : ''}${Math.round(twilight.daylightDeltaSecondsFromYesterday / 60)} min respecte ahir`}
              valueColor={twilight.daylightDeltaSecondsFromYesterday >= 0 ? '#FFD60A' : '#5AC8FA'}
            />
          </>
        )}
      </div>

      <div style={sectionCardStyle}>
        <div style={{ fontSize: 15, fontWeight: 600 }}>Sobre el crepuscle civil</div>
        <div style={{ fontSize: 13, lineHeight: '19px', color: 'rgba(238,245,255,0.78)' }}>
          La primera llum i l&apos;última llum corresponen al crepuscle civil, quan el sol es troba 6° per sota de l&apos;horitzó. En aquest interval hi ha prou claror natural per a la majoria d&apos;activitats exteriors sense il·luminació artificial.
        </div>
      </div>
    </>
  );
};

// ============================================================================
// 3. AVERAGES (MITJANES) DETAIL SHEET (Interactive 12-Month Capsules + Precip!)
// ============================================================================
export const AveragesDetailSheetContent: React.FC<{
  bundle: WeatherBundle;
  metricSwitcher: React.ReactNode;
}> = ({ bundle, metricSwitcher }) => {
  const climate = bundle.climateAverages;
  const [selectedMonthIdx, setSelectedMonthIdx] = useState(() =>
    Math.max(0, Math.min(11, (climate?.currentMonthIndex ?? 1) - 1)),
  );

  if (!climate) {
    return (
      <>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span style={{ fontSize: 22, fontWeight: 600 }}>Mitjanes climàtiques</span>
          {metricSwitcher}
        </div>
        <div style={sectionCardStyle}>
          <div style={{ fontSize: 14, color: 'rgba(238,245,255,0.78)', lineHeight: '20px' }}>
            Les mitjanes climàtiques històriques s&apos;estan carregant per a {bundle.city.name}.
          </div>
        </div>
      </>
    );
  }

  const today = bundle.daily[0];
  const todayMax = today?.tempMax ?? bundle.current.temperature;
  const todayMin = today?.tempMin ?? bundle.current.temperature;
  const deltaR = Math.round(climate.todayTempDeltaFromNormal);
  const deltaStr = deltaR > 0 ? `+${deltaR}°` : deltaR < 0 ? `−${Math.abs(deltaR)}°` : '0°';
  const deltaColor = deltaR >= 2 ? '#FF9F0A' : deltaR <= -2 ? '#5AC8FA' : '#FFFFFF';
  const deltaSub =
    deltaR > 0
      ? 'Per sobre de la mitjana climàtica'
      : deltaR < 0
        ? 'Per sota de la mitjana climàtica'
        : 'Dins de la mitjana climàtica';

  const gMin = Math.min(todayMin, climate.todayNormalLow) - 1.5;
  const gMax = Math.max(todayMax, climate.todayNormalHigh) + 1.5;
  const gSpan = Math.max(4, gMax - gMin);

  const months = [...climate.monthlyNormals].sort((a, b) => a.month - b.month);
  const focused = months[selectedMonthIdx] ?? months[0];
  const mMinT = Math.floor(Math.min(...months.map((m) => m.avgLow)) - 3);
  const mMaxT = Math.ceil(Math.max(...months.map((m) => m.avgHigh)) + 3);
  const mSpan = Math.max(10, mMaxT - mMinT);

  const maxMonthlyPrecip = Math.max(20, ...months.map((m) => m.avgPrecipMm));
  const annualPrecip = Math.round(months.reduce((s, m) => s + m.avgPrecipMm, 0));
  const curMonthName = MONTHS_FULL_CA[climate.currentMonthIndex - 1] ?? 'Aquest mes';
  const mtdRatio =
    climate.currentMonthObservedPrecipMm !== null && climate.currentMonthNormalPrecipMm > 0.1
      ? Math.min(1, climate.currentMonthObservedPrecipMm / climate.currentMonthNormalPrecipMm)
      : 0;

  return (
    <>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
        <div>
          <div className="tnum" style={{ fontSize: 42, fontWeight: 600, color: deltaColor, lineHeight: 1.05 }}>
            {deltaStr}
          </div>
          <div style={{ fontSize: 16, fontWeight: 600, marginTop: 4 }}>{deltaSub}</div>
          <div style={{ fontSize: 12, color: 'rgba(238,245,255,0.68)', marginTop: 2 }}>
            Referència històrica {climate.baselineLabel} per a aquesta data.
          </div>
        </div>
        {metricSwitcher}
      </div>

      {/* Avui vs Mitjana Thermal Comparison Bars */}
      <div style={sectionCardStyle}>
        <div style={{ fontSize: 15, fontWeight: 600 }}>Avui vs. Mitjana ({climate.baselineLabel})</div>
        <ThermalBarRow label="Avui" min={todayMin} max={todayMax} gMin={gMin} gSpan={gSpan} emphasized />
        <ThermalBarRow label="Mitjana" min={climate.todayNormalLow} max={climate.todayNormalHigh} gMin={gMin} gSpan={gSpan} emphasized={false} />
        <GlassDivider />
        <RowKV label="Avui (previsió)" value={`Màx. ${Math.round(todayMax)}°  Mín. ${Math.round(todayMin)}°`} />
        <RowKV label="Mitjana històrica" value={`Màx. ${Math.round(climate.todayNormalHigh)}°  Mín. ${Math.round(climate.todayNormalLow)}°`} valueColor="rgba(238,245,255,0.72)" />
      </div>

      {/* Interactive 12-Month Temperature Capsule Chart */}
      <div style={sectionCardStyle}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span style={{ fontSize: 15, fontWeight: 600 }}>Temperatures mitjanes mensuals</span>
          {focused && (
            <span className="tnum" style={{ fontSize: 12, fontWeight: 600, color: '#5AC8FA' }}>
              {MONTHS_SHORT_CA[focused.month - 1]} M:{Math.round(focused.avgHigh)}° m:{Math.round(focused.avgLow)}°
            </span>
          )}
        </div>

        <svg viewBox="0 0 500 185" style={{ width: '100%', height: 185, display: 'block' }}>
          {[0, 0.33, 0.66, 1].map((f, i) => {
            const y = 12 + 144 * f;
            const v = mMaxT - mSpan * f;
            return (
              <g key={i}>
                <line x1="8" y1={y} x2="462" y2={y} stroke="rgba(255,255,255,0.1)" />
                <text x="468" y={y + 3.5} fontSize="10" fill="rgba(255,255,255,0.54)">{Math.round(v)}°</text>
              </g>
            );
          })}

          {months.map((m, idx) => {
            const colW = 454 / 12;
            const cx = 8 + colW * (idx + 0.5);
            const yTop = 12 + 144 * (1 - (m.avgHigh - mMinT) / mSpan);
            const yBot = 12 + 144 * (1 - (m.avgLow - mMinT) / mSpan);
            const h = Math.max(12, yBot - yTop);
            const isSel = idx === selectedMonthIdx;
            const isCur = m.month === climate.currentMonthIndex;
            const gradId = `mcap_${idx}`;
            return (
              <g key={m.month} onClick={() => setSelectedMonthIdx(idx)} style={{ cursor: 'pointer' }}>
                <defs>
                  <linearGradient id={gradId} x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stopColor={tempToThermalColor(m.avgHigh)} />
                    <stop offset="100%" stopColor={tempToThermalColor(m.avgLow)} />
                  </linearGradient>
                </defs>
                <rect x={cx - 14} y={10} width={28} height={166} fill="transparent" />
                <rect
                  x={cx - 6.5}
                  y={yTop}
                  width={13}
                  height={h}
                  rx={6.5}
                  fill={`url(#${gradId})`}
                  fillOpacity={isSel ? 1 : isCur ? 0.9 : 0.56}
                  stroke={isSel ? '#FFFFFF' : isCur ? '#5AC8FA' : 'none'}
                  strokeWidth={isSel ? 1.6 : 1}
                />
                <text
                  x={cx}
                  y={174}
                  textAnchor="middle"
                  fontSize="10.5"
                  fontWeight={isSel || isCur ? 700 : 500}
                  fill={isSel ? '#FFFFFF' : isCur ? '#5AC8FA' : 'rgba(255,255,255,0.54)'}
                >
                  {MONTH_INITIALS_CA[m.month - 1]}
                </text>
              </g>
            );
          })}
        </svg>
        <div style={{ fontSize: 11, color: 'rgba(255,255,255,0.48)' }}>
          Toca qualsevol mes per consultar la mitjana històrica
        </div>
      </div>

      {/* Monthly Precipitation Card */}
      <div style={sectionCardStyle}>
        <div style={{ fontSize: 15, fontWeight: 600 }}>Precipitació mensual</div>
        <RowKV
          label={`${curMonthName} (acumulat fins avui)`}
          value={climate.currentMonthObservedPrecipMm !== null ? formatPrecipMm(climate.currentMonthObservedPrecipMm) : '–'}
          valueColor="#5AC8FA"
        />
        <RowKV
          label={`Mitjana històrica de ${curMonthName.toLowerCase()}`}
          value={formatPrecipMm(climate.currentMonthNormalPrecipMm)}
          valueColor="rgba(238,245,255,0.72)"
        />
        <div style={{ width: '100%', height: 8, borderRadius: 999, background: 'rgba(255,255,255,0.12)', overflow: 'hidden' }}>
          <div style={{ width: `${mtdRatio * 100}%`, height: '100%', borderRadius: 999, background: 'linear-gradient(90deg, #5AC8FA, #0A84FF)' }} />
        </div>
        <GlassDivider />
        <svg viewBox="0 0 500 130" style={{ width: '100%', height: 130, display: 'block' }}>
          {[0, 0.5, 1].map((f, i) => {
            const y = 10 + 96 * f;
            const v = maxMonthlyPrecip * (1 - f);
            return (
              <g key={i}>
                <line x1="8" y1={y} x2="462" y2={y} stroke="rgba(255,255,255,0.1)" />
                <text x="468" y={y + 3.5} fontSize="10" fill="rgba(255,255,255,0.54)">{Math.round(v)}</text>
              </g>
            );
          })}
          {months.map((m, idx) => {
            const colW = 454 / 12;
            const cx = 8 + colW * (idx + 0.5);
            const h = Math.max(3, (m.avgPrecipMm / maxMonthlyPrecip) * 96);
            const isCur = m.month === climate.currentMonthIndex;
            return (
              <g key={m.month}>
                <rect x={cx - 7} y={106 - h} width={14} height={h} rx={3} fill={isCur ? '#5AC8FA' : 'rgba(10,132,255,0.48)'} />
                <text x={cx} y={122} textAnchor="middle" fontSize="10" fontWeight={isCur ? 700 : 500} fill={isCur ? '#5AC8FA' : 'rgba(255,255,255,0.54)'}>
                  {MONTH_INITIALS_CA[m.month - 1]}
                </text>
              </g>
            );
          })}
        </svg>
        <RowKV label="Mitjana anual" value={`${annualPrecip.toLocaleString('ca-ES')} mm/any`} valueColor="rgba(238,245,255,0.72)" />
      </div>

      <div style={sectionCardStyle}>
        <div style={{ fontSize: 15, fontWeight: 600 }}>Sobre les mitjanes</div>
        <div style={{ fontSize: 13, lineHeight: '19px', color: 'rgba(238,245,255,0.78)' }}>
          Les normals climàtiques es calculen a partir de la sèrie històrica de 10 anys ({climate.baselineLabel}, reanàlisi ERA5) per a les coordenades exactes de {bundle.city.name}
          {bundle.locationElevationMeters !== null ? ` (${bundle.locationElevationMeters.toLocaleString('ca-ES')} m d'altitud)` : ''}, suavitzades amb una finestra mòbil de ±3 dies al voltant de la data actual.
        </div>
      </div>
    </>
  );
};

// Shared helper used by Temperature, FeelsLike, and Averages sheets
export const ThermalBarRow: React.FC<{
  label: string;
  min: number;
  max: number;
  gMin: number;
  gSpan: number;
  emphasized: boolean;
}> = ({ label, min, max, gMin, gSpan, emphasized }) => {
  const startPct = Math.max(0, Math.min(100, ((min - gMin) / gSpan) * 100));
  const endPct = Math.max(startPct + 4, Math.min(100, ((max - gMin) / gSpan) * 100));
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
      <span style={{ width: 66, fontSize: 13, fontWeight: emphasized ? 600 : 400, color: emphasized ? '#FFF' : 'rgba(238,245,255,0.72)' }}>
        {label}
      </span>
      <span className="tnum" style={{ width: 30, fontSize: 13, color: 'rgba(238,245,255,0.72)' }}>{Math.round(min)}°</span>
      <div style={{ flex: 1, height: 8, borderRadius: 999, background: 'rgba(255,255,255,0.10)', position: 'relative', overflow: 'hidden' }}>
        <div
          style={{
            position: 'absolute',
            left: `${startPct}%`,
            width: `${Math.max(4, endPct - startPct)}%`,
            top: 0,
            bottom: 0,
            borderRadius: 999,
            opacity: emphasized ? 1 : 0.5,
            background: `linear-gradient(90deg, ${tempToThermalColor(min)}, ${tempToThermalColor(max)})`,
          }}
        />
      </div>
      <span className="tnum" style={{ width: 30, textAlign: 'right', fontSize: 13, fontWeight: 600, color: emphasized ? '#FFF' : 'rgba(238,245,255,0.72)' }}>
        {Math.round(max)}°
      </span>
    </div>
  );
};

const RowKV: React.FC<{ label: string; value: string; valueColor?: string }> = ({ label, value, valueColor = '#FFFFFF' }) => (
  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 14, gap: 8 }}>
    <span style={{ color: 'rgba(238,245,255,0.78)' }}>{label}</span>
    <span className="tnum" style={{ fontWeight: 600, color: valueColor, textAlign: 'right' }}>{value}</span>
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

const miniIconBtn: React.CSSProperties = {
  width: 28,
  height: 28,
  borderRadius: '50%',
  border: 'none',
  background: 'rgba(255,255,255,0.09)',
  color: '#FFFFFF',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  cursor: 'pointer',
};
