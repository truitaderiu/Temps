import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  CloudRain,
  Thermometer,
  Wind,
  Activity,
  Play,
  Pause,
  Plus,
  Minus,
  X,
  Crosshair,
  MapPin,
  Check,
  RefreshCw,
} from 'lucide-react';
import type {
  GeoBounds,
  RadarTimeline,
  SavedCity,
  SpatialGridData,
  WeatherMapLayer,
  WindUnit,
} from '../domain/models';
import { fetchPinPreview, fetchSpatialGrid, reverseGeocode } from '../data/api';
import {
  formatTimeInZone,
  formatWindWithUnit,
  mapWmoWeather,
  tempToThermalColor,
  weatherIconUrl,
} from '../domain/formatting';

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
function getTileImage(url: string, onLoad: () => void): HTMLImageElement | null {
  const existing = tileImgCache.get(url);
  if (existing) {
    if (existing.complete && existing.naturalWidth > 0) return existing;
    return null;
  }
  if (tileImgCache.size > 400) {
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

function esriBaseUrl(z: number, x: number, y: number): string {
  return `https://services.arcgisonline.com/arcgis/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/${z}/${y}/${x}`;
}

function esriRefUrl(z: number, x: number, y: number): string {
  return `https://services.arcgisonline.com/arcgis/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/${z}/${y}/${x}`;
}

function renderTiledMap(params: {
  ctx: CanvasRenderingContext2D;
  width: number;
  height: number;
  centerLat: number;
  centerLon: number;
  zoom: number;
  radarHost?: string;
  radarPath?: string | null;
  spatialGrid?: SpatialGridData | null;
  spatialFrameIdx?: number;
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
    radarHost,
    radarPath,
    spatialGrid,
    spatialFrameIdx = 0,
    markerLat,
    markerLon,
    onTileLoaded,
  } = params;

  ctx.fillStyle = '#181A1E';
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

  // Layer 1: Esri Dark Gray Base
  for (let ty = minTY; ty <= maxTY; ty++) {
    for (let tx = minTX; tx <= maxTX; tx++) {
      const wx = ((tx % maxTile) + maxTile) % maxTile;
      const dx = width / 2 + (tx - centerTX) * tileSize;
      const dy = height / 2 + (ty - centerTY) * tileSize;
      const img = getTileImage(esriBaseUrl(z, wx, ty), onTileLoaded);
      if (img) ctx.drawImage(img, dx, dy, tileSize + 0.5, tileSize + 0.5);
    }
  }

  // Layer 2A: RainViewer Precipitation Tiles (max z=7 with overzoom crop)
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

  // Layer 2B: Spatial Grid Heatmap (Temperature / Wind / Air Quality)
  if (spatialGrid && spatialGrid.values.length > 0) {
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

    // Offscreen low-res canvas for smooth bilinear upscaling
    const off = document.createElement('canvas');
    off.width = 72;
    off.height = 72;
    const octx = off.getContext('2d');
    if (octx) {
      const imgData = octx.createImageData(72, 72);
      for (let py = 0; py < 72; py++) {
        const fy = (py / 71) * (rows - 1);
        const r0 = Math.floor(fy);
        const r1 = Math.min(rows - 1, r0 + 1);
        const ty = fy - r0;
        for (let px = 0; px < 72; px++) {
          const fx = (px / 71) * (cols - 1);
          const c0 = Math.floor(fx);
          const c1 = Math.min(cols - 1, c0 + 1);
          const tx = fx - c0;

          const v00 = vals[r0 * cols + c0];
          const v10 = vals[r0 * cols + c1];
          const v01 = vals[r1 * cols + c0];
          const v11 = vals[r1 * cols + c1];
          const v =
            (v00 * (1 - tx) + v10 * tx) * (1 - ty) + (v01 * (1 - tx) + v11 * tx) * ty;
          if (!Number.isFinite(v)) continue;

          const [cr, cg, cb, ca] = gridValueToRgba(layer, v);
          const idx = (py * 72 + px) * 4;
          imgData.data[idx] = cr;
          imgData.data[idx + 1] = cg;
          imgData.data[idx + 2] = cb;
          imgData.data[idx + 3] = ca;
        }
      }
      octx.putImageData(imgData, 0, 0);
      ctx.save();
      ctx.imageSmoothingEnabled = true;
      ctx.drawImage(off, leftX, topY, gw, gh);
      ctx.restore();
    }

    // Wind directional arrows overlay
    if (layer === 'WIND' && dirs) {
      ctx.save();
      ctx.strokeStyle = 'rgba(255,255,255,0.75)';
      ctx.lineWidth = 1.6;
      for (let r = 0; r < rows; r++) {
        for (let c = 0; c < cols; c++) {
          const spd = vals[r * cols + c];
          const dir = dirs[r * cols + c];
          if (!Number.isFinite(spd) || spd < 2) continue;
          const x = leftX + (c / (cols - 1)) * gw;
          const y = topY + (r / (rows - 1)) * gh;
          const rad = (((dir + 180) % 360) - 90) * (Math.PI / 180);
          const len = Math.min(20, 7 + spd * 0.25);
          const ex = x + Math.cos(rad) * len;
          const ey = y + Math.sin(rad) * len;
          ctx.beginPath();
          ctx.moveTo(x - Math.cos(rad) * (len * 0.35), y - Math.sin(rad) * (len * 0.35));
          ctx.lineTo(ex, ey);
          ctx.stroke();
          // Arrowhead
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

  // Layer 3: Esri Dark Gray Reference Labels ON TOP of radar
  for (let ty = minTY; ty <= maxTY; ty++) {
    for (let tx = minTX; tx <= maxTX; tx++) {
      const wx = ((tx % maxTile) + maxTile) % maxTile;
      const dx = width / 2 + (tx - centerTX) * tileSize;
      const dy = height / 2 + (ty - centerTY) * tileSize;
      const img = getTileImage(esriRefUrl(z, wx, ty), onTileLoaded);
      if (img) ctx.drawImage(img, dx, dy, tileSize + 0.5, tileSize + 0.5);
    }
  }

  // City marker dot
  if (markerLat !== undefined && markerLon !== undefined) {
    const mx = width / 2 + (lonToTileX(markerLon, z) - centerTX) * tileSize;
    const my = height / 2 + (latToTileY(markerLat, z) - centerTY) * tileSize;
    ctx.beginPath();
    ctx.arc(mx, my, 12, 0, Math.PI * 2);
    ctx.fillStyle = 'rgba(90, 200, 250, 0.28)';
    ctx.fill();
    ctx.beginPath();
    ctx.arc(mx, my, 5.5, 0, Math.PI * 2);
    ctx.fillStyle = '#5AC8FA';
    ctx.fill();
    ctx.lineWidth = 2;
    ctx.strokeStyle = '#FFFFFF';
    ctx.stroke();
  }
}

function gridValueToRgba(layer: WeatherMapLayer, v: number): [number, number, number, number] {
  if (layer === 'TEMPERATURE') {
    const css = tempToThermalColor(v);
    const m = css.match(/\d+/g);
    return m ? [Number(m[0]), Number(m[1]), Number(m[2]), 145] : [90, 200, 250, 145];
  }
  if (layer === 'WIND') {
    if (v < 10) return [56, 189, 248, 85];
    if (v < 25) return [52, 211, 153, 125];
    if (v < 45) return [250, 204, 21, 155];
    if (v < 70) return [249, 115, 22, 175];
    return [239, 68, 68, 195];
  }
  if (layer === 'AIR_QUALITY') {
    if (v <= 20) return [80, 240, 230, 120];
    if (v <= 40) return [80, 204, 170, 135];
    if (v <= 60) return [240, 230, 65, 150];
    if (v <= 80) return [255, 143, 36, 165];
    return [255, 69, 58, 185];
  }
  if (v <= 0.1) return [0, 0, 0, 0];
  return [90, 200, 250, Math.min(200, Math.round(60 + v * 25))];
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
    const w = Math.max(1, Math.floor(rect.width * dpr));
    const h = Math.max(1, Math.floor(rect.height * dpr));
    canvas.width = w;
    canvas.height = h;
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

// --- Full Interactive Multi-Layer Radar Modal ---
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
  radarTimeline,
  initialLayer,
  onRetryRadar,
  onClose,
}) => {
  const [layer, setLayer] = useState<WeatherMapLayer>(initialLayer);
  const [center, setCenter] = useState({ lat: latitude, lon: longitude });
  const [zoom, setZoom] = useState(7.5);
  const [isPlaying, setIsPlaying] = useState(true);
  const [frameIdx, setFrameIdx] = useState(0);
  const [spatialGrid, setSpatialGrid] = useState<SpatialGridData | null>(null);
  const [loadingGrid, setLoadingGrid] = useState(false);
  const [tick, setTick] = useState(0);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const dragRef = useRef<{ active: boolean; x: number; y: number; lat: number; lon: number }>({
    active: false,
    x: 0,
    y: 0,
    lat: latitude,
    lon: longitude,
  });

  const allRadarFrames = useMemo(
    () => (radarTimeline ? [...radarTimeline.pastFrames, ...radarTimeline.nowcastFrames] : []),
    [radarTimeline],
  );

  // Fetch spatial grid when layer != PRECIPITATION
  useEffect(() => {
    if (layer === 'PRECIPITATION') {
      setSpatialGrid(null);
      return;
    }
    let cancelled = false;
    setLoadingGrid(true);
    const spanLat = Math.max(1.8, 14 / Math.pow(2, zoom - 5));
    const spanLon = spanLat * 1.4;
    const bounds: GeoBounds = {
      minLat: Math.max(-80, center.lat - spanLat),
      maxLat: Math.min(80, center.lat + spanLat),
      minLon: Math.max(-179, center.lon - spanLon),
      maxLon: Math.min(179, center.lon + spanLon),
    };
    fetchSpatialGrid(layer, bounds, 7, 7)
      .then((grid) => {
        if (!cancelled) {
          setSpatialGrid(grid);
          setFrameIdx(0);
        }
      })
      .finally(() => {
        if (!cancelled) setLoadingGrid(false);
      });
    return () => {
      cancelled = true;
    };
  }, [layer, latitude, longitude]);

  const totalFrames =
    layer === 'PRECIPITATION' ? allRadarFrames.length : (spatialGrid?.timestampsEpochSeconds.length ?? 0);

  // Playback timer
  useEffect(() => {
    if (!isPlaying || totalFrames <= 1) return;
    const id = window.setInterval(() => {
      setFrameIdx((prev) => (prev + 1) % totalFrames);
    }, 650);
    return () => window.clearInterval(id);
  }, [isPlaying, totalFrames]);

  // Escape key closes
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  // Render map canvas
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
    const activeRadarFrame = layer === 'PRECIPITATION' ? allRadarFrames[frameIdx % Math.max(1, allRadarFrames.length)] : null;
    renderTiledMap({
      ctx,
      width: rect.width,
      height: rect.height,
      centerLat: center.lat,
      centerLon: center.lon,
      zoom,
      radarHost: layer === 'PRECIPITATION' ? radarTimeline?.host : undefined,
      radarPath: activeRadarFrame?.path ?? null,
      spatialGrid: layer !== 'PRECIPITATION' ? spatialGrid : null,
      spatialFrameIdx: frameIdx,
      markerLat: latitude,
      markerLon: longitude,
      onTileLoaded: () => setTick((t) => t + 1),
    });
    ctx.restore();
  }, [center, zoom, layer, frameIdx, allRadarFrames, radarTimeline, spatialGrid, latitude, longitude, tick]);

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
    const nextLon = tileXToLon(startTX - dx / tileSize, zInt);
    const nextLat = Math.max(-80, Math.min(80, tileYToLat(startTY - dy / tileSize, zInt)));
    setCenter({ lat: nextLat, lon: nextLon });
  };

  const handlePointerUp = () => {
    dragRef.current.active = false;
  };

  const handleWheel = (e: React.WheelEvent) => {
    e.preventDefault();
    setZoom((z) => Math.max(4, Math.min(12, z - e.deltaY * 0.002)));
  };

  const currentEpoch =
    layer === 'PRECIPITATION'
      ? allRadarFrames[frameIdx]?.timeEpochSeconds
      : spatialGrid?.timestampsEpochSeconds[frameIdx];

  const layers: Array<{ id: WeatherMapLayer; label: string; icon: React.ReactNode }> = [
    { id: 'PRECIPITATION', label: 'Precipitació', icon: <CloudRain size={14} /> },
    { id: 'TEMPERATURE', label: 'Temperatura', icon: <Thermometer size={14} /> },
    { id: 'WIND', label: 'Vent', icon: <Wind size={14} /> },
    { id: 'AIR_QUALITY', label: 'Qualitat aire', icon: <Activity size={14} /> },
  ];

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="radar-modal-container" onClick={(e) => e.stopPropagation()}>
        {/* Header */}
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
            <div style={{ fontSize: 16, fontWeight: 600 }}>Radar i mapes meteorològics</div>
            <div style={{ fontSize: 12, color: 'rgba(255,255,255,0.6)' }}>{cityName}</div>
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            <button
              type="button"
              onClick={() => {
                setCenter({ lat: latitude, lon: longitude });
                setZoom(7.5);
              }}
              title="Centra"
              style={iconBtnStyle}
            >
              <Crosshair size={16} />
            </button>
            <button type="button" onClick={onClose} title="Tanca" style={iconBtnStyle}>
              <X size={16} />
            </button>
          </div>
        </div>

        {/* Layer Switcher Strip */}
        <div
          className="temps-scroll-x"
          style={{
            display: 'flex',
            gap: 8,
            padding: '10px 14px',
            background: 'rgba(12, 18, 28, 0.9)',
            borderBottom: '0.5px solid rgba(255,255,255,0.08)',
          }}
        >
          {layers.map((l) => {
            const active = layer === l.id;
            return (
              <button
                key={l.id}
                type="button"
                onClick={() => setLayer(l.id)}
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 6,
                  padding: '6px 12px',
                  borderRadius: 999,
                  border: active ? '1px solid rgba(90,200,250,0.6)' : '0.5px solid rgba(255,255,255,0.12)',
                  background: active ? 'rgba(90,200,250,0.2)' : 'rgba(255,255,255,0.06)',
                  color: '#FFFFFF',
                  fontSize: 12.5,
                  fontWeight: active ? 600 : 500,
                  cursor: 'pointer',
                  whiteSpace: 'nowrap',
                }}
              >
                {l.icon}
                {l.label}
              </button>
            );
          })}
        </div>

        {/* Map Canvas Viewport */}
        <div
          style={{ position: 'relative', flex: 1, overflow: 'hidden', touchAction: 'none', cursor: 'grab' }}
          onPointerDown={handlePointerDown}
          onPointerMove={handlePointerMove}
          onPointerUp={handlePointerUp}
          onWheel={handleWheel}
        >
          <canvas ref={canvasRef} style={{ width: '100%', height: '100%', display: 'block' }} />

          {loadingGrid && (
            <div
              style={{
                position: 'absolute',
                top: 14,
                left: '50%',
                transform: 'translateX(-50%)',
                background: 'rgba(10,18,32,0.85)',
                padding: '6px 14px',
                borderRadius: 999,
                fontSize: 12,
                display: 'flex',
                alignItems: 'center',
                gap: 8,
              }}
            >
              <div className="spinner" style={{ width: 14, height: 14, borderWidth: 2 }} />
              Carregant capa espacial…
            </div>
          )}

          {/* Zoom Controls */}
          <div style={{ position: 'absolute', right: 14, bottom: 16, display: 'flex', flexDirection: 'column', gap: 6 }}>
            <button type="button" onClick={() => setZoom((z) => Math.min(12, z + 0.8))} style={iconBtnStyle}>
              <Plus size={16} />
            </button>
            <button type="button" onClick={() => setZoom((z) => Math.max(4, z - 0.8))} style={iconBtnStyle}>
              <Minus size={16} />
            </button>
          </div>

          <div
            style={{
              position: 'absolute',
              left: 12,
              bottom: 10,
              fontSize: 10.5,
              color: 'rgba(255,255,255,0.55)',
              background: 'rgba(8,14,24,0.6)',
              padding: '2px 7px',
              borderRadius: 6,
            }}
          >
            Esri · RainViewer · Open-Meteo
          </div>
        </div>

        {/* Timeline Controls */}
        <div
          style={{
            padding: '12px 16px',
            background: 'rgba(14, 20, 32, 0.96)',
            borderTop: '0.5px solid rgba(255,255,255,0.1)',
            display: 'flex',
            alignItems: 'center',
            gap: 12,
          }}
        >
          {totalFrames > 0 ? (
            <>
              <button
                type="button"
                onClick={() => setIsPlaying((p) => !p)}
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
                max={Math.max(0, totalFrames - 1)}
                value={Math.min(frameIdx, Math.max(0, totalFrames - 1))}
                onChange={(e) => {
                  setIsPlaying(false);
                  setFrameIdx(Number(e.target.value));
                }}
                style={{ flex: 1, accentColor: '#5AC8FA' }}
              />

              <span className="tnum" style={{ fontSize: 13, fontWeight: 600, minWidth: 50, textAlign: 'right' }}>
                {currentEpoch ? formatTimeInZone(currentEpoch, timezone) : '--:--'}
              </span>
            </>
          ) : (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%' }}>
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
    const id = `pin_${center.lat.toFixed(4)}_${center.lon.toFixed(4)}`;
    onConfirmCity({
      id,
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
          <button type="button" onClick={onClose} style={iconBtnStyle}>
            <X size={16} />
          </button>
        </div>

        <div
          style={{ position: 'relative', flex: 1, overflow: 'hidden', touchAction: 'none', cursor: 'grab' }}
          onPointerDown={handlePointerDown}
          onPointerMove={handlePointerMove}
          onPointerUp={handlePointerUp}
          onWheel={(e) => {
            e.preventDefault();
            setZoom((z) => Math.max(4, Math.min(13, z - e.deltaY * 0.002)));
          }}
        >
          <canvas ref={canvasRef} style={{ width: '100%', height: '100%', display: 'block' }} />

          {/* Centered Crosshair Pin */}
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
            <button type="button" onClick={() => setZoom((z) => Math.min(13, z + 0.8))} style={iconBtnStyle}>
              <Plus size={16} />
            </button>
            <button type="button" onClick={() => setZoom((z) => Math.max(4, z - 0.8))} style={iconBtnStyle}>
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

const iconBtnStyle: React.CSSProperties = {
  width: 34,
  height: 34,
  borderRadius: '50%',
  border: '0.5px solid rgba(255,255,255,0.14)',
  background: 'rgba(20, 28, 44, 0.85)',
  color: '#FFFFFF',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  cursor: 'pointer',
};
