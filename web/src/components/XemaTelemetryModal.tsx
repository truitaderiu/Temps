import React, { useEffect, useMemo } from 'react';
import { Mountain, Radio, X } from 'lucide-react';
import type { WeatherBundle, WindUnit } from '../domain/models';
import {
  confidenceColor,
  confidenceLabel,
  convertWindFromKmh,
  formatDecimal1,
  formatTimeInZone,
  formatWindWithUnit,
  compassDirection16,
  windUnitLabel,
} from '../domain/formatting';
import { GlassDivider, StatusDot } from './GlassCard';

export const XemaTelemetryModal: React.FC<{
  bundle: WeatherBundle;
  windUnit: WindUnit;
  onClose: () => void;
}> = ({ bundle, windUnit, onClose }) => {
  const xema = bundle.xemaTelemetry;
  const tz = bundle.city.timezone;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const nowSec = Math.floor(Date.now() / 1000);
  const obsAgeMinutes = xema
    ? Math.max(0, Math.round((nowSec - xema.observationEpochSeconds) / 60))
    : null;

  const { hasArome, hasEcmwf, hasIcon, maxTempSpread, maxPrecipSpread, currentModelWind } = useMemo(() => {
    const upcoming = bundle.hourly.filter((h) => !h.isPastHour).slice(0, 24);
    const pool = upcoming.length > 0 ? upcoming : bundle.hourly.slice(0, 24);
    let arome = false;
    let ecmwf = false;
    let icon = false;
    let tSpread = 0;
    let pSpread = 0;

    for (const h of pool) {
      if (h.modelBreakdown.aromeTemp !== null) arome = true;
      if (h.modelBreakdown.ecmwfTemp !== null) ecmwf = true;
      if (h.modelBreakdown.iconTemp !== null) icon = true;
      const ts = Math.max(0, h.modelBreakdown.tempMaxSpread - h.modelBreakdown.tempMinSpread);
      const ps = Math.max(0, h.modelBreakdown.precipMaxSpread - h.modelBreakdown.precipMinSpread);
      if (ts > tSpread) tSpread = ts;
      if (ps > pSpread) pSpread = ps;
    }

    const curHour = bundle.hourly.find((h) => h.isCurrentHour) ?? upcoming[0] ?? null;

    return {
      hasArome: arome,
      hasEcmwf: ecmwf,
      hasIcon: icon,
      maxTempSpread: tSpread,
      maxPrecipSpread: pSpread,
      currentModelWind: curHour?.windSpeedKmh ?? null,
    };
  }, [bundle.hourly]);

  const elevationSuffix =
    bundle.locationElevationMeters !== null ? ` · ${Math.round(bundle.locationElevationMeters)} m` : '';

  const statusBanner = useMemo(() => {
    if (!xema) return null;
    if (xema.isActiveOverride) {
      return {
        color: '#34C759',
        bg: 'rgba(52,199,89,0.14)',
        border: 'rgba(52,199,89,0.34)',
        title: 'Correcció XEMA activa',
        body: "Les dades actuals mostren la lectura real d'aquesta estació.",
      };
    }
    if (xema.overrideBlockedReason === 'ALTITUDE_MISMATCH') {
      return {
        color: '#FF9F0A',
        bg: 'rgba(255,159,10,0.14)',
        border: 'rgba(255,159,10,0.34)',
        title: 'Només informatiu · Diferència de cota',
        body: "Diferència d'altitud superior a 300 m respecte a la teva ubicació. S'usa el model fusionat.",
      };
    }
    if (xema.overrideBlockedReason === 'STALE_READING') {
      return {
        color: '#FF9F0A',
        bg: 'rgba(255,159,10,0.14)',
        border: 'rgba(255,159,10,0.34)',
        title: 'Només informatiu · Lectura antiga',
        body: "L'última observació de l'estació té més de 90 minuts. S'usa el model fusionat.",
      };
    }
    if (xema.overrideBlockedReason === 'DISABLED_BY_USER') {
      return {
        color: 'rgba(238,245,255,0.78)',
        bg: 'rgba(255,255,255,0.07)',
        border: 'rgba(255,255,255,0.16)',
        title: 'Correcció XEMA desactivada',
        body: 'Pots activar la correcció en temps real al menú de configuració.',
      };
    }
    return {
      color: 'rgba(238,245,255,0.78)',
      bg: 'rgba(255,255,255,0.07)',
      border: 'rgba(255,255,255,0.16)',
      title: 'Només informatiu',
      body: "Referència d'estació XEMA propera.",
    };
  }, [xema]);

  const roundTo = (val: number, decimals: number): number =>
    decimals === 0 ? Math.round(val) : Math.round(val * 10) / 10;

  const formatSignedDelta = (val: number | null, suffix: string, decimals = 1): string => {
    if (val === null || !Number.isFinite(val)) return '–';
    const rounded = roundTo(val, decimals);
    const normalized = Object.is(rounded, -0) ? 0 : rounded;
    const sign = normalized > 0 ? '+' : '';
    const formatted = decimals === 0 ? `${normalized}` : formatDecimal1(normalized);
    return `${sign}${formatted}${suffix}`;
  };

  const windDecimals = windUnit === 'MS' ? 1 : 0;

  const elevDiff = xema?.elevationDifferenceMeters ?? null;
  const elevMismatch = elevDiff !== null && Math.abs(elevDiff) > 300;
  const elevColor = elevMismatch ? '#FF9F0A' : '#34C759';

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-container" style={{ maxHeight: 'min(86dvh, 780px)' }} onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', justifyContent: 'center', padding: '10px 0 4px' }}>
          <div style={{ width: 38, height: 4, borderRadius: 999, background: 'rgba(255,255,255,0.28)' }} />
        </div>

        <div style={{ position: 'relative', padding: '4px 16px 12px', textAlign: 'center' }}>
          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 16, fontWeight: 600 }}>
            <Radio size={15} color="#34C759" />
            Telemetria XEMA i Models
          </div>
          <div className="tnum" style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.58)' }}>
            {bundle.city.name}
            {elevationSuffix}
          </div>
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

        <div style={{ padding: '0 16px' }}>
          <GlassDivider />
        </div>

        <div className="temps-scroll" style={{ flex: 1, padding: '14px 16px 28px', display: 'flex', flexDirection: 'column', gap: 14 }}>
          {xema ? (
            <div style={cardStyle}>
              {/* Station title + code badge */}
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
                  <span style={{ fontSize: 15.5, fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {xema.stationName}
                  </span>
                  <span
                    className="tnum"
                    style={{
                      fontSize: 11,
                      fontWeight: 700,
                      padding: '2px 7px',
                      borderRadius: 6,
                      background: 'rgba(90,200,250,0.16)',
                      color: '#5AC8FA',
                      flexShrink: 0,
                    }}
                  >
                    {xema.stationCode}
                  </span>
                </div>
                <span
                  className="tnum"
                  style={{
                    fontSize: 11,
                    fontWeight: 500,
                    padding: '3px 8px',
                    borderRadius: 999,
                    background: 'rgba(255,255,255,0.08)',
                    color: 'rgba(255,255,255,0.72)',
                    flexShrink: 0,
                  }}
                >
                  {obsAgeMinutes !== null && obsAgeMinutes <= 1
                    ? 'ara mateix'
                    : `fa ${obsAgeMinutes} min`}{' '}
                  · {formatTimeInZone(xema.observationEpochSeconds, tz)}
                </span>
              </div>

              <div className="tnum" style={{ fontSize: 12.5, color: 'rgba(255,255,255,0.68)' }}>
                {xema.municipality} · A {formatDecimal1(xema.distanceKm)} km · {Math.round(xema.altitudeMeters)} m d&apos;altitud
              </div>

              {/* 3D Altitude Comparison Banner */}
              {xema.locationElevationMeters !== null && elevDiff !== null && (
                <div
                  style={{
                    display: 'grid',
                    gridTemplateColumns: 'repeat(3, 1fr)',
                    gap: 8,
                    padding: '10px 12px',
                    borderRadius: 12,
                    background: elevMismatch ? 'rgba(255,159,10,0.10)' : 'rgba(52,199,89,0.09)',
                    border: `0.5px solid ${elevMismatch ? 'rgba(255,159,10,0.32)' : 'rgba(52,199,89,0.28)'}`,
                  }}
                >
                  <div>
                    <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.58)', display: 'flex', alignItems: 'center', gap: 4 }}>
                      <Mountain size={11} /> La teva cota
                    </div>
                    <div className="tnum" style={{ fontSize: 14, fontWeight: 600, marginTop: 2 }}>
                      {Math.round(xema.locationElevationMeters)} m
                    </div>
                  </div>
                  <div style={{ textAlign: 'center' }}>
                    <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.58)' }}>Estació XEMA</div>
                    <div className="tnum" style={{ fontSize: 14, fontWeight: 600, marginTop: 2 }}>
                      {Math.round(xema.altitudeMeters)} m
                    </div>
                  </div>
                  <div style={{ textAlign: 'right' }}>
                    <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.58)' }}>Diferència</div>
                    <div className="tnum" style={{ fontSize: 14, fontWeight: 700, color: elevColor, marginTop: 2 }}>
                      Δ {elevDiff > 0 ? '+' : ''}
                      {Math.round(elevDiff)} m
                    </div>
                  </div>
                </div>
              )}

              {/* 4-state Override Status Banner */}
              {statusBanner && (
                <div
                  style={{
                    padding: '10px 12px',
                    borderRadius: 12,
                    background: statusBanner.bg,
                    border: `0.5px solid ${statusBanner.border}`,
                  }}
                >
                  <div style={{ fontSize: 12.5, fontWeight: 600, color: statusBanner.color }}>
                    {statusBanner.title}
                  </div>
                  <div style={{ fontSize: 12, color: 'rgba(238,245,255,0.78)', lineHeight: '17px', marginTop: 2 }}>
                    {statusBanner.body}
                  </div>
                </div>
              )}

              <GlassDivider />

              {/* 4-column comparison table */}
              <div style={{ fontSize: 13, fontWeight: 600, marginTop: 2 }}>Observació real vs. Model</div>
              <div
                style={{
                  display: 'grid',
                  gridTemplateColumns: '1.15fr 1fr 0.9fr 0.75fr',
                  gap: 6,
                  fontSize: 11.5,
                  color: 'rgba(255,255,255,0.52)',
                }}
              >
                <span>Variable</span>
                <span style={{ textAlign: 'right' }}>XEMA</span>
                <span style={{ textAlign: 'right' }}>Model</span>
                <span style={{ textAlign: 'right' }}>Dif.</span>
              </div>

              {xema.xemaTemp !== null && (
                <CompRow
                  label="Temperatura"
                  xemaVal={`${formatDecimal1(xema.xemaTemp)}°`}
                  modelVal={xema.modelComparisonTemp !== null ? `${formatDecimal1(xema.modelComparisonTemp)}°` : '–'}
                  diffVal={
                    xema.modelComparisonTemp !== null
                      ? formatSignedDelta(xema.xemaTemp - xema.modelComparisonTemp, '°', 1)
                      : '–'
                  }
                />
              )}
              {xema.xemaHumidity !== null && (
                <CompRow
                  label="Humitat"
                  xemaVal={`${xema.xemaHumidity}%`}
                  modelVal={xema.modelComparisonHumidity !== null ? `${xema.modelComparisonHumidity}%` : '–'}
                  diffVal={
                    xema.modelComparisonHumidity !== null
                      ? formatSignedDelta(xema.xemaHumidity - xema.modelComparisonHumidity, '%', 0)
                      : '–'
                  }
                />
              )}
              {xema.xemaWindGustsKmh !== null && (
                <CompRow
                  label="Ratxes"
                  xemaVal={formatWindWithUnit(xema.xemaWindGustsKmh, windUnit)}
                  modelVal={
                    xema.modelComparisonGustsKmh !== null
                      ? formatWindWithUnit(xema.modelComparisonGustsKmh, windUnit)
                      : '–'
                  }
                  diffVal={
                    xema.modelComparisonGustsKmh !== null
                      ? formatSignedDelta(
                          roundTo(convertWindFromKmh(xema.xemaWindGustsKmh, windUnit), windDecimals) -
                            roundTo(convertWindFromKmh(xema.modelComparisonGustsKmh, windUnit), windDecimals),
                          ` ${windUnitLabel(windUnit)}`,
                          windDecimals,
                        )
                      : '–'
                  }
                />
              )}
              {xema.xemaWindSpeedKmh !== null && (
                <CompRow
                  label="Vent mitjà"
                  xemaVal={`${formatWindWithUnit(xema.xemaWindSpeedKmh, windUnit)}${
                    xema.xemaWindDirectionDeg !== null ? ` ${compassDirection16(xema.xemaWindDirectionDeg)}` : ''
                  }`}
                  modelVal={currentModelWind !== null ? formatWindWithUnit(currentModelWind, windUnit) : '–'}
                  diffVal={
                    currentModelWind !== null
                      ? formatSignedDelta(
                          roundTo(convertWindFromKmh(xema.xemaWindSpeedKmh, windUnit), windDecimals) -
                            roundTo(convertWindFromKmh(currentModelWind, windUnit), windDecimals),
                          ` ${windUnitLabel(windUnit)}`,
                          windDecimals,
                        )
                      : '–'
                  }
                />
              )}
            </div>
          ) : (
            <div style={cardStyle}>
              <div style={{ fontSize: 15, fontWeight: 600 }}>Cap estació XEMA propera</div>
              <div style={{ fontSize: 13, color: 'rgba(255,255,255,0.72)', lineHeight: '18px' }}>
                Aquesta ubicació queda fora del radi de 15 km de la xarxa XEMA del Meteocat. S&apos;aplica la fusió multimodel.
              </div>
            </div>
          )}

          {/* Multi-model consensus & dispersion card */}
          <div style={cardStyle}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
              <span style={{ fontSize: 15.5, fontWeight: 600 }}>Fusió multimodel</span>
              <span
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 5,
                  fontSize: 11,
                  fontWeight: 600,
                  padding: '3px 9px',
                  borderRadius: 999,
                  background: 'rgba(255,255,255,0.08)',
                  color: confidenceColor(bundle.confidence),
                }}
              >
                <StatusDot color={confidenceColor(bundle.confidence)} size={6} />
                {confidenceLabel(bundle.confidence)}
              </span>
            </div>

            <div>
              <div style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.55)' }}>Cadena de models activa</div>
              <div style={{ fontSize: 14, fontWeight: 600, color: '#5AC8FA', marginTop: 2 }}>
                {bundle.activeModelSummary}
              </div>
            </div>

            {/* Contributing model chips */}
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 7 }}>
              {hasArome && <ModelChip color="#5AC8FA" name="AROME HD" detail="1,5 km · 0–48 h" />}
              {hasEcmwf && <ModelChip color="#FFD60A" name="ECMWF IFS" detail="9 km · 48 h+" />}
              {hasIcon && <ModelChip color="#BF5AF2" name="ICON-EU" detail="7 km · consens" />}
            </div>

            {/* 24h dispersion box */}
            <div
              style={{
                padding: '10px 12px',
                borderRadius: 12,
                background: 'rgba(255,255,255,0.05)',
                border: '0.5px solid rgba(255,255,255,0.10)',
                display: 'flex',
                flexDirection: 'column',
                gap: 6,
              }}
            >
              <div style={{ fontSize: 10.5, fontWeight: 700, letterSpacing: '0.06em', color: 'rgba(255,255,255,0.56)' }}>
                DISPERSIÓ PRÒXIMES 24 H
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13 }}>
                <span style={{ color: 'rgba(238,245,255,0.78)' }}>Rang tèrmic màx.</span>
                <span className="tnum" style={{ fontWeight: 600 }}>
                  {formatDecimal1(maxTempSpread)}°
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13 }}>
                <span style={{ color: 'rgba(238,245,255,0.78)' }}>Rang de precipitació màx.</span>
                <span className="tnum" style={{ fontWeight: 600 }}>
                  {formatDecimal1(maxPrecipSpread)} mm
                </span>
              </div>
            </div>

            <div style={{ fontSize: 12, color: 'rgba(255,255,255,0.62)', lineHeight: '17px' }}>
              AROME HD (1,5 km) de 0 a 48 h · ECMWF IFS a partir de 48 h · ICON-EU per a dispersió i consens.
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

const ModelChip: React.FC<{ color: string; name: string; detail: string }> = ({ color, name, detail }) => (
  <span
    style={{
      display: 'inline-flex',
      alignItems: 'center',
      gap: 6,
      padding: '5px 10px',
      borderRadius: 999,
      background: 'rgba(255,255,255,0.07)',
      border: '0.5px solid rgba(255,255,255,0.14)',
      fontSize: 11.5,
    }}
  >
    <span style={{ width: 7, height: 7, borderRadius: '50%', background: color, flexShrink: 0 }} />
    <span style={{ fontWeight: 600, color: '#FFFFFF' }}>{name}</span>
    <span style={{ color: 'rgba(255,255,255,0.56)' }}>{detail}</span>
  </span>
);

const CompRow: React.FC<{ label: string; xemaVal: string; modelVal: string; diffVal: string }> = ({
  label,
  xemaVal,
  modelVal,
  diffVal,
}) => (
  <div
    style={{
      display: 'grid',
      gridTemplateColumns: '1.15fr 1fr 0.9fr 0.75fr',
      gap: 6,
      fontSize: 13.5,
      padding: '4px 0',
      alignItems: 'center',
    }}
  >
    <span style={{ color: 'rgba(238,245,255,0.84)' }}>{label}</span>
    <span className="tnum" style={{ textAlign: 'right', fontWeight: 600, color: '#34C759' }}>
      {xemaVal}
    </span>
    <span className="tnum" style={{ textAlign: 'right', color: 'rgba(255,255,255,0.75)' }}>
      {modelVal}
    </span>
    <span className="tnum" style={{ textAlign: 'right', fontSize: 12, color: 'rgba(255,255,255,0.58)' }}>
      {diffVal}
    </span>
  </div>
);

const cardStyle: React.CSSProperties = {
  background: 'var(--sheet-card-bg)',
  border: '0.5px solid var(--sheet-card-border)',
  borderRadius: 18,
  padding: 16,
  display: 'flex',
  flexDirection: 'column',
  gap: 10,
};
