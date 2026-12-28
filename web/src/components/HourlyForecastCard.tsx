import React, { useEffect, useMemo, useRef } from 'react';
import { Clock, Navigation, Sunrise, Sunset } from 'lucide-react';
import type { DailyForecast, HourlyForecast, WindUnit } from '../domain/models';
import {
  buildHourlyStripSlots,
  formatHourInZone,
  formatPrecipMm,
  formatTimeInZone,
  formatWindSpeedValue,
  formatWindWithUnit,
  mapWmoWeather,
  weatherIconUrl,
  windUnitLabel,
} from '../domain/formatting';
import { GlassCard, GlassCardHeader, GlassDivider } from './GlassCard';

export const HourlyForecastCard: React.FC<{
  cityId: string;
  hourly: HourlyForecast[];
  daily?: DailyForecast[];
  todayDateIso?: string;
  timezone: string;
  windUnit: WindUnit;
  currentConditionWmoCode: number;
  todayWindGustsMaxKmh?: number;
  onHourClick: (hour: HourlyForecast) => void;
  onHeaderClick: () => void;
  onSunEventClick?: () => void;
}> = ({
  cityId,
  hourly,
  daily = [],
  todayDateIso,
  timezone,
  windUnit,
  currentConditionWmoCode,
  todayWindGustsMaxKmh,
  onHourClick,
  onHeaderClick,
  onSunEventClick,
}) => {
  const scrollRef = useRef<HTMLDivElement | null>(null);
  const pointerDownRef = useRef(false);
  const programmaticUntilRef = useRef(0);
  const slots = useMemo(
    () => buildHourlyStripSlots(hourly, daily, todayDateIso, timezone, 24),
    [hourly, daily, todayDateIso, timezone],
  );

  const stripHours = useMemo(
    () => slots.filter((s): s is Extract<typeof s, { kind: 'hour' }> => s.kind === 'hour').map((s) => s.forecast),
    [slots],
  );

  const nowSlotIndex = useMemo(() => {
    const idx = slots.findIndex((s) => s.kind === 'hour' && s.isNow);
    return idx >= 0 ? idx : 0;
  }, [slots]);

  const nowHourIndex = useMemo(() => {
    const idx = stripHours.findIndex((h) => h.isCurrentHour);
    return idx >= 0 ? idx : 0;
  }, [stripHours]);

  const colPitch = 64; // 62px width + 2px gap
  const anchorScrollLeft = nowSlotIndex > 0 ? Math.max(0, nowSlotIndex * colPitch - 18) : 0;

  // Auto-scroll to "Ara" with small peek of the previous slot (matching Android)
  useEffect(() => {
    const el = scrollRef.current;
    if (!el || slots.length === 0) return;
    programmaticUntilRef.current = performance.now() + 260;
    el.scrollTo({ left: anchorScrollLeft, behavior: 'auto' });
  }, [cityId, nowSlotIndex, slots.length, anchorScrollLeft]);

  // Subtle magnetic snap to "Ara" when user releases nearby
  useEffect(() => {
    const el = scrollRef.current;
    if (!el || slots.length === 0) return;

    let settleTimer: number | undefined;
    const trySnapToAnchor = () => {
      if (pointerDownRef.current) return;
      if (performance.now() < programmaticUntilRef.current) return;
      const dist = Math.abs(el.scrollLeft - anchorScrollLeft);
      const allowFromStart = !(nowSlotIndex === 1 && el.scrollLeft <= colPitch * 0.22);
      if (allowFromStart && dist > 2 && dist <= colPitch * 1.45) {
        const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches;
        programmaticUntilRef.current = performance.now() + (reduced ? 120 : 450);
        el.scrollTo({ left: anchorScrollLeft, behavior: reduced ? 'auto' : 'smooth' });
      }
    };

    const onPointerDown = () => {
      pointerDownRef.current = true;
      if (settleTimer) window.clearTimeout(settleTimer);
    };
    const onPointerUp = () => {
      pointerDownRef.current = false;
      if (settleTimer) window.clearTimeout(settleTimer);
      settleTimer = window.setTimeout(trySnapToAnchor, 110);
    };
    const onScroll = () => {
      if (settleTimer) window.clearTimeout(settleTimer);
      if (!pointerDownRef.current) {
        settleTimer = window.setTimeout(trySnapToAnchor, 110);
      }
    };
    const onScrollEnd = () => {
      if (settleTimer) window.clearTimeout(settleTimer);
      trySnapToAnchor();
    };

    el.addEventListener('pointerdown', onPointerDown, { passive: true });
    window.addEventListener('pointerup', onPointerUp, { passive: true });
    window.addEventListener('pointercancel', onPointerUp, { passive: true });
    el.addEventListener('touchstart', onPointerDown, { passive: true });
    el.addEventListener('touchend', onPointerUp, { passive: true });
    el.addEventListener('scroll', onScroll, { passive: true });
    el.addEventListener('scrollend', onScrollEnd, { passive: true });

    return () => {
      if (settleTimer) window.clearTimeout(settleTimer);
      el.removeEventListener('pointerdown', onPointerDown);
      window.removeEventListener('pointerup', onPointerUp);
      window.removeEventListener('pointercancel', onPointerUp);
      el.removeEventListener('touchstart', onPointerDown);
      el.removeEventListener('touchend', onPointerUp);
      el.removeEventListener('scroll', onScroll);
      el.removeEventListener('scrollend', onScrollEnd);
    };
  }, [anchorScrollLeft, nowSlotIndex, slots.length, colPitch]);

  if (slots.length === 0) return null;

  const conditionText = mapWmoWeather(currentConditionWmoCode, true).description;
  const upcoming = stripHours.slice(Math.max(0, nowHourIndex), Math.max(0, nowHourIndex) + 24);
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
        <GlassCardHeader
          title="PREVISIÓ PER HORES"
          icon={<Clock size={13} />}
          trailing={
            <span style={{ fontSize: 11, fontWeight: 500, color: 'rgba(255,255,255,0.54)' }}>
              Vent en {unitText}
            </span>
          }
        />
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
        {slots.map((slot, idx) => {
          if (slot.kind === 'sun') {
            const label = slot.isSunrise ? 'Sortida' : 'Posta';
            return (
              <div
                key={`sun_${slot.isSunrise}_${slot.epochSeconds}_${idx}`}
                onClick={onSunEventClick ?? onHeaderClick}
                role="button"
                tabIndex={0}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') (onSunEventClick ?? onHeaderClick)();
                }}
                style={{
                  width: 62,
                  flexShrink: 0,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  padding: '7px 3px',
                  borderRadius: 14,
                  border: '0.5px solid transparent',
                  opacity: slot.isPast ? 0.52 : 1,
                  cursor: 'pointer',
                }}
              >
                <span className="tnum" style={{ fontSize: 13.5, fontWeight: 600, color: '#FFFFFF' }}>
                  {formatTimeInZone(slot.epochSeconds, timezone)}
                </span>
                <div style={{ marginTop: 8, width: 26, height: 26, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                  {slot.isSunrise ? (
                    <Sunrise size={24} color="#FFD60A" />
                  ) : (
                    <Sunset size={24} color="#FFD60A" />
                  )}
                </div>
                <div style={{ height: 15 }} />
                <span
                  style={{
                    marginTop: 4,
                    fontSize: 13.5,
                    lineHeight: '22px',
                    fontWeight: 600,
                    color: '#FFFFFF',
                    whiteSpace: 'nowrap',
                  }}
                >
                  {label}
                </span>
              </div>
            );
          }

          const hour = slot.forecast;
          const isNow = slot.isNow;
          const isPast = slot.isPast;
          const isDayBoundary = slot.isDayBoundary;
          const label = isNow ? 'Ara' : formatHourInZone(hour.epochSeconds, timezone);
          const blowDeg = (hour.windDirectionDegrees + 180) % 360;
          const windTint = hour.windSpeedKmh >= 30 ? 'rgba(147,213,255,0.92)' : 'rgba(255,255,255,0.62)';

          return (
            <div
              key={`hour_${hour.epochSeconds}_${idx}`}
              onClick={() => onHourClick(hour)}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') onHourClick(hour);
              }}
              style={{
                position: 'relative',
                width: 62,
                flexShrink: 0,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                padding: '7px 3px',
                borderRadius: 14,
                backgroundColor: isNow ? 'rgba(255,255,255,0.09)' : 'transparent',
                border: isNow ? '0.5px solid rgba(255,255,255,0.14)' : '0.5px solid transparent',
                opacity: isPast ? 0.52 : 1,
                cursor: 'pointer',
              }}
            >
              {isDayBoundary && (
                <span
                  aria-hidden="true"
                  style={{
                    position: 'absolute',
                    left: 0,
                    top: '16%',
                    bottom: '16%',
                    width: 1,
                    background: 'rgba(255,255,255,0.18)',
                    pointerEvents: 'none',
                  }}
                />
              )}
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
            </div>
          );
        })}
      </div>
    </GlassCard>
  );
};
