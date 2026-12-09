import React, { useEffect } from 'react';
import { Radio, X } from 'lucide-react';
import type { WeatherBundle, WindUnit } from '../domain/models';
import {
  confidenceColor,
  confidenceLabel,
  formatDecimal1,
  formatTimeInZone,
  formatWindWithUnit,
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

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-container" style={{ maxHeight: 'min(82dvh, 720px)' }} onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', justifyContent: 'center', padding: '10px 0 4px' }}>
          <div style={{ width: 38, height: 4, borderRadius: 999, background: 'rgba(255,255,255,0.28)' }} />
        </div>

        <div style={{ position: 'relative', padding: '4px 16px 12px', textAlign: 'center' }}>
          <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 16, fontWeight: 600 }}>
            <Radio size={15} color="#34C759" />
            Telemetria XEMA i Models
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

        <div style={{ padding: '0 16px' }}>
          <GlassDivider />
        </div>

        <div className="temps-scroll" style={{ flex: 1, padding: '14px 16px 28px', display: 'flex', flexDirection: 'column', gap: 14 }}>
          {xema ? (
            <div style={cardStyle}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                <span style={{ fontSize: 15, fontWeight: 600 }}>{xema.stationName}</span>
                <span
                  style={{
                    fontSize: 11,
                    fontWeight: 600,
                    padding: '4px 9px',
                    borderRadius: 999,
                    background: xema.isActiveOverride ? 'rgba(52,199,89,0.18)' : 'rgba(255,255,255,0.10)',
                    color: xema.isActiveOverride ? '#34C759' : 'rgba(255,255,255,0.75)',
                  }}
                >
                  {xema.isActiveOverride ? 'Correcció XEMA activa' : 'Només informatiu'}
                </span>
              </div>

              <div className="tnum" style={{ fontSize: 12.5, color: 'rgba(255,255,255,0.68)' }}>
                {xema.municipality} · A {formatDecimal1(xema.distanceKm)} km · {xema.altitudeMeters} m d&apos;altitud · Observació de les{' '}
                {formatTimeInZone(xema.observationEpochSeconds, tz)}
              </div>

              <GlassDivider />

              <div style={{ fontSize: 13, fontWeight: 600, marginTop: 2 }}>Observació real vs. Model</div>
              <div style={{ display: 'grid', gridTemplateColumns: '1.2fr 1fr 1fr', gap: 8, fontSize: 12, color: 'rgba(255,255,255,0.55)' }}>
                <span>Variable</span>
                <span style={{ textAlign: 'right' }}>XEMA</span>
                <span style={{ textAlign: 'right' }}>Model</span>
              </div>

              {xema.xemaTemp !== null && (
                <CompRow
                  label="Temperatura"
                  xemaVal={`${formatDecimal1(xema.xemaTemp)}°`}
                  modelVal={xema.modelComparisonTemp !== null ? `${formatDecimal1(xema.modelComparisonTemp)}°` : '–'}
                />
              )}
              {xema.xemaHumidity !== null && (
                <CompRow
                  label="Humitat"
                  xemaVal={`${xema.xemaHumidity}%`}
                  modelVal={xema.modelComparisonHumidity !== null ? `${xema.modelComparisonHumidity}%` : '–'}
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

          {/* Multi-model fusion summary */}
          <div style={cardStyle}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: 15, fontWeight: 600 }}>Cadena de models activa</span>
              <span
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 5,
                  fontSize: 11,
                  fontWeight: 600,
                  color: confidenceColor(bundle.confidence),
                }}
              >
                <StatusDot color={confidenceColor(bundle.confidence)} size={6} />
                {confidenceLabel(bundle.confidence)}
              </span>
            </div>
            <div style={{ fontSize: 14, fontWeight: 600, color: '#5AC8FA' }}>{bundle.activeModelSummary}</div>
            <div style={{ fontSize: 12.5, color: 'rgba(255,255,255,0.68)', lineHeight: '18px' }}>
              AROME HD (1,5 km) de 0 a 48 h · ECMWF IFS a partir de 48 h · ICON-EU per a dispersió i consens.
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

const CompRow: React.FC<{ label: string; xemaVal: string; modelVal: string }> = ({ label, xemaVal, modelVal }) => (
  <div style={{ display: 'grid', gridTemplateColumns: '1.2fr 1fr 1fr', gap: 8, fontSize: 14, padding: '4px 0' }}>
    <span style={{ color: 'rgba(238,245,255,0.82)' }}>{label}</span>
    <span className="tnum" style={{ textAlign: 'right', fontWeight: 600, color: '#34C759' }}>{xemaVal}</span>
    <span className="tnum" style={{ textAlign: 'right', color: 'rgba(255,255,255,0.75)' }}>{modelVal}</span>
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
