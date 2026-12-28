import React, { useEffect, useRef, useState } from 'react';
import {
  Check,
  ChevronDown,
  ChevronUp,
  GripVertical,
  MapPinPlus,
  Minus,
  MoreHorizontal,
  Navigation,
  Pencil,
  Plus,
  Search,
  Trash2,
  X,
} from 'lucide-react';
import type {
  CitySearchResult,
  SavedCity,
  UserSettings,
  WeatherBundle,
  WindUnit,
} from '../domain/models';
import { searchCities } from '../data/api';
import {
  formatTimeInZone,
  mapWmoWeather,
  windUnitLabel,
} from '../domain/formatting';
import {
  computeSolarElevationNormalized,
  weatherCardGradientCss,
} from '../shaders/skySolarMath';
import { GlassDivider } from './GlassCard';

export const CityListPanel: React.FC<{
  cities: SavedCity[];
  activeCityId: string | null;
  weatherByCityId: Record<string, WeatherBundle>;
  settings: UserSettings;
  isSidebar?: boolean;
  onSelectCity: (cityId: string) => void;
  onAddCity: (result: CitySearchResult) => void;
  onDeleteCity: (cityId: string) => void;
  onReorderCities: (orderedIds: string[]) => void;
  onRestoreCity: (city: SavedCity, previousOrderedIds: string[]) => void;
  onSetWindUnit: (unit: WindUnit) => void;
  onToggleXema: (enabled: boolean) => void;
  onOpenMapPicker: () => void;
  onCloseMobile?: () => void;
}> = ({
  cities,
  activeCityId,
  weatherByCityId,
  settings,
  isSidebar = false,
  onSelectCity,
  onAddCity,
  onDeleteCity,
  onReorderCities,
  onRestoreCity,
  onSetWindUnit,
  onToggleXema,
  onOpenMapPicker,
  onCloseMobile,
}) => {
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<CitySearchResult[]>([]);
  const [isSearching, setIsSearching] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [isEditing, setIsEditing] = useState(false);
  const [draggedId, setDraggedId] = useState<string | null>(null);
  const [dragOverId, setDragOverId] = useState<string | null>(null);
  const [undoState, setUndoState] = useState<{ city: SavedCity; previousOrderedIds: string[] } | null>(null);
  const menuWrapRef = useRef<HTMLDivElement | null>(null);
  const undoTimerRef = useRef<number | undefined>(undefined);

  const savedIds = new Set(cities.map((c) => c.id));
  const regularCities = cities.filter((c) => !c.isCurrentLocation);
  const hasDeletableCities = cities.length > 1 && regularCities.length > 0;

  useEffect(() => {
    return () => {
      if (undoTimerRef.current) window.clearTimeout(undoTimerRef.current);
    };
  }, []);

  const triggerDeleteWithUndo = (city: SavedCity) => {
    if (city.isCurrentLocation || cities.length <= 1) return;
    const previousOrderedIds = cities.filter((c) => !c.isCurrentLocation).map((c) => c.id);
    onDeleteCity(city.id);
    if (undoTimerRef.current) window.clearTimeout(undoTimerRef.current);
    setUndoState({ city, previousOrderedIds });
    undoTimerRef.current = window.setTimeout(() => {
      setUndoState(null);
    }, 4500);
  };

  const handleUndoDelete = () => {
    if (!undoState) return;
    if (undoTimerRef.current) window.clearTimeout(undoTimerRef.current);
    onRestoreCity(undoState.city, undoState.previousOrderedIds);
    setUndoState(null);
  };

  const moveCityByOffset = (cityId: string, delta: -1 | 1) => {
    const ids = regularCities.map((c) => c.id);
    const idx = ids.indexOf(cityId);
    if (idx < 0) return;
    const nextIdx = idx + delta;
    if (nextIdx < 0 || nextIdx >= ids.length) return;
    const copy = [...ids];
    const [item] = copy.splice(idx, 1);
    copy.splice(nextIdx, 0, item);
    onReorderCities(copy);
  };

  const handleDropOnCity = (targetId: string) => {
    if (!draggedId || draggedId === targetId) {
      setDraggedId(null);
      setDragOverId(null);
      return;
    }
    const ids = regularCities.map((c) => c.id);
    const fromIdx = ids.indexOf(draggedId);
    const toIdx = ids.indexOf(targetId);
    if (fromIdx >= 0 && toIdx >= 0) {
      const copy = [...ids];
      const [item] = copy.splice(fromIdx, 1);
      copy.splice(toIdx, 0, item);
      onReorderCities(copy);
    }
    setDraggedId(null);
    setDragOverId(null);
  };

  useEffect(() => {
    if (!menuOpen) return;
    const onPointerDown = (e: MouseEvent) => {
      if (menuWrapRef.current && !menuWrapRef.current.contains(e.target as Node)) {
        setMenuOpen(false);
      }
    };
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setMenuOpen(false);
    };
    document.addEventListener('mousedown', onPointerDown);
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('mousedown', onPointerDown);
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [menuOpen]);

  useEffect(() => {
    if (isEditing && !hasDeletableCities) setIsEditing(false);
  }, [isEditing, hasDeletableCities]);

  useEffect(() => {
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      setResults([]);
      setIsSearching(false);
      return;
    }
    let cancelled = false;
    setIsSearching(true);
    const t = window.setTimeout(async () => {
      try {
        const res = await searchCities(trimmed);
        if (!cancelled) setResults(res);
      } catch {
        if (!cancelled) setResults([]);
      } finally {
        if (!cancelled) setIsSearching(false);
      }
    }, 300);
    return () => {
      cancelled = true;
      window.clearTimeout(t);
    };
  }, [query]);

  return (
      <div
        style={{
          position: 'relative',
          display: 'flex',
          flexDirection: 'column',
          height: '100%',
          background: isSidebar ? 'transparent' : '#000000',
        }}
      >
      {/* Top Header */}
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          padding: isSidebar ? '16px 14px 10px' : '16px 16px 10px',
          gap: 8,
        }}
      >
        <h2 style={{ margin: 0, fontSize: isSidebar ? 24 : 32, fontWeight: 700, letterSpacing: '-0.5px' }}>
          Temps
        </h2>

        <div ref={menuWrapRef} style={{ display: 'flex', alignItems: 'center', gap: 6, position: 'relative' }}>
          {isEditing ? (
            <button
              type="button"
              onClick={() => setIsEditing(false)}
              style={{
                height: 32,
                padding: '0 13px',
                borderRadius: 999,
                border: '0.5px solid rgba(255,255,255,0.18)',
                background: 'rgba(255,255,255,0.16)',
                color: '#FFFFFF',
                fontSize: 12.5,
                fontWeight: 600,
                cursor: 'pointer',
              }}
            >
              Fet
            </button>
          ) : (
            <button
              type="button"
              onClick={onOpenMapPicker}
              style={{
                height: 32,
                padding: '0 10px',
                borderRadius: 999,
                border: '0.5px solid rgba(255,255,255,0.12)',
                background: 'rgba(255,255,255,0.11)',
                color: '#FFFFFF',
                display: 'inline-flex',
                alignItems: 'center',
                gap: 5,
                fontSize: 12,
                fontWeight: 500,
                cursor: 'pointer',
              }}
            >
              <MapPinPlus size={14} />
              <span>Tria al mapa</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => setMenuOpen((o) => !o)}
            aria-label="Més opcions"
            style={{
              width: 32,
              height: 32,
              borderRadius: '50%',
              border: '0.5px solid rgba(255,255,255,0.12)',
              background: 'rgba(255,255,255,0.11)',
              color: '#FFFFFF',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              cursor: 'pointer',
            }}
          >
            <MoreHorizontal size={18} />
          </button>

          {!isSidebar && onCloseMobile && (
            <button
              type="button"
              onClick={onCloseMobile}
              aria-label="Tanca"
              style={{
                width: 32,
                height: 32,
                borderRadius: '50%',
                border: '0.5px solid rgba(255,255,255,0.12)',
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
          )}

          {/* Settings Overflow Popover */}
          {menuOpen && (
            <div
              style={{
                position: 'absolute',
                right: 0,
                top: 40,
                width: 256,
                background: 'rgba(28, 28, 30, 0.94)',
                backdropFilter: 'blur(24px)',
                WebkitBackdropFilter: 'blur(24px)',
                border: '0.5px solid rgba(255,255,255,0.16)',
                borderRadius: 16,
                padding: '10px 0',
                boxShadow: '0 20px 50px rgba(0,0,0,0.6)',
                zIndex: 50,
              }}
            >
              {hasDeletableCities && (
                <>
                  <button
                    type="button"
                    onClick={() => {
                      setIsEditing((e) => !e);
                      setMenuOpen(false);
                    }}
                    style={{
                      width: '100%',
                      padding: '8px 16px',
                      border: 'none',
                      background: 'transparent',
                      color: '#FFFFFF',
                      fontWeight: 500,
                      fontSize: 14,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      cursor: 'pointer',
                    }}
                  >
                    <span>{isEditing ? 'Fet' : 'Edita la llista'}</span>
                    <Pencil size={15} style={{ opacity: 0.72 }} />
                  </button>
                  <GlassDivider style={{ margin: '6px 0' }} />
                </>
              )}
              <div style={{ padding: '4px 16px', fontSize: 10, fontWeight: 600, letterSpacing: '0.7px', color: 'rgba(255,255,255,0.55)' }}>
                UNITAT DEL VENT
              </div>
              {(['KMH', 'MS', 'KT'] as WindUnit[]).map((u) => {
                const sel = settings.windUnit === u;
                return (
                  <button
                    key={u}
                    type="button"
                    onClick={() => {
                      onSetWindUnit(u);
                      setMenuOpen(false);
                    }}
                    style={{
                      width: '100%',
                      padding: '8px 16px',
                      border: 'none',
                      background: 'transparent',
                      color: sel ? '#5AC8FA' : '#FFFFFF',
                      fontWeight: sel ? 600 : 400,
                      fontSize: 14,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      cursor: 'pointer',
                    }}
                  >
                    <span>{windUnitLabel(u)}</span>
                    {sel && <Check size={16} color="#5AC8FA" />}
                  </button>
                );
              })}

              <GlassDivider style={{ margin: '6px 0' }} />

              <div
                onClick={() => onToggleXema(!settings.xemaOverrideEnabled)}
                role="button"
                tabIndex={0}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') onToggleXema(!settings.xemaOverrideEnabled);
                }}
                style={{
                  padding: '8px 16px',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: 10,
                  cursor: 'pointer',
                }}
              >
                <div>
                  <div style={{ fontSize: 13.5, fontWeight: 500 }}>Sensors XEMA (Catalunya)</div>
                  <div style={{ fontSize: 11, color: 'rgba(238,245,255,0.68)', lineHeight: '14px', marginTop: 2 }}>
                    Correcció local amb l&apos;estació Meteocat més propera
                  </div>
                </div>
                <div
                  style={{
                    width: 40,
                    height: 24,
                    borderRadius: 999,
                    background: settings.xemaOverrideEnabled ? '#34C759' : 'rgba(255,255,255,0.2)',
                    position: 'relative',
                    flexShrink: 0,
                    transition: 'background 0.2s',
                  }}
                >
                  <div
                    style={{
                      width: 18,
                      height: 18,
                      borderRadius: '50%',
                      background: '#FFFFFF',
                      position: 'absolute',
                      top: 3,
                      left: settings.xemaOverrideEnabled ? 19 : 3,
                      transition: 'left 0.2s',
                    }}
                  />
                </div>
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Search Bar */}
      <div style={{ padding: isSidebar ? '0 14px 12px' : '0 16px 14px' }}>
        <div
          style={{
            height: 40,
            borderRadius: 12,
            background: 'rgba(255,255,255,0.10)',
            border: '0.5px solid rgba(255,255,255,0.08)',
            display: 'flex',
            alignItems: 'center',
            padding: '0 12px',
            gap: 8,
          }}
        >
          <Search size={17} style={{ opacity: 0.56, flexShrink: 0 }} />
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Cerca una ciutat o municipi"
            style={{
              flex: 1,
              background: 'transparent',
              border: 'none',
              outline: 'none',
              color: '#FFFFFF',
              fontSize: 14.5,
              fontFamily: 'inherit',
            }}
          />
          {query && (
            <button
              type="button"
              onClick={() => setQuery('')}
              style={{
                background: 'transparent',
                border: 'none',
                color: 'rgba(255,255,255,0.65)',
                cursor: 'pointer',
                display: 'flex',
                padding: 2,
              }}
            >
              <X size={15} />
            </button>
          )}
        </div>
      </div>

      {/* Search Results OR Saved Cities */}
      <div className="temps-scroll" style={{ flex: 1, padding: isSidebar ? '0 14px 20px' : '0 16px 28px' }}>
        {query.trim().length > 0 ? (
          isSearching ? (
            <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', gap: 10, paddingTop: 28, fontSize: 13.5, color: 'rgba(238,245,255,0.75)' }}>
              <div className="spinner" style={{ width: 18, height: 18, borderWidth: 2 }} />
              Cercant municipis…
            </div>
          ) : results.length === 0 && query.trim().length >= 2 ? (
            <div style={{ textAlign: 'center', paddingTop: 28, fontSize: 13.5, color: 'rgba(238,245,255,0.65)' }}>
              No s&apos;ha trobat cap ubicació
            </div>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column' }}>
              {results.map((item) => {
                const already = savedIds.has(item.id);
                const sub = [item.admin1, item.country].filter(Boolean).join(' · ');
                return (
                  <React.Fragment key={item.id}>
                    <div
                      onClick={() => {
                        onAddCity(item);
                        setQuery('');
                        if (onCloseMobile) onCloseMobile();
                      }}
                      role="button"
                      tabIndex={0}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          onAddCity(item);
                          setQuery('');
                          if (onCloseMobile) onCloseMobile();
                        }
                      }}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        padding: '12px 6px',
                        cursor: 'pointer',
                        gap: 10,
                      }}
                    >
                      <div style={{ minWidth: 0 }}>
                        <div style={{ fontSize: 15.5, fontWeight: 600 }}>{item.name}</div>
                        {sub && <div style={{ fontSize: 12.5, color: 'rgba(238,245,255,0.68)' }}>{sub}</div>}
                      </div>
                      <span
                        style={{
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: 4,
                          padding: '5px 10px',
                          borderRadius: 999,
                          fontSize: 11,
                          fontWeight: 600,
                          background: already ? 'rgba(255,255,255,0.10)' : 'rgba(90,200,250,0.22)',
                          color: '#FFFFFF',
                          flexShrink: 0,
                        }}
                      >
                        {already ? <Check size={13} color="#34C759" /> : <Plus size={13} color="#5AC8FA" />}
                        {already ? 'Afegida' : 'Afegeix'}
                      </span>
                    </div>
                    <GlassDivider />
                  </React.Fragment>
                );
              })}
            </div>
          )
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {isEditing && regularCities.length > 1 && (
              <div style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.56)', padding: '0 2px 2px' }}>
                Arrossega una ubicació o fes servir ↑/↓ per reordenar
              </div>
            )}
            {cities.map((city) => {
              const bundle = weatherByCityId[city.id];
              const isSelected = city.id === activeCityId;
              const canDelete = !city.isCurrentLocation && cities.length > 1;
              const canReorder = !city.isCurrentLocation && regularCities.length > 1;
              const regularIdx = regularCities.findIndex((c) => c.id === city.id);
              const isDragTarget = dragOverId === city.id && draggedId !== city.id;
              const info = bundle ? mapWmoWeather(bundle.current.conditionWmoCode, bundle.current.isDay) : null;
              const elev = bundle
                ? computeSolarElevationNormalized(
                    Math.floor(Date.now() / 1000),
                    bundle.current.sunriseEpochSeconds,
                    bundle.current.sunsetEpochSeconds,
                  )
                : -0.45;
              const bg = weatherCardGradientCss(info?.visualCondition ?? 'CLEAR_NIGHT', elev);
              const today = bundle?.daily[0];
              const localTime = formatTimeInZone(Math.floor(Date.now() / 1000), city.timezone);

              return (
                <div
                  key={city.id}
                  className={`city-card-wrapper${isDragTarget ? ' city-card-drag-over' : ''}`}
                  draggable={canReorder}
                  onDragStart={(e) => {
                    if (!canReorder) return;
                    setDraggedId(city.id);
                    e.dataTransfer.effectAllowed = 'move';
                    e.dataTransfer.setData('text/plain', city.id);
                  }}
                  onDragOver={(e) => {
                    if (!canReorder || !draggedId || draggedId === city.id) return;
                    e.preventDefault();
                    e.dataTransfer.dropEffect = 'move';
                    if (dragOverId !== city.id) setDragOverId(city.id);
                  }}
                  onDragLeave={() => {
                    if (dragOverId === city.id) setDragOverId(null);
                  }}
                  onDrop={(e) => {
                    if (!canReorder) return;
                    e.preventDefault();
                    handleDropOnCity(city.id);
                  }}
                  onDragEnd={() => {
                    setDraggedId(null);
                    setDragOverId(null);
                  }}
                  style={{ opacity: draggedId === city.id ? 0.55 : 1 }}
                >
                  {isEditing && canDelete && (
                    <button
                      type="button"
                      className="city-card-edit-delete"
                      aria-label={`Elimina ${city.name}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        triggerDeleteWithUndo(city);
                      }}
                    >
                      <Minus size={16} strokeWidth={2.6} />
                    </button>
                  )}

                  <div
                    onClick={() => {
                      if (isEditing) return;
                      onSelectCity(city.id);
                      if (onCloseMobile) onCloseMobile();
                    }}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(e) => {
                      if (isEditing) return;
                      if (e.key === 'Enter' || e.key === ' ') {
                        onSelectCity(city.id);
                        if (onCloseMobile) onCloseMobile();
                      }
                    }}
                    style={{
                      position: 'relative',
                      flex: 1,
                      minWidth: 0,
                      minHeight: isSidebar ? 94 : 110,
                      borderRadius: 18,
                      background: bg,
                      border: isSelected
                        ? '1.5px solid rgba(255,255,255,0.68)'
                        : '0.5px solid rgba(255,255,255,0.14)',
                      padding: isSidebar ? '12px 14px' : '14px 16px',
                      cursor: isEditing ? (canReorder ? 'grab' : 'default') : 'pointer',
                      display: 'flex',
                      flexDirection: 'column',
                      justifyContent: 'space-between',
                      overflow: 'hidden',
                    }}
                  >
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 8 }}>
                      <div style={{ minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
                          {city.isCurrentLocation && <Navigation size={12} fill="#FFF" />}
                          <span
                            style={{
                              fontSize: isSidebar ? 17 : 20,
                              fontWeight: 600,
                              whiteSpace: 'nowrap',
                              overflow: 'hidden',
                              textOverflow: 'ellipsis',
                              textShadow: '0 1px 8px rgba(0,0,0,0.35)',
                            }}
                          >
                            {city.name}
                          </span>
                        </div>
                        <div className="tnum" style={{ fontSize: 12, color: 'rgba(255,255,255,0.82)', marginTop: 1 }}>
                          {city.isCurrentLocation ? 'La meva ubicació' : localTime}
                        </div>
                      </div>

                      <span
                        className="tnum"
                        style={{
                          fontSize: isSidebar ? 34 : 42,
                          lineHeight: 1,
                          fontWeight: 200,
                          textShadow: '0 1px 8px rgba(0,0,0,0.35)',
                          flexShrink: 0,
                        }}
                      >
                        {bundle ? `${Math.round(bundle.current.temperature)}°` : '–°'}
                      </span>
                    </div>

                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 10, fontSize: 12.5 }}>
                      <span style={{ color: 'rgba(255,255,255,0.88)' }}>
                        {info ? info.description : 'Carregant…'}
                      </span>
                      {today && (
                        <span className="tnum" style={{ fontWeight: 500 }}>
                          Màx. {Math.round(today.tempMax)}°&nbsp;&nbsp;Mín. {Math.round(today.tempMin)}°
                        </span>
                      )}
                    </div>
                  </div>

                  {isEditing && canReorder && (
                    <div className="city-card-reorder-controls">
                      <button
                        type="button"
                        className="city-reorder-btn"
                        aria-label={`Puja ${city.name}`}
                        disabled={regularIdx <= 0}
                        onClick={(e) => {
                          e.stopPropagation();
                          moveCityByOffset(city.id, -1);
                        }}
                      >
                        <ChevronUp size={15} />
                      </button>
                      <GripVertical size={14} style={{ opacity: 0.45 }} />
                      <button
                        type="button"
                        className="city-reorder-btn"
                        aria-label={`Baixa ${city.name}`}
                        disabled={regularIdx >= regularCities.length - 1}
                        onClick={(e) => {
                          e.stopPropagation();
                          moveCityByOffset(city.id, 1);
                        }}
                      >
                        <ChevronDown size={15} />
                      </button>
                    </div>
                  )}

                  {!isEditing && canDelete && (
                    <button
                      type="button"
                      className="city-card-hover-delete"
                      title="Elimina ciutat"
                      aria-label={`Elimina ${city.name}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        triggerDeleteWithUndo(city);
                      }}
                    >
                      <Trash2 size={14} />
                    </button>
                  )}
                </div>
              );
            })}

            <div style={{ fontSize: 11, color: 'rgba(255,255,255,0.42)', padding: '10px 4px 0', lineHeight: '15px' }}>
              Fonts: Open-Meteo (AROME HD, ECMWF, ICON-EU), Meteocat XEMA i RainViewer
            </div>
          </div>
        )}
      </div>

      {undoState && (
        <div className="city-undo-toast" role="status" aria-live="polite">
          <span>{undoState.city.name} eliminada</span>
          <button type="button" onClick={handleUndoDelete}>
            Desfés
          </button>
        </div>
      )}
    </div>
  );
};
