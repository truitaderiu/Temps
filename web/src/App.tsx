import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  List,
  Map as MapIcon,
  Navigation,
  PanelLeftClose,
  PanelLeftOpen,
  RefreshCw,
} from 'lucide-react';
import type {
  AppleDetailSheet,
  CitySearchResult,
  RadarTimeline,
  SavedCity,
  UserSettings,
  WeatherBundle,
  WeatherMapLayer,
  WindUnit,
} from './domain/models';
import {
  MAX_VALID_CATALONIA_ALTITUDE_METERS,
  fetchClimateAverages,
  fetchNearestXemaMatch,
  fetchOpenMeteoAirQuality,
  fetchOpenMeteoForecast,
  fetchRainViewerTimeline,
  reverseGeocode,
} from './data/api';
import { fuseWeatherData, reconcileXemaToggle } from './data/fusionEngine';
import {
  dayIndexForEpoch,
  formatTimeInZone,
  localDateIsoInZone,
  mapWmoWeather,
} from './domain/formatting';
import {
  computeSolarElevationNormalized,
  glassPaletteFor,
  resolveSkyVisualState,
} from './shaders/skySolarMath';
import { WeatherSkyBackground } from './shaders/WeatherSkyBackground';
import { HeroHeader } from './components/HeroHeader';
import { HourlyForecastCard } from './components/HourlyForecastCard';
import { DailyForecastCard } from './components/DailyForecastCard';
import { BentoGridSection } from './components/BentoGridSection';
import { DetailSheetModal } from './components/DetailSheetModal';
import { XemaTelemetryModal } from './components/XemaTelemetryModal';
import {
  InteractiveRadarModal,
  MapLocationPickerModal,
} from './components/RadarComponents';
import { CityListPanel } from './components/CityListPanel';
import { GlassCard, GlassDivider } from './components/GlassCard';

const STORAGE_CITIES_KEY = 'temps_web_cities_v1';
const STORAGE_SETTINGS_KEY = 'temps_web_settings_v1';
const STORAGE_CACHE_KEY = 'temps_web_weather_cache_v1';

const DEFAULT_CITIES: SavedCity[] = [
  {
    id: 'default_barcelona',
    name: 'Barcelona',
    region: 'Catalunya',
    country: 'Espanya',
    latitude: 41.3874,
    longitude: 2.1686,
    timezone: 'Europe/Madrid',
    isCurrentLocation: false,
    sortOrder: 0,
  },
  {
    id: 'default_girona',
    name: 'Girona',
    region: 'Catalunya',
    country: 'Espanya',
    latitude: 41.9794,
    longitude: 2.8214,
    timezone: 'Europe/Madrid',
    isCurrentLocation: false,
    sortOrder: 1,
  },
  {
    id: 'default_lleida',
    name: 'Lleida',
    region: 'Catalunya',
    country: 'Espanya',
    latitude: 41.6176,
    longitude: 0.62,
    timezone: 'Europe/Madrid',
    isCurrentLocation: false,
    sortOrder: 2,
  },
  {
    id: 'default_tarragona',
    name: 'Tarragona',
    region: 'Catalunya',
    country: 'Espanya',
    latitude: 41.1189,
    longitude: 1.2445,
    timezone: 'Europe/Madrid',
    isCurrentLocation: false,
    sortOrder: 3,
  },
];

function loadSavedCities(): SavedCity[] {
  try {
    const raw = localStorage.getItem(STORAGE_CITIES_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as SavedCity[];
      if (Array.isArray(parsed) && parsed.length > 0) return parsed;
    }
  } catch {
    // ignore
  }
  return DEFAULT_CITIES;
}

function loadSettings(): UserSettings {
  try {
    const raw = localStorage.getItem(STORAGE_SETTINGS_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<UserSettings>;
      return {
        windUnit: parsed.windUnit ?? 'KMH',
        xemaOverrideEnabled: parsed.xemaOverrideEnabled ?? true,
      };
    }
  } catch {
    // ignore
  }
  return { windUnit: 'KMH', xemaOverrideEnabled: true };
}

function loadWeatherCache(): Record<string, WeatherBundle> {
  try {
    const raw = localStorage.getItem(STORAGE_CACHE_KEY);
    if (raw) return JSON.parse(raw) as Record<string, WeatherBundle>;
  } catch {
    // ignore
  }
  return {};
}

export const App: React.FC = () => {
  const [cities, setCities] = useState<SavedCity[]>(loadSavedCities);
  const [selectedCityId, setSelectedCityId] = useState<string>(() => loadSavedCities()[0]?.id ?? 'default_barcelona');
  const [settings, setSettings] = useState<UserSettings>(loadSettings);
  const [weatherByCityId, setWeatherByCityId] = useState<Record<string, WeatherBundle>>(loadWeatherCache);
  const [loadingIds, setLoadingIds] = useState<Record<string, boolean>>({});
  const [errorIds, setErrorIds] = useState<Record<string, boolean>>({});
  const [radarTimeline, setRadarTimeline] = useState<RadarTimeline | null>(null);

  // Navigation & Modals
  const [mobileCityListOpen, setMobileCityListOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [detailSheet, setDetailSheet] = useState<{
    sheet: AppleDetailSheet;
    dayIndex: number;
  } | null>(null);
  const [xemaOpen, setXemaOpen] = useState(false);
  const [radarLayer, setRadarLayer] = useState<WeatherMapLayer | null>(null);
  const [mapPickerOpen, setMapPickerOpen] = useState(false);

  // Scroll collapse progress for sticky compact Apple Weather header
  const scrollRef = useRef<HTMLDivElement | null>(null);
  const [collapseProgress, setCollapseProgress] = useState(0);

  // Persist cities & settings
  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_CITIES_KEY, JSON.stringify(cities));
    } catch {
      // ignore
    }
  }, [cities]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_SETTINGS_KEY, JSON.stringify(settings));
    } catch {
      // ignore
    }
  }, [settings]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_CACHE_KEY, JSON.stringify(weatherByCityId));
    } catch {
      // ignore quota
    }
  }, [weatherByCityId]);

  const activeCity = useMemo(
    () => cities.find((c) => c.id === selectedCityId) ?? cities[0] ?? null,
    [cities, selectedCityId],
  );
  const activeBundle = activeCity ? weatherByCityId[activeCity.id] ?? null : null;

  // Fetch weather for a city (Open-Meteo Forecast + Air Quality + XEMA + Climate Normals)
  const refreshCity = useCallback(
    async (city: SavedCity, force = false) => {
      const existing = weatherByCityId[city.id];
      const nowSec = Math.floor(Date.now() / 1000);
      const hasInvalidXemaAltitude =
        (existing?.xemaTelemetry?.altitudeMeters ?? 0) > MAX_VALID_CATALONIA_ALTITUDE_METERS;
      if (!force && existing && !hasInvalidXemaAltitude && nowSec - existing.fetchedAtEpochSeconds < 900) {
        return;
      }

      setLoadingIds((prev) => ({ ...prev, [city.id]: true }));
      setErrorIds((prev) => ({ ...prev, [city.id]: false }));

      try {
        const [forecast, aq] = await Promise.all([
          fetchOpenMeteoForecast(city.latitude, city.longitude),
          fetchOpenMeteoAirQuality(city.latitude, city.longitude),
        ]);

        const elev = typeof forecast?.elevation === 'number' ? Math.round(forecast.elevation) : null;
        const xemaMatch = await fetchNearestXemaMatch(city.latitude, city.longitude, elev);

        const initialBundle = fuseWeatherData({
          city,
          forecast,
          airQuality: aq,
          xemaMatch,
          xemaOverrideEnabled: settings.xemaOverrideEnabled,
          climateAverages: existing?.climateAverages ?? null,
        });

        setWeatherByCityId((prev) => ({ ...prev, [city.id]: initialBundle }));

        // Fetch 10-year ERA5 climate normals asynchronously so initial UI renders immediately
        const todayIso =
          initialBundle.daily[0]?.dateIso ||
          localDateIsoInZone(nowSec, initialBundle.city.timezone);
        const todayMax = initialBundle.daily[0]?.tempMax ?? initialBundle.current.temperature;
        fetchClimateAverages(city.latitude, city.longitude, todayIso, todayMax).then((averages) => {
          if (!averages) return;
          setWeatherByCityId((prev) => {
            const cur = prev[city.id];
            if (!cur) return prev;
            return { ...prev, [city.id]: { ...cur, climateAverages: averages } };
          });
        });
      } catch {
        setErrorIds((prev) => ({ ...prev, [city.id]: true }));
      } finally {
        setLoadingIds((prev) => ({ ...prev, [city.id]: false }));
      }
    },
    [settings.xemaOverrideEnabled, weatherByCityId],
  );

  // Initial load: radar timeline + active city + background refresh of saved cities
  useEffect(() => {
    fetchRainViewerTimeline().then((tl) => {
      if (tl) setRadarTimeline(tl);
    });
  }, []);

  useEffect(() => {
    if (activeCity) {
      refreshCity(activeCity, false);
    }
  }, [activeCity?.id]);

  // Background hydrate sidebar/list cards
  useEffect(() => {
    cities.forEach((c) => {
      if (!weatherByCityId[c.id] && !loadingIds[c.id]) {
        refreshCity(c, false);
      }
    });
  }, [cities]);

  // Optional Browser Geolocation on first load if no current-location city yet
  useEffect(() => {
    if (!('geolocation' in navigator)) return;
    if (cities.some((c) => c.isCurrentLocation)) return;
    navigator.geolocation.getCurrentPosition(
      async (pos) => {
        const lat = pos.coords.latitude;
        const lon = pos.coords.longitude;
        const geo = await reverseGeocode(lat, lon);
        const gpsCity: SavedCity = {
          id: 'current_location',
          name: geo.name || 'Ubicació actual',
          region: geo.region,
          country: geo.country,
          latitude: lat,
          longitude: lon,
          timezone: Intl.DateTimeFormat().resolvedOptions().timeZone || 'Europe/Madrid',
          isCurrentLocation: true,
          sortOrder: -1,
        };
        setCities((prev) => [gpsCity, ...prev.filter((c) => !c.isCurrentLocation)]);
        setSelectedCityId(gpsCity.id);
      },
      () => {
        // User denied or unavailable — keep default Barcelona seamlessly
      },
      { timeout: 6000, maximumAge: 300_000 },
    );
  }, []);

  // Reconcile XEMA toggle immediately across cached bundles
  const handleToggleXema = (enabled: boolean) => {
    setSettings((s) => ({ ...s, xemaOverrideEnabled: enabled }));
    setWeatherByCityId((prev) => {
      const next: Record<string, WeatherBundle> = {};
      for (const [id, b] of Object.entries(prev)) {
        next[id] = reconcileXemaToggle(b, enabled);
      }
      return next;
    });
  };

  const handleSetWindUnit = (windUnit: WindUnit) => {
    setSettings((s) => ({ ...s, windUnit }));
  };

  const handleAddSearchCity = (result: CitySearchResult) => {
    const existing = cities.find((c) => c.id === result.id);
    if (existing) {
      setSelectedCityId(existing.id);
      return;
    }
    const newCity: SavedCity = {
      id: result.id,
      name: result.name,
      region: result.admin1 ?? '',
      country: result.country,
      latitude: result.latitude,
      longitude: result.longitude,
      timezone: result.timezone,
      isCurrentLocation: false,
      sortOrder: cities.length,
    };
    setCities((prev) => [...prev, newCity]);
    setSelectedCityId(newCity.id);
  };

  const handleAddCustomCity = (city: SavedCity) => {
    setMapPickerOpen(false);
    setCities((prev) => {
      const exists = prev.some((c) => c.id === city.id);
      return exists ? prev : [...prev, city];
    });
    setSelectedCityId(city.id);
    setMobileCityListOpen(false);
  };

  const handleDeleteCity = (cityId: string) => {
    setCities((prev) => {
      const filtered = prev.filter((c) => c.id !== cityId);
      if (selectedCityId === cityId && filtered[0]) {
        setSelectedCityId(filtered[0].id);
      }
      return filtered;
    });
  };

  const handleReorderCities = (orderedIds: string[]) => {
    setCities((prev) => {
      if (prev.length <= 1) return prev;
      const byId = new Map(prev.map((c) => [c.id, c]));
      const gps = prev.filter((c) => c.isCurrentLocation).map((c) => ({ ...c, sortOrder: -1 }));
      const moved: SavedCity[] = [];
      const seen = new Set<string>();
      for (const id of orderedIds) {
        const c = byId.get(id);
        if (c && !c.isCurrentLocation && !seen.has(id)) {
          seen.add(id);
          moved.push(c);
        }
      }
      for (const c of prev) {
        if (!c.isCurrentLocation && !seen.has(c.id)) moved.push(c);
      }
      return [...gps, ...moved.map((c, idx) => ({ ...c, sortOrder: idx }))];
    });
  };

  const handleRestoreCity = (city: SavedCity, previousOrderedIds: string[]) => {
    setCities((prev) => {
      const exists = prev.some((c) => c.id === city.id);
      const base = exists ? prev : [...prev, city];
      const byId = new Map(base.map((c) => [c.id, c]));
      const gps = base.filter((c) => c.isCurrentLocation).map((c) => ({ ...c, sortOrder: -1 }));
      const ordered: SavedCity[] = [];
      const seen = new Set<string>();
      for (const id of previousOrderedIds) {
        const c = byId.get(id);
        if (c && !c.isCurrentLocation && !seen.has(id)) {
          seen.add(id);
          ordered.push(c);
        }
      }
      for (const c of base) {
        if (!c.isCurrentLocation && !seen.has(c.id)) ordered.push(c);
      }
      return [...gps, ...ordered.map((c, idx) => ({ ...c, sortOrder: idx }))];
    });
  };

  // Keyboard arrow navigation between cities when no modal is open
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (detailSheet || xemaOpen || radarLayer || mapPickerOpen || mobileCityListOpen) return;
      if (document.activeElement?.tagName === 'INPUT') return;
      const idx = cities.findIndex((c) => c.id === activeCity?.id);
      if (e.key === 'ArrowRight' && idx < cities.length - 1) {
        setSelectedCityId(cities[idx + 1].id);
      } else if (e.key === 'ArrowLeft' && idx > 0) {
        setSelectedCityId(cities[idx - 1].id);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [cities, activeCity?.id, detailSheet, xemaOpen, radarLayer, mapPickerOpen, mobileCityListOpen]);

  // Reset scroll when switching cities
  useEffect(() => {
    scrollRef.current?.scrollTo({ top: 0, behavior: 'auto' });
    setCollapseProgress(0);
  }, [activeCity?.id]);

  // Sky visual condition & dynamic GlassPalette CSS vars
  const activeCondition = useMemo(() => {
    if (!activeBundle) return 'CLEAR_NIGHT';
    return mapWmoWeather(activeBundle.current.conditionWmoCode, activeBundle.current.isDay).visualCondition;
  }, [activeBundle]);

  const solarElevation = useMemo(() => {
    if (!activeBundle) return -0.5;
    return computeSolarElevationNormalized(
      Math.floor(Date.now() / 1000),
      activeBundle.current.sunriseEpochSeconds,
      activeBundle.current.sunsetEpochSeconds,
    );
  }, [activeBundle]);

  const { skyMidRgb, moonSkyBlend } = useMemo(() => {
    const skyState = resolveSkyVisualState(activeCondition, solarElevation);
    const clamped = Math.max(-1, Math.min(1, solarElevation));
    const effectiveElev =
      activeCondition === 'CLEAR_DAY' || activeCondition === 'PARTLY_CLOUDY_DAY'
        ? Math.max(-0.04, clamped)
        : activeCondition === 'CLEAR_NIGHT' || activeCondition === 'PARTLY_CLOUDY_NIGHT'
          ? Math.min(0.04, clamped)
          : clamped;
    const t = Math.max(0, Math.min(1, (effectiveElev + 0.18) / 0.52));
    const dayFactor = t * t * (3 - 2 * t);
    return {
      skyMidRgb: skyState.midColor,
      moonSkyBlend: 0.18 + dayFactor * 0.64,
    };
  }, [activeCondition, solarElevation]);

  useEffect(() => {
    const palette = glassPaletteFor(activeCondition, solarElevation);
    const root = document.documentElement.style;
    root.setProperty('--glass-fill-top', palette.fillTop);
    root.setProperty('--glass-fill-bottom', palette.fillBottom);
    root.setProperty('--glass-border-top', palette.borderTop);
    root.setProperty('--glass-border-bottom', palette.borderBottom);
    root.setProperty('--glass-pill-fill', palette.pillFill);
    root.setProperty('--glass-nav-fill', palette.navBarFill);
  }, [activeCondition, solarElevation]);

  const handleScroll = (e: React.UIEvent<HTMLDivElement>) => {
    const top = e.currentTarget.scrollTop;
    setCollapseProgress(Math.max(0, Math.min(1, top / 160)));
  };

  const compactAlpha = Math.max(0, Math.min(1, (collapseProgress - 0.45) / 0.45));
  const currentIdx = cities.findIndex((c) => c.id === activeCity?.id);
  const isActiveLoading = activeCity ? Boolean(loadingIds[activeCity.id]) : false;
  const hasActiveError = activeCity ? Boolean(errorIds[activeCity.id]) : false;

  return (
    <div className="app-shell">
      {/* Full-bleed WebGL Live Atmospheric Sky */}
      <WeatherSkyBackground condition={activeCondition} solarElevationNormalized={solarElevation} />

      {/* Desktop / Wide Persistent Glass Sidebar */}
      <aside className={`desktop-sidebar ${sidebarCollapsed ? 'collapsed' : ''}`}>
        <CityListPanel
          cities={cities}
          activeCityId={activeCity?.id ?? null}
          weatherByCityId={weatherByCityId}
          settings={settings}
          isSidebar
          onSelectCity={(id) => setSelectedCityId(id)}
          onAddCity={handleAddSearchCity}
          onDeleteCity={handleDeleteCity}
          onReorderCities={handleReorderCities}
          onRestoreCity={handleRestoreCity}
          onSetWindUnit={handleSetWindUnit}
          onToggleXema={handleToggleXema}
          onOpenMapPicker={() => setMapPickerOpen(true)}
        />
      </aside>

      {/* Main Weather Stage */}
      <main className="main-stage">
        {/* Desktop Floating Toolbar (Sidebar toggle + Map + Refresh) */}
        <div className="desktop-toolbar">
          <button
            type="button"
            className="glass-pill"
            onClick={() => setSidebarCollapsed((c) => !c)}
            title={sidebarCollapsed ? 'Mostra ciutats' : 'Amaga barra lateral'}
            style={{ padding: '7px 11px' }}
          >
            {sidebarCollapsed ? <PanelLeftOpen size={15} /> : <PanelLeftClose size={15} />}
          </button>

          <div style={{ display: 'flex', gap: 8 }}>
            <button
              type="button"
              className="glass-pill"
              onClick={() => activeCity && refreshCity(activeCity, true)}
              title="Actualitza"
            >
              <RefreshCw size={13.5} style={isActiveLoading ? { animation: 'spin 0.8s linear infinite' } : undefined} />
              <span>Actualitza</span>
            </button>
            <button
              type="button"
              className="glass-pill"
              onClick={() => setRadarLayer('PRECIPITATION')}
            >
              <MapIcon size={13.5} />
              <span>Radar</span>
            </button>
          </div>
        </div>

        {/* Sticky Compact Header on Scroll */}
        {activeBundle && compactAlpha > 0.02 && (
          <div
            onClick={() => scrollRef.current?.scrollTo({ top: 0, behavior: 'smooth' })}
            style={{
              position: 'absolute',
              top: 0,
              left: 0,
              right: 0,
              zIndex: 22,
              padding: '10px 24px 12px',
              textAlign: 'center',
              background: 'linear-gradient(180deg, rgba(10, 20, 38, 0.56) 0%, rgba(10, 20, 38, 0.28) 65%, transparent 100%)',
              backdropFilter: 'blur(12px)',
              WebkitBackdropFilter: 'blur(12px)',
              maskImage: 'linear-gradient(180deg, #000 72%, transparent 100%)',
              WebkitMaskImage: 'linear-gradient(180deg, #000 72%, transparent 100%)',
              opacity: compactAlpha,
              cursor: 'pointer',
              pointerEvents: compactAlpha > 0.2 ? 'auto' : 'none',
            }}
          >
            <div style={{ fontSize: 20, fontWeight: 500, textShadow: '0 1px 8px rgba(0,0,0,0.35)' }}>
              {activeBundle.city.name}
            </div>
            <div className="tnum" style={{ fontSize: 13.5, color: 'rgba(255,255,255,0.84)' }}>
              {Math.round(activeBundle.current.temperature)}° |{' '}
              {mapWmoWeather(activeBundle.current.conditionWmoCode, activeBundle.current.isDay).description}
            </div>
          </div>
        )}

        {/* Scrollable Weather Dashboard */}
        <div ref={scrollRef} className="temps-scroll" onScroll={handleScroll} style={{ flex: 1 }}>
          {activeBundle ? (
            <div className="weather-content-wrap">
              <HeroHeader
                bundle={activeBundle}
                hasRefreshError={hasActiveError}
                collapseProgress={collapseProgress}
                onOpenTemperatureDetail={() => setDetailSheet({ sheet: 'TEMPERATURE', dayIndex: 0 })}
                onOpenXemaTelemetry={() => setXemaOpen(true)}
                onRetryRefresh={() => activeCity && refreshCity(activeCity, true)}
              />

              {/* Hourly Forecast Full-Width */}
              <HourlyForecastCard
                cityId={activeBundle.city.id}
                hourly={activeBundle.hourly}
                daily={activeBundle.daily}
                todayDateIso={activeBundle.daily[0]?.dateIso}
                timezone={activeBundle.city.timezone}
                windUnit={settings.windUnit}
                currentConditionWmoCode={activeBundle.current.conditionWmoCode}
                todayWindGustsMaxKmh={activeBundle.daily[0]?.windGustsMaxKmh}
                onHourClick={(hour) => {
                  const dIdx = dayIndexForEpoch(
                    activeBundle.daily,
                    hour.epochSeconds,
                    activeBundle.city.timezone,
                  );
                  setDetailSheet({ sheet: 'TEMPERATURE', dayIndex: dIdx });
                }}
                onHeaderClick={() => setDetailSheet({ sheet: 'TEMPERATURE', dayIndex: 0 })}
                onSunEventClick={() => setDetailSheet({ sheet: 'SUN', dayIndex: 0 })}
              />

              {/* Adaptive Top Split on Desktop: 10-Day Forecast + Bento Grid */}
              <div className="dashboard-main-grid">
                <DailyForecastCard
                  daily={activeBundle.daily}
                  currentTemp={activeBundle.current.temperature}
                  onDayClick={(dayIndex) => setDetailSheet({ sheet: 'TEMPERATURE', dayIndex })}
                />

                <BentoGridSection
                  bundle={activeBundle}
                  windUnit={settings.windUnit}
                  radarTimeline={radarTimeline}
                  skyMidRgb={skyMidRgb}
                  moonSkyBlend={moonSkyBlend}
                  onOpenRadar={() => setRadarLayer('PRECIPITATION')}
                  onOpenSheet={(sheet) => setDetailSheet({ sheet, dayIndex: 0 })}
                />
              </div>

              {/* Attribution Footer */}
              <footer style={{ textAlign: 'center', padding: '10px 8px 16px' }}>
                <div className="tnum" style={{ fontSize: 11, color: 'rgba(255,255,255,0.56)' }}>
                  Actualitzat a les {formatTimeInZone(activeBundle.fetchedAtEpochSeconds, activeBundle.city.timezone)}
                </div>
                <div style={{ fontSize: 11, color: 'rgba(255,255,255,0.45)', marginTop: 4 }}>
                  AROME HD · ECMWF IFS · ICON-EU · Meteocat XEMA · RainViewer · Esri
                </div>
              </footer>
            </div>
          ) : hasActiveError && !isActiveLoading ? (
            <div style={{ height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 24 }}>
              <GlassCard style={{ maxWidth: 360, width: '100%', alignItems: 'center', gap: 12, textAlign: 'center' }}>
                <div style={{ fontSize: 22, fontWeight: 500 }}>{activeCity?.name}</div>
                <div style={{ fontSize: 14, color: 'rgba(238,245,255,0.78)' }}>
                  No s&apos;han pogut carregar les dades meteorològiques.
                </div>
                <button
                  type="button"
                  className="glass-pill"
                  onClick={() => activeCity && refreshCity(activeCity, true)}
                >
                  <RefreshCw size={14} /> Torna-ho a provar
                </button>
              </GlassCard>
            </div>
          ) : (
            <div style={{ height: '100%', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 14 }}>
              <div style={{ fontSize: 30, fontWeight: 400 }}>{activeCity?.name}</div>
              <div className="spinner" />
              <div style={{ fontSize: 14, color: 'rgba(238,245,255,0.75)' }}>Carregant la previsió…</div>
            </div>
          )}
        </div>

        {/* Mobile Bottom Navigation Bar (1:1 Apple Weather / Temps Android) */}
        <nav className="mobile-bottom-bar">
          <GlassDivider />
          <div
            style={{
              height: 52,
              padding: '0 14px',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
            }}
          >
            <button
              type="button"
              onClick={() => setRadarLayer('PRECIPITATION')}
              aria-label="Obre el radar de precipitació"
              style={navIconBtnStyle}
            >
              <MapIcon size={22} />
            </button>

            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              {cities.slice(0, 12).map((c, idx) => {
                const isActive = idx === currentIdx;
                return (
                  <button
                    key={c.id}
                    type="button"
                    onClick={() => setSelectedCityId(c.id)}
                    aria-label={c.name}
                    style={{
                      background: 'transparent',
                      border: 'none',
                      padding: 2,
                      display: 'flex',
                      alignItems: 'center',
                      cursor: 'pointer',
                    }}
                  >
                    {c.isCurrentLocation ? (
                      <Navigation
                        size={12}
                        fill={isActive ? '#FFFFFF' : 'rgba(255,255,255,0.36)'}
                        color={isActive ? '#FFFFFF' : 'rgba(255,255,255,0.36)'}
                      />
                    ) : (
                      <span
                        style={{
                          width: isActive ? 7 : 6,
                          height: isActive ? 7 : 6,
                          borderRadius: '50%',
                          background: isActive ? '#FFFFFF' : 'rgba(255,255,255,0.36)',
                        }}
                      />
                    )}
                  </button>
                );
              })}
            </div>

            <button
              type="button"
              onClick={() => setMobileCityListOpen(true)}
              aria-label="Llista de ciutats"
              style={navIconBtnStyle}
            >
              <List size={22} />
            </button>
          </div>
        </nav>
      </main>

      {/* Mobile Full-Screen City List Overlay */}
      {mobileCityListOpen && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 55,
            background: '#000000',
            animation: 'fadeIn 0.16s ease-out',
          }}
        >
          <CityListPanel
            cities={cities}
            activeCityId={activeCity?.id ?? null}
            weatherByCityId={weatherByCityId}
            settings={settings}
            onSelectCity={(id) => setSelectedCityId(id)}
            onAddCity={handleAddSearchCity}
            onDeleteCity={handleDeleteCity}
            onReorderCities={handleReorderCities}
            onRestoreCity={handleRestoreCity}
            onSetWindUnit={handleSetWindUnit}
            onToggleXema={handleToggleXema}
            onOpenMapPicker={() => {
              setMobileCityListOpen(false);
              setMapPickerOpen(true);
            }}
            onCloseMobile={() => setMobileCityListOpen(false)}
          />
        </div>
      )}

      {/* 12 Dedicated Apple Weather Detail Sheets */}
      {detailSheet && activeBundle && (
        <DetailSheetModal
          sheet={detailSheet.sheet}
          bundle={activeBundle}
          windUnit={settings.windUnit}
          initialDayIndex={detailSheet.dayIndex}
          onSwitchSheet={(s) => setDetailSheet((prev) => (prev ? { ...prev, sheet: s } : null))}
          onOpenMapLayer={(layer) => {
            setDetailSheet(null);
            setRadarLayer(layer);
          }}
          onClose={() => setDetailSheet(null)}
        />
      )}

      {/* XEMA Telemetry & Multi-Model Consensus Sheet */}
      {xemaOpen && activeBundle && (
        <XemaTelemetryModal
          bundle={activeBundle}
          windUnit={settings.windUnit}
          onClose={() => setXemaOpen(false)}
        />
      )}

      {/* Multi-Layer Interactive Radar Modal */}
      {radarLayer && activeCity && (
        <InteractiveRadarModal
          cityName={activeCity.name}
          latitude={activeCity.latitude}
          longitude={activeCity.longitude}
          timezone={activeCity.timezone}
          windUnit={settings.windUnit}
          radarTimeline={radarTimeline}
          initialLayer={radarLayer}
          onRetryRadar={() =>
            fetchRainViewerTimeline().then((tl) => {
              if (tl) setRadarTimeline(tl);
            })
          }
          onClose={() => setRadarLayer(null)}
        />
      )}

      {/* Map Pin-Drop Picker Modal ("Tria al mapa") */}
      {mapPickerOpen && (
        <MapLocationPickerModal
          initialLatitude={activeCity?.latitude ?? 41.3874}
          initialLongitude={activeCity?.longitude ?? 2.1686}
          onConfirmCity={handleAddCustomCity}
          onClose={() => setMapPickerOpen(false)}
        />
      )}
    </div>
  );
};

const navIconBtnStyle: React.CSSProperties = {
  background: 'transparent',
  border: 'none',
  color: '#FFFFFF',
  padding: 6,
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  cursor: 'pointer',
};
