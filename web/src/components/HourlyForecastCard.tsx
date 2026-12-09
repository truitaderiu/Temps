import React, { useEffect, useMemo, useRef } from 'react';
import { Clock, Navigation } from 'lucide-react';
import type { HourlyForecast, WindUnit } from '../domain/models';
import {
  formatHourInZone,
  formatPrecipMm,
  formatTimeInZone,
  formatWindSpeedValue,
  formatWindWithUnit,
  mapWmoWeather,
  todayHoursFor,
  weatherIconUrl,
  windUnitLabel,
} from '../domain/formatting';
import { GlassCard, GlassCardHeader, GlassDivider } from './GlassCard';

export const HourlyForecastCard: React.FC<{
  cityId: string;
  hourly: HourlyForecast[];
  todayDateIso?: string;
  timezone: string;
  windUnit: WindUnit;
  currentConditionWmoCode: number;
  todayWindGustsMaxKmh?: number;
  onHourClick: (hour: HourlyForecast) => void;
  onHeaderClick: () => void;
}> = ({
  cityId,
  hourly,
  todayDateIso,
  timezone,
  windUnit,
  currentConditionWmoCode,
  todayWindGustsMaxKmh,
  onHourClick,
  onHeaderClick,
}) => {
  const scrollRef = useRef<HTMLDivElement | null>(null);
  const todayHours = useMemo(
    () => todayHoursFor(hourly, todayDateIso, timezone),
    [hourly, todayDateIso, timezone],
  );

  const nowIndex = useMemo(() => {
    const idx = todayHours.findIndex((h) => h.isCurrentHour);
    if (idx >= 0) return idx;
    const nowSec = Math.floor(Date.now() / 1000);
    return Math.max(0, todayHours.findIndex((h) => h.epochSeconds >= nowSec - 1800));
  }, [todayHours]);

  // Auto-scroll to "Ara" with small peek of the previous hour (matching Android)
  useEffect(() => {
    const el = scrollRef.current;
    if (!el || todayHours.length === 0) return;
    const colPitch = 64;
    const targetScroll = nowIndex > 0 ? Math.max(0, (nowIndex - 1) * colPitch + 28) : 0;
    el.scrollTo({ left: targetScroll, behavior: 'auto' });
  }, [cityId, nowIndex, todayHours.length]);

  if (todayHours.length === 0) return null;

  const conditionText = mapWmoWeather(currentConditionWmoCode, true).description;
  const upcoming = todayHours.slice(Math.max(0, nowIndex));
  const nextRain = upcoming.slice(1).find((h) => h.precipProbability >= 45 || h.precipMm >= 0.4);
  const peakGusts = todayWindGustsMaxKmh ?? Math.max(0, ...upcoming.map((h) => h.windGustsKmh));

  const summary = nextRain
    ? `${conditionText}. Precipitació prevista cap a les ${formatTimeInZone(nextRain.epochSeconds, timezone)}.`
    : peakGusts >= 25
      ? `${conditionText}. Ratxes de fins a ${formatWindWithUnit(peakGusts, windUnit)}.`
      : `${conditionText} durant la jornada.`;

  const unitText = windUnitLabel(windUnit);

  return (
    <GlassCard padding="12px 0">
      <div
        onClick={onHeaderClick}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') onHeaderClick();
        }}
        style={{ padding: '0 14px', cursor: 'pointer' }}
      >
        <GlassCardHeader title="PREVISIÓ PER HORES" icon={<Clock size={13} />} />
        <p
          style={{
            margin: '6px 0 0',
            fontSize: 13.5,
            lineHeight: '18px',
            color: 'rgba(255,255,255,0.92)',
          }}
        >
          {summary}
        </p>
      </div>

      <div style={{ padding: '10px 14px' }}>
        <GlassDivider />
      </div>

      <div
        ref={scrollRef}
        className="temps-scroll-x"
        style={{
          display: 'flex',
          gap: 2,
          padding: '0 10px',
        }}
      >
        {todayHours.map((hour, idx) => {
          const isNow = hour.isCurrentHour || idx === nowIndex;
          const isPast = hour.isPastHour || (!isNow && idx < nowIndex);
          const label = isNow ? 'Ara' : formatHourInZone(hour.epochSeconds, timezone);
          const blowDeg = (hour.windDirectionDegrees + 180) % 360;
          const windTint = hour.windSpeedKmh >= 30 ? 'rgba(147,213,255,0.92)' : 'rgba(255,255,255,0.62)';

          return (
            <div
              key={`${hour.epochSeconds}_${idx}`}
              onClick={() => onHourClick(hour)}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') onHourClick(hour);
              }}
              style={{
                width: 62,
                flexShrink: 0,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                padding: '7px 3px',
                borderRadius: 14,
                backgroundColor: isNow ? 'rgba(255,255,255,0.09)' : 'transparent',
                opacity: isPast ? 0.52 : 1,
                cursor: 'pointer',
              }}
            >
              <span
                className="tnum"
                style={{
                  fontSize: 13.5,
                  fontWeight: isNow ? 700 : 600,
                  color: '#FFFFFF',
                }}
              >
                {label}
              </span>

              <img
                src={weatherIconUrl(hour.weatherCode, hour.isDay)}
                alt=""
                width={26}
                height={26}
                loading="lazy"
                style={{ marginTop: 8, width: 26, height: 26, objectFit: 'contain' }}
              />

              <div
                className="tnum"
                style={{
                  height: 15,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  fontSize: 11,
                  fontWeight: 700,
                  color: '#5AC8FA',
                }}
              >
                {hour.precipProbability >= 15
                  ? `${hour.precipProbability}%`
                  : hour.precipMm >= 0.2
                    ? formatPrecipMm(hour.precipMm)
                    : ''}
              </div>

              <span
                className="tnum"
                style={{
                  marginTop: 4,
                  fontSize: 18,
                  fontWeight: isNow ? 600 : 500,
                  color: '#FFFFFF',
                }}
              >
                {Math.round(hour.temperature)}°
              </span>

              <div
                style={{
                  marginTop: 6,
                  display: 'flex',
                  alignItems: 'center',
                  gap: 2,
                }}
              >
                <Navigation
                  size={9.5}
                  fill={windTint}
                  color={windTint}
                  style={{ transform: `rotate(${blowDeg}deg)`, flexShrink: 0 }}
                />
                <span
                  className="tnum"
                  style={{
                    fontSize: 10.5,
                    fontWeight: 600,
                    color: 'rgba(255,255,255,0.84)',
                  }}
                >
                  {formatWindSpeedValue(hour.windSpeedKmh, windUnit)}
                </span>
              </div>
              <span
                style={{
                  fontSize: 8.5,
                  lineHeight: '10px',
                  fontWeight: 500,
                  color: 'rgba(255,255,255,0.56)',
                }}
              >
                {unitText}
              </span>
            </div>
          );
        })}
      </div>
    </GlassCard>
  );
};
