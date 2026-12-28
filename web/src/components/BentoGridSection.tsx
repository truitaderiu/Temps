import React, { useMemo } from 'react';
import {
  Activity,
  CloudRain,
  Droplets,
  Eye,
  Gauge,
  Maximize2,
  Moon,
  Sun,
  Sunrise,
  Sunset,
  Thermometer,
  TrendingUp,
  Wind,
} from 'lucide-react';
import type {
  AppleDetailSheet,
  RadarTimeline,
  WeatherBundle,
  WindUnit,
} from '../domain/models';
import {
  aqiCategory,
  aqiDescription,
  compassDirection16,
  feelsLikeSummary,
  formatDecimal1,
  formatPrecipMm,
  formatPressureInteger,
  formatSignedTempDelta,
  formatTimeInZone,
  formatVisibilityKm,
  formatWindSpeedValue,
  formatWindWithUnit,
  moonPhaseName,
  pressureTrendSymbol,
  upcomingHoursFor,
  uvAdvice,
  uvCategory,
  visibilitySummary,
  windUnitLabel,
} from '../domain/formatting';
import { RealisticMoonView } from '../shaders/RealisticMoonView';
import { GlassCard, GlassCardHeader, GlassDivider, SpectralIndicatorBar } from './GlassCard';
import { MiniRadarPreview } from './RadarComponents';

export const BentoGridSection: React.FC<{
  bundle: WeatherBundle;
  windUnit: WindUnit;
  radarTimeline: RadarTimeline | null;
  skyMidRgb: [number, number, number];
  moonSkyBlend: number;
  onOpenRadar: () => void;
  onOpenSheet: (sheet: AppleDetailSheet) => void;
}> = ({ bundle, windUnit, radarTimeline, skyMidRgb, moonSkyBlend, onOpenRadar, onOpenSheet }) => {
  const current = bundle.current;
  const today = bundle.daily[0];
  const tz = bundle.city.timezone;
  const upcoming24h = useMemo(() => upcomingHoursFor(bundle.hourly, 24), [bundle.hourly]);
  const next24hPrecipMm = useMemo(() => upcoming24h.reduce((s, h) => s + h.precipMm, 0), [upcoming24h]);
  const nextHourPrecipMm = upcoming24h[0]?.precipMm ?? current.precipLastHourMm;
  const last24hPrecipMm = bundle.precipLast24hMm ?? current.precipLastHourMm;

  const sunriseEpoch =
    bundle.solarTwilight && bundle.solarTwilight.sunriseEpochSeconds > 0
      ? bundle.solarTwilight.sunriseEpochSeconds
      : current.sunriseEpochSeconds;
  const sunsetEpoch =
    bundle.solarTwilight && bundle.solarTwilight.sunsetEpochSeconds > 0
      ? bundle.solarTwilight.sunsetEpochSeconds
      : current.sunsetEpochSeconds;

  const now = Math.floor(Date.now() / 1000);
  const isDaylight = sunriseEpoch > 0 && sunsetEpoch > sunriseEpoch && now >= sunriseEpoch && now <= sunsetEpoch;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
      {/* Pair 1: Air Quality + Radar (stacked on mobile, 2-col on tablet/desktop) */}
      <div className="bento-full-pair">
        {/* #4 — Air Quality Card */}
        <GlassCard onClick={() => onOpenSheet('AIR_QUALITY')}>
          <GlassCardHeader
            title="QUALITAT DE L'AIRE"
            icon={<Activity size={13} />}
            trailing={<span style={{ fontSize: 11, color: 'rgba(255,255,255,0.58)' }}>Índex europeu (EAQI)</span>}
          />
          <div style={{ height: 8 }} />
          {!bundle.airQuality ? (
            <div style={{ fontSize: 14, color: 'rgba(238,245,255,0.78)' }}>
              Dades de qualitat de l&apos;aire no disponibles.
            </div>
          ) : (
            <>
              <div style={{ display: 'flex', alignItems: 'baseline', gap: 8 }}>
                <span className="tnum" style={{ fontSize: 26, fontWeight: 600 }}>
                  {bundle.airQuality.europeanAqi} –
                </span>
                <span style={{ fontSize: 22, fontWeight: 600 }}>
                  {aqiCategory(bundle.airQuality.europeanAqi)}
                </span>
              </div>
              <div style={{ fontSize: 13, lineHeight: '17px', color: 'rgba(255,255,255,0.82)', marginTop: 4 }}>
                {aqiDescription(bundle.airQuality.europeanAqi)}
                {bundle.airQuality.primaryPollutant
                  ? ` Contaminant principal: ${bundle.airQuality.primaryPollutant}.`
                  : ''}
              </div>
              <div style={{ margin: '12px 0 10px' }}>
                <SpectralIndicatorBar
                  fraction={bundle.airQuality.europeanAqi / 120}
                  colors={['#50F0E6', '#50CCAA', '#F0E641', '#FF5050', '#960032', '#7D2181']}
                />
              </div>
              <GlassDivider />
              <div
                style={{
                  display: 'grid',
                  gridTemplateColumns: 'repeat(4, minmax(0, 1fr))',
                  marginTop: 10,
                  textAlign: 'center',
                }}
              >
                {[
                  { label: 'PM2,5', val: bundle.airQuality.pm25 },
                  { label: 'PM10', val: bundle.airQuality.pm10 },
                  { label: 'O₃', val: bundle.airQuality.ozone },
                  { label: 'NO₂', val: bundle.airQuality.nitrogenDioxide },
                ].map((p, idx) => (
                  <div
                    key={p.label}
                    style={{
                      borderLeft: idx > 0 ? '0.5px solid rgba(255,255,255,0.10)' : 'none',
                      padding: '0 4px',
                    }}
                  >
                    <div style={{ fontSize: 10.5, fontWeight: 500, color: 'rgba(255,255,255,0.56)' }}>{p.label}</div>
                    <div className="tnum" style={{ fontSize: 14, fontWeight: 500, marginTop: 2 }}>
                      {p.val !== null ? formatDecimal1(p.val) : '–'}
                    </div>
                    <div style={{ fontSize: 9, color: 'rgba(255,255,255,0.44)' }}>µg/m³</div>
                  </div>
                ))}
              </div>
            </>
          )}
        </GlassCard>

        {/* #5 — Radar Map Card */}
        <GlassCard onClick={onOpenRadar} padding="12px">
          <GlassCardHeader
            title="MAPA DE PRECIPITACIÓ"
            icon={<CloudRain size={13} />}
            trailing={
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 11, color: 'rgba(255,255,255,0.56)' }}>
                Amplia el radar <Maximize2 size={11} />
              </span>
            }
          />
          <div
            style={{
              position: 'relative',
              marginTop: 10,
              height: 192,
              borderRadius: 12,
              overflow: 'hidden',
              border: '0.5px solid rgba(255,255,255,0.10)',
              flex: 1,
            }}
          >
            <MiniRadarPreview
              latitude={bundle.city.latitude}
              longitude={bundle.city.longitude}
              radarTimeline={radarTimeline}
            />
            <div
              style={{
                position: 'absolute',
                left: 0,
                right: 0,
                bottom: 0,
                padding: '18px 12px 10px',
                background: 'linear-gradient(180deg, transparent, rgba(8,16,30,0.82))',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 8,
              }}
            >
              <span style={{ fontSize: 12.5, lineHeight: '16px', fontWeight: 500, color: '#FFFFFF' }}>
                {nextHourPrecipMm >= 0.1
                  ? `${formatPrecipMm(nextHourPrecipMm)} previstos la pròxima hora.`
                  : 'Sense precipitació prevista a curt termini.'}
              </span>
              <span
                className="tnum"
                style={{
                  fontSize: 11,
                  fontWeight: 500,
                  color: 'rgba(255,255,255,0.88)',
                  background: 'rgba(10,20,36,0.74)',
                  border: '0.5px solid rgba(255,255,255,0.12)',
                  borderRadius: 999,
                  padding: '4px 9px',
                  whiteSpace: 'nowrap',
                }}
              >
                24 h: {formatPrecipMm(next24hPrecipMm)}
              </span>
            </div>
          </div>
        </GlassCard>
      </div>

      {/* Interleaved iOS 18 Bento Grid (matches Android 2-col on mobile, 3 balanced 4-col rows on tablet/desktop) */}
      <div className="bento-interleaved-grid">
        {/* #6 — Wind Card (spans full width on mobile, 2 cols on tablet/desktop) */}
        <WindFullWidthCard
          className="bento-span-wide"
          windSpeedKmh={current.windSpeedKmh}
          windGustsKmh={current.windGustsKmh}
          windDirectionDegrees={current.windDirectionDegrees}
          windUnit={windUnit}
          onClick={() => onOpenSheet('WIND')}
        />

        {/* UV Index */}
        <UvIndexCard
          currentUv={current.uvIndex}
          upcoming24h={upcoming24h}
          timezone={tz}
          onClick={() => onOpenSheet('UV_INDEX')}
        />

        {/* Sun Cycle */}
        <SunCycleCard
          sunriseEpoch={sunriseEpoch}
          sunsetEpoch={sunsetEpoch}
          isDaylight={isDaylight}
          timezone={tz}
          onClick={() => onOpenSheet('SUN')}
        />

        {/* Feels Like */}
        <GlassCard onClick={() => onOpenSheet('FEELS_LIKE')} style={{ minHeight: 174 }}>
          <GlassCardHeader title="SENSACIÓ" icon={<Thermometer size={13} />} />
          <div className="tnum" style={{ fontSize: 34, fontWeight: 400, marginTop: 6 }}>
            {Math.round(current.apparentTemperature)}°
          </div>
          <div className="tnum" style={{ fontSize: 12.5, fontWeight: 500, color: 'rgba(255,255,255,0.72)' }}>
            Real: {Math.round(current.temperature)}°
          </div>
          <div style={{ flex: 1 }} />
          <div style={{ fontSize: 12, lineHeight: '16px', color: 'rgba(238,245,255,0.80)' }}>
            {feelsLikeSummary(
              current.temperature,
              current.apparentTemperature,
              current.windSpeedKmh,
              current.humidityPercent,
            )}
          </div>
        </GlassCard>

        {/* Precipitation */}
        <GlassCard onClick={() => onOpenSheet('PRECIPITATION')} style={{ minHeight: 174 }}>
          <GlassCardHeader title="PRECIPITACIÓ" icon={<CloudRain size={13} />} />
          <div className="tnum" style={{ fontSize: 30, marginTop: 6 }}>{formatPrecipMm(last24hPrecipMm)}</div>
          <div style={{ fontSize: 13.5, fontWeight: 600, color: 'rgba(255,255,255,0.9)' }}>en les últimes 24 h</div>
          <div style={{ flex: 1 }} />
          <div className="tnum" style={{ fontSize: 12, lineHeight: '16px', color: 'rgba(238,245,255,0.80)' }}>
            {next24hPrecipMm >= 0.2
              ? `Es preveuen ${formatPrecipMm(next24hPrecipMm)} en les pròximes 24 h.`
              : "No s'espera pluja en les pròximes 24 h."}
          </div>
        </GlassCard>

        {/* #9 — Moon Card (spans full width on mobile, 2 cols on tablet/desktop) */}
        <MoonFullWidthCard
          className="bento-span-wide"
          bundle={bundle}
          skyMidRgb={skyMidRgb}
          moonSkyBlend={moonSkyBlend}
          onClick={() => onOpenSheet('MOON')}
        />

        {/* Visibility (clean typographic, no spectral bar) */}
        <GlassCard onClick={() => onOpenSheet('VISIBILITY')} style={{ minHeight: 172 }}>
          <GlassCardHeader title="VISIBILITAT" icon={<Eye size={13} />} />
          <div className="tnum" style={{ fontSize: 32, marginTop: 6 }}>
            {formatVisibilityKm(current.visibilityMeters)}
          </div>
          <div style={{ flex: 1 }} />
          <div style={{ fontSize: 12, lineHeight: '16px', color: 'rgba(238,245,255,0.80)' }}>
            {visibilitySummary(current.visibilityMeters)}
          </div>
        </GlassCard>

        {/* Humidity (clean typographic, no spectral bar) */}
        <GlassCard onClick={() => onOpenSheet('HUMIDITY')} style={{ minHeight: 172 }}>
          <GlassCardHeader title="HUMITAT" icon={<Droplets size={13} />} />
          <div className="tnum" style={{ fontSize: 34, marginTop: 6 }}>{current.humidityPercent}%</div>
          <div style={{ flex: 1 }} />
          <div className="tnum" style={{ fontSize: 12, lineHeight: '16px', color: 'rgba(238,245,255,0.80)' }}>
            El punt de rosada ara és de {Math.round(current.dewPoint)}°.
          </div>
        </GlassCard>

        {/* Averages (Mitjanes) */}
        <GlassCard onClick={() => onOpenSheet('AVERAGES')} style={{ minHeight: 176 }}>
          <GlassCardHeader title="MITJANES" icon={<TrendingUp size={13} />} />
          {!bundle.climateAverages ? (
            <>
              <div className="tnum" style={{ fontSize: 32, marginTop: 6 }}>–°</div>
              <div style={{ flex: 1 }} />
              <div style={{ fontSize: 12, lineHeight: '16px', color: 'rgba(238,245,255,0.80)' }}>
                Mitjanes climàtiques no disponibles encara.
              </div>
            </>
          ) : (
            <>
              <div className="tnum" style={{ fontSize: 32, marginTop: 6 }}>
                {formatSignedTempDelta(bundle.climateAverages.todayTempDeltaFromNormal)}
              </div>
              <div style={{ fontSize: 12.5, lineHeight: '15.5px', fontWeight: 600, color: 'rgba(255,255,255,0.9)' }}>
                {Math.round(bundle.climateAverages.todayTempDeltaFromNormal) > 0
                  ? 'per sobre de la mitjana diària'
                  : Math.round(bundle.climateAverages.todayTempDeltaFromNormal) < 0
                    ? 'per sota de la mitjana diària'
                    : 'dins de la mitjana diària'}
              </div>
              <div style={{ flex: 1 }} />
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, marginTop: 6 }}>
                <span style={{ color: 'rgba(255,255,255,0.70)' }}>Avui</span>
                <span className="tnum" style={{ fontWeight: 600 }}>
                  M:{Math.round(today?.tempMax ?? current.temperature)}°
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, marginTop: 2 }}>
                <span style={{ color: 'rgba(255,255,255,0.70)' }}>Mitjana</span>
                <span className="tnum" style={{ fontWeight: 600 }}>
                  M:{Math.round(bundle.climateAverages.todayNormalHigh)}°
                </span>
              </div>
            </>
          )}
        </GlassCard>

        {/* Pressure */}
        <PressureCard
          pressureHpa={current.pressureHpa}
          trend={current.pressureTrend}
          onClick={() => onOpenSheet('PRESSURE')}
        />
      </div>
    </div>
  );
};

// --- Sub-cards ---
const MoonFullWidthCard: React.FC<{
  bundle: WeatherBundle;
  skyMidRgb: [number, number, number];
  moonSkyBlend: number;
  className?: string;
  onClick: () => void;
}> = ({ bundle, skyMidRgb, moonSkyBlend, className, onClick }) => {
  const moon = bundle.moonData;
  const tz = bundle.city.timezone;
  const now = Math.floor(Date.now() / 1000);
  const title = moon ? moonPhaseName(moon.phaseType) : 'LLUNA';

  let eventLabel = 'Posta de la lluna';
  let eventTime = '--:--';
  if (moon) {
    const r = moon.moonriseEpochSeconds;
    const s = moon.moonsetEpochSeconds;
    if (s && s >= now && (!r || r < now || s <= r)) {
      eventLabel = 'Posta de la lluna';
      eventTime = formatTimeInZone(s, tz);
    } else if (r && r >= now) {
      eventLabel = 'Sortida de la lluna';
      eventTime = formatTimeInZone(r, tz);
    } else if (s) {
      eventLabel = 'Posta de la lluna';
      eventTime = formatTimeInZone(s, tz);
    } else if (r) {
      eventLabel = 'Sortida de la lluna';
      eventTime = formatTimeInZone(r, tz);
    }
  }

  const nextFull = !moon
    ? '–'
    : moon.daysUntilFullMoon === 0
      ? 'Avui'
      : moon.daysUntilFullMoon === 1
        ? 'Demà'
        : `${moon.daysUntilFullMoon} dies`;

  return (
    <GlassCard className={className} onClick={onClick}>
      <GlassCardHeader title={title} icon={<Moon size={13} />} />
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 10, flex: 1 }}>
        <div style={{ flex: 1.35, display: 'flex', flexDirection: 'column', gap: 8 }}>
          <MetricRow label="Il·luminació" value={moon ? `${moon.illuminationPercent}%` : '–'} />
          <GlassDivider />
          <MetricRow label={eventLabel} value={eventTime} />
          <GlassDivider />
          <MetricRow label="Pròxima lluna plena" value={nextFull} />
        </div>
        <div style={{ flex: 0.85, display: 'flex', justifyContent: 'center' }}>
          <RealisticMoonView
            phaseFraction={moon?.phaseFraction ?? 0.5}
            size={104}
            showAtmosphericGlow
            skyTintRgb={skyMidRgb}
            skyBlendStrength={moonSkyBlend}
          />
        </div>
      </div>
    </GlassCard>
  );
};

const WindFullWidthCard: React.FC<{
  windSpeedKmh: number;
  windGustsKmh: number;
  windDirectionDegrees: number;
  windUnit: WindUnit;
  className?: string;
  onClick: () => void;
}> = ({ windSpeedKmh, windGustsKmh, windDirectionDegrees, windUnit, className, onClick }) => {
  const normDeg = ((windDirectionDegrees % 360) + 360) % 360;
  const downwindDeg = (normDeg + 180) % 360;
  const unitLabel = windUnitLabel(windUnit);

  return (
    <GlassCard className={className} onClick={onClick}>
      <GlassCardHeader title="VENT" icon={<Wind size={13} />} />
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 10, flex: 1 }}>
        <div style={{ flex: 1.3, display: 'flex', flexDirection: 'column', gap: 8 }}>
          <MetricRow label="Vent" value={formatWindWithUnit(windSpeedKmh, windUnit)} />
          <GlassDivider />
          <MetricRow label="Ratxes" value={formatWindWithUnit(windGustsKmh, windUnit)} />
          <GlassDivider />
          <MetricRow label="Direcció" value={`${normDeg}° ${compassDirection16(normDeg)}`} />
        </div>

        <div style={{ flex: 0.9, display: 'flex', justifyContent: 'center' }}>
          <div style={{ position: 'relative', width: 112, height: 112 }}>
            <svg width={112} height={112} viewBox="0 0 112 112">
              {Array.from({ length: 72 }, (_, i) => {
                const deg = i * 5;
                const rad = ((deg - 90) * Math.PI) / 180;
                const isCard = deg % 90 === 0;
                const isMaj = deg % 30 === 0;
                const outerR = 54;
                const innerR = outerR - (isCard ? 6.5 : isMaj ? 5 : 3.5);
                return (
                  <line
                    key={deg}
                    x1={56 + Math.cos(rad) * innerR}
                    y1={56 + Math.sin(rad) * innerR}
                    x2={56 + Math.cos(rad) * outerR}
                    y2={56 + Math.sin(rad) * outerR}
                    stroke={`rgba(255,255,255,${isCard ? 0.78 : isMaj ? 0.36 : 0.2})`}
                    strokeWidth={isCard ? 1.5 : 0.85}
                    strokeLinecap="round"
                  />
                );
              })}
              {/* North triangle */}
              <polygon points="56,2.5 53,7 59,7" fill="rgba(255,255,255,0.85)" />
              {/* Rotated wind arrow */}
              <g transform={`rotate(${downwindDeg} 56 56)`}>
                <line x1="56" y1="103" x2="56" y2="10" stroke="rgba(255,255,255,0.65)" strokeWidth="1.6" />
                <circle cx="56" cy="105" r="2.6" fill="#0A162D" stroke="rgba(255,255,255,0.85)" strokeWidth="1.5" />
                <polygon points="56,3.5 51.8,11 60.2,11" fill="#FFFFFF" />
              </g>
              {/* Center translucent disk */}
              <circle cx="56" cy="56" r="27" fill="rgba(10,20,38,0.60)" stroke="rgba(255,255,255,0.10)" strokeWidth="0.6" />
            </svg>
            <span style={{ ...cardinalStyle, top: 10, left: '50%', transform: 'translateX(-50%)', color: 'rgba(255,255,255,0.86)' }}>N</span>
            <span style={{ ...cardinalStyle, bottom: 9, left: '50%', transform: 'translateX(-50%)' }}>S</span>
            <span style={{ ...cardinalStyle, right: 11, top: '50%', transform: 'translateY(-50%)' }}>E</span>
            <span style={{ ...cardinalStyle, left: 11, top: '50%', transform: 'translateY(-50%)' }}>O</span>
            <div
              style={{
                position: 'absolute',
                inset: 0,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <span className="tnum" style={{ fontSize: 20, lineHeight: '22px', fontWeight: 700 }}>
                {formatWindSpeedValue(windSpeedKmh, windUnit)}
              </span>
              <span style={{ fontSize: 10, color: 'rgba(255,255,255,0.74)' }}>{unitLabel}</span>
            </div>
          </div>
        </div>
      </div>
    </GlassCard>
  );
};

const SunCycleCard: React.FC<{
  sunriseEpoch: number;
  sunsetEpoch: number;
  isDaylight: boolean;
  timezone: string;
  onClick: () => void;
}> = ({ sunriseEpoch, sunsetEpoch, isDaylight, timezone, onClick }) => {
  const now = Math.floor(Date.now() / 1000);
  const dayLen = Math.max(1, sunsetEpoch - sunriseEpoch);
  const nightLen = Math.max(1, 86400 - dayLen);
  let frac = 0.5;
  if (sunriseEpoch > 0 && sunsetEpoch > sunriseEpoch) {
    if (now >= sunriseEpoch && now <= sunsetEpoch) {
      frac = 0.25 + 0.5 * ((now - sunriseEpoch) / dayLen);
    } else if (now < sunriseEpoch) {
      frac = Math.max(0.02, 0.25 - 0.25 * Math.min(1, (sunriseEpoch - now) / (nightLen / 2)));
    } else {
      frac = Math.min(0.98, 0.75 + 0.25 * Math.min(1, (now - sunsetEpoch) / (nightLen / 2)));
    }
  }

  const sunX = frac * 160;
  const sunY = 30 - Math.sin((frac - 0.25) * 2 * Math.PI) * 20;

  const { belowLeftD, aboveD, aboveFillD, belowRightD } = useMemo(() => {
    const steps = 60;
    const bl: string[] = [];
    const ab: string[] = [];
    const br: string[] = [];
    for (let i = 0; i <= steps; i++) {
      const t = i / steps;
      const x = t * 160;
      const y = 30 - Math.sin((t - 0.25) * 2 * Math.PI) * 20;
      const pt = `${x.toFixed(1)} ${y.toFixed(1)}`;
      if (t <= 0.25) {
        bl.push(bl.length === 0 ? `M ${pt}` : `L ${pt}`);
      }
      if (t >= 0.25 && t <= 0.75) {
        ab.push(ab.length === 0 ? `M ${pt}` : `L ${pt}`);
      }
      if (t >= 0.75) {
        br.push(br.length === 0 ? `M ${pt}` : `L ${pt}`);
      }
    }
    const abovePath = ab.join(' ');
    return {
      belowLeftD: bl.join(' '),
      aboveD: abovePath,
      aboveFillD: `${abovePath} L 120 30 L 40 30 Z`,
      belowRightD: br.join(' '),
    };
  }, []);

  return (
    <GlassCard onClick={onClick} style={{ minHeight: 176 }}>
      <GlassCardHeader
        title={isDaylight ? 'POSTA DEL SOL' : 'SORTIDA DEL SOL'}
        icon={isDaylight ? <Sunset size={13} /> : <Sunrise size={13} />}
      />
      <div className="tnum" style={{ fontSize: 30, marginTop: 6 }}>
        {formatTimeInZone(isDaylight ? sunsetEpoch : sunriseEpoch, timezone)}
      </div>
      <svg viewBox="0 0 160 52" style={{ width: '100%', height: 52, marginTop: 4 }}>
        <defs>
          <linearGradient id="sunArcStroke" x1="40" y1="0" x2="120" y2="0" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#FF9F0A" />
            <stop offset="50%" stopColor="#FFD60A" />
            <stop offset="100%" stopColor="#FF9F0A" />
          </linearGradient>
          <linearGradient id="sunArcFill" x1="0" y1="10" x2="0" y2="30" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="rgba(255,214,10,0.28)" />
            <stop offset="100%" stopColor="rgba(255,214,10,0)" />
          </linearGradient>
        </defs>
        <line x1="0" y1="30" x2="160" y2="30" stroke="rgba(255,255,255,0.28)" strokeWidth="1" />
        {/* Below horizon segments */}
        <path d={belowLeftD} fill="none" stroke="rgba(255,255,255,0.24)" strokeWidth="2" strokeLinecap="round" />
        <path d={belowRightD} fill="none" stroke="rgba(255,255,255,0.24)" strokeWidth="2" strokeLinecap="round" />
        {/* Above horizon golden arc */}
        <path d={aboveFillD} fill="url(#sunArcFill)" />
        <path d={aboveD} fill="none" stroke="url(#sunArcStroke)" strokeWidth="2.4" strokeLinecap="round" />
        <circle cx={sunX} cy={sunY} r="7" fill={isDaylight ? 'rgba(255,214,10,0.36)' : 'rgba(90,200,250,0.28)'} />
        <circle cx={sunX} cy={sunY} r="3.5" fill={isDaylight ? '#FFFFFF' : '#DCEBFF'} />
      </svg>
      <div style={{ flex: 1 }} />
      <div className="tnum" style={{ fontSize: 12, color: 'rgba(238,245,255,0.80)' }}>
        {isDaylight
          ? `Sortida: ${formatTimeInZone(sunriseEpoch, timezone)}`
          : `Posta: ${formatTimeInZone(sunsetEpoch, timezone)}`}
      </div>
    </GlassCard>
  );
};

const UvIndexCard: React.FC<{
  currentUv: number;
  upcoming24h: WeatherBundle['hourly'];
  timezone: string;
  onClick: () => void;
}> = ({ currentUv, upcoming24h, timezone, onClick }) => {
  const peak = upcoming24h.reduce(
    (best, h) => (!best || h.uvIndex > best.uvIndex ? h : best),
    upcoming24h[0],
  );
  return (
    <GlassCard onClick={onClick} style={{ minHeight: 176 }}>
      <GlassCardHeader title="ÍNDEX UV" icon={<Sun size={13} />} />
      <div className="tnum" style={{ fontSize: 32, marginTop: 6 }}>{Math.round(currentUv)}</div>
      <div style={{ fontSize: 17, fontWeight: 600 }}>{uvCategory(currentUv)}</div>
      <div style={{ marginTop: 10 }}>
        <SpectralIndicatorBar
          fraction={currentUv / 11}
          colors={['#34C759', '#FFD60A', '#FF9500', '#FF3B30', '#AF52DE']}
        />
      </div>
      <div style={{ flex: 1 }} />
      <div style={{ fontSize: 12, lineHeight: '15.5px', color: 'rgba(238,245,255,0.80)' }}>
        {peak && peak.uvIndex >= 3
          ? `Màxim a les ${formatTimeInZone(peak.epochSeconds, timezone)}`
          : uvAdvice(currentUv)}
      </div>
    </GlassCard>
  );
};

const PressureCard: React.FC<{
  pressureHpa: number;
  trend: WeatherBundle['current']['pressureTrend'];
  onClick: () => void;
}> = ({ pressureHpa, trend, onClick }) => {
  const norm = Math.max(0, Math.min(1, (pressureHpa - 960) / 90));
  const startAngle = 135;
  const sweep = 270;
  const indicatorRad = ((startAngle + norm * sweep) * Math.PI) / 180;

  return (
    <GlassCard onClick={onClick} style={{ minHeight: 176 }}>
      <GlassCardHeader title="PRESSIÓ" icon={<Gauge size={13} />} />
      <div style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', marginTop: 4 }}>
        <div style={{ position: 'relative', width: 112, height: 112 }}>
          <svg width={112} height={112} viewBox="0 0 112 112">
            {Array.from({ length: 37 }, (_, i) => {
              const f = i / 36;
              const rad = ((startAngle + f * sweep) * Math.PI) / 180;
              const isQ = i % 9 === 0;
              const outer = 50;
              const inner = outer - (isQ ? 7.5 : 5);
              return (
                <line
                  key={i}
                  x1={56 + Math.cos(rad) * inner}
                  y1={56 + Math.sin(rad) * inner}
                  x2={56 + Math.cos(rad) * outer}
                  y2={56 + Math.sin(rad) * outer}
                  stroke={`rgba(255,255,255,${f <= norm ? 0.68 : 0.2})`}
                  strokeWidth={isQ ? 1.8 : 1.15}
                  strokeLinecap="round"
                />
              );
            })}
            <line
              x1={56 + Math.cos(indicatorRad) * 39.5}
              y1={56 + Math.sin(indicatorRad) * 39.5}
              x2={56 + Math.cos(indicatorRad) * 52}
              y2={56 + Math.sin(indicatorRad) * 52}
              stroke="#FFFFFF"
              strokeWidth="3"
              strokeLinecap="round"
            />
          </svg>
          <div
            style={{
              position: 'absolute',
              inset: 0,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              justifyContent: 'center',
              paddingTop: 2,
            }}
          >
            <span style={{ fontSize: 14, fontWeight: 700 }}>{pressureTrendSymbol(trend)}</span>
            <span className="tnum" style={{ fontSize: 19, fontWeight: 700, lineHeight: '21px' }}>
              {formatPressureInteger(pressureHpa)}
            </span>
            <span style={{ fontSize: 10.5, color: 'rgba(255,255,255,0.74)' }}>hPa</span>
          </div>
          <div
            style={{
              position: 'absolute',
              left: 4,
              right: 4,
              bottom: 0,
              display: 'flex',
              justifyContent: 'space-between',
              fontSize: 10.5,
              fontWeight: 500,
              color: 'rgba(255,255,255,0.70)',
            }}
          >
            <span>Baixa</span>
            <span>Alta</span>
          </div>
        </div>
      </div>
    </GlassCard>
  );
};

const MetricRow: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
    <span style={{ fontSize: 14, fontWeight: 500, color: '#FFFFFF' }}>{label}</span>
    <span className="tnum" style={{ fontSize: 14, fontWeight: 600, color: 'rgba(238,245,255,0.82)' }}>
      {value}
    </span>
  </div>
);

const cardinalStyle: React.CSSProperties = {
  position: 'absolute',
  fontSize: 9.5,
  fontWeight: 700,
  color: 'rgba(255,255,255,0.62)',
  pointerEvents: 'none',
};
