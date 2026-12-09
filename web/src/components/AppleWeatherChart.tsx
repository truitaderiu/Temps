import React, { useMemo, useRef } from 'react';
import { Navigation } from 'lucide-react';
import {
  aqiAccentColor,
  tempToThermalColor,
  uvAccentColor,
  weatherIconUrl,
} from '../domain/formatting';

export interface HourlyChartPoint {
  epochSeconds: number;
  hourLabel: string;
  fullTimeLabel: string;
  primaryValue: number;
  secondaryValue?: number | null;
  ghostValue?: number | null;
  bandMin?: number | null;
  bandMax?: number | null;
  aromeValue?: number | null;
  ecmwfValue?: number | null;
  iconValue?: number | null;
  isPastHour?: boolean;
  isCurrentHour?: boolean;
  weatherCode?: number | null;
  isDay?: boolean;
  windDirectionDeg?: number | null;
  barColor?: string | null;
}

export type AppleChartVisualMode =
  | 'THERMAL_CURVE'
  | 'DUAL_CURVE'
  | 'UV_SPECTRAL_CURVE'
  | 'EAQI_BARS'
  | 'PRECIP_BARS_WITH_PROB'
  | 'SINGLE_AREA_CURVE';

export interface AppleChartConfig {
  mode: AppleChartVisualMode;
  primaryColor: string;
  secondaryColor?: string;
  ghostColor?: string;
  yAxisFormatter?: (v: number) => string;
  fixedMinY?: number;
  fixedMaxY?: number;
  minYSpan?: number;
  yPadding?: number;
  referenceLineValue?: number;
  referenceLineLabel?: string;
  showHighLowCallouts?: boolean;
  showWeatherIconsStrip?: boolean;
  showWindArrowsStrip?: boolean;
  showUncertaintyBand?: boolean;
  showArome?: boolean;
  showEcmwf?: boolean;
  showIcon?: boolean;
  emptyMessage?: string;
  scrubHint?: string;
}

export const AROME_COLOR = '#5AC8FA';
export const ECMWF_COLOR = '#FFD60A';
export const ICON_EU_COLOR = '#BF5AF2';

export const AppleWeatherChartCard: React.FC<{
  points: HourlyChartPoint[];
  selectedIndex: number;
  config: AppleChartConfig;
  onIndexSelected: (idx: number) => void;
  headerLegend?: React.ReactNode;
}> = ({ points, selectedIndex, config, onIndexSelected, headerLegend }) => {
  const svgRef = useRef<SVGSVGElement | null>(null);
  const draggingRef = useRef(false);

  const W = 540;
  const H = 224;
  const leftPad = 14;
  const rightPad = 46;
  const topPad = 26;
  const bottomPad = 24;
  const plotW = W - leftPad - rightPad;
  const plotH = H - topPad - bottomPad;
  const baselineY = topPad + plotH;

  const { minY, maxY, ySpan } = useMemo(() => {
    if (config.fixedMinY !== undefined && config.fixedMaxY !== undefined) {
      return {
        minY: config.fixedMinY,
        maxY: config.fixedMaxY,
        ySpan: Math.max(0.5, config.fixedMaxY - config.fixedMinY),
      };
    }
    const vals: number[] = [];
    for (const p of points) {
      vals.push(p.primaryValue);
      if (config.mode === 'DUAL_CURVE' && p.secondaryValue != null) vals.push(p.secondaryValue);
      if (p.ghostValue != null) vals.push(p.ghostValue);
      if (config.showUncertaintyBand) {
        if (p.bandMin != null) vals.push(p.bandMin);
        if (p.bandMax != null) vals.push(p.bandMax);
      }
      if (config.showArome && p.aromeValue != null) vals.push(p.aromeValue);
      if (config.showEcmwf && p.ecmwfValue != null) vals.push(p.ecmwfValue);
      if (config.showIcon && p.iconValue != null) vals.push(p.iconValue);
    }
    const rawMin = vals.length ? Math.min(...vals) : 0;
    const rawMax = vals.length ? Math.max(...vals) : 10;
    const pad = config.yPadding ?? 1.5;
    const lo = config.fixedMinY !== undefined ? config.fixedMinY : Math.floor(rawMin - pad);
    const hiCand = config.fixedMaxY !== undefined ? config.fixedMaxY : Math.ceil(rawMax + pad);
    const hi = Math.max(lo + (config.minYSpan ?? 4), hiCand);
    return { minY: lo, maxY: hi, ySpan: Math.max(0.5, hi - lo) };
  }, [points, config]);

  const xFor = (i: number) =>
    points.length <= 1 ? leftPad + plotW / 2 : leftPad + (i / (points.length - 1)) * plotW;
  const yFor = (v: number) => {
    const f = Math.max(0, Math.min(1, (v - minY) / ySpan));
    return topPad + plotH * (1 - f);
  };

  const nowIndex = useMemo(() => points.findIndex((p) => p.isCurrentHour), [points]);
  const handoffIndex = useMemo(() => {
    if (!config.showArome && !config.showEcmwf) return -1;
    let lastArome = -1;
    points.forEach((p, idx) => {
      if (p.aromeValue != null) lastArome = idx;
    });
    return lastArome >= 0 && lastArome < points.length - 1 ? lastArome : -1;
  }, [points, config.showArome, config.showEcmwf]);

  const buildSmoothPath = (coords: Array<[number, number]>) => {
    if (coords.length === 0) return '';
    if (coords.length === 1) return `M ${coords[0][0].toFixed(1)} ${coords[0][1].toFixed(1)}`;
    let d = `M ${coords[0][0].toFixed(1)} ${coords[0][1].toFixed(1)}`;
    for (let i = 0; i < coords.length - 1; i++) {
      const [x0, y0] = coords[i];
      const [x1, y1] = coords[i + 1];
      const cx = (x0 + x1) / 2;
      d += ` C ${cx.toFixed(1)} ${y0.toFixed(1)}, ${cx.toFixed(1)} ${y1.toFixed(1)}, ${x1.toFixed(1)} ${y1.toFixed(1)}`;
    }
    return d;
  };

  const buildSparsePath = (getter: (p: HourlyChartPoint) => number | null | undefined) => {
    let full = '';
    let seg: Array<[number, number]> = [];
    const flush = () => {
      if (seg.length >= 2) full += (full ? ' ' : '') + buildSmoothPath(seg);
      seg = [];
    };
    points.forEach((p, idx) => {
      const v = getter(p);
      if (v != null && Number.isFinite(v)) seg.push([xFor(idx), yFor(v)]);
      else flush();
    });
    flush();
    return full;
  };

  const handlePointer = (e: React.PointerEvent<SVGSVGElement>) => {
    const svg = svgRef.current;
    if (!svg || points.length === 0) return;
    const rect = svg.getBoundingClientRect();
    const xSvg = ((e.clientX - rect.left) / rect.width) * W;
    const frac = Math.max(0, Math.min(1, (xSvg - leftPad) / plotW));
    const idx = Math.round(frac * (points.length - 1));
    onIndexSelected(Math.max(0, Math.min(points.length - 1, idx)));
  };

  if (points.length === 0) {
    return (
      <div style={cardStyle}>
        <div style={{ height: 180, display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 13.5, color: 'rgba(238,245,255,0.68)' }}>
          {config.emptyMessage ?? 'No hi ha dades horàries disponibles per a aquest dia.'}
        </div>
      </div>
    );
  }

  const safeIdx = Math.max(0, Math.min(points.length - 1, selectedIndex));
  const activePt = points[safeIdx];
  const primaryCoords: Array<[number, number]> = points.map((p, i) => [xFor(i), yFor(p.primaryValue)]);
  const mainCurve = buildSmoothPath(primaryCoords);
  const mainArea =
    primaryCoords.length >= 2
      ? `${mainCurve} L ${primaryCoords[primaryCoords.length - 1][0].toFixed(1)} ${baselineY.toFixed(1)} L ${primaryCoords[0][0].toFixed(1)} ${baselineY.toFixed(1)} Z`
      : '';

  const bandPath = useMemo(() => {
    if (!config.showUncertaintyBand || points.length < 2) return '';
    const valid = points
      .map((p, i) => ({ i, lo: p.bandMin, hi: p.bandMax }))
      .filter((x): x is { i: number; lo: number; hi: number } => x.lo != null && x.hi != null);
    if (valid.length < 2) return '';
    const up = valid.map((v, k) => `${k === 0 ? 'M' : 'L'} ${xFor(v.i).toFixed(1)} ${yFor(v.hi).toFixed(1)}`).join(' ');
    const down = [...valid].reverse().map((v) => `L ${xFor(v.i).toFixed(1)} ${yFor(v.lo).toFixed(1)}`).join(' ');
    return `${up} ${down} Z`;
  }, [points, config.showUncertaintyBand, minY, ySpan]);

  const nowX = nowIndex >= 0 ? xFor(nowIndex) : null;
  const maxIdx = points.reduce((b, p, i) => (p.primaryValue > points[b].primaryValue ? i : b), 0);
  const minIdx = points.reduce((b, p, i) => (p.primaryValue < points[b].primaryValue ? i : b), 0);

  // Unique SVG gradient ID
  const uid = useMemo(() => `ch_${Math.random().toString(36).slice(2, 8)}`, []);
  const thermalStops = useMemo(() => {
    const out: Array<{ off: string; color: string }> = [];
    for (let i = 0; i <= 8; i++) {
      const f = i / 8;
      const temp = maxY - ySpan * f;
      out.push({ off: `${(f * 100).toFixed(0)}%`, color: tempToThermalColor(temp) });
    }
    return out;
  }, [maxY, ySpan]);

  const uvStops = useMemo(() => {
    const out: Array<{ off: string; color: string }> = [];
    for (let i = 0; i <= 8; i++) {
      const f = i / 8;
      const uv = maxY - ySpan * f;
      out.push({ off: `${(f * 100).toFixed(0)}%`, color: uvAccentColor(uv) });
    }
    return out;
  }, [maxY, ySpan]);

  const strokeRef =
    config.mode === 'THERMAL_CURVE'
      ? `url(#${uid}_th_s)`
      : config.mode === 'UV_SPECTRAL_CURVE'
        ? `url(#${uid}_uv_s)`
        : config.primaryColor;

  const fillRef =
    config.mode === 'THERMAL_CURVE'
      ? `url(#${uid}_th_f)`
      : config.mode === 'UV_SPECTRAL_CURVE'
        ? `url(#${uid}_uv_f)`
        : `url(#${uid}_p_f)`;

  const selX = xFor(safeIdx);
  const selY = yFor(activePt.primaryValue);
  const dotAccent =
    activePt.barColor ??
    (config.mode === 'THERMAL_CURVE'
      ? tempToThermalColor(activePt.primaryValue)
      : config.mode === 'UV_SPECTRAL_CURVE'
        ? uvAccentColor(activePt.primaryValue)
        : config.primaryColor);

  const badgeText = activePt.isCurrentHour ? `Ara · ${activePt.fullTimeLabel}` : activePt.fullTimeLabel;
  const pillW = Math.max(50, badgeText.length * 6.4 + 14);
  const pillX = Math.max(leftPad, Math.min(leftPad + plotW - pillW, selX - pillW / 2));

  // X ticks at every 6 hours (00, 06, 12, 18) or evenly spaced
  const xTickIndices = useMemo(() => {
    const sixes = points
      .map((p, i) => ({ i, h: Number(p.hourLabel.slice(0, 2)) }))
      .filter((x) => !Number.isNaN(x.h) && x.h % 6 === 0)
      .map((x) => x.i);
    if (sixes.length >= 2) return sixes;
    const step = Math.max(1, Math.floor((points.length - 1) / 4));
    const arr: number[] = [];
    for (let i = 0; i < points.length; i += step) arr.push(i);
    return arr;
  }, [points]);

  // Top 3h strip items (icons or wind arrows)
  const stripIndices = useMemo(() => {
    const step = Math.max(1, Math.round(points.length / 8));
    const out: number[] = [];
    for (let i = 0; i < points.length; i += step) out.push(i);
    return out;
  }, [points.length]);

  const yFmt = config.yAxisFormatter ?? ((v: number) => `${Math.round(v)}`);

  return (
    <div>
      <div style={cardStyle}>
        {headerLegend && <div style={{ marginBottom: 4 }}>{headerLegend}</div>}

        {/* Optional top weather icons strip (every 3h on Temperature sheet) */}
        {config.showWeatherIconsStrip && (
          <div style={{ display: 'flex', justifyContent: 'space-between', padding: '0 38px 2px 10px' }}>
            {stripIndices.map((idx) => {
              const p = points[idx];
              return p.weatherCode != null ? (
                <img
                  key={idx}
                  src={weatherIconUrl(p.weatherCode, p.isDay !== false)}
                  alt=""
                  width={19}
                  height={19}
                  style={{ width: 19, height: 19, objectFit: 'contain' }}
                />
              ) : (
                <span key={idx} style={{ width: 19 }} />
              );
            })}
          </div>
        )}

        {/* Optional top wind arrows strip (every 3h on Wind sheet) */}
        {config.showWindArrowsStrip && (
          <div style={{ display: 'flex', justifyContent: 'space-between', padding: '0 38px 2px 10px' }}>
            {stripIndices.map((idx) => {
              const p = points[idx];
              const deg = ((p.windDirectionDeg ?? 0) + 180) % 360;
              return (
                <Navigation
                  key={idx}
                  size={12}
                  color="rgba(255,255,255,0.72)"
                  fill="rgba(255,255,255,0.72)"
                  style={{ transform: `rotate(${deg}deg)` }}
                />
              );
            })}
          </div>
        )}

        <svg
          ref={svgRef}
          viewBox={`0 0 ${W} ${H}`}
          style={{ width: '100%', height: 220, display: 'block', touchAction: 'none', cursor: 'crosshair' }}
          onPointerDown={(e) => {
            draggingRef.current = true;
            (e.target as Element).setPointerCapture(e.pointerId);
            handlePointer(e);
          }}
          onPointerMove={(e) => {
            if (draggingRef.current) handlePointer(e);
          }}
          onPointerUp={() => {
            draggingRef.current = false;
          }}
        >
          <defs>
            <linearGradient id={`${uid}_th_s`} x1="0" y1={topPad} x2="0" y2={baselineY} gradientUnits="userSpaceOnUse">
              {thermalStops.map((s) => (
                <stop key={s.off} offset={s.off} stopColor={s.color} />
              ))}
            </linearGradient>
            <linearGradient id={`${uid}_th_f`} x1="0" y1={topPad} x2="0" y2={baselineY} gradientUnits="userSpaceOnUse">
              {thermalStops.map((s) => (
                <stop key={s.off} offset={s.off} stopColor={s.color} stopOpacity="0.28" />
              ))}
            </linearGradient>
            <linearGradient id={`${uid}_uv_s`} x1="0" y1={topPad} x2="0" y2={baselineY} gradientUnits="userSpaceOnUse">
              {uvStops.map((s) => (
                <stop key={s.off} offset={s.off} stopColor={s.color} />
              ))}
            </linearGradient>
            <linearGradient id={`${uid}_uv_f`} x1="0" y1={topPad} x2="0" y2={baselineY} gradientUnits="userSpaceOnUse">
              {uvStops.map((s) => (
                <stop key={s.off} offset={s.off} stopColor={s.color} stopOpacity="0.34" />
              ))}
            </linearGradient>
            <linearGradient id={`${uid}_p_f`} x1="0" y1={topPad} x2="0" y2={baselineY} gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor={config.primaryColor} stopOpacity="0.32" />
              <stop offset="100%" stopColor={config.primaryColor} stopOpacity="0.02" />
            </linearGradient>
            <linearGradient id={`${uid}_band`} x1="0" y1={topPad} x2="0" y2={baselineY} gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor={AROME_COLOR} stopOpacity="0.25" />
              <stop offset="100%" stopColor={AROME_COLOR} stopOpacity="0.06" />
            </linearGradient>
            {nowX !== null && (
              <>
                <clipPath id={`${uid}_past`}>
                  <rect x={leftPad} y={topPad} width={Math.max(0, nowX - leftPad)} height={plotH} />
                </clipPath>
                <clipPath id={`${uid}_fut`}>
                  <rect x={nowX} y={topPad} width={Math.max(0, leftPad + plotW - nowX)} height={plotH} />
                </clipPath>
              </>
            )}
          </defs>

          {/* Horizontal Y grid & right labels */}
          {[0, 0.25, 0.5, 0.75, 1].map((f, i) => {
            const y = topPad + plotH * f;
            const v = maxY - ySpan * f;
            return (
              <g key={i}>
                <line
                  x1={leftPad}
                  y1={y}
                  x2={leftPad + plotW}
                  y2={y}
                  stroke={i === 4 ? 'rgba(255,255,255,0.20)' : 'rgba(255,255,255,0.10)'}
                  strokeWidth="0.9"
                />
                <text x={leftPad + plotW + 6} y={y + 3.5} fontSize="10" fill="rgba(255,255,255,0.54)">
                  {yFmt(v)}
                </text>
              </g>
            );
          })}

          {/* Vertical X grid */}
          {xTickIndices.map((idx) => {
            const tx = xFor(idx);
            return (
              <g key={idx}>
                <line x1={tx} y1={topPad} x2={tx} y2={baselineY} stroke="rgba(255,255,255,0.11)" strokeDasharray="4 4" />
                <text x={tx} y={baselineY + 15} textAnchor="middle" fontSize="10" fill="rgba(255,255,255,0.54)">
                  {points[idx].hourLabel.slice(0, 2)}h
                </text>
              </g>
            );
          })}

          {/* Optional Reference Line (e.g. 1013.25 hPa) */}
          {config.referenceLineValue !== undefined &&
            config.referenceLineValue >= minY &&
            config.referenceLineValue <= maxY && (
              <g>
                <line
                  x1={leftPad}
                  y1={yFor(config.referenceLineValue)}
                  x2={leftPad + plotW}
                  y2={yFor(config.referenceLineValue)}
                  stroke="rgba(255,255,255,0.34)"
                  strokeDasharray="7 4"
                />
                {config.referenceLineLabel && (
                  <text
                    x={leftPad + 4}
                    y={yFor(config.referenceLineValue) - 4}
                    fontSize="9.5"
                    fill="rgba(255,255,255,0.68)"
                  >
                    {config.referenceLineLabel}
                  </text>
                )}
              </g>
            )}

          {/* Past hours subtle backdrop */}
          {nowX !== null && nowX > leftPad && (
            <rect x={leftPad} y={topPad} width={nowX - leftPad} height={plotH} fill="rgba(0,0,0,0.16)" />
          )}

          {/* 48h ECMWF Handoff Marker */}
          {handoffIndex >= 0 && (
            <g>
              <line
                x1={xFor(handoffIndex)}
                y1={topPad}
                x2={xFor(handoffIndex)}
                y2={baselineY}
                stroke={ECMWF_COLOR}
                strokeOpacity="0.55"
                strokeDasharray="6 4"
              />
              <text
                x={Math.min(leftPad + plotW - 64, xFor(handoffIndex) + 4)}
                y={topPad + 11}
                fontSize="9.5"
                fill={ECMWF_COLOR}
              >
                48 h · ECMWF
              </text>
            </g>
          )}

          {/* Uncertainty band (AROME cyan tinted gradient, matching Android!) */}
          {bandPath && <path d={bandPath} fill={`url(#${uid}_band)`} />}

          {/* Yesterday Ghost Curve */}
          {points.some((p) => p.ghostValue != null) && (
            <path
              d={buildSparsePath((p) => p.ghostValue)}
              fill="none"
              stroke={config.ghostColor ?? 'rgba(255,255,255,0.32)'}
              strokeWidth="1.5"
              strokeDasharray="5 4"
            />
          )}

          {/* Primary Data Series */}
          {config.mode === 'PRECIP_BARS_WITH_PROB' || config.mode === 'EAQI_BARS' ? (
            <>
              {points.map((pt, i) => {
                const bw = Math.max(6, (plotW / Math.max(1, points.length)) * 0.62);
                const x = xFor(i) - bw / 2;
                const y = yFor(pt.primaryValue);
                const h = Math.max(pt.primaryValue > 0 ? 3 : 0, baselineY - y);
                const col =
                  config.mode === 'EAQI_BARS'
                    ? pt.barColor ?? aqiAccentColor(Math.round(pt.primaryValue))
                    : pt.barColor ??
                      (pt.primaryValue >= 7.6 ? '#5E5CE6' : pt.primaryValue >= 2.5 ? '#0A84FF' : '#5AC8FA');
                return (
                  <rect
                    key={i}
                    x={x}
                    y={y}
                    width={bw}
                    height={h}
                    rx={3}
                    fill={col}
                    fillOpacity={pt.isPastHour ? 0.4 : 0.88}
                  />
                );
              })}

              {/* Probability % dashed overlay for PRECIP_BARS_WITH_PROB */}
              {config.mode === 'PRECIP_BARS_WITH_PROB' && (
                <path
                  d={buildSmoothPath(
                    points.map((p, i) => [
                      xFor(i),
                      topPad + plotH * (1 - Math.max(0, Math.min(1, (p.secondaryValue ?? 0) / 100))),
                    ]),
                  )}
                  fill="none"
                  stroke="rgba(125,211,252,0.65)"
                  strokeWidth="1.6"
                  strokeDasharray="5 4"
                />
              )}
            </>
          ) : (
            <>
              {nowX !== null ? (
                <>
                  <g clipPath={`url(#${uid}_past)`} opacity="0.42">
                    {mainArea && <path d={mainArea} fill={fillRef} />}
                    <path d={mainCurve} fill="none" stroke={strokeRef} strokeWidth="2.8" strokeLinecap="round" />
                  </g>
                  <g clipPath={`url(#${uid}_fut)`}>
                    {mainArea && <path d={mainArea} fill={fillRef} />}
                    <path d={mainCurve} fill="none" stroke={strokeRef} strokeWidth="2.8" strokeLinecap="round" />
                  </g>
                </>
              ) : (
                <>
                  {mainArea && <path d={mainArea} fill={fillRef} />}
                  <path d={mainCurve} fill="none" stroke={strokeRef} strokeWidth="2.8" strokeLinecap="round" />
                </>
              )}

              {/* Secondary dashed curve for DUAL_CURVE */}
              {config.mode === 'DUAL_CURVE' && (
                <path
                  d={buildSparsePath((p) => p.secondaryValue)}
                  fill="none"
                  stroke={config.secondaryColor ?? 'rgba(255,255,255,0.56)'}
                  strokeWidth="1.7"
                  strokeDasharray="5 4"
                />
              )}
            </>
          )}

          {/* Mode Meteoròleg Overlays — DRAWN ON TOP with exact Android colors! */}
          {config.showArome && (
            <path
              d={buildSparsePath((p) => p.aromeValue)}
              fill="none"
              stroke={AROME_COLOR}
              strokeWidth="2.2"
              strokeLinecap="round"
            />
          )}
          {config.showEcmwf && (
            <path
              d={buildSparsePath((p) => p.ecmwfValue)}
              fill="none"
              stroke={ECMWF_COLOR}
              strokeWidth="2.0"
              strokeLinecap="round"
            />
          )}
          {config.showIcon && (
            <path
              d={buildSparsePath((p) => p.iconValue)}
              fill="none"
              stroke={ICON_EU_COLOR}
              strokeWidth="1.9"
              strokeLinecap="round"
            />
          )}

          {/* High 'M' & Low 'm' Callouts */}
          {config.showHighLowCallouts && points.length >= 3 && (
            <>
              <text
                x={xFor(maxIdx)}
                y={Math.max(topPad + 11, yFor(points[maxIdx].primaryValue) - 7)}
                textAnchor="middle"
                fontSize="10.5"
                fontWeight="700"
                fill="rgba(255,255,255,0.88)"
              >
                M
              </text>
              {minIdx !== maxIdx && (
                <text
                  x={xFor(minIdx)}
                  y={Math.min(baselineY - 4, yFor(points[minIdx].primaryValue) + 14)}
                  textAnchor="middle"
                  fontSize="10.5"
                  fontWeight="700"
                  fill="rgba(255,255,255,0.72)"
                >
                  m
                </text>
              )}
            </>
          )}

          {/* Dotted vertical "Ara" line */}
          {nowIndex >= 0 && nowX !== null && (
            <g>
              <line x1={nowX} y1={topPad} x2={nowX} y2={baselineY} stroke="rgba(255,255,255,0.48)" strokeDasharray="3 4" />
              <circle cx={nowX} cy={yFor(points[nowIndex].primaryValue)} r="6.5" fill="rgba(255,255,255,0.25)" />
              <circle cx={nowX} cy={yFor(points[nowIndex].primaryValue)} r="3.4" fill="#FFFFFF" />
            </g>
          )}

          {/* Active Interactive Scrub Cursor + Floating White Time Pill */}
          <g>
            <line x1={selX} y1={topPad} x2={selX} y2={baselineY} stroke="rgba(255,255,255,0.82)" strokeWidth="1.4" />
            <rect x={pillX} y={3} width={pillW} height={18} rx={9} fill="rgba(255,255,255,0.94)" />
            <text
              x={pillX + pillW / 2}
              y={15}
              textAnchor="middle"
              fontSize="10"
              fontWeight="600"
              fill="#0E1420"
            >
              {badgeText}
            </text>
            <circle cx={selX} cy={selY} r="9.5" fill={dotAccent} fillOpacity="0.36" />
            <circle cx={selX} cy={selY} r="5" fill="#FFFFFF" />
            <circle cx={selX} cy={selY} r="2.6" fill={dotAccent} />
          </g>
        </svg>
      </div>
      <div style={{ fontSize: 11, color: 'rgba(255,255,255,0.48)', marginTop: 6, paddingLeft: 4 }}>
        {config.scrubHint ?? 'Arrossega pel gràfic per inspeccionar cada hora'}
      </div>
    </div>
  );
};

const cardStyle: React.CSSProperties = {
  background: 'var(--sheet-card-bg)',
  border: '0.5px solid var(--sheet-card-border)',
  borderRadius: 18,
  padding: '10px 8px',
};
