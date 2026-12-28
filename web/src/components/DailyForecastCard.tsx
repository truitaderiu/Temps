import React, { useMemo } from 'react';
import { Calendar } from 'lucide-react';
import type { DailyForecast } from '../domain/models';
import { dayNumberFromIso, tempToThermalColor, weatherIconUrl } from '../domain/formatting';
import { GlassCard, GlassCardHeader, GlassDivider } from './GlassCard';

export const DailyForecastCard: React.FC<{
  daily: DailyForecast[];
  currentTemp: number;
  onDayClick: (dayIndex: number) => void;
}> = ({ daily, currentTemp, onDayClick }) => {
  const visibleDays = useMemo(() => daily.slice(0, 10), [daily]);

  const { globalMin, globalSpan, gradientCss } = useMemo(() => {
    if (visibleDays.length === 0) {
      return { globalMin: 0, globalSpan: 1, gradientCss: '#5AC8FA' };
    }
    const min = Math.min(...visibleDays.map((d) => d.tempMin));
    const max = Math.max(...visibleDays.map((d) => d.tempMax));
    const span = Math.max(1, max - min);
    const stops: string[] = [];
    for (let i = 0; i <= 8; i++) {
      const t = min + (span * i) / 8;
      stops.push(`${tempToThermalColor(t)} ${(i / 8) * 100}%`);
    }
    return { globalMin: min, globalSpan: span, gradientCss: `linear-gradient(90deg, ${stops.join(', ')})` };
  }, [visibleDays]);

  if (visibleDays.length === 0) return null;

  return (
    <GlassCard padding="12px 14px">
      <GlassCardHeader title="PREVISIÓ A 10 DIES" icon={<Calendar size={13} />} />
      <div style={{ height: 8 }} />

      {visibleDays.map((day, idx) => {
        const isToday = idx === 0;
        const dayNum = dayNumberFromIso(day.dateIso);
        const startFrac = Math.max(0, Math.min(1, (day.tempMin - globalMin) / globalSpan));
        const endFrac = Math.max(startFrac, Math.min(1, (day.tempMax - globalMin) / globalSpan));
        const widthPct = Math.max(5, (endFrac - startFrac) * 100);
        const leftPct = Math.min(100 - widthPct, startFrac * 100);

        const curFrac = isToday
          ? Math.max(startFrac, Math.min(endFrac, (currentTemp - globalMin) / globalSpan))
          : null;

        return (
          <React.Fragment key={day.dateIso}>
            <GlassDivider />
            <div
              onClick={() => onDayClick(idx)}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') onDayClick(idx);
              }}
              style={{
                display: 'flex',
                alignItems: 'center',
                padding: '9px 2px',
                cursor: 'pointer',
                borderRadius: 10,
              }}
            >
              <span
                style={{
                  width: 68,
                  fontSize: 17.5,
                  fontWeight: isToday ? 600 : 500,
                  color: '#FFFFFF',
                  flexShrink: 0,
                  whiteSpace: 'nowrap',
                }}
              >
                {isToday ? 'Avui' : day.dayLabel}
                {dayNum && (
                  <span
                    className="tnum"
                    style={{
                      fontSize: 12.5,
                      fontWeight: 500,
                      color: 'rgba(255,255,255,0.52)',
                      marginLeft: 4,
                    }}
                  >
                    {dayNum}
                  </span>
                )}
              </span>

              <div
                style={{
                  width: 42,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  flexShrink: 0,
                }}
              >
                <img
                  src={weatherIconUrl(day.weatherCode, true)}
                  alt=""
                  width={26}
                  height={26}
                  loading="lazy"
                  style={{ width: 26, height: 26, objectFit: 'contain' }}
                />
                {day.precipProbabilityMax >= 15 && (
                  <span
                    className="tnum"
                    style={{
                      fontSize: 11,
                      fontWeight: 600,
                      color: '#5AC8FA',
                      lineHeight: '13px',
                    }}
                  >
                    {day.precipProbabilityMax}%
                  </span>
                )}
              </div>

              <span
                className="tnum"
                style={{
                  width: 36,
                  textAlign: 'right',
                  fontSize: 17.5,
                  fontWeight: 500,
                  color: 'rgba(255,255,255,0.56)',
                  flexShrink: 0,
                }}
              >
                {Math.round(day.tempMin)}°
              </span>

              <div
                style={{
                  flex: 1,
                  margin: '0 8px',
                  height: 14,
                  position: 'relative',
                  display: 'flex',
                  alignItems: 'center',
                }}
              >
                {/* Background track */}
                <div
                  style={{
                    width: '100%',
                    height: 5,
                    borderRadius: 999,
                    background: 'rgba(0, 0, 0, 0.24)',
                    position: 'relative',
                    overflow: 'hidden',
                  }}
                >
                  {/* Full spectrum clipped to [leftPct..leftPct+widthPct] */}
                  <div
                    style={{
                      position: 'absolute',
                      inset: 0,
                      background: gradientCss,
                      clipPath: `inset(0 ${Math.max(0, 100 - (leftPct + widthPct))}% 0 ${leftPct}% round 999px)`,
                    }}
                  />
                </div>

                {/* Current temp white dot on Today */}
                {curFrac !== null && (
                  <div
                    style={{
                      position: 'absolute',
                      left: `calc(${curFrac * 100}% - 4px)`,
                      width: 8,
                      height: 8,
                      borderRadius: '50%',
                      backgroundColor: '#FFFFFF',
                      boxShadow: '0 0 0 2px rgba(10, 22, 45, 0.85)',
                    }}
                  />
                )}
              </div>

              <span
                className="tnum"
                style={{
                  width: 36,
                  textAlign: 'right',
                  fontSize: 17.5,
                  fontWeight: 500,
                  color: '#FFFFFF',
                  flexShrink: 0,
                }}
              >
                {Math.round(day.tempMax)}°
              </span>
            </div>
          </React.Fragment>
        );
      })}
    </GlassCard>
  );
};
