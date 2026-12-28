import React from 'react';
import { Navigation, Radio, RefreshCw } from 'lucide-react';
import type { WeatherBundle } from '../domain/models';
import { confidenceLabel, mapWmoWeather } from '../domain/formatting';

const HERO_SHADOW = '0 2px 12px rgba(0,0,0,0.32)';

export const HeroHeader: React.FC<{
  bundle: WeatherBundle;
  hasRefreshError: boolean;
  collapseProgress: number;
  onOpenTemperatureDetail: () => void;
  onOpenXemaTelemetry: () => void;
  onRetryRefresh: () => void;
}> = ({
  bundle,
  hasRefreshError,
  collapseProgress,
  onOpenTemperatureDetail,
  onOpenXemaTelemetry,
  onRetryRefresh,
}) => {
  const current = bundle.current;
  const today = bundle.daily[0];
  const condition = mapWmoWeather(current.conditionWmoCode, current.isDay).description;
  const showFeelsLike = Math.abs(current.apparentTemperature - current.temperature) >= 2.0;
  const activeXema = bundle.xemaTelemetry?.isActiveOverride ? bundle.xemaTelemetry : null;

  const clamped = Math.max(0, Math.min(1, collapseProgress));
  const titleAlpha = Math.max(0, Math.min(1, 1 - (clamped - 0.15) / 0.55));
  const detailAlpha = Math.max(0, Math.min(1, 1 - clamped * 1.65));

  return (
    <div
      style={{
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        padding: '26px 12px 18px',
        textAlign: 'center',
      }}
    >
      <div
        onClick={onOpenTemperatureDetail}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') onOpenTemperatureDetail();
        }}
        style={{
          cursor: 'pointer',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          width: '100%',
        }}
      >
        <div style={{ opacity: titleAlpha, transition: 'opacity 0.08s linear' }}>
          {bundle.city.isCurrentLocation && (
            <div
              style={{
                display: 'inline-flex',
                alignItems: 'center',
                gap: 4,
                fontSize: 11.5,
                fontWeight: 600,
                letterSpacing: '0.8px',
                textTransform: 'uppercase',
                color: 'rgba(255,255,255,0.9)',
                textShadow: HERO_SHADOW,
                marginBottom: 2,
              }}
            >
              <Navigation size={11} fill="currentColor" />
              LA MEVA UBICACIÓ
            </div>
          )}
          <h1
            style={{
              margin: 0,
              fontSize: 34,
              lineHeight: '40px',
              fontWeight: 400,
              letterSpacing: '-0.4px',
              color: '#FFFFFF',
              textShadow: HERO_SHADOW,
            }}
          >
            {bundle.city.name}
          </h1>
        </div>

        <div style={{ opacity: detailAlpha, transition: 'opacity 0.08s linear' }}>
          <div
            className="tnum"
            style={{
              display: 'inline-flex',
              alignItems: 'flex-start',
              justifyContent: 'center',
              fontSize: 96,
              lineHeight: '98px',
              fontWeight: 100,
              letterSpacing: '-3px',
              color: '#FFFFFF',
              textShadow: HERO_SHADOW,
              paddingLeft: 18,
              marginTop: 2,
            }}
          >
            <span>{Math.round(current.temperature)}</span>
            <span>°</span>
          </div>

          {showFeelsLike && (
            <div
              className="tnum"
              style={{
                fontSize: 16,
                lineHeight: '22px',
                fontWeight: 500,
                color: 'rgba(255,255,255,0.84)',
                textShadow: HERO_SHADOW,
                marginTop: 2,
                marginBottom: 2,
              }}
            >
              Sensació de {Math.round(current.apparentTemperature)}°
            </div>
          )}

          <div
            style={{
              fontSize: 20,
              lineHeight: '26px',
              fontWeight: 500,
              color: 'rgba(255,255,255,0.95)',
              textShadow: HERO_SHADOW,
            }}
          >
            {condition}
          </div>

          {today && (
            <div
              className="tnum"
              style={{
                fontSize: 19,
                lineHeight: '24px',
                fontWeight: 500,
                color: '#FFFFFF',
                textShadow: HERO_SHADOW,
                marginTop: 3,
              }}
            >
              Màx. {Math.round(today.tempMax)}°&nbsp;&nbsp;Mín. {Math.round(today.tempMin)}°
            </div>
          )}
        </div>
      </div>

      <div style={{ marginTop: 12, opacity: detailAlpha }}>
        <button type="button" className="glass-pill" onClick={onOpenXemaTelemetry}>
          <Radio size={12.5} style={{ opacity: 0.72 }} />
          {activeXema ? (
            <span>XEMA · {activeXema.stationName}</span>
          ) : (
            <span>
              {confidenceLabel(bundle.confidence)}
              {bundle.activeModelSummary && (
                <span style={{ color: 'rgba(255,255,255,0.68)', fontWeight: 400 }}>
                  {' · '}
                  {bundle.activeModelSummary}
                </span>
              )}
            </span>
          )}
        </button>
      </div>

      {hasRefreshError && (
        <div style={{ marginTop: 8, opacity: detailAlpha }}>
          <button type="button" className="glass-pill" onClick={onRetryRefresh}>
            <RefreshCw size={12.5} />
            <span>No s&apos;ha pogut actualitzar · Toca per reintentar</span>
          </button>
        </div>
      )}
    </div>
  );
};
