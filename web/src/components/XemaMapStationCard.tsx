import React from 'react';
import {
  Droplets,
  Gauge,
  Snowflake,
  Sun,
  Thermometer,
  Wind,
  X,
} from 'lucide-react';
import type { WindUnit, XemaMapStation, XemaStationHistory } from '../domain/models';
import {
  compassDirection16,
  formatDecimal1,
  formatTimeInZone,
  formatWindWithUnit,
  tempToThermalColor,
} from '../domain/formatting';

export const XemaMapStationCard: React.FC<{
  entry: XemaMapStation;
  history: XemaStationHistory | null;
  isLoadingHistory: boolean;
  windUnit: WindUnit;
  onClose: () => void;
}> = ({ entry, history, isLoadingHistory, windUnit, onClose }) => {
  const { station: st, observation: obs } = entry;
  const ageMin = Math.max(0, Math.round((Date.now() / 1000 - obs.observationEpochSeconds) / 60));
  const obsTime = formatTimeInZone(obs.observationEpochSeconds, 'Europe/Madrid');
  const ageLabel = ageMin <= 1 ? `ara mateix · ${obsTime}` : `fa ${ageMin} min · ${obsTime}`;

  const metrics: Array<{
    label: string;
    value: string;
    sub?: string;
    icon: React.ReactNode;
  }> = [];

  if (obs.temperatureC !== null) {
    metrics.push({
      label: 'Temperatura',
      value: `${formatDecimal1(obs.temperatureC)}°`,
      sub:
        obs.tempMin30mC !== null && obs.tempMax30mC !== null
          ? `30 min: ${formatDecimal1(obs.tempMin30mC)}° / ${formatDecimal1(obs.tempMax30mC)}°`
          : undefined,
      icon: <Thermometer size={12} color={tempToThermalColor(obs.temperatureC)} />,
    });
  }
  if (obs.humidityPercent !== null) {
    metrics.push({
      label: 'Humitat',
      value: `${obs.humidityPercent}%`,
      icon: <Droplets size={12} color="#38BDF8" />,
    });
  }
  if (obs.precipitationMm !== null) {
    metrics.push({
      label: 'Precipitació (30 min)',
      value: `${formatDecimal1(obs.precipitationMm)} mm`,
      sub:
        obs.precipMax1MinMm !== null && obs.precipMax1MinMm > 0
          ? `Màx. 1 min: ${formatDecimal1(obs.precipMax1MinMm)} mm`
          : undefined,
      icon: <Droplets size={12} color={obs.precipitationMm > 0 ? '#5AC8FA' : 'rgba(255,255,255,0.62)'} />,
    });
  }
  if (obs.windSpeedKmh !== null) {
    const dir = obs.windDirectionDeg !== null ? ` ${compassDirection16(obs.windDirectionDeg)}` : '';
    metrics.push({
      label: 'Vent mitjà',
      value: `${formatWindWithUnit(obs.windSpeedKmh, windUnit)}${dir}`,
      sub: obs.windMastMeters !== null ? `Torre a ${obs.windMastMeters} m` : undefined,
      icon: <Wind size={12} color="#34D399" />,
    });
  }
  if (obs.windGustsKmh !== null) {
    metrics.push({
      label: 'Ratxa màxima',
      value: formatWindWithUnit(obs.windGustsKmh, windUnit),
      icon: <Wind size={12} color="#FBBF24" />,
    });
  }
  if (obs.seaLevelPressureQnhHpa !== null) {
    metrics.push({
      label: 'Pressió (QNH)',
      value: `${formatDecimal1(obs.seaLevelPressureQnhHpa)} hPa`,
      sub:
        obs.stationPressureQfeHpa !== null
          ? `Estació (QFE): ${formatDecimal1(obs.stationPressureQfeHpa)} hPa`
          : undefined,
      icon: <Gauge size={12} color="#A78BFA" />,
    });
  }
  if (obs.snowDepthCm !== null) {
    metrics.push({
      label: 'Gruix de neu',
      value: `${Math.round(obs.snowDepthCm)} cm`,
      icon: <Snowflake size={12} color="#BAE6FD" />,
    });
  }
  if (obs.solarIrradianceWm2 !== null) {
    metrics.push({
      label: 'Irradiància',
      value: `${Math.round(obs.solarIrradianceWm2)} W/m²`,
      icon: <Sun size={12} color="#FFD60A" />,
    });
  }

  return (
    <div
      onClick={(e) => e.stopPropagation()}
      style={{
        position: 'absolute',
        left: 12,
        right: 12,
        bottom: 12,
        maxWidth: 460,
        margin: '0 auto',
        background: 'rgba(13, 22, 39, 0.94)',
        backdropFilter: 'blur(20px)',
        WebkitBackdropFilter: 'blur(20px)',
        border: '0.5px solid rgba(255,255,255,0.18)',
        borderRadius: 20,
        padding: '13px 14px',
        boxShadow: '0 20px 50px rgba(0,0,0,0.6)',
        display: 'flex',
        flexDirection: 'column',
        gap: 10,
        zIndex: 25,
      }}
    >
      {/* Header */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
        <div style={{ minWidth: 0 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
            <span
              style={{
                fontSize: 15.5,
                fontWeight: 600,
                color: '#FFFFFF',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                whiteSpace: 'nowrap',
              }}
            >
              {st.name}
            </span>
            <span
              className="tnum"
              style={{
                fontSize: 10.5,
                fontWeight: 700,
                padding: '2px 6px',
                borderRadius: 6,
                background: 'rgba(90,200,250,0.18)',
                color: '#5AC8FA',
                flexShrink: 0,
              }}
            >
              {st.code}
            </span>
          </div>
          <div className="tnum" style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.62)', marginTop: 2 }}>
            {st.municipality} · {Math.round(st.altitudeMeters)} m · {ageLabel}
          </div>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Tanca"
          style={{
            width: 28,
            height: 28,
            borderRadius: '50%',
            border: 'none',
            background: 'rgba(255,255,255,0.12)',
            color: '#FFFFFF',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            cursor: 'pointer',
            flexShrink: 0,
          }}
        >
          <X size={15} />
        </button>
      </div>

      {/* Dynamic 2-column sensor grid */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 6 }}>
        {metrics.map((m) => (
          <div
            key={m.label}
            style={{
              background: 'rgba(255,255,255,0.055)',
              border: '0.5px solid rgba(255,255,255,0.09)',
              borderRadius: 11,
              padding: '6px 9px',
              minWidth: 0,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 10.5, color: 'rgba(255,255,255,0.58)' }}>
              {m.icon}
              <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{m.label}</span>
            </div>
            <div className="tnum" style={{ fontSize: 13.5, fontWeight: 600, color: '#FFFFFF', marginTop: 1 }}>
              {m.value}
            </div>
            {m.sub && (
              <div className="tnum" style={{ fontSize: 9.5, color: 'rgba(255,255,255,0.48)', marginTop: 1 }}>
                {m.sub}
              </div>
            )}
          </div>
        ))}
      </div>

      {/* 24h Sparkline */}
      <div
        style={{
          background: 'rgba(255,255,255,0.045)',
          border: '0.5px solid rgba(255,255,255,0.10)',
          borderRadius: 12,
          padding: '8px 10px',
        }}
      >
        {isLoadingHistory && !history ? (
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 11.5, color: 'rgba(255,255,255,0.68)' }}>
            <div className="spinner" style={{ width: 12, height: 12, borderWidth: 2 }} />
            Carregant últimes 24 h…
          </div>
        ) : history && history.points.length >= 2 ? (
          <>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 4 }}>
              <span style={{ fontSize: 10, fontWeight: 700, letterSpacing: '0.05em', color: 'rgba(255,255,255,0.55)' }}>
                ÚLTIMES 24 H
              </span>
              <span className="tnum" style={{ fontSize: 10.5, fontWeight: 600, color: 'rgba(255,255,255,0.84)' }}>
                {[
                  history.tempMinC !== null && history.tempMaxC !== null
                    ? `${formatDecimal1(history.tempMinC)}° / ${formatDecimal1(history.tempMaxC)}°`
                    : null,
                  history.totalPrecipMm > 0 ? `${formatDecimal1(history.totalPrecipMm)} mm` : null,
                ]
                  .filter(Boolean)
                  .join(' · ')}
              </span>
            </div>
            <HistorySparklineSvg history={history} />
          </>
        ) : (
          <div style={{ fontSize: 11, color: 'rgba(255,255,255,0.5)' }}>
            Històric 24 h no disponible ara mateix.
          </div>
        )}
      </div>
    </div>
  );
};

const HistorySparklineSvg: React.FC<{ history: XemaStationHistory }> = ({ history }) => {
  const w = 360;
  const h = 44;
  const pts = history.points;
  const maxP = Math.max(1, ...pts.map((p) => p.precipitationMm ?? 0));
  const barW = Math.max(2, (w / pts.length) * 0.65);

  const temps = pts.map((p) => p.temperatureC).filter((t): t is number => t !== null);
  const minT = temps.length ? Math.min(...temps) : 0;
  const maxT = temps.length ? Math.max(...temps) : 1;
  const spanT = Math.max(1, maxT - minT);

  const linePoints = pts
    .map((p, idx) => {
      if (p.temperatureC === null) return null;
      const x = (idx / Math.max(1, pts.length - 1)) * w;
      const y = h * 0.14 + ((maxT - p.temperatureC) / spanT) * (h * 0.68);
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .filter((v): v is string => v !== null)
    .join(' ');

  return (
    <svg viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="none" style={{ width: '100%', height: 42, display: 'block' }}>
      {pts.map((p, idx) => {
        const mm = p.precipitationMm ?? 0;
        if (mm <= 0) return null;
        const x = (idx / Math.max(1, pts.length - 1)) * w;
        const bh = Math.max(3, (mm / maxP) * (h * 0.72));
        return (
          <rect
            key={p.epochSeconds}
            x={x - barW / 2}
            y={h - bh}
            width={barW}
            height={bh}
            rx={1.5}
            fill="rgba(56,182,255,0.68)"
          />
        );
      })}
      {linePoints && (
        <polyline
          points={linePoints}
          fill="none"
          stroke="#FF9F0A"
          strokeWidth={2}
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      )}
    </svg>
  );
};
