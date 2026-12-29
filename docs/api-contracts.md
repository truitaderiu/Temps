# Temps — Verified External API Contracts (Milestone 1A)

> **Empirical Verification Date**: `2026-12-06` (`13:54–14:00 UTC`)  
> **Verification Method**: Live `curl` / HTTP probes verifying HTTP `200`, headers, JSON payloads, out-of-domain edge cases, and visual inspection of decoded PNG/JPEG map & radar tiles.  
> **Zero API Keys Required**: All 5 verified sources operate cleanly without API keys.

---

## Executive Summary & Critical Empirical Findings

Every item below was discovered empirically during live verification and **must** be respected by `data-eng` and `ui-shaders-radar`:

| # | Source | Critical Finding / Gotcha | Required Implementation Rule |
|---|---|---|---|
| 1 | **Open-Meteo Forecast** | Listing `meteofrance_arome_france_hd` first causes `current.weather_code`, `pressure_msl`, `cloud_cover`, `uv_index`, `visibility` to be `null`! Also `uv_index`, `visibility`, and `uv_index_max` are **ALL NULL** on `arome_hd`, `icon_eu`, and `ecmwf_ifs025`. | **Always put `best_match` FIRST**: `models=best_match,meteofrance_arome_france_hd,icon_eu,ecmwf_ifs025`. Read `uv_index`, `visibility`, `uv_index_max`, and `current` from `best_match`. |
| 2 | **Open-Meteo Forecast** | Outside a regional model's geographic domain (e.g., New York, Canary Islands), Open-Meteo **completely omits** those JSON keys from `hourly`/`daily` (it does **not** return arrays of nulls). Querying `arome_hd` alone outside Europe returns **HTTP 400**. | Always use the combined `models=best_match,...` single call (returns HTTP 200 globally). Declare all model-suffixed DTO lists nullable with default `= null` and `ignoreUnknownKeys = true`. |
| 3 | **Meteocat XEMA (Socrata)** | Live today's readings have **`codi_estat` OMITTED (`null`)** (`67,471` of `67,493` rows); `'V'` (Validated) is backfilled days later. All numbers (`valor_lectura`, `latitud`, `altitud`) are **JSON strings**. `data_lectura` is **UTC without `Z`**. Wind is in **`m/s`** (and rural stations use 2m/6m masts, not 10m). Pressure (`34`) is **station QFE**, not sea-level QNH! | **Never** filter `codi_estat='V'`. Parse strings with `.toDoubleOrNull()`. Parse `data_lectura` as UTC (`LocalDateTime` -> `ZoneOffset.UTC`). Multiply XEMA wind by `3.6` (`m/s` -> `km/h`) with fallback `10m (30/31/50) -> 6m (48/49/53) -> 2m (46/47/56)`. Keep Open-Meteo `pressure_msl` (or reduce QFE with barometric formula). |
| 4 | **Open-Meteo Geocoding** | When zero cities match (or query length is 1 char), HTTP `200` is returned with **`results` key omitted** (`{"generationtime_ms": 0.05}`). | Declare `val results: List<GeocodingResultDto> = emptyList()`. |
| 5 | **RainViewer Radar** | Free public tier returns **`radar.nowcast = []` (empty)**, `radar.past` has **13 frames** (2h, 10-min steps) with **opaque hash paths** (`/v2/radar/3946877d2bb6`), and **hard max zoom is `z = 7`** (`z >= 8` returns an HTTP 200 PNG saying `"Zoom Level Not Supported"`!). Color schemes `0..8` all return Universal Blue (`color=2`). | Always build tile URLs from `frame.path` (never `time`), use `size=512`, `color=2`, `1_1`, clamp tile fetch zoom to `min(mapZoom, 7)` (overzooming/cropping the `512×512` `z=7` tile when `mapZoom > 7`), and handle `nowcast.isEmpty()` gracefully. |
| 6 | **Dark Basemap Tiles** | **DO NOT USE CartoDB (`basemaps.cartocdn.com`)!** CartoDB now returns HTTP `200` `image/png` (`2513 B`, `ETag: "wm-da89c20e77c1-dark"`) containing an **`"API KEY REQUIRED"`** watermark! | Use **Esri World Dark Gray Canvas**: `World_Dark_Gray_Base` (JPEG dark OLED land/sea) + `World_Dark_Gray_Reference` (transparent PNG city labels drawn **on top of** RainViewer!). **CRITICAL**: Esri URL path is `/{z}/{y}/{x}` (row/col), whereas RainViewer is `/{z}/{x}/{y}`! |

---

## 1. Open-Meteo Forecast API (Multi-Model Ensemble)

### Endpoint & Verified Production Query
- **Base URL**: `https://api.open-meteo.com/v1/forecast`
- **Method**: `GET`
- **Auth**: None (free non-commercial tier; rate limit headers observed: `X-RateLimit-Limit: 600` weight/min)
- **Recommended Single-Call Production URL**:
```text
https://api.open-meteo.com/v1/forecast
  ?latitude=41.3874
  &longitude=2.1686
  &models=best_match,meteofrance_arome_france_hd,icon_eu,ecmwf_ifs025
  &current=temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,weather_code,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,cloud_cover,is_day,uv_index,visibility
  &hourly=temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,precipitation_probability,weather_code,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility,cloud_cover,is_day
  &daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max
  &forecast_days=10
  &timezone=auto
  &timeformat=unixtime
```
*(Verified HTTP `200 OK` across Barcelona, Sabadell, Girona, Lleida, Tarragona, Tortosa, Palma, Madrid, Canary Islands, and New York.)*

### Time Format Behavior (Verified Both Modes)
- **`timeformat=unixtime` (Recommended)**:
  - `current.time`: `Long` Unix epoch seconds (e.g. `1796564700`), `current.interval`: `900` (15-min).
  - `hourly.time`: `List<Long>` of length `240` (`10 days × 24h`, UTC epoch seconds aligned to local midnight using `utc_offset_seconds`).
  - `daily.time`: `List<Long>` of length `10` (local midnight epoch seconds).
  - `daily.sunrise_*` & `daily.sunset_*`: `List<Long>` (exact Unix epoch seconds, e.g. `1796540558`, `1796574086` — directly compatible with `DailyForecast.sunriseEpochSeconds` / `sunsetEpochSeconds`!).
- **`timeformat=iso8601` (Default if omitted)**:
  - `current.time`: `"2026-12-06T14:45"` (local time in `timezone`, no offset suffix)
  - `hourly.time[0]`: `"2026-12-06T00:00"`
  - `daily.time[0]`: `"2026-12-06"`
  - `daily.sunrise_best_match[0]`: `"2026-12-06T08:02"`

### `current` Object Behavior
- Even when multiple `models=` are passed, `current` keys are **NOT suffixed** with a model name; Open-Meteo populates `current` from the **first** model in `models=`.
- With `best_match` listed first, **all 14 `current` fields are non-null globally** (verified `nulls=[]` in Barcelona, Canary Islands, and New York).
- Verified `current` & `current_units` (Barcelona, `timeformat=unixtime`):
```json
{
  "latitude": 41.414772,
  "longitude": 2.2254717,
  "generationtime_ms": 0.21,
  "utc_offset_seconds": 3600,
  "timezone": "Europe/Madrid",
  "timezone_abbreviation": "GMT+1",
  "elevation": 25.0,
  "current_units": {
    "time": "unixtime",
    "interval": "seconds",
    "temperature_2m": "°C",
    "apparent_temperature": "°C",
    "relative_humidity_2m": "%",
    "dew_point_2m": "°C",
    "precipitation": "mm",
    "weather_code": "wmo code",
    "pressure_msl": "hPa",
    "wind_speed_10m": "km/h",
    "wind_direction_10m": "°",
    "wind_gusts_10m": "km/h",
    "cloud_cover": "%",
    "is_day": "",
    "uv_index": "",
    "visibility": "m"
  },
  "current": {
    "time": 1796564700,
    "interval": 900,
    "temperature_2m": 14.7,
    "apparent_temperature": 11.2,
    "relative_humidity_2m": 61,
    "dew_point_2m": 7.3,
    "precipitation": 0.0,
    "weather_code": 3,
    "pressure_msl": 1030.4,
    "wind_speed_10m": 19.7,
    "wind_direction_10m": 66,
    "wind_gusts_10m": 31.0,
    "cloud_cover": 99,
    "is_day": 1,
    "uv_index": 1.75,
    "visibility": 49240.0
  }
}
```

### Multi-Model Suffixing, Variable Matrix & Forecast Horizons (Empirically Verified in Barcelona)
When multiple models are requested in `models=`, every key in `hourly`, `hourly_units`, `daily`, and `daily_units` (except `time`) is suffixed with `_{model_name}`:
- `*_best_match`
- `*_meteofrance_arome_france_hd`
- `*_icon_eu`
- `*_ecmwf_ifs025`

#### Hourly Availability Matrix (`forecast_days=10`, array length = `240`)

| Variable | Unit | `best_match` | `meteofrance_arome_france_hd` (1.5 km) | `icon_eu` (7 km) | `ecmwf_ifs025` (0.25° global) |
|---|---|---|---|---|---|
| `temperature_2m` | `°C` | 240/240 (10d) | **62/240** (`[0..61]`, ~2.5d) | **128/240** (`[0..127]`, ~5.3d) | **240/240** (10d) |
| `apparent_temperature` | `°C` | 240/240 | **62/240** | **128/240** | **240/240** |
| `relative_humidity_2m` | `%` | 240/240 | **62/240** | **128/240** | **240/240** |
| `dew_point_2m` | `°C` | 240/240 | **62/240** | **128/240** | **240/240** |
| `precipitation` | `mm` | 240/240 | **62/240** | **128/240** | **240/240** |
| `precipitation_probability` | `%` | 240/240 | **0/240 (ALL NULL)** | **128/240** | **240/240** |
| `weather_code` | `wmo code` | 240/240 | **0/240 (ALL NULL)** | **128/240** | **240/240** |
| `pressure_msl` | `hPa` | 240/240 | **0/240 (ALL NULL)** | **128/240** | **240/240** |
| `wind_speed_10m` | `km/h` | 240/240 | **62/240** | **128/240** | **240/240** |
| `wind_direction_10m` | `°` | 240/240 | **62/240** | **128/240** | **240/240** |
| `wind_gusts_10m` | `km/h` | 240/240 | **62/240** | **128/240** | **240/240** |
| `uv_index` | `""` | **240/240** | **0/240 (ALL NULL)** | **0/240 (ALL NULL)** | **0/240 (ALL NULL)** |
| `visibility` | `m` | **240/240** | **0/240 (ALL NULL)** | **0/240 (ALL NULL)** | **0/240 (ALL NULL)** |
| `cloud_cover` | `%` | 240/240 | **0/240 (ALL NULL)** | **128/240** | **240/240** |
| `is_day` | `0/1` | 240/240 | 240/240 | 240/240 | 240/240 |

*(Note: For hours beyond a model's horizon—indices `62..239` for AROME HD and `128..239` for ICON-EU—the array still has length `240` padded with JSON `null` values. Exact horizon length varies by ~±6h depending on the latest model run cycle `00Z/06Z/12Z/18Z`.)*

#### Daily Availability Matrix (`forecast_days=10`, array length = `10`)

| Variable | Unit | `best_match` | `meteofrance_arome_france_hd` | `icon_eu` | `ecmwf_ifs025` |
|---|---|---|---|---|---|
| `weather_code` | `wmo code` | **10/10** | 0/10 (ALL NULL) | **5/10** | **10/10** |
| `temperature_2m_max` | `°C` | **10/10** | **2/10** | **5/10** | **10/10** |
| `temperature_2m_min` | `°C` | **10/10** | **2/10** | **5/10** | **10/10** |
| `sunrise` / `sunset` | `unixtime` / `iso8601` | **10/10** | 10/10 | 10/10 | 10/10 |
| `uv_index_max` | `""` | **10/10** | 0/10 (ALL NULL) | 0/10 (ALL NULL) | 0/10 (ALL NULL) |
| `precipitation_sum` | `mm` | **10/10** | **2/10** | **5/10** | **10/10** |
| `precipitation_probability_max` | `%` | **10/10** | 0/10 (ALL NULL) | **5/10** | **10/10** |
| `wind_speed_10m_max` | `km/h` | **10/10** | **2/10** | **5/10** | **10/10** |
| `wind_gusts_10m_max` | `km/h` | **10/10** | **2/10** | **5/10** | **10/10** |

### Geographic Coverage & Out-of-Domain Automatic Fallback (Verified)
- **Catalonia & Iberian Peninsula** (verified: Barcelona `41.3874, 2.1686`, Sabadell `41.5433, 2.1094`, Girona `41.9794, 2.8214`, Lleida `41.6176, 0.6200`, Tarragona `41.1189, 1.2445`, Tortosa `40.8125, 0.5214`, Palma `39.5696, 2.6502`, Madrid `40.4168, -3.7038`):
  - **All 4 models present**: `best_match` (240h), `meteofrance_arome_france_hd` (62h), `icon_eu` (128h), `ecmwf_ifs025` (240h).
- **Canary Islands (`28.12, -15.43`)**:
  - HTTP `200`. `hourly` has `46` keys (instead of `61`): all `*_meteofrance_arome_france_hd` keys are **COMPLETELY OMITTED** from `hourly`, `hourly_units`, `daily`, and `daily_units`.
  - Present: `best_match` (240h), `icon_eu` (127h), `ecmwf_ifs025` (240h).
- **New York (`40.7128, -74.0060`)**:
  - HTTP `200`. `hourly` has `31` keys: BOTH `*_meteofrance_arome_france_hd` AND `*_icon_eu` keys are **COMPLETELY OMITTED**.
  - Present: `best_match` (240h), `ecmwf_ifs025` (240h).
- **Single-model out-of-domain error**: Calling `models=meteofrance_arome_france_hd` alone for New York returns **HTTP `400 Bad Request`**:
  ```json
  {"reason":"No data is available for this location","error":true}
  ```

### Recommended Multi-Model Blending Rules for `data-eng`
1. **Temperature, Apparent Temp, Humidity, Dew Point, Precipitation, Wind Speed/Dir/Gusts**:
   - Priority: `meteofrance_arome_france_hd` (when non-null, ~0–62h) -> `icon_eu` (when non-null, ~0–128h) -> `ecmwf_ifs025` (0–240h) -> `best_match`.
   - Record `primarySource` (`AROME_HD`, `ICON_EU`, or `ECMWF_IFS`) per hour.
   - Compute ensemble uncertainty (`tempMinSpread`, `tempMaxSpread`, `tempStdDev`, `precipMinSpread`, `precipMaxSpread`) across all non-null values among `{arome, icon, ecmwf}` (and include `best_match` when outside Europe so NY still has `{best_match, ecmwf_ifs025}` spread!).
2. **Weather Code, Pressure MSL, Cloud Cover, Precip Probability**:
   - Priority: `icon_eu` -> `ecmwf_ifs025` -> `best_match` (since AROME HD does not emit these).
3. **UV Index (`uv_index`, `uv_index_max`), Visibility (`visibility`), Sunrise/Sunset**:
   - Always read from `*_best_match`.
4. **Daily 10-Day Forecast**:
   - Blend `temperature_2m_max`/`min` and `precipitation_sum` prioritizing `arome_hd` (days 0–1) -> `icon_eu` (days 2–4) -> `ecmwf_ifs025` (days 5–9) -> `best_match`; read `weather_code` & `precipitation_probability_max` from `icon_eu` -> `ecmwf_ifs025` -> `best_match`; read `uv_index_max`, `sunrise`, `sunset` from `best_match`.

---

## 2. Meteocat XEMA Open Data (Socrata SODA 2 API)

### Discovery & Verified 4x4 Dataset IDs
- **Catalog URL** (verified HTTP `200`, `resultSetSize: 4`):
  `https://analisi.transparenciacatalunya.cat/api/catalog/v1?q=XEMA&limit=20`
  *(Note: `api.us.socrata.com` returns `404`; European Socrata uses `api.eu.socrata.com` or directly `analisi.transparenciacatalunya.cat`.)*
- **SODA 2 Base URL**: `https://analisi.transparenciacatalunya.cat/resource/{dataset_id}.json`
- **Auth**: None required for read-only public access (standard Socrata anonymous throttling applies; send a descriptive `User-Agent: TempsApp/1.0` and cache stations metadata locally for 24h).

| Dataset ID | Official Name | Purpose in Temps | Verified Status |
|---|---|---|---|
| **`yqwd-vj5e`** | *Metadades estacions meteorològiques automàtiques* | XEMA station catalog (245 rows: **188 active** `codi_estat_ema='2'`, 57 decommissioned `'1'`). All are `nom_xarxa="XEMA"`. | HTTP `200`, updated `2026-11-28` |
| **`nzvn-apee`** | *Dades meteorològiques de la XEMA* | Live 30-min semi-hourly (`codi_base='SH'`) meteorological readings across Catalonia. Updated ~every 30 min. | HTTP `200`, updated `2026-12-06T13:46:18Z` |
| **`4fb2-n3yi`** | *Metadades variables meteorològiques* | Official variable code catalog (68 rows: 27 semi-hourly `DAT`, 41 daily `AD`). | HTTP `200`, updated `2025-09-26` |
| **`7bvh-jvq2`** | *Dades meteorològiques diàries de la XEMA* | Daily aggregated summaries (reference only; not required for real-time override). | HTTP `200`, updated `2026-12-06T06:16:13Z` |

---

### 2A. Active Stations Metadata (`yqwd-vj5e`)
- **Verified Query** (returns all 188 active stations in one call, cache in Room for 24h):
  ```text
  https://analisi.transparenciacatalunya.cat/resource/yqwd-vj5e.json?$where=codi_estat_ema='2'&$limit=500
  ```
- **Verified Sample JSON Objects** (Barcelona & Sabadell active stations):
```json
[
  {
    "codi_estacio": "X4",
    "nom_estacio": "Barcelona - el Raval",
    "codi_tipus": "A",
    "latitud": "41.38386",
    "longitud": "2.16774",
    "geocoded_column": {"type": "Point", "coordinates": [2.16774, 41.38386]},
    "emplacament": "Facultat de Geografia i Història. c. Montalegre nº6, 6a",
    "altitud": "33",
    "codi_municipi": "80193",
    "nom_municipi": "Barcelona",
    "codi_comarca": "13",
    "nom_comarca": "Barcelonès",
    "codi_provincia": "8",
    "nom_provincia": "Barcelona",
    "codi_xarxa": "1",
    "nom_xarxa": "XEMA",
    "codi_estat_ema": "2",
    "nom_estat_ema": "Operativa",
    "data_inici": "2006-10-11T00:00:00.000"
  },
  {
    "codi_estacio": "XF",
    "nom_estacio": "Sabadell - Parc Agrari",
    "codi_tipus": "A",
    "latitud": "41.56568",
    "longitud": "2.06955",
    "geocoded_column": {"type": "Point", "coordinates": [2.06955, 41.56568]},
    "emplacament": "Parc Agrari",
    "altitud": "259",
    "codi_municipi": "81878",
    "nom_municipi": "Sabadell",
    "codi_comarca": "40",
    "nom_comarca": "Vallès Occidental",
    "codi_provincia": "8",
    "nom_provincia": "Barcelona",
    "codi_xarxa": "1",
    "nom_xarxa": "XEMA",
    "codi_estat_ema": "2",
    "nom_estat_ema": "Operativa",
    "data_inici": "2008-10-23T00:00:00.000"
  }
]
```
- **Other Active Barcelona Stations Verified**:
  - `X8` — `Barcelona - Zona Universitària` (`41.37922, 2.10537`, alt `82` m)
  - `D5` — `Barcelona - Observatori Fabra` (`41.41864, 2.12379`, alt `410` m)
- **Station Matching Rule**: Compute Haversine distance from city `(lat, lon)` to all active stations (`codi_estat_ema == "2"`). Attach XEMA telemetry only if nearest station is within `<= 15.0 km`.

---

### 2B. Live 30-Minute Meteorological Readings (`nzvn-apee`)
- **Verified Fast Production SoQL Query** (verified `~567 ms` response time, HTTP `200`):
  ```text
  https://analisi.transparenciacatalunya.cat/resource/nzvn-apee.json
    ?$where=codi_estacio='X4' AND codi_variable in('30','31','32','33','34','35','46','47','48','49','50','51','53','56') AND data_lectura >= '2026-12-06T11:00:00.000'
    &$order=data_lectura DESC
    &$limit=40
  ```
  *(Pass `data_lectura >= {nowUtcMinus3Hours}` formatted as `yyyy-MM-dd'T'HH:mm:ss.SSS` in **UTC**. Using a recent lower bound makes Socrata's index lookup ~500ms instead of full-table scanning! If empty, optionally retry with a 6-hour window.)*
- **Exact SODA2 Column Types** (`X-SODA2-Fields` / `X-SODA2-Types`):
  `id` (text), `codi_estacio` (text), `codi_variable` (text), `data_lectura` (floating_timestamp), `data_extrem` (floating_timestamp, optional), `valor_lectura` (number — **serialized as JSON String!**), `codi_estat` (text, optional — **omitted on live readings!**), `codi_base` (text, `"SH"` = semi-hourly 30-min).
- **Verified Sample Response (`X4` — Barcelona el Raval)**:
```json
[
  {"id": "X4300612261300", "codi_estacio": "X4", "codi_variable": "30", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "2.9", "codi_base": "SH"},
  {"id": "X4310612261300", "codi_estacio": "X4", "codi_variable": "31", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "66", "codi_base": "SH"},
  {"id": "X4320612261300", "codi_estacio": "X4", "codi_variable": "32", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "15.9", "codi_base": "SH"},
  {"id": "X4330612261300", "codi_estacio": "X4", "codi_variable": "33", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "50", "codi_base": "SH"},
  {"id": "X4340612261300", "codi_estacio": "X4", "codi_variable": "34", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "1026.2", "codi_base": "SH"},
  {"id": "X4350612261300", "codi_estacio": "X4", "codi_variable": "35", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "0", "codi_base": "SH"},
  {"id": "X4500612261300", "codi_estacio": "X4", "codi_variable": "50", "data_lectura": "2026-12-06T13:00:00.000", "data_extrem": "2026-12-06T13:10:00.000", "valor_lectura": "6.1", "codi_base": "SH"},
  {"id": "X4510612261300", "codi_estacio": "X4", "codi_variable": "51", "data_lectura": "2026-12-06T13:00:00.000", "valor_lectura": "76", "codi_base": "SH"}
]
```

---

### 2C. Verified Semi-Hourly (`DAT`) Variable Codes (`4fb2-n3yi`)

| `codi_variable` | Acronym | Catalan Name | Unit | Active Stations Reporting (of 188) | Temps Usage / Conversion |
|---|---|---|---|---|---|
| **`32`** | `T` | Temperatura | `°C` | 180 | Direct `°C` (primary temp override) |
| **`33`** | `HR` | Humitat relativa | `%` | 180 | Direct `%` (`Int`) |
| **`35`** | `PPT` | Precipitació | `mm` | 184 | 30-min accumulation (`mm`) |
| **`30`** | `VV10` | Velocitat del vent a 10 m (esc.) | **`m/s`** | 99 | **Multiply × `3.6` -> `km/h`** (priority 1 wind speed) |
| **`31`** | `DV10` | Direcció de vent 10 m | `°` | 99 | Direct `0..360°` (priority 1 wind dir) |
| **`50`** | `VVx10` | Ratxa màxima del vent a 10 m | **`m/s`** | 99 | **Multiply × `3.6` -> `km/h`** (priority 1 gusts) |
| **`51`** | `DVVx10` | Direcció de la ratxa màxima a 10 m | `°` | 99 | Direct `°` |
| **`48`** | `VV6` | Velocitat del vent a 6 m (esc.) | **`m/s`** | 12 | Fallback #2 wind speed (`× 3.6`) |
| **`49`** | `DV6` | Direcció del vent a 6 m | `°` | 12 | Fallback #2 wind dir |
| **`53`** | `VVx6` | Ratxa màxima del vent a 6 m | **`m/s`** | 12 | Fallback #2 gusts (`× 3.6`) |
| **`46`** | `VV2` | Velocitat del vent a 2 m (esc.) | **`m/s`** | 48 | Fallback #3 wind speed (`× 3.6`) |
| **`47`** | `DV2` | Direcció del vent a 2 m | `°` | 48 | Fallback #3 wind dir |
| **`56`** | `VVx2` | Ratxa màxima del vent a 2 m | **`m/s`** | 48 | Fallback #3 gusts (`× 3.6`) |
| **`34`** | `P` | Pressió atmosfèrica | `hPa` | 79 | **STATION QFE, NOT MSL!** See gotcha #5 below |
| `36` | `RS` | Irradiància solar global | `W/m²` | 150 | Reference (used to prove UTC timestamps) |
| `40` / `42` | `Tx` / `Tn` | Temp. màxima / mínima (30 min) | `°C` | 180 | Optional |
| `72` | `PPTx1min` | Precipitació màxima en 1 minut | `mm` | 176 | Optional |
| `38` | `GNEU` | Gruix de neu a terra | `cm` | 15 | High-mountain stations only |

### Critical XEMA Implementation Gotchas (All Empirically Proven)
1. **All numeric fields are JSON strings**: `valor_lectura` (`"15.9"`), `latitud` (`"41.38386"`), `longitud` (`"2.16774"`), `altitud` (`"33"`), `codi_variable` (`"32"`). Always deserialize as `String` in DTOs and parse with `.toDoubleOrNull()`.
2. **`data_lectura` is strictly UTC (Temps Universal) with NO `Z` suffix**:
   - Empirically proven via `D5` solar irradiance (`codi_variable='36'`) on `2026-12-06`: `-1 W/m²` at `06:30:00.000`, rising to `18 W/m²` at `07:00:00.000` (Barcelona sunrise is `08:02 CET` = `07:02 UTC`), peaking near `10:00–11:00 UTC`.
   - `data_lectura` marks the **start** of the 30-min observation window (e.g., `13:00:00.000` covers `13:00–13:30 UTC` = `14:00–14:30 CET`, so `data_extrem` occurs at `13:00..13:29`).
   - Parse with `LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC).epochSecond`.
3. **NEVER filter `codi_estat='V'`**:
   - Empirical distribution on `2026-12-06`: `67,471` rows had `codi_estat` **omitted (`null`)**, `22` rows had `'T'` (provisional/test), `0` rows had `'V'`. On `2026-11-01` (1 month prior): `120,820` `'V'`, `184` `null`, `4` `'T'`.
   - Filtering `codi_estat='V'` would return **0 live readings**! Instead, deserialize `val codiEstat: String? = null` and accept rows where `codiEstat == null || codiEstat == "V" || codiEstat == "T"` (only rejecting invalid flags like `"I"` / `"M"`).
4. **Wind units & mast-height fallback**:
   - XEMA wind (`30`, `48`, `46`) and gusts (`50`, `53`, `56`) are in **`m/s`**. Multiply by `3.6` to match Open-Meteo's `km/h`.
   - Pick the highest-priority group present for the latest timestamp: `10m (30/31/50)` -> `6m (48/49/53)` -> `2m (46/47/56)`.
5. **Station Pressure (`34`) is QFE, NOT Sea-Level Pressure (QNH/MSL)**:
   - Verified simultaneously at `13:00 UTC`: `X4` (33 m) = `1026.2 hPa`, `X8` (82 m) = `1020.7 hPa`, `XF` (259 m) = `999.6 hPa`, `D5` (410 m) = `981.2 hPa`, while Open-Meteo `pressure_msl` = `1030.4 hPa`.
   - **Rule**: Keep Open-Meteo `pressure_msl` for the Pressure card, OR if displaying XEMA pressure reduced to MSL, apply the hypsometric reduction:  
     `P_msl = P_station * (1 - (0.0065 * alt_m) / (T_c + 0.0065 * alt_m + 273.15)).pow(-5.257)` (gives `1030.2 hPa` from `D5`'s `981.2 hPa`!).
6. **Group by latest `data_lectura`**: Always take `val latestTs = rows.maxOf { it.dataLectura }` and aggregate only rows matching `latestTs` so temperature, humidity, and wind come from the exact same 30-min window.
7. **2026-12-28 Socrata `yqwd-vj5e` `altitud` ETL locale bug (×10 scaling)**: An upstream ETL update stripped decimal dots from `altitud` (turning `446.0` → `"4460"`, `927.0` → `"9270"`, `2537.0` → `"25370"`, `33.0` → `"330"` across all 188 active stations, plus float32 overflow strings like `"49779998779296875"` on inactive stations). Both Android and Web auto-detect catalog-wide ×10 scaling (no decimal separator, at least one station in `(3200, 32000]`, and `≥ 80%` multiples of 10) and divide by 10—reverting automatically once Meteocat restores decimal meters—while also sanitizing single outliers `> 3200 m` and recovering explicit `"(X.XXX m)"` names on overflow `> 32000`.

---

## 3. Open-Meteo Air Quality API

### Endpoint & Verified Query
- **URL**:
```text
https://air-quality-api.open-meteo.com/v1/air-quality
  ?latitude=41.3874
  &longitude=2.1686
  &current=european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide
  &hourly=european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide
  &forecast_days=5
  &timezone=auto
  &timeformat=unixtime
```
- **HTTP Status**: `200 OK` (no API key; rate limit `X-RateLimit-Limit: 600` weight/min).
- **Verified Forecast Days**: Default is `5` days (`120` hourly points); supports up to `forecast_days=7` (`168` hourly points). Also supports `uv_index` if ever needed as a secondary source.

### Verified JSON Schema & Sample Payload (`timeformat=unixtime`)
```json
{
  "latitude": 41.4,
  "longitude": 2.2000008,
  "generationtime_ms": 0.77,
  "utc_offset_seconds": 3600,
  "timezone": "Europe/Madrid",
  "timezone_abbreviation": "GMT+1",
  "elevation": 25.0,
  "current_units": {
    "time": "unixtime",
    "interval": "seconds",
    "european_aqi": "EAQI",
    "pm2_5": "μg/m³",
    "pm10": "μg/m³",
    "ozone": "μg/m³",
    "nitrogen_dioxide": "μg/m³"
  },
  "current": {
    "time": 1796562000,
    "interval": 3600,
    "european_aqi": 28,
    "pm2_5": 7.1,
    "pm10": 10.5,
    "ozone": 75.0,
    "nitrogen_dioxide": 6.7
  },
  "hourly_units": {
    "time": "unixtime",
    "european_aqi": "EAQI",
    "pm2_5": "μg/m³",
    "pm10": "μg/m³",
    "ozone": "μg/m³",
    "nitrogen_dioxide": "μg/m³"
  },
  "hourly": {
    "time": [1796511600, 1796515200, 1796518800],
    "european_aqi": [64, 55, 53],
    "pm2_5": [43.7, 34.2, 28.9],
    "pm10": [46.3, 35.9, 29.6],
    "ozone": [3.0, 16.0, 18.0],
    "nitrogen_dioxide": [68.5, 50.7, 48.4]
  }
}
```
- **Notes**:
  - `european_aqi` is `Int?` (`EAQI` scale: `0–20` Bona, `21–40` Acceptable, `41–60` Moderada, `61–80` Dolenta, `81–100` Molt dolenta, `>100` Extremadament dolenta).
  - Pollutant arrays may occasionally contain trailing `null`s at the far end of the horizon — type hourly list elements as nullable (`List<Int?>`, `List<Double?>`).

---

## 4. Open-Meteo Geocoding API

### Endpoint & Verified Query
- **URL**:
```text
https://geocoding-api.open-meteo.com/v1/search?name=Sabadell&count=10&language=ca&format=json
```
- **HTTP Status**: `200 OK`, `Cache-Control: public, max-age=86400`.
- **Catalan Localization Verified**: `language=ca` returns localized names for `country` (`"Espanya"`), `admin1` (`"Catalunya"`), `admin2` (`"Província de Barcelona"`), and places (`"Aeroport de Sabadell"`). Multi-word and apostrophe Catalan queries (`Sant Cugat`, `L'Hospitalet`) verified HTTP `200` with proper URL encoding.

### Verified JSON Sample Payload
```json
{
  "results": [
    {
      "id": 3111199,
      "name": "Sabadell",
      "latitude": 41.54329,
      "longitude": 2.10942,
      "elevation": 187.0,
      "feature_code": "PPLA3",
      "country_code": "ES",
      "admin1_id": 3336901,
      "admin2_id": 3128759,
      "admin3_id": 6356211,
      "timezone": "Europe/Madrid",
      "population": 211734,
      "postcodes": ["08805", "08200", "08201", "08202", "08204", "08205", "08207", "08208", "08203", "08206"],
      "country_id": 2510769,
      "country": "Espanya",
      "admin1": "Catalunya",
      "admin2": "Província de Barcelona",
      "admin3": "Sabadell"
    }
  ],
  "generationtime_ms": 0.0919
}
```

### Verified Edge Cases
- **Zero results / 1-character queries** (`name=zzz_nonexistent_city_999` or `name=a`): Returns **HTTP `200`** with `{"generationtime_ms": 0.04}` — the `results` field is **OMITTED**! Always define `val results: List<GeocodingResultDto> = emptyList()`.
- **Optional fields**: `admin1`, `admin2`, `admin3`, `country`, `country_code`, `timezone`, `elevation`, `population`, `postcodes` may be absent on some GeoNames records — declare all optional metadata fields nullable with `= null`.
- **Minimum query length**: Wait until `query.trim().length >= 2` (with ~300 ms debounce) before calling the endpoint.

---

## 5. RainViewer Radar API & Dark Raster Basemap Tiles

### 5A. RainViewer Radar Manifest & Tiles

#### Manifest Endpoint
- **URL**: `https://api.rainviewer.com/public/weather-maps.json`
- **HTTP Status**: `200 OK`, `Cache-Control: no-cache`, `Access-Control-Allow-Origin: *`.
- **Verified Exact Real JSON Payload**:
```json
{
  "version": "2.0",
  "generated": 1796565023,
  "host": "https://tilecache.rainviewer.com",
  "radar": {
    "past": [
      {"time": 1796557800, "path": "/v2/radar/b370f135c677"},
      {"time": 1796558400, "path": "/v2/radar/2a5dc3de8071"},
      {"time": 1796559000, "path": "/v2/radar/bcb0f0c1e268"},
      {"time": 1796559600, "path": "/v2/radar/6a89fb489a68"},
      {"time": 1796560200, "path": "/v2/radar/6b442e542913"},
      {"time": 1796560800, "path": "/v2/radar/fd5dbb3c1530"},
      {"time": 1796561400, "path": "/v2/radar/bcc354fe3c8e"},
      {"time": 1796562000, "path": "/v2/radar/3e6afc9a9f25"},
      {"time": 1796562600, "path": "/v2/radar/a507e5d3771c"},
      {"time": 1796563200, "path": "/v2/radar/6ee758c108e0"},
      {"time": 1796563800, "path": "/v2/radar/7013b513e60c"},
      {"time": 1796564400, "path": "/v2/radar/04faf7524d38"},
      {"time": 1796565000, "path": "/v2/radar/3946877d2bb6"}
    ],
    "nowcast": []
  },
  "satellite": {
    "infrared": []
  }
}
```

#### RainViewer Tile URL Template & Empirically Verified Free-Tier Limits
```text
{host}{frame.path}/{size}/{z}/{x}/{y}/{color}/{smooth}_{snow}.png
```
- **Verified Working Example (Barcelona `z=7`, `x=64`, `y=47`, `512×512`)**:
  `https://tilecache.rainviewer.com/v2/radar/3946877d2bb6/512/7/64/47/2/1_1.png`
  -> HTTP `200 OK`, `Content-Type: image/png`, `512×512` transparent RGBA PNG (`3,932 B`), real precipitation echoes visually confirmed!
- **CRITICAL Empirically Verified Free-Tier Constraints**:
  1. **Use `frame.path` directly**: Paths use opaque hashes (`/v2/radar/3946877d2bb6`), **not** Unix timestamps.
  2. **`radar.nowcast` is empty (`[]`)**: Free public tier provides **13 past frames** (last 2 hours at 10-min intervals) and `0` nowcast frames. UI playback must work smoothly with `pastFrames` alone (and automatically support `nowcastFrames` if ever non-empty).
  3. **HARD MAX ZOOM = `7`!**
     - `z = 0..7`: Real radar PNG tiles (`x-cache: rv_edge`, `cache-control: max-age=172800`).
     - `z >= 8`: Returns HTTP `200` `image/png` (`1,370 B`) displaying a gray box reading **`"Zoom Level Not Supported"`**!
     - **Solution for `ui-shaders-radar`**: Always request RainViewer with **`size = 512`** and **`radarZ = min(mapZoom, 7)`**. When `mapZoom > 7` (e.g. `z=8, 9, 10`), compute `dz = mapZoom - 7`, parent tile `rx = x shr dz`, `ry = y shr dz`, and draw the cropped sub-rectangle (`srcOffset`, `srcSize`) of the `512×512` `z=7` radar bitmap! Because `512px` at `z=7` has the exact same pixel density as `256px` at `z=8`, `z=8` looks 100% native sharp with zero upscaling blur!
  4. **Color scheme & options**: Free tier serves Universal Blue identically for color codes `0..8` (`color=2` verified). Option `1_1` (`smooth=1`, `snow=1`) is verified active (`snow=1` changes the rendered radar tile bytes). Use `/512/{radarZ}/{rx}/{ry}/2/1_1.png`.

---

### 5B. Dark Raster Basemap Tiles (Esri World Dark Gray Canvas — Replacing CartoDB)

> **WARNING — DO NOT USE CartoDB (`basemaps.cartocdn.com`)**:  
> Empirically tested on `2026-12-06` (`dark_all`, `dark_nolabels`, `dark_only_labels`, `@2x` & `1x`, custom & browser User-Agent + Referer). CartoDB now returns HTTP `200` `image/png` (`2513 B`, `256×256`, `ETag: "wm-da89c20e77c1-dark"`) with a diagonal watermark reading **`"API KEY REQUIRED — carto.com/basemaps/apikey"`**.

#### Verified Working Free, No-API-Key Dark Basemap: Esri World Dark Gray Canvas
Visually verified on Catalonia/Barcelona (`z=3..14`) and New York (`z=8`): clean Apple-Weather-style OLED dark charcoal land/sea map with **zero watermarks** and **zero API key required**.

1. **Base Layer (Dark Land, Coastlines, Sea, Borders — JPEG `256×256`)**:
   ```text
   https://services.arcgisonline.com/arcgis/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}
   ```
   - Verified Barcelona `z=7` (`y=47, x=64`): HTTP `200`, `image/jpeg`, `256×256`, `4,776 B`.
   - Verified Barcelona `z=8` (`y=95, x=129`): HTTP `200`, `image/jpeg`, `256×256`, `3,783 B`.
   - Verified zoom range: `z = 3..14` all HTTP `200` real tiles!

2. **Reference Labels Overlay Layer (Crisp City & Region Names — Transparent RGBA PNG `256×256`)**:
   ```text
   https://services.arcgisonline.com/arcgis/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}
   ```
   - Verified Barcelona `z=7` (`y=47, x=64`): HTTP `200`, `image/png`, `256×256` RGBA, `7,634 B` (`Barcelona`, `Lleida`, `Reus`, `Tarragona`, `Andorra`).
   - Verified Barcelona `z=8` (`y=95, x=129`): HTTP `200`, `image/png`, `256×256` RGBA, `9,576 B` (`Barcelona`, `Terrassa`, `Mataró`, `Manresa`, `Vilanova i la Geltrú`).
   - Verified zoom range: `z = 3..14` all HTTP `200` real transparent PNGs!

#### CRITICAL Tile Coordinate Order & 3-Layer Compose Canvas Architecture
- **Web Mercator Slippy Tile Formula (`lat, lon, z` -> `x, y`)**:
  ```kotlin
  val n = 2.0.pow(z)
  val x = floor((lon + 180.0) / 360.0 * n).toInt()
  val latRad = Math.toRadians(lat)
  val y = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt()
  ```
  *(Barcelona `41.3874, 2.1686`: at `z=7` -> `x=64, y=47`; at `z=8` -> `x=129, y=95`.)*
- **⚠️ COORDINATE ORDER WARNING**:
  - **Esri ArcGIS REST**: `...MapServer/tile/{z}/{y}/{x}` (**`y` FIRST, then `x`!**)
  - **RainViewer**: `.../{size}/{z}/{x}/{y}/2/1_1.png` (**`x` FIRST, then `y`!**)
- **Recommended 3-Layer Compose Canvas Rendering Order**:
  1. **Bottom**: `World_Dark_Gray_Base/{z}/{y}/{x}` (opaque OLED dark charcoal land & sea)
  2. **Middle**: RainViewer `{host}{frame.path}/512/{min(z,7)}/{rx}/{ry}/2/1_1.png` at `alpha = 0.78f` (cropped sub-rect if `z > 7`)
  3. **Top**: `World_Dark_Gray_Reference/{z}/{y}/{x}` (transparent PNG city labels floating crisp **above** the precipitation echoes, just like Apple Weather!)
  4. **Attribution**: Display subtle map attribution `"Esri · RainViewer"` in the corner of the radar view.

---

## 6. Cross-API Networking & Serialization Checklist (`data-eng` & `ui-shaders-radar`)

- **Ktor `Json` configuration**:
  ```kotlin
  Json {
      ignoreUnknownKeys = true
      isLenient = true
      coerceInputValues = true
      explicitNulls = false
  }
  ```
- **HTTP Headers**: Send `User-Agent: TempsApp/1.0 (Android; cat.temps.app)` on all requests (Open-Meteo, Socrata XEMA, RainViewer, Esri).
- **Timeouts**: `connectTimeout = 10s`, `requestTimeout = 15s`, `socketTimeout = 15s`.
- **Parallel Fetching**: On city weather refresh, launch `Open-Meteo Forecast`, `Open-Meteo Air Quality`, and (if within 15 km of an active XEMA station) `XEMA nzvn-apee` concurrently via `coroutineScope { async { ... } }`; degrade gracefully if Air Quality or XEMA fails/times out so the primary forecast always renders.
- **Caching**:
  - Cache `yqwd-vj5e` (188 active XEMA stations) in Room for **24 hours**.
  - Cache `WeatherBundle` in Room per city (stale-while-revalidate, auto-refresh if older than 15 minutes).
  - Cache Esri basemap tiles aggressively in memory/disk LRU (`Cache-Control` is long-lived; tile imagery rarely changes), and cache RainViewer tiles keyed by `(frame.path, radarZ, rx, ry)` for the active session.
