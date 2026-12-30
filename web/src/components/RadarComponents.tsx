import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  Check,
  CloudRain,
  Crosshair,
  Layers,
  MapPin,
  Minus,
  Pause,
  Play,
  Plus,
  Radio,
  RefreshCw,
  Thermometer,
  Wind,
  X,
} from 'lucide-react';
import type {
  GeoBounds,
  RadarFrame,
  RadarTimeline,
  SavedCity,
  SpatialGridData,
  WeatherMapLayer,
  WindUnit,
  XemaMapDisplayMode,
  XemaMapStation,
  XemaStationHistory,
} from '../domain/models';
import {
  fetchAllXemaMapStations,
  fetchPinPreview,
  fetchSpatialGrid,
  fetchXemaStationHistory24h,
  reverseGeocode,
} from '../data/api';
import {
  formatDecimal1,
  formatTimeInZone,
  formatWindSpeedValue,
  formatWindWithUnit,
  tempToThermalColor,
  weatherIconUrl,
} from '../domain/formatting';
import { XemaMapStationCard } from './XemaMapStationCard';

type BasemapStyle = 'DARK_SATELLITE' | 'DARK_GRAY' | 'TOPO';

type MapTimelineStep =
  | { kind: 'radar'; frame: RadarFrame; epochSeconds: number; isLiveRadar: boolean }
  | { kind: 'grid'; sliceIndex: number; epochSeconds: number; isLiveRadar: false };

// Web Mercator Slippy Tile math
function lonToTileX(lon: number, z: number): number {
  return ((lon + 180) / 360) * Math.pow(2, z);
}

function latToTileY(lat: number, z: number): number {
  const rad = (Math.max(-85.05, Math.min(85.05, lat)) * Math.PI) / 180;
  return ((1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2) * Math.pow(2, z);
}

function tileXToLon(x: number, z: number): number {
  return (x / Math.pow(2, z)) * 360 - 180;
}

function tileYToLat(y: number, z: number): number {
  const n = Math.PI - (2 * Math.PI * y) / Math.pow(2, z);
  return (180 / Math.PI) * Math.atan(0.5 * (Math.exp(n) - Math.exp(-n)));
}

// Shared tile image cache
const tileImgCache = new Map<string, HTMLImageElement>();
// Cached offscreen canvases per (SpatialGridData, frameIndex) so panning is 60fps
const spatialGridCanvasCache = new WeakMap<SpatialGridData, Map<number, HTMLCanvasElement>>();

function getCachedGridCanvas(grid: SpatialGridData, fIdx: number): HTMLCanvasElement | null {
  let byFrame = spatialGridCanvasCache.get(grid);
  if (!byFrame) {
    byFrame = new Map();
    spatialGridCanvasCache.set(grid, byFrame);
  }
  const existing = byFrame.get(fIdx);
  if (existing) return existing;

  const vals = grid.values[fIdx];
  if (!vals) return null;
  const { rows, cols, layer } = grid;
  const off = document.createElement('canvas');
  off.width = 84;
  off.height = 84;
  const octx = off.getContext('2d');
  if (!octx) return null;

  const imgData = octx.createImageData(84, 84);
  for (let py = 0; py < 84; py++) {
    const fy = (py / 83) * (rows - 1);
    const r0 = Math.floor(fy);
    const r1 = Math.min(rows - 1, r0 + 1);
    const ty = fy - r0;
    for (let px = 0; px < 84; px++) {
      const fx = (px / 83) * (cols - 1);
      const c0 = Math.floor(fx);
      const c1 = Math.min(cols - 1, c0 + 1);
      const tx = fx - c0;
      const v =
        (vals[r0 * cols + c0] * (1 - tx) + vals[r0 * cols + c1] * tx) * (1 - ty) +
        (vals[r1 * cols + c0] * (1 - tx) + vals[r1 * cols + c1] * tx) * ty;
      if (!Number.isFinite(v)) continue;
      const [cr, cg, cb, ca] = gridValueToRgba(layer, v);
      const idx = (py * 84 + px) * 4;
      imgData.data[idx] = cr;
      imgData.data[idx + 1] = cg;
      imgData.data[idx + 2] = cb;
      imgData.data[idx + 3] = ca;
    }
  }
  octx.putImageData(imgData, 0, 0);
  byFrame.set(fIdx, off);
  return off;
}
function getTileImage(url: string, onLoad: () => void): HTMLImageElement | null {
  const existing = tileImgCache.get(url);
  if (existing) {
    if (existing.complete && existing.naturalWidth > 0) return existing;
    return null;
  }
  if (tileImgCache.size > 500) {
    const firstKey = tileImgCache.keys().next().value;
    if (firstKey) tileImgCache.delete(firstKey);
  }
  const img = new Image();
  img.crossOrigin = 'anonymous';
  img.onload = onLoad;
  img.src = url;
  tileImgCache.set(url, img);
  return null;
}

function basemapTileUrl(style: BasemapStyle, z: number, x: number, y: number): string {
  if (style === 'DARK_SATELLITE') {
    return `https://services.arcgisonline.com/arcgis/rest/services/World_Imagery/MapServer/tile/${z}/${y}/${x}`;
  }
  if (style === 'TOPO') {
    return `https://services.arcgisonline.com/arcgis/rest/services/World_Topo_Map/MapServer/tile/${z}/${y}/${x}`;
  }
  return `https://services.arcgisonline.com/arcgis/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/${z}/${y}/${x}`;
}

function referenceLabelTileUrl(style: BasemapStyle, z: number, x: number, y: number): string | null {
  if (style === 'TOPO') return null;
  if (style === 'DARK_SATELLITE') {
    return `https://services.arcgisonline.com/arcgis/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/${z}/${y}/${x}`;
  }
  return `https://services.arcgisonline.com/arcgis/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/${z}/${y}/${x}`;
}

function sampleGridAt(grid: SpatialGridData, sliceIdx: number, lat: number, lon: number): number | null {
  const vals = grid.values[sliceIdx];
  if (!vals) return null;
  const { bounds, rows, cols } = grid;
  const fx = ((lon - bounds.minLon) / Math.max(1e-6, bounds.maxLon - bounds.minLon)) * (cols - 1);
  const fy = ((bounds.maxLat - lat) / Math.max(1e-6, bounds.maxLat - bounds.minLat)) * (rows - 1);
  if (fx < 0 || fx > cols - 1 || fy < 0 || fy > rows - 1) return null;
  const c0 = Math.floor(fx);
  const r0 = Math.floor(fy);
  const c1 = Math.min(cols - 1, c0 + 1);
  const r1 = Math.min(rows - 1, r0 + 1);
  const tx = fx - c0;
  const ty = fy - r0;
  const v =
    (vals[r0 * cols + c0] * (1 - tx) + vals[r0 * cols + c1] * tx) * (1 - ty) +
    (vals[r1 * cols + c0] * (1 - tx) + vals[r1 * cols + c1] * tx) * ty;
  return Number.isFinite(v) ? v : null;
}

function gridValueToRgba(layer: WeatherMapLayer, v: number): [number, number, number, number] {
  if (layer === 'PRECIPITATION') {
    if (v < 0.08) return [0, 0, 0, 0];
    if (v < 0.5) return [100, 210, 255, Math.round(90 + (v / 0.5) * 65)];
    if (v < 2.0) return [56, 182, 255, 170];
    if (v < 5.0) return [26, 108, 232, 190];
    if (v < 10.0) return [245, 196, 0, 200];
    if (v < 20.0) return [255, 107, 0, 210];
    return [229, 25, 55, 220];
  }
  if (layer === 'TEMPERATURE') {
    const css = tempToThermalColor(v);
    const m = css.match(/\d+/g);
    return m ? [Number(m[0]), Number(m[1]), Number(m[2]), 145] : [90, 200, 250, 145];
  }
  if (layer === 'WIND') {
    if (v < 10) return [26, 58, 82, 95];
    if (v < 20) return [27, 94, 122, 125];
    if (v < 35) return [34, 184, 207, 150];
    if (v < 55) return [56, 217, 169, 165];
    if (v < 75) return [255, 176, 32, 185];
    return [230, 53, 153, 200];
  }
  if (layer === 'AIR_QUALITY') {
    if (v <= 20) return [76, 230, 200, 125];
    if (v <= 40) return [163, 230, 53, 138];
    if (v <= 60) return [250, 204, 21, 152];
    if (v <= 80) return [251, 146, 60, 168];
    if (v <= 100) return [239, 68, 68, 185];
    return [147, 51, 234, 195];
  }
  return [0, 0, 0, 0];
}

function xemaAccentHex(entry: XemaMapStation, mode: XemaMapDisplayMode): string {
  const obs = entry.observation;
  if (mode === 'DOTS') {
    if ((obs.precipitationMm ?? 0) > 0) return '#38B6FF';
    return obs.temperatureC !== null ? tempToThermalColor(obs.temperatureC) : '#34C759';
  }
  if (mode === 'TEMPERATURE') {
    return obs.temperatureC !== null ? tempToThermalColor(obs.temperatureC) : '#94A3B8';
  }
  if (mode === 'PRECIPITATION') {
    const p = obs.precipitationMm ?? 0;
    if (p <= 0) return '#64748B';
    if (p < 1) return '#64D2FF';
    if (p < 5) return '#2563EB';
    if (p < 15) return '#FACC15';
    return '#EF4444';
  }
  if (mode === 'WIND') {
    const w = obs.windSpeedKmh ?? 0;
    if (w < 15) return '#38BDF8';
    if (w < 30) return '#34D399';
    if (w < 50) return '#FBBF24';
    return '#F43F5E';
  }
  if (mode === 'HUMIDITY') {
    const h = obs.humidityPercent ?? 50;
    if (h >= 90) return '#38BDF8';
    if (h >= 70) return '#2DD4BF';
    if (h >= 40) return '#94A3B8';
    return '#F59E0B';
  }
  const s = obs.snowDepthCm ?? 0;
  if (s <= 0) return '#64748B';
  if (s < 20) return '#BAE6FD';
  if (s < 60) return '#60A5FA';
  return '#C084FC';
}

function xemaHasActiveValue(entry: XemaMapStation, mode: XemaMapDisplayMode): boolean {
  const obs = entry.observation;
  if (mode === 'DOTS') return obs.temperatureC !== null || (obs.precipitationMm ?? 0) > 0;
  if (mode === 'TEMPERATURE') return obs.temperatureC !== null;
  if (mode === 'PRECIPITATION') return (obs.precipitationMm ?? 0) > 0;
  if (mode === 'WIND') return obs.windSpeedKmh !== null;
  if (mode === 'HUMIDITY') return obs.humidityPercent !== null;
  if (mode === 'SNOW') return (obs.snowDepthCm ?? 0) > 0;
  return false;
}

function formatXemaPillText(entry: XemaMapStation, mode: XemaMapDisplayMode, windUnit: WindUnit): string | null {
  const obs = entry.observation;
  if (mode === 'TEMPERATURE' && obs.temperatureC !== null) {
    return `${Math.abs(obs.temperatureC) < 10 ? formatDecimal1(obs.temperatureC) : Math.round(obs.temperatureC)}°`;
  }
  if (mode === 'PRECIPITATION' && obs.precipitationMm !== null) {
    return formatDecimal1(obs.precipitationMm);
  }
  if (mode === 'WIND' && obs.windSpeedKmh !== null) {
    let arrow = '';
    if (obs.windDirectionDeg !== null) {
      const toDeg = (((obs.windDirectionDeg + 180) % 360) + 360) % 360;
      const glyphs = ['↑', '↗', '→', '↘', '↓', '↙', '←', '↖'];
      arrow = ` ${glyphs[Math.floor((toDeg + 22.5) / 45) % 8]}`;
    }
    return `${formatWindSpeedValue(obs.windSpeedKmh, windUnit)}${arrow}`;
  }
  if (mode === 'HUMIDITY' && obs.humidityPercent !== null) return `${obs.humidityPercent}%`;
  if (mode === 'SNOW' && obs.snowDepthCm !== null) return `${Math.round(obs.snowDepthCm)} cm`;
  return null;
}

function drawXemaDot(ctx: CanvasRenderingContext2D, x: number, y: number, color: string, selected: boolean, active: boolean) {
  ctx.beginPath();
  ctx.arc(x, y, selected ? 9.5 : active ? 5.6 : 3.8, 0, Math.PI * 2);
  ctx.fillStyle = selected ? 'rgba(255,255,255,0.96)' : 'rgba(5,10,20,0.72)';
  ctx.fill();

  ctx.beginPath();
  ctx.arc(x, y, selected ? 6.4 : active ? 4.0 : 2.6, 0, Math.PI * 2);
  ctx.fillStyle = color;
  ctx.fill();

  if (selected) {
    ctx.beginPath();
    ctx.arc(x, y, 12.5, 0, Math.PI * 2);
    ctx.lineWidth = 1.6;
    ctx.strokeStyle = '#5AC8FA';
    ctx.stroke();
  }
}

function drawXemaPill(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  label: string,
  color: string,
  selected: boolean,
) {
  ctx.font = `${selected ? '600 12px' : '600 10.5px'} -apple-system, BlinkMacSystemFont, sans-serif`;
  const textW = ctx.measureText(label).width;
  const dotR = selected ? 3.2 : 2.5;
  const gap = 4.5;
  const padH = selected ? 7.5 : 6;
  const pillW = padH * 2 + dotR * 2 + gap + textW;
  const pillH = selected ? 22 : 19;

  ctx.fillStyle = selected ? 'rgba(10, 26, 48, 0.96)' : 'rgba(12, 20, 36, 0.86)';
  ctx.beginPath();
  ctx.roundRect(x - pillW / 2, y - pillH / 2, pillW, pillH, pillH / 2);
  ctx.fill();
  ctx.strokeStyle = selected ? '#5AC8FA' : 'rgba(255,255,255,0.34)';
  ctx.lineWidth = selected ? 1.5 : 0.85;
  ctx.stroke();

  const dotCx = x - pillW / 2 + padH + dotR;
  ctx.beginPath();
  ctx.arc(dotCx, y, dotR, 0, Math.PI * 2);
  ctx.fillStyle = color;
  ctx.fill();

  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillStyle = '#FFFFFF';
  ctx.fillText(label, dotCx + dotR + gap, y + 0.5);
}

function hitTestXemaStation(params: {
  x: number;
  y: number;
  width: number;
  height: number;
  centerLat: number;
  centerLon: number;
  zoom: number;
  stations: XemaMapStation[];
  mode: XemaMapDisplayMode;
}): XemaMapStation | null {
  const { x, y, width, height, centerLat, centerLon, zoom, stations, mode } = params;
  if (mode === 'OFF' || stations.length === 0) return null;
  const z = Math.max(3, Math.min(13, Math.round(zoom)));
  const tileSize = 256 * Math.pow(2, zoom - z);
  const centerTX = lonToTileX(centerLon, z);
  const centerTY = latToTileY(centerLat, z);

  let best: XemaMapStation | null = null;
  let bestScore = 24;
  for (const entry of stations) {
    const px = width / 2 + (lonToTileX(entry.station.longitude, z) - centerTX) * tileSize;
    const py = height / 2 + (latToTileY(entry.station.latitude, z) - centerTY) * tileSize;
    const dist = Math.hypot(x - px, y - py);
    if (dist > 24) continue;
    const score = xemaHasActiveValue(entry, mode) ? dist * 0.85 : dist;
    if (score < bestScore) {
      bestScore = score;
      best = entry;
    }
  }
  return best;
}

function renderTiledMap(params: {
  ctx: CanvasRenderingContext2D;
  width: number;
  height: number;
  centerLat: number;
  centerLon: number;
  zoom: number;
  basemapStyle: BasemapStyle;
  radarHost?: string;
  radarPath?: string | null;
  spatialGrid?: SpatialGridData | null;
  spatialFrameIdx?: number | null;
  showTempPills?: boolean;
  xemaStations?: XemaMapStation[];
  xemaMode?: XemaMapDisplayMode;
  selectedXemaCode?: string | null;
  windUnit?: WindUnit;
  markerLat?: number;
  markerLon?: number;
  onTileLoaded: () => void;
}) {
  const {
    ctx,
    width,
    height,
    centerLat,
    centerLon,
    zoom,
    basemapStyle,
    radarHost,
    radarPath,
    spatialGrid,
    spatialFrameIdx = null,
    showTempPills = false,
    xemaStations = [],
    xemaMode = 'OFF',
    selectedXemaCode = null,
    windUnit = 'KMH',
    markerLat,
    markerLon,
    onTileLoaded,
  } = params;

  ctx.fillStyle = '#141820';
  ctx.fillRect(0, 0, width, height);

  const z = Math.max(3, Math.min(13, Math.round(zoom)));
  const scale = Math.pow(2, zoom - z);
  const tileSize = 256 * scale;
  const maxTile = Math.pow(2, z);

  const centerTX = lonToTileX(centerLon, z);
  const centerTY = latToTileY(centerLat, z);

  const minTX = Math.floor(centerTX - width / (2 * tileSize)) - 1;
  const maxTX = Math.ceil(centerTX + width / (2 * tileSize)) + 1;
  const minTY = Math.max(0, Math.floor(centerTY - height / (2 * tileSize)) - 1);
  const maxTY = Math.min(maxTile - 1, Math.ceil(centerTY + height / (2 * tileSize)) + 1);

  // Layer 1: Basemap tiles (avoid ctx.filter which forces slow software rasterization!)
  for (let ty = minTY; ty <= maxTY; ty++) {
    for (let tx = minTX; tx <= maxTX; tx++) {
      const wx = ((tx % maxTile) + maxTile) % maxTile;
      const dx = width / 2 + (tx - centerTX) * tileSize;
      const dy = height / 2 + (ty - centerTY) * tileSize;
      const img = getTileImage(basemapTileUrl(basemapStyle, z, wx, ty), onTileLoaded);
      if (img) ctx.drawImage(img, dx, dy, tileSize + 0.5, tileSize + 0.5);
    }
  }
  if (basemapStyle === 'DARK_SATELLITE') {
    ctx.fillStyle = 'rgba(6, 12, 24, 0.36)';
    ctx.fillRect(0, 0, width, height);
  }

  // Layer 2A: RainViewer Live Radar Tiles (clamped z <= 7 with overzoom crop)
  if (radarHost && radarPath) {
    const rz = Math.min(z, 7);
    const dz = z - rz;
    const factor = Math.pow(2, dz);
    ctx.save();
    ctx.globalAlpha = 0.78;
    for (let ty = minTY; ty <= maxTY; ty++) {
      for (let tx = minTX; tx <= maxTX; tx++) {
        const wx = ((tx % maxTile) + maxTile) % maxTile;
        const rx = Math.floor(wx / factor);
        const ry = Math.floor(ty / factor);
        const url = `${radarHost}${radarPath}/512/${rz}/${rx}/${ry}/2/1_1.png`;
        const img = getTileImage(url, onTileLoaded);
        if (img) {
          const dx = width / 2 + (tx - centerTX) * tileSize;
          const dy = height / 2 + (ty - centerTY) * tileSize;
          if (dz === 0) {
            ctx.drawImage(img, dx, dy, tileSize + 0.5, tileSize + 0.5);
          } else {
            const subW = 512 / factor;
            const sx = (wx - rx * factor) * subW;
            const sy = (ty - ry * factor) * subW;
            ctx.drawImage(img, sx, sy, subW, subW, dx, dy, tileSize + 0.5, tileSize + 0.5);
          }
        }
      }
    }
    ctx.restore();
  }

  // Layer 2B: Open-Meteo Spatial Grid Forecast Overlay (Precipitation Forecast / Temp / Wind / AQI)
  if (spatialGrid && spatialFrameIdx !== null && spatialGrid.values.length > 0) {
    const fIdx = Math.max(0, Math.min(spatialGrid.values.length - 1, spatialFrameIdx));
    const vals = spatialGrid.values[fIdx];
    const dirs = spatialGrid.secondaryValues?.[fIdx] ?? null;
    const { bounds, rows, cols, layer } = spatialGrid;

    const topY = height / 2 + (latToTileY(bounds.maxLat, z) - centerTY) * tileSize;
    const botY = height / 2 + (latToTileY(bounds.minLat, z) - centerTY) * tileSize;
    const leftX = width / 2 + (lonToTileX(bounds.minLon, z) - centerTX) * tileSize;
    const rightX = width / 2 + (lonToTileX(bounds.maxLon, z) - centerTX) * tileSize;
    const gw = Math.max(1, rightX - leftX);
    const gh = Math.max(1, botY - topY);

    const off = getCachedGridCanvas(spatialGrid, fIdx);
    if (off) {
      ctx.save();
      ctx.imageSmoothingEnabled = true;
      ctx.drawImage(off, leftX, topY, gw, gh);
      ctx.restore();
    }

    // Wind directional streamlines
    if (layer === 'WIND' && dirs) {
      ctx.save();
      ctx.strokeStyle = 'rgba(255,255,255,0.82)';
      ctx.lineWidth = 1.6;
      for (let r = 0; r < rows; r++) {
        for (let c = 0; c < cols; c++) {
          const spd = vals[r * cols + c];
          const dir = dirs[r * cols + c];
          if (!Number.isFinite(spd) || spd < 2) continue;
          const x = leftX + (c / (cols - 1)) * gw;
          const y = topY + (r / (rows - 1)) * gh;
          const rad = (((dir + 180) % 360) - 90) * (Math.PI / 180);
          const len = Math.min(22, 8 + spd * 0.25);
          const ex = x + Math.cos(rad) * len;
          const ey = y + Math.sin(rad) * len;
          ctx.beginPath();
          ctx.moveTo(x - Math.cos(rad) * (len * 0.35), y - Math.sin(rad) * (len * 0.35));
          ctx.lineTo(ex, ey);
          ctx.stroke();
          ctx.beginPath();
          ctx.moveTo(ex, ey);
          ctx.lineTo(ex - Math.cos(rad - 0.5) * 5, ey - Math.sin(rad - 0.5) * 5);
          ctx.moveTo(ex, ey);
          ctx.lineTo(ex - Math.cos(rad + 0.5) * 5, ey - Math.sin(rad + 0.5) * 5);
          ctx.stroke();
        }
      }
      ctx.restore();
    }
  }

  // Layer 3: Reference Labels ON TOP of weather layers
  if (basemapStyle !== 'TOPO') {
    for (let ty = minTY; ty <= maxTY; ty++) {
      for (let tx = minTX; tx <= maxTX; tx++) {
        const wx = ((tx % maxTile) + maxTile) % maxTile;
        const refUrl = referenceLabelTileUrl(basemapStyle, z, wx, ty);
        if (!refUrl) continue;
        const img = getTileImage(refUrl, onTileLoaded);
        if (img) {
          const dx = width / 2 + (tx - centerTX) * tileSize;
          const dy = height / 2 + (ty - centerTY) * tileSize;
          ctx.drawImage(img, dx, dy, tileSize + 0.5, tileSize + 0.5);
        }
      }
    }
  }

  // Layer 4: Temperature Pills on Temperature Layer
  if (showTempPills && spatialGrid && spatialFrameIdx !== null && spatialGrid.layer === 'TEMPERATURE') {
    const vals = spatialGrid.values[Math.max(0, Math.min(spatialGrid.values.length - 1, spatialFrameIdx))];
    const { bounds, rows, cols } = spatialGrid;
    ctx.save();
    ctx.font = '600 11px -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    for (let r = 1; r < rows - 1; r += 2) {
      for (let c = 1; c < cols - 1; c += 2) {
        const v = vals[r * cols + c];
        if (!Number.isFinite(v)) continue;
        const lat = bounds.maxLat - ((bounds.maxLat - bounds.minLat) * r) / (rows - 1);
        const lon = bounds.minLon + ((bounds.maxLon - bounds.minLon) * c) / (cols - 1);
        const px = width / 2 + (lonToTileX(lon, z) - centerTX) * tileSize;
        const py = height / 2 + (latToTileY(lat, z) - centerTY) * tileSize;
        if (px < 30 || px > width - 30 || py < 60 || py > height - 60) continue;
        const text = `${Math.round(v)}°`;
        ctx.fillStyle = 'rgba(13, 23, 41, 0.86)';
        ctx.beginPath();
        ctx.roundRect(px - 17, py - 10, 34, 20, 10);
        ctx.fill();
        ctx.strokeStyle = 'rgba(255,255,255,0.22)';
        ctx.lineWidth = 0.8;
        ctx.stroke();
        ctx.fillStyle = '#FFFFFF';
        ctx.fillText(text, px, py + 0.5);
      }
    }
    ctx.restore();
  }

  // Layer 4B: Live Meteocat XEMA Stations Overlay (with zoom-aware decluttering)
  if (xemaMode !== 'OFF' && xemaStations.length > 0) {
    const ordered = [...xemaStations].sort((a, b) => {
      if (a.station.code === selectedXemaCode) return -1;
      if (b.station.code === selectedXemaCode) return 1;
      if (xemaMode === 'PRECIPITATION') return (b.observation.precipitationMm ?? -1) - (a.observation.precipitationMm ?? -1);
      if (xemaMode === 'SNOW') return (b.observation.snowDepthCm ?? -1) - (a.observation.snowDepthCm ?? -1);
      if (xemaMode === 'WIND') return (b.observation.windSpeedKmh ?? -1) - (a.observation.windSpeedKmh ?? -1);
      if (xemaMode === 'HUMIDITY') return (b.observation.humidityPercent ?? -1) - (a.observation.humidityPercent ?? -1);
      return 0;
    });

    const placed: Array<[number, number]> = [];
    const minorDots: Array<[number, number, string]> = [];
    let selectedEntry: { entry: XemaMapStation; px: number; py: number } | null = null;

    ctx.save();
    for (const entry of ordered) {
      const px = width / 2 + (lonToTileX(entry.station.longitude, z) - centerTX) * tileSize;
      const py = height / 2 + (latToTileY(entry.station.latitude, z) - centerTY) * tileSize;
      if (px < -30 || px > width + 30 || py < -30 || py > height + 30) continue;

      if (entry.station.code === selectedXemaCode) {
        selectedEntry = { entry, px, py };
        continue;
      }

      const color = xemaAccentHex(entry, xemaMode);
      if (xemaMode === 'DOTS') {
        drawXemaDot(ctx, px, py, color, false, xemaHasActiveValue(entry, xemaMode));
        continue;
      }

      const label = formatXemaPillText(entry, xemaMode, windUnit);
      const inactiveZero =
        (xemaMode === 'PRECIPITATION' && (entry.observation.precipitationMm ?? 0) <= 0) ||
        (xemaMode === 'SNOW' && (entry.observation.snowDepthCm ?? 0) <= 0);
      if (!label || inactiveZero) {
        minorDots.push([px, py, color]);
        continue;
      }

      const overlaps = placed.some(([ox, oy]) => Math.abs(px - ox) < 54 && Math.abs(py - oy) < 28);
      if (overlaps) {
        minorDots.push([px, py, color]);
        continue;
      }
      placed.push([px, py]);
      drawXemaPill(ctx, px, py, label, color, false);
    }

    for (const [dx, dy, color] of minorDots) {
      drawXemaDot(ctx, dx, dy, color, false, false);
    }

    if (selectedEntry) {
      const color = xemaAccentHex(selectedEntry.entry, xemaMode);
      drawXemaDot(ctx, selectedEntry.px, selectedEntry.py, color, true, true);
      const label =
        xemaMode === 'DOTS'
          ? selectedEntry.entry.observation.temperatureC !== null
            ? `${formatDecimal1(selectedEntry.entry.observation.temperatureC)}°`
            : null
          : formatXemaPillText(selectedEntry.entry, xemaMode, windUnit);
      if (label) {
        drawXemaPill(ctx, selectedEntry.px, selectedEntry.py - 21, label, color, true);
      }
    }
    ctx.restore();
  }

  // Layer 5: Pulsing City Pin Marker
  if (markerLat !== undefined && markerLon !== undefined) {
    const mx = width / 2 + (lonToTileX(markerLon, z) - centerTX) * tileSize;
    const my = height / 2 + (latToTileY(markerLat, z) - centerTY) * tileSize;
    ctx.beginPath();
    ctx.arc(mx, my, 12, 0, Math.PI * 2);
    ctx.fillStyle = 'rgba(10, 132, 255, 0.30)';
    ctx.fill();
    ctx.beginPath();
    ctx.arc(mx, my, 5.5, 0, Math.PI * 2);
    ctx.fillStyle = '#0A84FF';
    ctx.fill();
    ctx.lineWidth = 2;
    ctx.strokeStyle = '#FFFFFF';
    ctx.stroke();
  }
}

// --- Mini Radar Preview Card Canvas ---
export const MiniRadarPreview: React.FC<{
  latitude: number;
  longitude: number;
  radarTimeline: RadarTimeline | null;
}> = ({ latitude, longitude, radarTimeline }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [tick, setTick] = useState(0);

  const latestFrame = useMemo(() => {
    if (!radarTimeline) return null;
    const all = [...radarTimeline.pastFrames, ...radarTimeline.nowcastFrames];
    return all[all.length - 1] ?? null;
  }, [radarTimeline]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.max(1, Math.floor(rect.width * dpr));
    canvas.height = Math.max(1, Math.floor(rect.height * dpr));
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.save();
    ctx.scale(dpr, dpr);
    renderTiledMap({
      ctx,
      width: rect.width,
      height: rect.height,
      centerLat: latitude,
      centerLon: longitude,
      zoom: 7.4,
      basemapStyle: 'DARK_SATELLITE',
      radarHost: radarTimeline?.host,
      radarPath: latestFrame?.path ?? null,
      markerLat: latitude,
      markerLon: longitude,
      onTileLoaded: () => setTick((t) => t + 1),
    });
    ctx.restore();
  }, [latitude, longitude, radarTimeline, latestFrame, tick]);

  return <canvas ref={canvasRef} style={{ width: '100%', height: '100%', display: 'block' }} />;
};

// --- Full Interactive Multi-Layer Radar & +24h Rain Forecast Modal ---
export const InteractiveRadarModal: React.FC<{
  cityName: string;
  latitude: number;
  longitude: number;
  timezone: string;
  windUnit: WindUnit;
  radarTimeline: RadarTimeline | null;
  initialLayer: WeatherMapLayer;
  onRetryRadar: () => void;
  onClose: () => void;
}> = ({
  cityName,
  latitude,
  longitude,
  timezone,
  windUnit,
  radarTimeline,
  initialLayer,
  onRetryRadar,
  onClose,
}) => {
  const [layer, setLayer] = useState<WeatherMapLayer>(initialLayer);
  const [basemap, setBasemap] = useState<BasemapStyle>('DARK_SATELLITE');
  const [layerMenuOpen, setLayerMenuOpen] = useState(false);
  const [center, setCenter] = useState({ lat: latitude, lon: longitude });
  const [zoom, setZoom] = useState(7.5);
  const [isPlaying, setIsPlaying] = useState(false);
  const [stepIdx, setStepIdx] = useState(0);
  const [hasScrubbed, setHasScrubbed] = useState(false);
  const [gridsByLayer, setGridsByLayer] = useState<Partial<Record<WeatherMapLayer, SpatialGridData>>>({});
  const [loadingGrid, setLoadingGrid] = useState(false);
  const [tick, setTick] = useState(0);

  // Live Meteocat XEMA map overlay state
  const [xemaMode, setXemaMode] = useState<XemaMapDisplayMode>('OFF');
  const [xemaStations, setXemaStations] = useState<XemaMapStation[]>([]);
  const [isXemaLoading, setIsXemaLoading] = useState(false);
  const [selectedXema, setSelectedXema] = useState<XemaMapStation | null>(null);
  const [selectedHistory, setSelectedHistory] = useState<XemaStationHistory | null>(null);
  const [isHistoryLoading, setIsHistoryLoading] = useState(false);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const rafTileRef = useRef<number | null>(null);
  const rafMoveRef = useRef<number | null>(null);
  const pendingCenterRef = useRef<{ lat: number; lon: number } | null>(null);
  const dragRef = useRef<{ active: boolean; moved: boolean; x: number; y: number; lat: number; lon: number }>({
    active: false,
    moved: false,
    x: 0,
    y: 0,
    lat: latitude,
    lon: longitude,
  });

  const loadXemaStations = useCallback(async (force = false) => {
    setIsXemaLoading(true);
    try {
      const list = await fetchAllXemaMapStations(force);
      setXemaStations(list);
    } finally {
      setIsXemaLoading(false);
    }
  }, []);

  useEffect(() => {
    if (xemaMode !== 'OFF' && xemaStations.length === 0) {
      loadXemaStations(false);
    }
  }, [xemaMode, xemaStations.length, loadXemaStations]);

  useEffect(() => {
    if (!selectedXema) {
      setSelectedHistory(null);
      setIsHistoryLoading(false);
      return;
    }
    const code = selectedXema.station.code;
    let cancelled = false;
    setIsHistoryLoading(true);
    setSelectedHistory(null);
    fetchXemaStationHistory24h(code)
      .then((hist) => {
        if (!cancelled) setSelectedHistory(hist);
      })
      .finally(() => {
        if (!cancelled) setIsHistoryLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [selectedXema]);

  const scheduleTileRedraw = useCallback(() => {
    if (rafTileRef.current !== null) return;
    rafTileRef.current = window.requestAnimationFrame(() => {
      rafTileRef.current = null;
      setTick((t) => t + 1);
    });
  }, []);

  useEffect(() => {
    return () => {
      if (rafTileRef.current !== null) window.cancelAnimationFrame(rafTileRef.current);
      if (rafMoveRef.current !== null) window.cancelAnimationFrame(rafMoveRef.current);
    };
  }, []);

  // ALWAYS fetch Open-Meteo spatial grid for the active layer (including PRECIPITATION for +24h rain forecast!)
  useEffect(() => {
    if (gridsByLayer[layer]) return;
    let cancelled = false;
    setLoadingGrid(true);
    const spanLat = Math.max(2.0, 14 / Math.pow(2, zoom - 5));
    const spanLon = spanLat * 1.45;
    const bounds: GeoBounds = {
      minLat: Math.max(-80, center.lat - spanLat),
      maxLat: Math.min(80, center.lat + spanLat),
      minLon: Math.max(-179, center.lon - spanLon),
      maxLon: Math.min(179, center.lon + spanLon),
    };
    fetchSpatialGrid(layer, bounds, 8, 8)
      .then((grid) => {
        if (!cancelled && grid) {
          setGridsByLayer((prev) => ({ ...prev, [layer]: grid }));
        }
      })
      .finally(() => {
        if (!cancelled) setLoadingGrid(false);
      });
    return () => {
      cancelled = true;
    };
  }, [layer, latitude, longitude]);

  const activeGrid = gridsByLayer[layer] ?? null;

  // Build unified continuous stitched timeline (matching Android RadarComposables.kt!)
  const timelineSteps: MapTimelineStep[] = useMemo(() => {
    const nowSec = Math.floor(Date.now() / 1000);
    if (layer === 'PRECIPITATION') {
      const steps: MapTimelineStep[] = [];
      const past = radarTimeline?.pastFrames ?? [];
      for (const f of past) {
        steps.push({ kind: 'radar', frame: f, epochSeconds: f.timeEpochSeconds, isLiveRadar: !f.isNowcast });
      }
      const lastRadarEpoch = past.length > 0 ? past[past.length - 1].timeEpochSeconds : nowSec - 1800;
      if (activeGrid) {
        activeGrid.timestampsEpochSeconds.forEach((ep, i) => {
          if (ep > lastRadarEpoch + 600 && ep <= nowSec + 25 * 3600) {
            steps.push({ kind: 'grid', sliceIndex: i, epochSeconds: ep, isLiveRadar: false });
          }
        });
      }
      return steps;
    }

    if (!activeGrid) return [];
    const startIdx = Math.max(
      0,
      activeGrid.timestampsEpochSeconds.findIndex((ep) => ep >= nowSec - 1800),
    );
    return activeGrid.timestampsEpochSeconds
      .slice(startIdx, startIdx + 25)
      .map((ep, offset) => ({
        kind: 'grid' as const,
        sliceIndex: startIdx + offset,
        epochSeconds: ep,
        isLiveRadar: false as const,
      }));
  }, [layer, radarTimeline, activeGrid]);

  // Anchor at "Ara" (last live radar frame) until user scrubs
  const defaultAnchorIdx = useMemo(() => {
    if (layer === 'PRECIPITATION') {
      let lastLive = -1;
      timelineSteps.forEach((s, i) => {
        if (s.isLiveRadar) lastLive = i;
      });
      return lastLive >= 0 ? lastLive : 0;
    }
    return 0;
  }, [layer, timelineSteps]);

  useEffect(() => {
    setHasScrubbed(false);
    setIsPlaying(false);
    setStepIdx(defaultAnchorIdx);
  }, [layer]);

  useEffect(() => {
    if (!hasScrubbed && !isPlaying && timelineSteps.length > 0) {
      setStepIdx(Math.min(defaultAnchorIdx, timelineSteps.length - 1));
    }
  }, [defaultAnchorIdx, timelineSteps.length, hasScrubbed, isPlaying]);

  // Playback loop
  useEffect(() => {
    if (!isPlaying || timelineSteps.length <= 1) return;
    const id = window.setInterval(() => {
      setStepIdx((prev) => (prev + 1) % timelineSteps.length);
    }, 620);
    return () => window.clearInterval(id);
  }, [isPlaying, timelineSteps.length]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (selectedXema) setSelectedXema(null);
        else onClose();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose, selectedXema]);

  const safeStepIdx = timelineSteps.length > 0 ? Math.max(0, Math.min(timelineSteps.length - 1, stepIdx)) : 0;
  const activeStep = timelineSteps[safeStepIdx] ?? null;

  // Live sampled value at city for header readout
  const cityReadout = useMemo(() => {
    if (!activeGrid || !activeStep || activeStep.kind !== 'grid') return null;
    const val = sampleGridAt(activeGrid, activeStep.sliceIndex, latitude, longitude);
    if (val === null) return null;
    if (layer === 'TEMPERATURE') return `${Math.round(val)}°`;
    if (layer === 'PRECIPITATION') return `${formatDecimal1(Math.max(0, val))} mm/h`;
    if (layer === 'WIND') return formatWindWithUnit(Math.max(0, val), windUnit);
    return `${Math.round(val)} EAQI`;
  }, [activeGrid, activeStep, latitude, longitude, layer, windUnit]);

  // Render canvas (only resize backing store when dimensions actually change)
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const targetW = Math.max(1, Math.floor(rect.width * dpr));
    const targetH = Math.max(1, Math.floor(rect.height * dpr));
    if (canvas.width !== targetW || canvas.height !== targetH) {
      canvas.width = targetW;
      canvas.height = targetH;
    }
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    ctx.save();
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    renderTiledMap({
      ctx,
      width: rect.width,
      height: rect.height,
      centerLat: center.lat,
      centerLon: center.lon,
      zoom,
      basemapStyle: basemap,
      radarHost: activeStep?.kind === 'radar' ? radarTimeline?.host : undefined,
      radarPath: activeStep?.kind === 'radar' ? activeStep.frame.path : null,
      spatialGrid: activeStep?.kind === 'grid' ? activeGrid : null,
      spatialFrameIdx: activeStep?.kind === 'grid' ? activeStep.sliceIndex : null,
      showTempPills: layer === 'TEMPERATURE' && xemaMode !== 'TEMPERATURE',
      xemaStations,
      xemaMode,
      selectedXemaCode: selectedXema?.station.code ?? null,
      windUnit,
      markerLat: latitude,
      markerLon: longitude,
      onTileLoaded: scheduleTileRedraw,
    });
    ctx.restore();
  }, [center, zoom, basemap, layer, activeStep, radarTimeline, activeGrid, latitude, longitude, tick, scheduleTileRedraw, xemaStations, xemaMode, selectedXema, windUnit]);

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    setLayerMenuOpen(false);
    e.currentTarget.setPointerCapture(e.pointerId);
    dragRef.current = { active: true, moved: false, x: e.clientX, y: e.clientY, lat: center.lat, lon: center.lon };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!dragRef.current.active) return;
    const dx = e.clientX - dragRef.current.x;
    const dy = e.clientY - dragRef.current.y;
    if (Math.hypot(dx, dy) > 5) dragRef.current.moved = true;
    const zInt = Math.round(zoom);
    const tileSize = 256 * Math.pow(2, zoom - zInt);
    const startTX = lonToTileX(dragRef.current.lon, zInt);
    const startTY = latToTileY(dragRef.current.lat, zInt);
    pendingCenterRef.current = {
      lat: Math.max(-80, Math.min(80, tileYToLat(startTY - dy / tileSize, zInt))),
      lon: tileXToLon(startTX - dx / tileSize, zInt),
    };
    if (rafMoveRef.current === null) {
      rafMoveRef.current = window.requestAnimationFrame(() => {
        rafMoveRef.current = null;
        if (pendingCenterRef.current) {
          setCenter(pendingCenterRef.current);
        }
      });
    }
  };

  const handlePointerUp = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const wasMoved = dragRef.current.moved;
    dragRef.current.active = false;
    if (!wasMoved && xemaMode !== 'OFF' && canvasRef.current) {
      const rect = canvasRef.current.getBoundingClientRect();
      const hit = hitTestXemaStation({
        x: e.clientX - rect.left,
        y: e.clientY - rect.top,
        width: rect.width,
        height: rect.height,
        centerLat: center.lat,
        centerLon: center.lon,
        zoom,
        stations: xemaStations,
        mode: xemaMode,
      });
      setSelectedXema(hit);
    }
  };

  const layerTitle =
    layer === 'PRECIPITATION' ? 'Precipitació'
      : layer === 'TEMPERATURE' ? 'Temperatura'
        : layer === 'WIND' ? 'Vent'
          : "Qualitat de l'aire";

  const isLiveRadarStep = layer === 'PRECIPITATION' && activeStep?.isLiveRadar === true;
  const legend =
    layer === 'PRECIPITATION'
      ? isLiveRadarStep
        ? {
            subtitle: 'Reflectivitat radar · mm/h',
            colors: ['#88DDEE', '#38B6FF', '#1A6CE8', '#FFEE00', '#FF8800', '#E51937', '#D946EF'],
            ticks: ['Feble · 0,2', 'Mod. · 2', 'Forta · 8', 'Torr. · 25', 'Calamarsa'],
          }
        : {
            subtitle: 'Intensitat prevista · mm/h',
            colors: ['#64D2FF', '#38B6FF', '#1A6CE8', '#F5C400', '#FF6B00', '#E51937'],
            ticks: ['0,1', '1', '5', '15', '30+ mm/h'],
          }
      : layer === 'TEMPERATURE'
        ? {
            subtitle: 'Temperatura (°C)',
            colors: ['#5E2A9E', '#3B4CCA', '#2E86DE', '#29C7E8', '#4CD964', '#FFD60A', '#FF8C1A', '#E52538'],
            ticks: ['-10°', '0°', '10°', '20°', '30°+'],
          }
        : layer === 'WIND'
          ? {
              subtitle: `Velocitat del vent (${windUnit === 'KMH' ? 'km/h' : windUnit === 'MS' ? 'm/s' : 'kt'})`,
              colors: ['#1A3A52', '#1B5E7A', '#22B8CF', '#38D9A9', '#FFB020', '#E63599'],
              ticks:
                windUnit === 'MS'
                  ? ['0', '6', '11', '17', '22+ m/s']
                  : windUnit === 'KT'
                    ? ['0', '11', '22', '32', '43+ kt']
                    : ['0', '20', '40', '60', '80+ km/h'],
            }
          : {
              subtitle: 'Índex europeu (EAQI)',
              colors: ['#4CE6C8', '#A3E635', '#FACC15', '#FB923C', '#EF4444', '#9333EA'],
              ticks: ['Bona', 'Acceptable', 'Moderada', 'Dolenta', 'Molt dolenta'],
            };

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="radar-modal-container" onClick={(e) => e.stopPropagation()} style={{ position: 'relative' }}>
        {/* Full-bleed Map Canvas (pointer drag bound ONLY to canvas so floating menus/buttons never get intercepted!) */}
        <div
          style={{ position: 'relative', flex: 1, overflow: 'hidden', touchAction: 'none' }}
          onWheel={(e) => {
            e.preventDefault();
            setZoom((z) => Math.max(4, Math.min(12, z - e.deltaY * 0.002)));
          }}
        >
          <canvas
            ref={canvasRef}
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
            style={{ width: '100%', height: '100%', display: 'block', cursor: 'grab', touchAction: 'none' }}
          />

          {/* Floating Top Header Bar (1:1 Android Apple Weather style) */}
          <div
            style={{
              position: 'absolute',
              top: 14,
              left: 14,
              right: 14,
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'flex-start',
              pointerEvents: 'none',
            }}
          >
            <div
              style={{
                pointerEvents: 'auto',
                background: 'rgba(13, 23, 41, 0.86)',
                backdropFilter: 'blur(16px)',
                border: '0.5px solid rgba(255,255,255,0.18)',
                borderRadius: 18,
                padding: '9px 14px',
              }}
            >
              <div style={{ fontSize: 16, fontWeight: 600 }}>{cityName}</div>
              <div className="tnum" style={{ fontSize: 12, color: '#5AC8FA', fontWeight: 500 }}>
                {layerTitle}
                {cityReadout ? ` · ${cityReadout}` : ''}
              </div>
            </div>

            <div style={{ display: 'flex', gap: 8, pointerEvents: 'auto', position: 'relative' }}>
              <button
                type="button"
                onClick={() => {
                  setLayerMenuOpen(false);
                  if (xemaMode !== 'OFF') {
                    setXemaMode('OFF');
                    setSelectedXema(null);
                  } else {
                    setXemaMode(
                      layer === 'TEMPERATURE' ? 'TEMPERATURE' : layer === 'WIND' ? 'WIND' : 'DOTS',
                    );
                  }
                }}
                title="Estacions Meteocat XEMA"
                style={{
                  ...floatingBtnStyle,
                  width: 'auto',
                  padding: '0 11px',
                  borderRadius: 999,
                  gap: 5,
                  fontSize: 11.5,
                  fontWeight: 600,
                  background: xemaMode !== 'OFF' ? 'rgba(52, 199, 89, 0.28)' : floatingBtnStyle.background,
                  border: xemaMode !== 'OFF' ? '1px solid #5AE880' : floatingBtnStyle.border,
                }}
              >
                <Radio size={14} color={xemaMode !== 'OFF' ? '#5AE880' : '#FFFFFF'} />
                <span>XEMA</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  setCenter({ lat: latitude, lon: longitude });
                  setZoom(7.5);
                }}
                title="Centra"
                style={floatingBtnStyle}
              >
                <Crosshair size={17} color="#5AC8FA" />
              </button>

              <button
                type="button"
                onClick={() => setLayerMenuOpen((o) => !o)}
                title="Capes del mapa"
                style={{
                  ...floatingBtnStyle,
                  background: layerMenuOpen ? '#0A84FF' : floatingBtnStyle.background,
                }}
              >
                <Layers size={18} />
              </button>

              <button type="button" onClick={onClose} title="Tanca" style={floatingBtnStyle}>
                <X size={18} />
              </button>

              {/* Floating Layer + Basemap Switcher Menu */}
              {layerMenuOpen && (
                <div
                  style={{
                    position: 'absolute',
                    top: 48,
                    right: 0,
                    width: 232,
                    background: 'rgba(16, 27, 46, 0.96)',
                    backdropFilter: 'blur(20px)',
                    border: '0.5px solid rgba(255,255,255,0.18)',
                    borderRadius: 18,
                    padding: 10,
                    boxShadow: '0 20px 50px rgba(0,0,0,0.6)',
                    zIndex: 30,
                  }}
                >
                  <div style={{ fontSize: 10, fontWeight: 600, letterSpacing: '0.6px', color: 'rgba(255,255,255,0.52)', padding: '4px 8px' }}>
                    CAPA METEOROLÒGICA
                  </div>
                  {(
                    [
                      ['PRECIPITATION', 'Precipitació', <CloudRain size={15} key="p" />],
                      ['TEMPERATURE', 'Temperatura', <Thermometer size={15} key="t" />],
                      ['WIND', 'Vent', <Wind size={15} key="w" />],
                      ['AIR_QUALITY', "Qualitat de l'aire", <Activity size={15} key="a" />],
                    ] as Array<[WeatherMapLayer, string, React.ReactNode]>
                  ).map(([id, lbl, ic]) => {
                    const active = layer === id;
                    return (
                      <button
                        key={id}
                        type="button"
                        onClick={() => {
                          setLayer(id);
                          setLayerMenuOpen(false);
                        }}
                        style={{
                          width: '100%',
                          padding: '8px 10px',
                          borderRadius: 10,
                          border: 'none',
                          background: active ? 'rgba(90,200,250,0.16)' : 'transparent',
                          color: active ? '#FFFFFF' : 'rgba(238,245,255,0.82)',
                          fontWeight: active ? 600 : 400,
                          fontSize: 13.5,
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'space-between',
                          cursor: 'pointer',
                        }}
                      >
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>{ic}{lbl}</span>
                        {active && <Check size={15} color="#5AC8FA" />}
                      </button>
                    );
                  })}

                  <div style={{ height: 1, background: 'rgba(255,255,255,0.1)', margin: '8px 4px' }} />

                  <div style={{ fontSize: 10, fontWeight: 600, letterSpacing: '0.6px', color: 'rgba(255,255,255,0.52)', padding: '4px 8px' }}>
                    MAPA BASE
                  </div>
                  <div style={{ display: 'flex', gap: 6, padding: '4px 4px 2px' }}>
                    {(
                      [
                        ['DARK_SATELLITE', 'Satèl·lit'],
                        ['DARK_GRAY', 'Fosc'],
                        ['TOPO', 'Topo'],
                      ] as Array<[BasemapStyle, string]>
                    ).map(([id, lbl]) => {
                      const active = basemap === id;
                      return (
                        <button
                          key={id}
                          type="button"
                          onClick={() => setBasemap(id)}
                          style={{
                            flex: 1,
                            padding: '6px 4px',
                            borderRadius: 10,
                            border: active ? '1px solid #5AC8FA' : '0.5px solid rgba(255,255,255,0.14)',
                            background: active ? 'rgba(90,200,250,0.2)' : 'rgba(255,255,255,0.06)',
                            color: '#FFFFFF',
                            fontSize: 11.5,
                            fontWeight: active ? 600 : 500,
                            cursor: 'pointer',
                          }}
                        >
                          {lbl}
                        </button>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          </div>

          {/* XEMA Display Mode Chip Bar */}
          {xemaMode !== 'OFF' && !layerMenuOpen && (
            <div
              style={{
                position: 'absolute',
                top: 72,
                left: 14,
                right: 14,
                display: 'flex',
                pointerEvents: 'none',
              }}
            >
              <div
                style={{
                  pointerEvents: 'auto',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 4,
                  padding: '4px 6px',
                  borderRadius: 999,
                  background: 'rgba(13, 23, 41, 0.88)',
                  backdropFilter: 'blur(16px)',
                  border: '0.5px solid rgba(255,255,255,0.18)',
                  overflowX: 'auto',
                  maxWidth: '100%',
                }}
              >
                {(
                  [
                    ['DOTS', 'Punts'],
                    ['TEMPERATURE', 'Temp.'],
                    ['PRECIPITATION', 'Pluja'],
                    ['WIND', 'Vent'],
                    ['HUMIDITY', 'Humitat'],
                    ['SNOW', 'Neu'],
                  ] as Array<[XemaMapDisplayMode, string]>
                ).map(([mode, lbl]) => {
                  const active = xemaMode === mode;
                  return (
                    <button
                      key={mode}
                      type="button"
                      onClick={() => setXemaMode(mode)}
                      style={{
                        padding: '4px 10px',
                        borderRadius: 999,
                        border: active ? '1px solid #5AE880' : '1px solid transparent',
                        background: active ? 'rgba(52,199,89,0.28)' : 'transparent',
                        color: active ? '#FFFFFF' : 'rgba(255,255,255,0.72)',
                        fontSize: 11.5,
                        fontWeight: active ? 600 : 500,
                        cursor: 'pointer',
                        whiteSpace: 'nowrap',
                      }}
                    >
                      {lbl}
                    </button>
                  );
                })}
                <div style={{ width: 1, height: 15, background: 'rgba(255,255,255,0.14)', margin: '0 2px', flexShrink: 0 }} />
                <button
                  type="button"
                  onClick={() => loadXemaStations(true)}
                  disabled={isXemaLoading}
                  title="Actualitza estacions XEMA"
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 4,
                    padding: '4px 7px',
                    borderRadius: 999,
                    border: 'none',
                    background: 'transparent',
                    color: '#5AE880',
                    fontSize: 11,
                    fontWeight: 600,
                    cursor: isXemaLoading ? 'default' : 'pointer',
                    flexShrink: 0,
                  }}
                >
                  {isXemaLoading ? (
                    <div className="spinner" style={{ width: 12, height: 12, borderWidth: 2 }} />
                  ) : (
                    <>
                      <span className="tnum">{xemaStations.length}</span>
                      <RefreshCw size={12} color="rgba(255,255,255,0.78)" />
                    </>
                  )}
                </button>
              </div>
            </div>
          )}

          {/* Non-blocking grid loading chip */}
          {loadingGrid && xemaMode === 'OFF' && (
            <div
              style={{
                position: 'absolute',
                top: 76,
                left: 14,
                background: 'rgba(13, 23, 41, 0.86)',
                border: '0.5px solid rgba(255,255,255,0.16)',
                padding: '6px 12px',
                borderRadius: 999,
                fontSize: 11.5,
                display: 'flex',
                alignItems: 'center',
                gap: 8,
              }}
            >
              <div className="spinner" style={{ width: 13, height: 13, borderWidth: 2 }} />
              Carregant previsió (+24 h)…
            </div>
          )}

          {/* Right-edge +/- zoom */}
          <div style={{ position: 'absolute', right: 14, top: '50%', transform: 'translateY(-50%)', display: 'flex', flexDirection: 'column', gap: 6 }}>
            <button type="button" onClick={() => setZoom((z) => Math.min(12, z + 0.8))} style={floatingBtnStyle}>
              <Plus size={17} />
            </button>
            <button type="button" onClick={() => setZoom((z) => Math.max(4, z - 0.8))} style={floatingBtnStyle}>
              <Minus size={17} />
            </button>
          </div>

          {/* Selected XEMA Station Complete Telemetry + 24h Sparkline */}
          {selectedXema && (
            <XemaMapStationCard
              entry={selectedXema}
              history={selectedHistory}
              isLoadingHistory={isHistoryLoading}
              windUnit={windUnit}
              onClose={() => setSelectedXema(null)}
            />
          )}

          <div
            style={{
              position: 'absolute',
              left: 12,
              bottom: 10,
              fontSize: 10,
              color: 'rgba(255,255,255,0.62)',
              background: 'rgba(8,14,24,0.65)',
              padding: '2px 7px',
              borderRadius: 6,
            }}
          >
            Esri · RainViewer · Open-Meteo{xemaMode !== 'OFF' ? ' · Meteocat XEMA' : ''}
          </div>
        </div>

        {/* Bottom Glass Legend + Continuous Timeline Bar (-2h Live Radar -> +24h Forecast!) */}
        <div
          style={{
            padding: '10px 16px 14px',
            background: 'rgba(13, 23, 41, 0.96)',
            borderTop: '0.5px solid rgba(255,255,255,0.12)',
            display: 'flex',
            flexDirection: 'column',
            gap: 10,
          }}
        >
          {/* Color Legend (explicit ticks for both Past Radar & Forecast) */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: 10, fontWeight: 600, letterSpacing: '0.3px', color: 'rgba(255,255,255,0.62)' }}>
                {legend.subtitle}
              </span>
            </div>
            <div style={{ width: '100%', height: 6, borderRadius: 999, background: `linear-gradient(90deg, ${legend.colors.join(', ')})` }} />
            <div className="tnum" style={{ display: 'flex', justifyContent: 'space-between', fontSize: 10, color: 'rgba(255,255,255,0.68)' }}>
              {legend.ticks.map((t) => (
                <span key={t}>{t}</span>
              ))}
            </div>
          </div>

          {/* Scrubber + Live/Forecast Pill */}
          {timelineSteps.length > 0 ? (
            <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
              <button
                type="button"
                onClick={() => {
                  setIsPlaying((p) => {
                    const next = !p;
                    if (next) setHasScrubbed(true);
                    return next;
                  });
                }}
                style={{
                  width: 36,
                  height: 36,
                  borderRadius: '50%',
                  border: 'none',
                  background: '#0A84FF',
                  color: '#FFFFFF',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: 'pointer',
                  flexShrink: 0,
                }}
              >
                {isPlaying ? <Pause size={16} /> : <Play size={16} />}
              </button>

              <input
                type="range"
                min={0}
                max={Math.max(0, timelineSteps.length - 1)}
                value={safeStepIdx}
                onChange={(e) => {
                  setHasScrubbed(true);
                  setIsPlaying(false);
                  setStepIdx(Number(e.target.value));
                }}
                style={{ flex: 1, accentColor: '#5AC8FA' }}
              />

              <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexShrink: 0 }}>
                <span
                  style={{
                    fontSize: 10,
                    fontWeight: 700,
                    letterSpacing: '0.4px',
                    padding: '3px 7px',
                    borderRadius: 999,
                    background: activeStep?.isLiveRadar ? 'rgba(52,199,89,0.22)' : 'rgba(90,200,250,0.20)',
                    color: activeStep?.isLiveRadar ? '#34C759' : '#5AC8FA',
                  }}
                >
                  {activeStep?.isLiveRadar ? 'RADAR' : 'PREVISIÓ'}
                </span>
                <span className="tnum" style={{ fontSize: 13, fontWeight: 600, minWidth: 44, textAlign: 'right' }}>
                  {activeStep ? formatTimeInZone(activeStep.epochSeconds, timezone) : '--:--'}
                </span>
              </div>
            </div>
          ) : (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <span style={{ fontSize: 13, color: 'rgba(255,255,255,0.65)' }}>Radar no disponible ara mateix</span>
              <button type="button" onClick={onRetryRadar} className="glass-pill">
                <RefreshCw size={13} /> Torna-ho a provar
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

// --- Interactive Map Pin-Drop Picker Modal ("Tria al mapa") ---
export const MapLocationPickerModal: React.FC<{
  initialLatitude: number;
  initialLongitude: number;
  onConfirmCity: (city: SavedCity) => void;
  onClose: () => void;
}> = ({ initialLatitude, initialLongitude, onConfirmCity, onClose }) => {
  const [center, setCenter] = useState({ lat: initialLatitude, lon: initialLongitude });
  const [zoom, setZoom] = useState(8);
  const [tick, setTick] = useState(0);
  const [loading, setLoading] = useState(false);
  const [preview, setPreview] = useState<{
    name: string;
    region: string;
    country: string;
    elevation: number | null;
    timezone: string;
    temp: number | null;
    wmo: number | null;
    isDay: boolean;
  } | null>(null);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const dragRef = useRef<{ active: boolean; x: number; y: number; lat: number; lon: number }>({
    active: false,
    x: 0,
    y: 0,
    lat: initialLatitude,
    lon: initialLongitude,
  });

  const inspectCenter = useCallback(async (lat: number, lon: number) => {
    setLoading(true);
    try {
      const [geo, wx] = await Promise.all([reverseGeocode(lat, lon), fetchPinPreview(lat, lon)]);
      setPreview({
        name: geo.name,
        region: geo.region,
        country: geo.country,
        elevation: typeof wx.elevation === 'number' ? Math.round(wx.elevation) : null,
        timezone: wx.timezone || 'Europe/Madrid',
        temp: typeof wx.current?.temperature_2m === 'number' ? wx.current.temperature_2m : null,
        wmo: typeof wx.current?.weather_code === 'number' ? wx.current.weather_code : null,
        isDay: wx.current?.is_day !== 0,
      });
    } catch {
      // ignore
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const t = window.setTimeout(() => inspectCenter(center.lat, center.lon), 320);
    return () => window.clearTimeout(t);
  }, [center.lat, center.lon, inspectCenter]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.max(1, Math.floor(rect.width * dpr));
    canvas.height = Math.max(1, Math.floor(rect.height * dpr));
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.save();
    ctx.scale(dpr, dpr);
    renderTiledMap({
      ctx,
      width: rect.width,
      height: rect.height,
      centerLat: center.lat,
      centerLon: center.lon,
      zoom,
      basemapStyle: 'DARK_SATELLITE',
      onTileLoaded: () => setTick((t) => t + 1),
    });
    ctx.restore();
  }, [center, zoom, tick]);

  const handlePointerDown = (e: React.PointerEvent) => {
    (e.target as HTMLElement).setPointerCapture(e.pointerId);
    dragRef.current = { active: true, x: e.clientX, y: e.clientY, lat: center.lat, lon: center.lon };
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (!dragRef.current.active) return;
    const dx = e.clientX - dragRef.current.x;
    const dy = e.clientY - dragRef.current.y;
    const zInt = Math.round(zoom);
    const tileSize = 256 * Math.pow(2, zoom - zInt);
    const startTX = lonToTileX(dragRef.current.lon, zInt);
    const startTY = latToTileY(dragRef.current.lat, zInt);
    setCenter({
      lat: Math.max(-80, Math.min(80, tileYToLat(startTY - dy / tileSize, zInt))),
      lon: tileXToLon(startTX - dx / tileSize, zInt),
    });
  };

  const handlePointerUp = () => {
    dragRef.current.active = false;
  };

  const handleConfirm = () => {
    onConfirmCity({
      id: `pin_${center.lat.toFixed(4)}_${center.lon.toFixed(4)}`,
      name: preview?.name || `${center.lat.toFixed(2)}°, ${center.lon.toFixed(2)}°`,
      region: preview?.region || '',
      country: preview?.country || '',
      latitude: center.lat,
      longitude: center.lon,
      timezone: preview?.timezone || 'Europe/Madrid',
      isCurrentLocation: false,
      sortOrder: 99,
    });
  };

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="radar-modal-container" onClick={(e) => e.stopPropagation()}>
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '12px 16px',
            background: 'rgba(14, 20, 32, 0.94)',
            borderBottom: '0.5px solid rgba(255,255,255,0.1)',
          }}
        >
          <div>
            <div style={{ fontSize: 16, fontWeight: 600 }}>Tria una ubicació al mapa</div>
            <div style={{ fontSize: 12, color: 'rgba(255,255,255,0.6)' }}>
              Arrossega el mapa per situar el marcador
            </div>
          </div>
          <button type="button" onClick={onClose} style={floatingBtnStyle}>
            <X size={16} />
          </button>
        </div>

        <div
          style={{ position: 'relative', flex: 1, overflow: 'hidden', touchAction: 'none' }}
          onWheel={(e) => {
            e.preventDefault();
            setZoom((z) => Math.max(4, Math.min(13, z - e.deltaY * 0.002)));
          }}
        >
          <canvas
            ref={canvasRef}
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
            style={{ width: '100%', height: '100%', display: 'block', cursor: 'grab', touchAction: 'none' }}
          />

          <div
            style={{
              position: 'absolute',
              left: '50%',
              top: '50%',
              transform: 'translate(-50%, -100%)',
              pointerEvents: 'none',
              color: '#5AC8FA',
              filter: 'drop-shadow(0 4px 10px rgba(0,0,0,0.7))',
            }}
          >
            <MapPin size={34} fill="rgba(90,200,250,0.3)" />
          </div>

          <div style={{ position: 'absolute', right: 14, bottom: 16, display: 'flex', flexDirection: 'column', gap: 6 }}>
            <button type="button" onClick={() => setZoom((z) => Math.min(13, z + 0.8))} style={floatingBtnStyle}>
              <Plus size={16} />
            </button>
            <button type="button" onClick={() => setZoom((z) => Math.max(4, z - 0.8))} style={floatingBtnStyle}>
              <Minus size={16} />
            </button>
          </div>
        </div>

        <div
          style={{
            padding: '14px 16px',
            background: 'rgba(14, 20, 32, 0.96)',
            borderTop: '0.5px solid rgba(255,255,255,0.1)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 12,
          }}
        >
          <div style={{ minWidth: 0, flex: 1 }}>
            <div style={{ fontSize: 16, fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {loading && !preview ? 'Inspeccionant punt…' : preview?.name || 'Ubicació seleccionada'}
            </div>
            <div className="tnum" style={{ fontSize: 12, color: 'rgba(255,255,255,0.65)', marginTop: 2 }}>
              {center.lat.toFixed(4)}°, {center.lon.toFixed(4)}°
              {preview?.elevation !== null && preview?.elevation !== undefined ? ` · ${preview.elevation} m` : ''}
            </div>
          </div>

          {preview?.temp !== null && preview?.temp !== undefined && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              {preview.wmo !== null && (
                <img src={weatherIconUrl(preview.wmo, preview.isDay)} alt="" width={26} height={26} />
              )}
              <span className="tnum" style={{ fontSize: 22, fontWeight: 500 }}>
                {Math.round(preview.temp)}°
              </span>
            </div>
          )}

          <button
            type="button"
            onClick={handleConfirm}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              padding: '9px 16px',
              borderRadius: 999,
              border: 'none',
              background: '#0A84FF',
              color: '#FFFFFF',
              fontSize: 13.5,
              fontWeight: 600,
              cursor: 'pointer',
              flexShrink: 0,
            }}
          >
            <Check size={15} /> Afegeix
          </button>
        </div>
      </div>
    </div>
  );
};

const floatingBtnStyle: React.CSSProperties = {
  width: 40,
  height: 40,
  borderRadius: '50%',
  border: '0.5px solid rgba(255,255,255,0.18)',
  background: 'rgba(13, 23, 41, 0.86)',
  backdropFilter: 'blur(16px)',
  color: '#FFFFFF',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  cursor: 'pointer',
};
