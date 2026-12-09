# Temps V2 — Apple Weather (iOS 18) 1:1 UX Specification & Verified V2 API Contracts

> **Document Scope**: Authoritative design, interaction, Catalan copy, and empirically verified backend API specification for **Temps V2** (Android / Jetpack Compose / Glance Widgets, 100% Catalan).  
> **Empirical Verification Date**: `2026-12-06` (`16:58–17:03 UTC`) via live HTTP probes (HTTP `200`, headers, latency, gzip payload size, null audits, cross-timezone & marine edge cases).  
> **Companion Document**: Builds on V1 contracts in [`docs/api-contracts.md`](api-contracts.md). All V2 endpoints require **zero API keys**.

---

## Table of Contents
1. [Part 1A — Home Screen Widgets (2×2 Small & 4×2 Medium + Transparent Mode)](#part-1a--home-screen-widgets-2x2-small--4x2-medium--transparent-mode)
2. [Part 1B — Main Screen Hero & All 14 Cards (1:1 Apple Weather iOS 18)](#part-1b--main-screen-hero--all-14-cards-11-apple-weather-ios-18)
3. [Part 1C — All 12 Dedicated Detail Sheets (1:1 Apple Weather iOS 18)](#part-1c--all-12-dedicated-detail-sheets-11-apple-weather-ios-18)
4. [Part 2A — Verified Open-Meteo Spatial Grid Batch API (Multi-Layer Map)](#part-2a--verified-open-meteo-spatial-grid-batch-api-multi-layer-map)
5. [Part 2B — Verified Open-Meteo Archive API (`Mitjanes`) & `past_days=1` (`Avui vs Ahir` + AQI Sub-Indices)](#part-2b--verified-open-meteo-archive-api-mitjanes--past_days1-avui-vs-ahir--aqi-sub-indices)
6. [Part 2C — Verified Reverse Geocoding, Copernicus Elevation & 3D Altitude Reference (Pin-Drop Picker)](#part-2c--verified-reverse-geocoding-copernicus-elevation--3d-altitude-reference-pin-drop-picker)

---

# Part 1A — Home Screen Widgets (2×2 Small & 4×2 Medium + Transparent Mode)

Temps V2 ships **ONLY two widget families** matching Apple Weather iOS 18's highest-craft glanceable layouts on Android (Samsung One UI / Pixel Launcher): **Small (`2×2`)** and **Medium (`4×2`)**. Both use squircle-friendly rounded corners (`22 dp`–`24 dp`), edge-to-edge density (`14 dp`–`16 dp` outer padding), multicolor weather iconography, and tabular numerals (`tnum`).

### Visual & Typographic Tokens (Shared Across Widgets)
| Token | Value | Notes |
|---|---|---|
| **Corner Radius** | `24 dp` (system `appWidgetBackgroundRadius` fallback `22 dp`) | Matches iOS 18 WidgetKit & One UI 6/7 squircle widgets |
| **Inner Padding** | `14 dp` horizontal, `13 dp` vertical (`2×2`); `16 dp` H, `14 dp` V (`4×2`) | Tight, balanced edge-to-edge density without clipping |
| **Font Family** | Clean Neo-Grotesque (`SansSerif` / SF-Pro-like metric scale, `fontFeatureSettings = "tnum"`) | Prevents digit jitter across hourly columns |
| **Primary Foreground** | `#FFFFFF` (`100%` opaque) | Never dim primary temperature or city name |
| **Secondary Foreground** | `#E6FFFFFF` (`90%` opaque) for condition / H:L; `#BFFFFFFF` (`75%` opaque) for hour labels | Raised to `100%` + shadow in Transparent Mode |
| **Precipitation Accent** | `#5AC8FA` (Apple System Cyan / Sky Blue) | Shown below hourly icon when `precipProb >= 30%` |
| **Sky Gradient (Opaque Mode)** | Live condition + day/night atmospheric linear gradient (`top -> bottom`) | Clear Day `#1F68B5 -> #5496D2`, Overcast `#4E5D6C -> #728291`, Rain `#2F3E4E -> #4C5B6B`, Clear Night `#0A1633 -> #1E325C` |

---

### 1. Small Widget (`2×2`, ~`155×155 dp` target)

**Exact Apple Weather iOS 18 Vertical Anatomy (Left-Aligned Stack):**
```text
┌─────────────────────────────┐
│ Barcelona ↗                 │  ← City (15 sp SemiBold) + GPS arrow (11 dp, only if GPS location)
│ 14°                         │  ← Current Temp (46 sp Light / Regular in transparent, tight leading)
│                             │  ← Flexible Spacer (pushes bottom block cleanly to bottom edge)
│ ⛅                          │  ← Multicolor Weather Icon (20 dp)
│ Parcialment ennuvolat       │  ← Condition Label (13 sp Medium, maxLines = 1, ellipsis)
│ Màx.: 16°  Mín.: 10°        │  ← Daily High / Low (12 sp Medium, compact; fallback "↑16° ↓10°" if <135dp)
└─────────────────────────────┘
```

- **Exact Alignment & Spacing**:
  - Entire stack is **left-aligned** (`Alignment.Start`), matching native iOS 18 Weather Small Widget (do NOT scatter temp to center or icon to top-right).
  - Top cluster: `City + location.fill` (`2 dp` gap to temperature; temperature uses tight top/bottom font padding so `14°` tucks cleanly under `Barcelona`).
  - Bottom cluster (`2 dp` vertical spacing between elements): Multicolor icon (`20 dp`) → Condition label (`13 sp` Medium, `maxLines = 1`) → High/Low (`12 sp` Medium, `Màx.: 16°  Mín.: 10°`; if narrow launcher cell `< 140 dp` wide, automatically shorten to `M:16° m:10°` or `↑16° ↓10°` so it never wraps onto two lines).
  - **Degree symbol placement**: Render `°` inline at full cap height without shifting horizontal baseline.
  - **No clutter**: Never show timestamps ("Actualitzat fa 5m"), refresh buttons, or humidity/wind pills inside the `2×2` widget; tapping anywhere opens the city directly in Temps.

---

### 2. Medium Widget (`4×2`, ~`328×155 dp` target)

**Exact Apple Weather iOS 18 Split Anatomy (Top Header Split + Full-Width 6-Hour Strip):**
```text
┌──────────────────────────────────────────────────────────┐
│ Barcelona ↗                                         ⛅   │  ← Top-Left: City (15sp SemiBold) + arrow
│ 14°                                Parcialment ennuvolat │  ← Top-Left: Temp (44sp Light) | Top-Right: Icon (18dp),
│                                      Màx.: 16°  Mín.: 10°│     Condition (13sp Medium), H/L (12sp Medium) right-aligned
│                                                          │  ← 8–10 dp vertical breathing room
│  18h     19h     20h     21h     22h     23h             │  ← 6 equal-weight columns (11sp SemiBold, 80% white)
│   ⛅      ☁️      🌧️      🌧️      ☁️      🌙              │  ← Multicolor icon (18dp)
│                  45%     60%                             │  ← Cyan #5AC8FA (10sp Bold) ONLY when precipProb >= 30%
│  13°     12°     11°     11°     10°      9°             │  ← Temp (14sp SemiBold, 100% white, tnum)
└──────────────────────────────────────────────────────────┘
```

- **Exact Rules for 4×2 Medium Widget**:
  - **Top Row**: `Row(Modifier.fillMaxWidth())`:
    - **Left Column**: City (`15 sp` SemiBold) + optional GPS arrow (`11 dp`), tightly above big current temperature (`44 sp` Light, tight line height `44 sp`).
    - **Right Column** (`horizontalAlignment = Alignment.End`, vertically aligned to bottom/center of temp): Multicolor icon (`18 dp`) → Condition label (`13 sp` Medium, `maxLines = 1`) → `Màx.: 16°  Mín.: 10°` (`12 sp` Medium).
  - **Bottom Strip (6-Hour Forecast)**:
    - Spans **100% of widget width** with 6 equal-weight columns (`weight(1f)` each).
    - Starts at the **next upcoming hour** (or current hour `Ara` + next 5 hours; standard iOS 18 shows next 6 whole hours `18h..23h`, or `Ara` + next 5 hours if user prefers immediate anchor—showing `Ara`, `18h`, `19h`, `20h`, `21h`, `22h` or `18h..23h` consistently in 24h Catalan format `18h` or `18:00` → use compact **`18h`** so 6 columns breathe effortlessly!).
    - **Precipitation %**: Reserve a consistent `11 dp` slot (or compact centered layout) displaying `XX%` in **`#5AC8FA` Bold `10 sp`** only when `precipProb >= 30%` (matching iOS 18's exact threshold where dry hours stay crisp and wet hours immediately pop).
    - **Sunrise/Sunset insertion** (optional polish): If sunrise or sunset falls within the 6-hour window, optionally swap that slot or keep strict 6 hours for guaranteed visual rhythm.

---

### 3. Transparent Background Mode (2×2 Small Widget — Legibility & Contrast Rules)

The user explicitly requested a **2×2 transparent background mode** (configurable per widget instance or global widget setting: `Fons dinàmic` vs `Transparent`). Over arbitrary Android home screen wallpapers (bright daylight snow/sky photos, busy colorful gradients, or pure black OLED), flat white thin text becomes illegible without strict optical safeguards:

1. **Zero Box / Zero Border in Transparent Mode**:
   - Container background is `Color.Transparent` (`#00000000`) with zero stroke/border so the widget floats directly on the wallpaper like iOS Lock Screen / Samsung transparent widgets.
2. **Mandatory Optical Drop Shadows (Dual Contrast Protection)**:
   - Every text glyph and icon MUST carry a soft dark outer shadow so crisp white foregrounds maintain WCAG-grade visual separation even over a `#FFFFFF` white wallpaper:
     - **Big Temperature (`46 sp`)**: `shadowColor = #99000000` (`60%` black), `offsetY = 2 dp`, `blurRadius = 6 dp`.
     - **City, Condition & H/L (`12–15 sp`)**: `shadowColor = #A6000000` (`65%` black), `offsetY = 1 dp`, `blurRadius = 3.5 dp`.
     - **Multicolor Weather Icon**: Rendered with a subtle dark drop shadow (`#80000000`, `radius = 4 dp`, `dy = 1.5 dp`) so white clouds remain distinct over bright clouds/sky in the wallpaper.
   - **Glance Implementation Note**: Standard Glance `Text` does not expose `Shadow` natively in Compose Glance `1.1.x`; render either via XML `RemoteViews` `TextView` (`android:shadowColor="#A6000000"`, `android:shadowDy="2"`, `android:shadowRadius="6"`) or render the widget foreground onto a high-DPI ARGB_8888 `Bitmap` (`Paint.setShadowLayer`) displayed in a Glance `Image` — the `Bitmap` or XML `RemoteViews` shadow approach guarantees pixel-identical Apple typography, tabular numerals, and crisp shadows across every One UI/Android version!
3. **Typography Weight & Opacity Boost in Transparent Mode**:
   - Upgrade big temperature weight from **Light (`300`) → Regular (`400`)** (hairline thin strokes vanish on bright photo wallpapers).
   - Upgrade Condition & H/L weight from **Medium (`500`) → SemiBold (`600`)**.
   - Lock all foreground text opacity to **`100%` (`#FFFFFF`)** (do not use `70%` alpha on transparent backgrounds).

---

# Part 1B — Main Screen Hero & All 14 Cards (1:1 Apple Weather iOS 18)

### Main Screen Atmospheric Hero Header (iOS 18 Spec)
- **Top to Bottom Centered Stack** (collapses smoothly on scroll into a compact pinned header showing `Barcelona` + `14° | Parcialment ennuvolat`):
  1. **GPS Subtitle** *(only on GPS location)*: `LA MEVA UBICACIÓ` (`11 sp` SemiBold, uppercase, `0.8 sp` letter spacing, `90%` white).
  2. **City Name**: `Barcelona` (`32–34 sp` Regular/Medium, white, subtle sky shadow).
  3. **Hero Current Temperature**: `14°` (`92–96 sp` Thin/ExtraLight, optical degree sign tucked tight to the right without offsetting numeral centering!).
  4. **iOS 18 Prominent "Feels Like" Pill/Line** *(NEW in iOS 18!)*: Appears **directly below the temperature** ONLY when `abs(apparentTemp - actualTemp) >= 2.0°C` (e.g., `Sensació de 11°`, `16 sp` Medium, `85%` white). Omitted when similar to actual temperature to preserve visual silence.
  5. **Condition Label**: `Parcialment ennuvolat` (`19–20 sp` Medium, `95%` white).
  6. **High / Low Spread**: `Màx.: 15°   Mín.: 10°` (`19–20 sp` Medium, `100%` white).
  7. *(Temps Signature Addition)*: Compact translucent **Meteocat XEMA / Model Pill** directly beneath H/L (showing live station name + distance/altitude status or `AROME HD 1,5 km` badge; tappable for XEMA Telemetry Sheet).

---

### Card Design Language (Universal iOS 18 Glass Surface)
- **Surface**: Translucent atmospheric glass card tinted by the live sky (`#260E1B33` to `#331B2C4A` depending on sky luminance; `16 dp` corner radius; razor-thin `0.5 dp` `#24FFFFFF` hairline top/inner rim).
- **Card Header**: `12 sp` SemiBold uppercase (`letterSpacing = 0.6 sp`, `65%` white), prefixed by a crisp `13 dp` monochrome vector icon (`65%` white), e.g., `💨 VENT`, `☀️ ÍNDEX UV`.
- **Layout Rhythm**: `16 dp` horizontal screen margin, `12 dp` gap between cards vertically and horizontally (`2-col` cards are equal square-ish cells, `aspectRatio ≈ 1.0f` or fixed `164–172 dp` height).

---

### Exact Anatomy & Data Specification for All 14 Main Screen Cards

| # | Card (Catalan Title) | Grid Span | Exact Visual Anatomy & Data Fields | Tap Destination |
|---|---|---|---|---|
| **1** | **Previsió horària** *(Dynamic 1–2 line summary header)* | **Full-width** | **Header**: Contextual Catalan summary (e.g., `"Cel parcialment ennuvolat fins a la nit. Ratxes de fins a 31 km/h."`) + `0.5 dp` horizontal divider.<br>**Content**: Horizontally scrollable row covering **`00:00–23:59` of Today** (24 full hours + optional next-day continuation, starting at `00:00` so past hours of today are inspectable!).<br>**Behavior**: Auto-scrolls on load & **magnetically snaps** to **`"Ara"`** (`isCurrentHour == true`). Past hours (`isPastHour == true`) rendered dimmed (`alpha = 0.50f`).<br>**Each Hourly Column (`~58–62 dp` wide, centered)**:<br>1. Hour label: **`Ara`** (bold, `14 sp`, `100%` white) or `00`..`23` (`14 sp` SemiBold, `90%` white; `50%` if past).<br>2. Multicolor Weather Icon (`24 dp`).<br>3. **Precipitation slot** (`14 dp` reserved height): Cyan `#5AC8FA` `11 sp` Bold showing `XX%` (when `precipProb >= 20%`) or `X,X mm` (when `precipMm >= 0.2`), blank if dry.<br>4. **Temperature**: `14°` (`18 sp` SemiBold, white).<br>5. **Wind row** *(Temps V2 user enhancement)*: Tiny rotated directional arrow (`10 dp`) + speed (`19`, `10 sp` Medium, `75%` white) at bottom of each column so Temp + Precip + Wind are all visible at a glance!<br>*(Sunrise/Sunset markers interleaved cleanly between hours at their exact `HH:mm` slot.)* | Sheet #1 (`Temperatura`) |
| **2** | **PREVISIÓ A 10 DIES** | **Full-width** | **Header**: Calendar icon + `PREVISIÓ A 10 DIES` + `0.5 dp` divider.<br>**10 Rows** (separated by `0.5 dp` hairline dividers):<br>1. Day label (`56 dp` width): **`Avui`**, `Dl.`, `Dt.`, `Dc.`, `Dj.`, `Dv.`, `Ds.`, `Dg.` (`16 sp` SemiBold).<br>2. Weather icon (`24 dp`) + stacked cyan `#5AC8FA` `11 sp` Bold precip `%` right below icon (when `precipProbMax >= 25%`).<br>3. Daily Low (`34 dp` right-aligned, `16 sp` Medium, `60%` white, `tnum`).<br>4. **Globally Normalized Thermal Gradient Bar** (`weight(1f)`, `5 dp` height, `2.5 dp` capsule radius): Track `#24000000`; active fill spans `[(dayMin - globalMin)/(globalMax - globalMin) .. (dayMax - globalMin)/(globalMax - globalMin)]` colored by an absolute thermal ramp (`<=0°` icy blue `#64D2FF`, `5°` cyan `#5AC8FA`, `12°` mint-green `#6EE7B7`, `18°` warm yellow `#FFD60A`, `25°` orange `#FF9F0A`, `>=32°` deep red `#FF453A`). On row 0 (`Avui`), render a **`7 dp` crisp white circular current-temp dot** with `1.5 dp` dark stroke positioned at `(currentTemp - globalMin)/(globalMax - globalMin)`!<br>5. Daily High (`34 dp` right-aligned, `16 sp` SemiBold, `100%` white, `tnum`). | Sheet #1 (`Temperatura`, pre-selected on tapped day!) |
| **3** | **PRECIPITACIÓ** *(Mapa)* | **Full-width** | **Header**: Umbrella/Map icon + `PRECIPITACIÓ` (or `MAPA DEL TEMPS`).<br>**Body**: `180–200 dp` tall rounded (`12 dp`) live interactive preview of native Esri World Dark Gray map + live RainViewer precipitation radar echoes + Esri Reference city labels + **floating circular city pin** showing current temp (`14°`) + subtle bottom-left legend pill (`Pluja` / `24 h: X mm`). | Full-screen Multi-Layer Forecast Map |
| **4** | **QUALITAT DE L'AIRE** | **Full-width** | **Header**: Dotted AQI icon + `QUALITAT DE L'AIRE`.<br>**Primary Row**: Big numeric EAQI + Category inline: **`28 – Acceptable`** (`22–24 sp` SemiBold).<br>**Description**: 1–2 lines (`13–14 sp`, `85%` white), e.g., `"La qualitat de l'aire és acceptable. Contaminant principal: PM2,5."`<br>**Rainbow Bar**: `5 dp` full-width capsule gradient across the 6 EAQI tiers (`#50F0E6` Bona → `#50CCAA` Acceptable → `#F0E641` Moderada → `#FF5050` Dolenta → `#960032` Molt dolenta → `#7D2181` Extremadament dolenta) with **`8 dp` white dot + dark outline** mapped across `0..120` EAQI. | Sheet #3 (`Qualitat de l'aire`) |
| **5** | **\<FASE LUNAR\>** *(Full-width in iOS 18!)* | **Full-width** | **Header**: Crescent moon icon + current phase name in uppercase (e.g., `GIBOSA MINVANT`, `LLUNA PLENA`, `QUART CREIXENT`).<br>**Two-Column Internal Split (`Row`)**:<br>• **Left Side (`weight(1.35f)`)**: 3 crisp horizontal key-value rows separated by `0.5 dp` `#26FFFFFF` hairlines:<br>  - `Il·luminació` ↔ `78%`<br>  - `Posta de la lluna` *(or `Sortida de la lluna`, whichever occurs next!)* ↔ `09:42`<br>  - `Pròxima lluna plena` ↔ `14 dies` *(or `"Avui"` / `"Demà"`)*<br>• **Right Side (`weight(0.9f)`, centered)**: **`104 dp` Realistic Illuminated Lunar Disk** rendered on Compose `Canvas` (dark shadowed limb `#1A202C` with subtle crater texture, sunlit cream-silver hemisphere `#E8EBF0` bounded by exact elliptical astronomical terminator `cos(phaseAngle)`, northern-hemisphere convention: waxing illuminated on right, waning illuminated on left). | Sheet #5 (`Lluna`) |
| **6** | **VENT** *(Full-width in iOS 18!)* | **Full-width** | **Header**: Wind lines icon + `VENT`.<br>**Two-Column Internal Split (`Row`)**:<br>• **Left Side (`weight(1.3f)`)**: 3 crisp horizontal key-value rows separated by `0.5 dp` `#26FFFFFF` hairlines:<br>  - `Vent` ↔ `19 km/h`<br>  - `Ratxes` ↔ `31 km/h`<br>  - `Direcció` ↔ `66° ENE`<br>• **Right Side (`weight(0.95f)`, centered)**: **iOS 18 Redesigned Circular Compass Dial (`108 dp` diameter)**:<br>  - 72 radial tick marks around circumference (`25%` white; cardinal ticks brighter `65%`).<br>  - Cardinal letters **`N`**, **`E`**, **`S`**, **`O`** (Catalan *Oest*) nested cleanly inside the cardinal tick ring (`10 sp` Bold, small solid triangle above `N`).<br>  - Directional wind arrow passing behind the center disk: small open/filled tail circle on the upwind rim (`windDirDeg`) and sharp arrowhead pointing downwind (`(windDirDeg + 180) % 360`).<br>  - **Center readout**: Prominent bold wind speed **`19`** (`20 sp` Bold) tightly above **`km/h`** (`10 sp` Medium, `75%` white) centered right inside the compass ring! | Sheet #4 (`Vent`) |
| **7** | **POSTA DE SOL** / **SORTIDA DE SOL** | **2-col** | **Header**: Sunrise/Sunset icon + next-event uppercase label (`POSTA DE SOL` during day, `SORTIDA DE SOL` at night).<br>**Big Value**: Next event time (`17:21`, `30–32 sp` Regular).<br>**Visual**: Full-width **sinusoidal solar curve** (`~50 dp` tall) with crisp horizontal horizon line (`40%` white), illuminated white/warm arc above horizon, muted translucent arc below, and glowing sun orb positioned at exact current time along the 24h cycle.<br>**Footer**: Opposite event (`Sortida del sol: 08:02`, `13 sp`, `85%` white). | Sheet #6 (`Sortida i posta de sol`) |
| **8** | **ÍNDEX UV** | **2-col** | **Header**: Sun icon + `ÍNDEX UV`.<br>**Primary**: Big number **`2`** (`32 sp` Regular) + category **`Baix`** (`20 sp` SemiBold) stacked tightly.<br>**Visual**: `5 dp` horizontal **WHO UV rainbow gradient bar** (`#34C759 → #FFD60A → #FF9500 → #FF3B30 → #AF52DE`) with white circular indicator dot (`0..11+` scale).<br>**Footer**: 1–2 line contextual tip (`"Baix durant la resta del dia."` / `"Utilitza protecció solar fins a les 16:00."`). | Sheet #7 (`Índex UV`) |
| **9** | **SENSACIÓ** | **2-col** | **Header**: Thermometer icon + `SENSACIÓ`.<br>**Primary**: Big feels-like temperature **`11°`** (`34 sp` Regular).<br>**Sub-row**: `Real: 14°` (`13 sp` Medium, `75%` white) + optional subtle comparison indicator.<br>**Footer**: 2-line Apple-style dynamic causal explanation in Catalan:<br>• If `feelsLike <= actual - 1.5` & wind ≥ 12 km/h: `"El vent fa que la sensació sigui més freda."`<br>• If `feelsLike >= actual + 1.5` & humidity ≥ 55%: `"La humitat fa que la sensació sigui més càlida."`<br>• Else: `"Similar a la temperatura real."` | Sheet #2 (`Sensació tèrmica`) |
| **10** | **MITJANES** | **2-col** | **Header**: Chart/trend icon + `MITJANES`.<br>**Primary**: Big signed delta **`+2°`** or **`-3°`** (`32 sp` Regular).<br>**Subtitle**: `"per sobre de la mitjana diària"` / `"per sota de la mitjana diària"` / `"dins de la mitjana diària"` (`13 sp` SemiBold, 2 lines max).<br>**Footer Table (2 tight rows)**:<br>• `Avui` (`70%` white) ↔ `M:15°` (`100%` white Bold)<br>• `Mitjana` (`70%` white) ↔ `M:13°` (`100%` white Bold) | Sheet #8 (`Mitjanes`) |
| **11** | **PRECIPITACIÓ** | **2-col** | **Header**: Water droplet icon + `PRECIPITACIÓ`.<br>**Primary**: Big accumulation **`0 mm`** or **`4,2 mm`** (`30 sp` Regular) + subtitle **`en les últimes 24 h`** (`14 sp` SemiBold).<br>**Footer**: Next 24h expectation (`"Es preveuen 3 mm en les pròximes 24 h."` or `"No s'espera pluja en les pròximes 24 h."`, `13 sp`, `85%` white). | Sheet #9 (`Precipitació`) |
| **12** | **VISIBILITAT** | **2-col** | **Header**: Eye icon + `VISIBILITAT`.<br>**Primary**: Big distance **`24 km`** (or `49 km`, `32 sp` Regular; if `< 1 km`, display in meters e.g. `450 m`).<br>**Footer**: 2-line clarity description:<br>• `>= 16 km`: `"Visibilitat completament clara."`<br>• `8–16 km`: `"Bona visibilitat."`<br>• `3–8 km`: `"Boirina lleugera."`<br>• `1–3 km`: `"Visibilitat reduïda."`<br>• `< 1 km`: `"Boira densa."` | Sheet #10 (`Visibilitat`) |
| **13** | **HUMITAT** | **2-col** | **Header**: Humidity waves/drop icon + `HUMITAT`.<br>**Primary**: Big percentage **`61%`** (`34 sp` Regular).<br>**Footer**: Dew point sentence (`"El punt de rosada és ara de 7°."`, `13 sp`, `85%` white). | Sheet #11 (`Humitat`) |
| **14** | **PRESSIÓ** | **2-col** | **Header**: Gauge icon + `PRESSIÓ`.<br>**Visual**: **270° Horseshoe Radial Gauge** (`960..1050 hPa` scale, ~36 evenly spaced perimeter ticks, bright white highlighted pointer tick at current `pressure_msl`).<br>**Center of Gauge**: Trend arrow icon (`↑` rising if `ΔP_3h >= +1.0 hPa`, `↓` falling if `<= -1.0 hPa`, `=` steady otherwise), **`1.030`** (`18 sp` Bold), **`hPa`** (`11 sp`, `75%` white).<br>**Bottom Corner Labels**: Left **`Baixa`** (`11 sp` Medium, `70%` white) ↔ Right **`Alta`** (`11 sp` Medium, `70%` white). | Sheet #12 (`Pressió`) |

### Recommended Main Screen Vertical Order (Exact iOS 18 Flow)
1. **Hero Header** (+ XEMA/Model Pill)
2. **Previsió horària** (Full-width)
3. **Previsió a 10 dies** (Full-width)
4. **Qualitat de l'aire** (Full-width)
5. **Mapa de precipitació** (Full-width)
6. **Vent** (Full-width)
7. **Row A (2-col)**: `Índex UV` | `Posta/Sortida de sol`
8. **Row B (2-col)**: `Sensació` | `Precipitació`
9. **Lluna** (Full-width)
10. **Row C (2-col)**: `Visibilitat` | `Humitat`
11. **Row D (2-col)**: `Mitjanes` | `Pressió`

---

# Part 1C — All 12 Dedicated Detail Sheets (1:1 Apple Weather iOS 18)

### Shared Detail Sheet Architecture (1:1 Apple Weather iOS 18)
Every detail sheet opens as a tall dark frosted-glass `ModalBottomSheet` (`92–95%` viewport height, background `#141821` / `#1C1C1E` with subtle sky tint, `28 dp` top corners):
1. **Top Navigation Bar**:
   - Centered icon + Catalan metric title (e.g., `🌡️ Temperatura`).
   - Top-right **Metric Switcher Pill** (dropdown button showing current metric icon + chevron `▾`, listing all 12 metrics so the user can switch sheets instantaneously without closing — signature Apple Weather iOS 17/18 UX!).
   - Top-right circular **`×`** dismiss button (`32 dp`, `#26FFFFFF` fill).
2. **10-Day Horizontal Day Selector Strip** *(on Sheets #1, #2, #4, #6, #7, #9, #10, #11, #12)*:
   - Row of day pills (`Dl`, `Dt`, `Dc`... above day-of-month circular number `6`, `7`, `8`...).
   - Active day: solid bright blue `#0A84FF` (for Today) or white `#FFFFFF` circle with dark text (for other days).
   - Full localized Catalan date label underneath: e.g., `diumenge, 6 de desembre de 2026`.
3. **Dynamic Headline Readout**:
   - At rest: Displays today's headline metric (or selected day's range).
   - **While scrubbing the chart**: Replaces headline live with the exact scrubbed hour's value + timestamp (`"14:00"`), accompanied by a vertical white hairline rule, glowing point marker, and light haptic tick (`HapticFeedbackType.TextHandleMove`).
4. **Standardized Chart Canvas (`00:00` – `23:59`)**:
   - Rounded `#1E2430` card container (`16 dp` radius, `1 dp` `#1FFFFFFF` border).
   - X-axis ticks at `00`, `06`, `12`, `18` (`11 sp`, `55%` white) with subtle vertical dashed grid lines (`12%` white).
   - Right-side Y-axis ticks (`11 sp`, `55%` white) with subtle horizontal solid grid lines (`10%` white).
   - **Past Hours Dimming (Today only)**: Region `[00:00 .. now]` is subtly dimmed (`alpha = 0.45f`), separated from future hours by a vertical dashed `"Ara"` guide line + bright white circular anchor dot at the exact current hour.

---

### Detailed Specification of All 12 Dedicated Sheets

#### 1. **Temperatura** (`SheetMetric.TEMPERATURE`)
- **Headline**: Current temp (or scrubbed temp) + `M:15°  m:10°` + inline condition icon.
- **Main Chart (`00:00–23:59`)**:
  - Smooth thermal-gradient spline curve (cold blue → teal → yellow → orange → red mapped to temperature) with soft gradient area fill beneath.
  - Past hours (`00:00..now`) dimmed; crisp vertical `"Ara"` indicator + glowing dot.
  - Peak **`M`** (High) and trough **`m`** (Low) circular callout badges anchored directly above/below curve extrema.
  - **Temps Signature — Mode Meteoròleg Toggle** (prominent segmented pill above/below chart: `Fusió Temps` vs `Mode Meteoròleg`):
    - Overlays individual raw model curves for **`AROME HD (1,5 km)`** (cyan `#5AC8FA`), **`ICON-EU (7 km)`** (amber `#FFD60A`), and **`ECMWF IFS (25 km)`** (violet `#BF5AF2`), plus a translucent uncertainty band (`tempMinSpread..tempMaxSpread`) and live model spread readout (`Dispersió: ±1,2°`).
- **Cards Below Chart**:
  1. **`Resum diari`**: Contextual Catalan prose describing today's thermal progression (e.g., `"Avui les temperatures oscil·laran entre els 10° de mínima a les 07:00 i els 15° de màxima cap a les 14:00."`).
  2. **`Comparativa` (`Avui vs Ahir`)**: Uses empirically verified `past_days=1` data (`yesterdayTempMax` / `yesterdayTempMin` and optional dashed ghost curve of yesterday's hourly temperature!). Shows exact comparison sentence (`"Avui fa una temperatura similar a la d'ahir (Màx.: 15°, Mín.: 10°)."` or `"Avui farà 3° més fred que ahir."`) + compact two-bar comparison (`Avui` vs `Ahir`).
  3. **`Sobre la temperatura`** *(optional concise footer note)*: Explains 2-meter shaded standard meteorological air temperature + elevation adjustment (showing location elevation in meters, e.g., `1.622 m`).

#### 2. **Sensació tèrmica** (`SheetMetric.FEELS_LIKE`)
- **Headline**: Current feels-like temp (`11°`) + subtitle `Temperatura real: 14°`.
- **Main Chart (`00:00–23:59`)**:
  - **Dual-curve comparison**:
    - Primary solid curve + gradient fill: **`Sensació tèrmica`** (vibrant cyan/warm thermal color).
    - Secondary dashed curve (`50%` white): **`Temperatura real`** (allows instant visual inspection of when wind chill drops feels-like below actual or humidity pushes it above).
  - Compact top-left legend pills (`● Sensació`  `- - Real`).
- **Cards Below Chart**:
  1. **`Resum diari`**: Explains dominant driver today (e.g., `"El vent moderat de l'ENE farà que la sensació tèrmica sigui fins a 4° inferior a la temperatura real durant la tarda."`).
  2. **`Comparativa`**: Side-by-side numeric delta card (`Sensació mín./màx.` vs `Real mín./màx.`).
  3. **`Sobre la sensació tèrmica`**: Educational card explaining how **sensació tèrmica** combines ambient temperature with **wind chill** (*refredament pel vent* when cold/windy) and **heat index** (*xafogor / humitat* when warm/humid).

#### 3. **Qualitat de l'aire** (`SheetMetric.AIR_QUALITY`)
- **Headline**: Large **`28`** + colored pill **`Acceptable`** + full-width rainbow EAQI scale bar with marker.
- **Health Advice Banner**: Contextual guidance card based on EAQI tier (e.g., `0–20` `"Ideal per a activitats a l'aire lliure."`, `21–40` `"Qualitat acceptable; persones extremadament sensibles poden reduir l'esforç prolongat."`, `41–60` `"Grups sensibles haurien de moderar l'activitat exterior."`, `>60` `"Recomanat limitar l'exercici intens a l'exterior."`).
- **Hourly EAQI Chart (`00:00–23:59`)**:
  - Vertical rounded bars or smooth filled curve colored per hour by its exact EAQI band color, with `"Ara"` indicator and scrub readout.
- **Contaminants individuals (Individual Pollutant Breakdown — iOS 18 Highlight!)**:
  - Highlights **`Contaminant principal`** badge (determined directly from the verified Open-Meteo `european_aqi_*` sub-indices!).
  - 4 structured cards/rows for **`PM2,5`** (Partícules fines), **`PM10`** (Partícules gruixudes), **`O₃`** (Ozó troposfèric), and **`NO₂`** (Diòxid de nitrogen), each showing:
    - Exact live value in **`µg/m³`** (Catalan comma decimal, e.g. `9,2 µg/m³`).
    - Sub-index category pill + proportional horizontal mini-bar against European thresholds.
- **`Sobre l'Índex Europeu de Qualitat de l'Aire (EAQI)`**:
  - Complete 6-band visual legend (`0–20 Bona`, `21–40 Acceptable`, `41–60 Moderada`, `61–80 Dolenta`, `81–100 Molt dolenta`, `>100 Extremadament dolenta`) with color swatches & Catalan explanations.

#### 4. **Vent** (`SheetMetric.WIND`)
- **Headline**: Current sustained wind **`19 km/h ENE`** + subtitle **`Ratxes de 31 km/h`** + active Beaufort badge (`Força 3 · Brisa fluixa`).
- **Main Chart (`00:00–23:59`)**:
  - **Hourly Directional Arrows Strip** pinned directly above the chart every 2 hours (`00`, `02`, `04`...`22`), each arrow rotated to exact hourly wind direction (`windDirectionDeg`).
  - **Dual Curve**:
    - Primary solid cyan/blue curve + translucent area fill: **`Vent sostingut (km/h)`**.
    - Secondary dashed/lighter curve above it: **`Ratxes màximes (km/h)`**.
  - Interactive scrub updates exact speed, gusts, compass bearing (`66° ENE`), and Beaufort force for any hour!
- **Cards Below Chart**:
  1. **`Resum diari`**: Dominant wind direction, peak sustained wind, and peak gust hour (e.g., `"Vent predominant del nord-est entre 12 i 22 km/h, amb ratxes màximes de 34 km/h cap a les 15:00."`).
  2. **`Comparativa`**: Today's peak wind vs yesterday's peak wind (when `past_days=1` available).
  3. **`Escala de Beaufort` (iOS 17/18 Signature Section!)**:
     - Highlights today's active Beaufort Force (`0..12`) with color dot, Catalan name, km/h range, and real-world physical description (e.g., `F0 Calma <1`, `F1 Ventolina 1–5`, `F2 Brisa molt fluixa 6–11`, `F3 Brisa fluixa 12–19`, `F4 Brisa moderada 20–28`, `F5 Brisa fresca 29–38`, `F6 Vent fort 39–49`, `F7 Vent molt fort 50–61`, `F8 Temporal 62–74`, `F9 Temporal fort 75–88`, `F10 Temporal molt fort 89–102`, `F11 Tempesta violenta 103–117`, `F12 Huracà ≥118 km/h`), expandable to inspect all 13 levels.
  4. **`Sobre el vent`**: Explains 10-meter standard sustained wind vs peak 3-second gusts.

#### 5. **Lluna** (`SheetMetric.MOON`)
- **No 10-day pill strip** — instead features Apple Weather's dedicated astronomical layout:
- **Hero Lunar Disk**: Large **`180–200 dp`** realistic 3D-shaded Moon rendered on Compose `Canvas` (accurate elliptical terminator, soft ambient Earthshine on the unlit limb, subtle crater/maria surface shading, centered over deep starry midnight indigo card backdrop).
- **Phase Title & Subtitle**: e.g., **`Gibosa minvant`** (`24 sp` Bold) + selected date & lunar age (`"6 de desembre · Dia 26 del cicle lunar"`).
- **Interactive Timeline Scrubber**:
  - Horizontal scrubbable tick-ruler slider spanning `−15 days .. +45 days` (with tick marks per day and milestone icons at Full/New/Quarter moons!).
  - Dragging smoothly rotates the lunar terminator on the hero disk in real time and updates all metrics below + haptic ticks on each day! Includes a quick `"Avui"` reset pill when scrubbed away from today.
- **Lunar Telemetry Card (Key-Value Rows)**:
  - `Il·luminació` — `XX%`
  - `Sortida de la lluna` — `HH:mm` *(or `"--"` if none that calendar day)*
  - `Posta de la lluna` — `HH:mm`
  - `Pròxima lluna plena` — `14 dies (20 des.)`
  - `Pròxima lluna nova` — `29 dies (4 gen.)`
  - `Distància` — `384.400 km` *(formatted with Catalan dot thousands separator!)*
- **Interactive Monthly Moon Phase Calendar (`Calendari lunar`)**:
  - Month title + `<` / `>` month navigation arrows (e.g., `Desembre 2026`).
  - 7-column calendar grid (`Dl`, `Dt`, `Dc`, `Dj`, `Dv`, `Ds`, `Dg` — Monday-first European/Catalan week!).
  - Each day cell renders a crisp **`22 dp` mini lunar phase disk** + day number below; tapping any day jumps the Hero Lunar Disk and telemetry to that date! Highlighted blue ring on today & selected date.

#### 6. **Sortida i posta de sol** (`SheetMetric.SUNRISE_SUNSET`)
- **Headline**: Next event time (`17:21` Posta del sol) + subtitle `Lluminositat diürna: 9 h 19 min`.
- **Large Solar Arc Chart (`00:00–23:59`)**:
  - Full-day sinusoidal solar altitude curve (`−60° .. +70°` scaled smoothly) divided into **3 visual atmospheric bands**:
    - **Daylight** (above `0°` horizon line): warm amber/gold-tinted glow `#33FFD60A`.
    - **Civil Twilight** (`0°` to `−6°` band): deep violet/indigo twilight band `#335E5CE6`.
    - **Night** (below `−6°`): deep navy `#260A1228`.
  - Bright horizontal `0°` horizon divider labeled `Horitzó`, glowing sun orb + halo at current/scrubbed time, vertical `"Ara"` guide.
- **Solar Milestones Card (Exact iOS 18 Table)**:
  - `Primera llum` *(Civil Dawn, sun at −6°)* — `07:31`
  - `Sortida del sol` — `08:02`
  - `Migdia solar` *(Solar Noon, highest elevation)* — `12:41`
  - `Posta del sol` — `17:21`
  - `Última llum` *(Civil Dusk, sun at −6°)* — `17:52`
  - `Total de llum diürna` — **`9 h 19 min`** *(plus delta vs yesterday, e.g., `−1 min respecte d'ahir` / `+2 min respecte d'ahir`)*.
- **`Sobre el crepuscle civil`**: Explains First Light / Last Light (`−6°` solar depression, when natural outdoor light is sufficient without artificial lamps).

#### 7. **Índex UV** (`SheetMetric.UV_INDEX`)
- **Headline**: Current UV score **`2`** + **`Baix`** + subtitle `Màxim d'avui: 3 (Moderat) a les 13:00`.
- **Main Chart (`00:00–23:59`)**:
  - Smooth curve + area fill using a **vertical WHO UV color gradient** clipped to the curve height (`0–2` Green `#34C759`, `3–5` Yellow `#FFD60A`, `6–7` Orange `#FF9500`, `8–10` Red `#FF3B30`, `11+` Violet `#AF52DE`).
  - Horizontal subtle threshold labels (`Baix`, `Moderat`, `Alt`, `Molt alt`) on Y-axis (`0..11`).
  - Peak UV callout pill at solar noon.
- **Cards Below Chart**:
  1. **`Resum diari` & Consell de protecció**: Exact protection window (e.g., `"Utilitza protecció solar entre les 11:00 i les 15:00."` or `"Nivell baix durant tota la jornada; no cal protecció especial."`).
  2. **`Escala de l'Índex UV (OMS)`**: 5-tier color-coded WHO reference (`0–2 Baix`, `3–5 Moderat`, `6–7 Alt`, `8–10 Molt alt`, `11+ Extrem`) explaining safe exposure times & SPF/sunglasses guidance.

#### 8. **Mitjanes** (`SheetMetric.AVERAGES`)
- **Top Segmented Control**: `Temperatura` | `Precipitació` (or stacked seamlessly in one scrollable sheet with clear section headers).
- **Section A — Avui vs Mitjana diària**:
  - Hero delta: **`+2°`** (`28 sp` Bold) + `"Avui la màxima és 2° per sobre de la mitjana d'aquesta data."`
  - **Comparative Range Graphic**: Horizontal visual track showing:
    - Shaded grey/translucent capsule = **Normal range** (`todayNormalLow .. todayNormalHigh`, e.g., `6° – 15°`).
    - Colored thermal capsule overlaid = **Today's forecast** (`todayMin .. todayMax`, e.g., `10° – 15°`).
  - Clean 2-column summary table: `Avui` (`Màx.: 15° · Mín.: 10°`) vs `Mitjana` (`Màx.: 15° · Mín.: 6°`).
- **Section B — Mitjanes mensuals de temperatura (12-Month Chart)**:
  - 12 vertical floating range capsules (`G`, `F`, `M`, `A`, `M`, `J`, `J`, `A`, `S`, `O`, `N`, `D` — Catalan month initials) spanning each month's `[avgLow .. avgHigh]` colored by thermal ramp, with the **current month highlighted** in bright border/label and tappable/scrubbable to read any month's exact `Màx. / Mín.`!
- **Section C — Precipitació mensual vs Normal climàtica**:
  - Current month card: Observed month-to-date rainfall (`currentMonthObservedPrecipMm`, e.g. `0,1 mm`) compared against monthly normal (`currentMonthNormalPrecipMm`, e.g., `40,7 mm`) via a clean progress bar.
  - 12-month vertical blue bar chart (`mm/mes`) highlighting the current month + annual normal total (`676 mm/any`).
- **Section D — `Sobre les mitjanes`**:
  - Explains that climate normals are computed from the **10-year historical baseline (`2016–2025`)** for the exact coordinates & elevation (`baselineLabel`, e.g., `"Mitjana històrica 2016–2025 (ERA5)"`), using a `±3 days` smoothing window around today's calendar date.

#### 9. **Precipitació** (`SheetMetric.PRECIPITATION`)
- **Headline**: Today's total expected rainfall (`3,4 mm`) + subtitle `Últimes 24 h: 0,1 mm`.
- **Main Chart (`00:00–23:59`)**:
  - **Intensity Bars (`mm/h`)**: Rounded cyan-to-deep-blue bars (`#5AC8FA` light → `#0A84FF` moderate → `#5E5CE6` heavy) on left/right axis.
  - **Probability Overlay (`%`)**: Subtle translucent cyan line/markers showing hourly `precipitation_probability`.
  - **Mode Meteoròleg Toggle**: Overlays hourly `mm/h` curves/bars from **`AROME HD (1,5 km)`**, **`ICON-EU (7 km)`**, and **`ECMWF IFS (25 km)`** so users can immediately see convective model disagreement (crucial for Mediterranean storms in Catalonia!).
- **Cards Below Chart**:
  1. **`Totals de precipitació`**: Two side-by-side stat tiles: **`Últimes 24 h`** (`precipLast24hMm`, computed from `past_days=1`) and **`Pròximes 24 h`** (rolling next 24h sum).
  2. **`Resum diari`**: Timing & peak intensity sentence (e.g., `"Pluja feble prevista entre les 19:00 i les 22:00, amb un acumulat total de 3,4 mm."`).
  3. **`Guia d'intensitat`**: Visual 3-tier intensity reference (`Feble: < 2,5 mm/h`, `Moderada: 2,5 – 7,6 mm/h`, `Forta: > 7,6 mm/h`).

#### 10. **Visibilitat** (`SheetMetric.VISIBILITY`)
- **Headline**: Current visibility **`49 km`** (capped/displayed cleanly; e.g. `>= 24 km` or exact integer `km`) + clarity badge **`Excel·lent`**.
- **Main Chart (`00:00–23:59`)**:
  - Smooth area/step chart in `km` (soft silver-blue `#94A3B8` → `#E2E8F0` gradient) showing fog/mist dips clearly, with `"Ara"` marker and scrub readout.
- **Cards Below Chart**:
  1. **`Resum diari`**: Min/max visibility window (e.g., `"Visibilitat completament clara durant tot el dia, superior als 20 km."` or `"Bancs de boira a primera hora reduint la visibilitat a 800 m fins a les 09:00."`).
  2. **`Sobre la visibilitat`**: Explains horizontal meteorological visibility thresholds (`< 1 km Boira`, `1–5 km Boirina`, `5–10 km Moderada`, `> 10 km Bona / Clara`).

#### 11. **Humitat** (`SheetMetric.HUMIDITY`)
- **Headline**: Current relative humidity **`61%`** + subtitle **`Punt de rosada: 7°`**.
- **Main Chart (`00:00–23:59`)**:
  - Filled teal-blue curve (`#38BDF8` / `#0EA5E9`) for **`Humitat relativa (%)`** (`0–100%` Y-axis).
  - Toggleable or overlaid subtle **`Punt de rosada (°C)`** dashed curve (normalized or dual-readout on scrub, displaying both `Humitat: 61%` and `Punt de rosada: 7°` live in the header while scrubbing!).
- **Cards Below Chart**:
  1. **`Resum diari`**: Daily average humidity `%` + dew point min/max range + comfort classification (`Sec`, `Confortable`, `Humit`, `Xafogós`).
  2. **`Sobre la humitat relativa i el punt de rosada`**: Educational card explaining why **dew point** (`punt de rosada`) is a better indicator of mugginess/comfort than relative humidity alone (`<10° Sec`, `10–15° Confortable`, `16–19° Lleugerament humit`, `20–23° Xafogós`, `>=24° Opressiu`).

#### 12. **Pressió** (`SheetMetric.PRESSURE`)
- **Headline**: Current sea-level pressure **`1.030 hPa`** + trend pill (**`En augment ↑`**, **`Estable =`**, or **`En descens ↓`** computed from `P(now) - P(now - 3h)` using `±1.0 hPa` threshold!).
- **Main Chart (`00:00–23:59`)**:
  - Smooth indigo/cyan spline curve (`#818CF8` / `#38BDF8`) auto-scaled tightly around the day's pressure range (`min - 4 .. max + 4 hPa`, minimum 12 hPa span so small changes remain legible).
  - Horizontal dashed reference line at **`1.013 hPa`** labeled `Normal (1.013)` when within visible range.
  - Daily High / Low pressure callouts.
- **Cards Below Chart**:
  1. **`Resum diari`**: Trend analysis (e.g., `"Pressió alta i estable al voltant dels 1.030 hPa, associada a situació anticiclònica i temps tranquil."` or `"Descens baromètric acusat (−4 hPa en 6 h), indicador de l'arribada d'un front."`).
  2. **`Sobre la pressió atmosfèrica`**: Explains standard sea-level pressure (QNH, `1.013,25 hPa`), high-pressure anticyclones (clear/stable) vs low-pressure depressions (wind/fronts), and why Temps normalizes station readings to sea level.

---

# Part 2A — Verified Open-Meteo Spatial Grid Batch API (Multi-Layer Map)

> **Purpose**: Powers `MapGridRepository` / `OpenMeteoMapGridApi` for all 4 interactive forecast map layers (`PRECIPITATION`, `TEMPERATURE`, `WIND`, `AIR_QUALITY`) with 48-hour scrubbing in a single batch HTTP GET per grid!

### Empirical Benchmarks (Live Catalonia Bounding Box `lat 40.5..42.9, lon 0.1..3.4`, `forecast_days=2`, `48h`)

| Grid Size | Endpoint | HTTP | URL Length | Latency | Gzip Wire Size | Raw JSON Size | `X-RateLimit-Cost` (of `600/min`) | Total Nulls |
|---|---|---|---|---|---|---|---|---|
| `5×5` (25 pts) | `api.open-meteo.com/v1/forecast` (4 vars) | `200` | `552 B` | `591 ms` *(cold)* | `7,522 B` | `44,694 B` | `25.0` | **`0`** |
| **`6×6` (36 pts)** | **`api.open-meteo.com/v1/forecast` (4 vars)** | **`200`** | **`717 B`** | **`403 ms`** | **`10,488 B`** | **`64,253 B`** | **`36.0`** | **`0`** |
| `7×7` (49 pts) | `api.open-meteo.com/v1/forecast` (4 vars) | `200` | `912 B` | `710 ms` | `14,017 B` | `87,401 B` | `49.0` | **`0`** |
| `5×5` (25 pts) | `air-quality-api.open-meteo.com/v1/air-quality` | `200` | `517 B` | `499 ms` | `2,353 B` | `24,021 B` | `25.0` | **`0`** |
| **`6×6` (36 pts)** | **`air-quality-api.open-meteo.com/v1/air-quality`** | **`200`** | **`682 B`** | **`449 ms`** | **`3,189 B`** | **`34,628 B`** | **`36.0`** | **`0`** |
| `7×7` (49 pts) | `air-quality-api.open-meteo.com/v1/air-quality` | `200` | `877 B` | `464 ms` | `4,161 B` | `47,125 B` | `49.0` | **`0`** |

### Recommended Sweet Spot: **`6×6` (36 Points)**
1. **Sub-500ms Speed**: Both Forecast (`403 ms`) and Air Quality (`449 ms`) complete cleanly under `< 500 ms` with tiny gzip payloads (`10.5 KB` and `3.2 KB`), whereas `7×7` spiked to `710 ms`.
2. **27% Rate-Limit Savings**: `6×6` costs `36.0` credits (allowing **16 pan/zoom refreshes per minute** within Open-Meteo's `600/min` budget, vs only 12 for `7×7`).
3. **Visual Smoothness**: Across Catalonia (~`270×270 km`), a `6×6` mesh places nodes every `~45–54 km` — matching ECMWF/CAMS native resolution cleanly and producing buttery-smooth heatmaps/wind fields when bilinearly or bicubically interpolated onto the map `Bitmap`/AGSL canvas.
4. **URL Length**: `~717 B` (well under HTTP proxy/CDN limits of `8 KB`).

### Critical Empirical Gotchas (MUST Follow in `OpenMeteoMapGridApi`)
1. **ALWAYS use `timezone=GMT` (NEVER `timezone=auto`) for spatial grids!**
   - **Empirical Proof**: On a bounding box spanning Spain (`GMT+1`) and Portugal (`GMT+0`), `timezone=auto` returned **two different `hourly.time[0]` epochs** (`1796511600` and `1796515200` across `Europe/Madrid`, `Europe/Lisbon`, `Europe/Andorra`, `Etc/GMT`), misaligning timestamps across the map by 1 hour!
   - With **`timezone=GMT&timeformat=unixtime`**, every grid point returned the **exact same `time[0]` (`1796515200`)** globally!
2. **FREE 3-Layer Batching Optimization (`TEMPERATURE` + `PRECIPITATION` + `WIND` in ONE Call!)**:
   - **Empirical Proof**: A `6×6` request with `hourly=temperature_2m` costs **`X-RateLimit-Cost: 36.0`**, AND a `6×6` request with all 4 variables (`hourly=temperature_2m,precipitation,wind_speed_10m,wind_direction_10m`) ALSO costs **`X-RateLimit-Cost: 36.0`** (`636 ms`, `10.3 KB` gzip)!
   - **Implementation Rule for `MapGridRepositoryImpl`**: Fetch all 4 forecast variables in ONE single `6×6` Forecast call, parse and cache all three `SpatialGridData` layers (`TEMPERATURE`, `PRECIPITATION`, `WIND`) under the same quantized `GeoBounds` key (`15-min` LRU cache TTL)! Switching between Temperature, Precipitation, and Wind is then **0 ms / 0 network calls**! Only `AIR_QUALITY` makes a separate `6×6` call to `air-quality-api.open-meteo.com`.
3. **Global & Marine Availability Verified**:
   - Mediterranean Sea points (`40.5, 3.4`) returned **0 nulls** on both Forecast and AQI grids.
   - Outside Europe (New York `40.71, -74.00`): `air-quality-api.open-meteo.com` returned HTTP `200` with **0 nulls** (`european_aqi: [53, 50, 46, 42, 37]`). Still type hourly array elements as nullable (`Double?` / `Int?`) defensively and fall back to `0f` / `Float.NaN` if a point is ever null.
4. **Top-Level JSON Array Structure & Row-Major Order**:
   - Whenever `latitude` / `longitude` contain `>= 2` comma-separated coordinates, Open-Meteo returns a **top-level JSON Array `List<GridPointDto>`** of exact length `rows * cols` (`36`), in the **exact input order**!
   - Generate coordinates **row-major north-to-south, west-to-east** (`r in 0 until 6`, `lat = maxLat - (maxLat - minLat) * r / 5.0`; `c in 0 until 6`, `lon = minLon + (maxLon - minLon) * c / 5.0`, formatted to 4 decimals `%.4f` using `Locale.US`!).

### Exact Verified Production URLs & JSON Schema
- **Forecast Multi-Layer Grid (`PRECIPITATION`, `TEMPERATURE`, `WIND`)**:
  ```text
  https://api.open-meteo.com/v1/forecast
    ?latitude={36 comma-separated lats, north->south}
    &longitude={36 comma-separated lons, west->east}
    &hourly=temperature_2m,precipitation,wind_speed_10m,wind_direction_10m
    &forecast_days=2
    &timeformat=unixtime
    &timezone=GMT
  ```
- **Air Quality Grid (`AIR_QUALITY`)**:
  ```text
  https://air-quality-api.open-meteo.com/v1/air-quality
    ?latitude={36 comma-separated lats, north->south}
    &longitude={36 comma-separated lons, west->east}
    &hourly=european_aqi
    &forecast_days=2
    &timeformat=unixtime
    &timezone=GMT
  ```
- **Verified Element Schema (`List<GridPointDto>`, length `36`, `48` hourly steps)**:
  ```json
  [
    {
      "latitude": 42.9,
      "longitude": 0.1,
      "generationtime_ms": 0.19,
      "utc_offset_seconds": 0,
      "timezone": "GMT",
      "elevation": 1578.0,
      "hourly": {
        "time": [1796515200, 1796518800, 1796522400],
        "temperature_2m": [0.2, 0.0, 0.3],
        "precipitation": [0.0, 0.0, 0.0],
        "wind_speed_10m": [1.3, 4.3, 1.9],
        "wind_direction_10m": [124, 138, 68]
      }
    }
  ]
  ```
  - **Transpose to `SpatialGridData`**: `timestampsEpochSeconds = response[0].hourly.time` (length `48`). For each hour index `t in 0 until 48`, build `FloatArray(36)` where `arr[pointIdx] = response[pointIdx].hourly.variable[t]?.toFloat() ?: 0f`. For `WIND`, `values[t]` = `wind_speed_10m` (`km/h`), `secondaryValues[t]` = `wind_direction_10m` (`0..360°`).

---

# Part 2B — Verified Open-Meteo Archive API (`Mitjanes`) & `past_days=1` (`Avui vs Ahir` + AQI Sub-Indices)

### 1. Open-Meteo Historical Archive API (`Mitjanes` / Climate Normals)

#### Empirical Benchmark: 10-Year Rolling vs 30-Year WMO Normal
| Query Window | Location | HTTP | Latency | Gzip Wire | Raw JSON | Days | Nulls | `X-RateLimit-Cost` (of `600/min`) |
|---|---|---|---|---|---|---|---|---|
| **10y (`2016-01-01..2025-12-31`)** | **Barcelona (`41.3874, 2.1686`)** | **`200`** | **`815 ms`** | **`21,438 B`** | **`101,377 B`** | **`3,653`** | **`0`** | **`78.28`** |
| 30y (`1991-01-01..2020-12-31`) | Barcelona (`41.3874, 2.1686`) | `200` | `907 ms` | `61,875 B` | `302,832 B` | `10,958` | `0` | **`234.81`** ⚠️ |
| **10y (`2016-01-01..2025-12-31`)** | **Pla de l'Ermita (`42.502, 0.838`)** | **`200`** | **`906 ms`** | **`22,909 B`** | **`100,162 B`** | **`3,653`** | **`0`** | **`78.28`** |
| 30y (`1991-01-01..2020-12-31`) | Pla de l'Ermita (`42.502, 0.838`) | `200` | `2,089 ms` | `65,951 B` | `299,786 B` | `10,958` | `0` | **`234.81` (`Remaining: 0.0`!)** ⚠️ |

> [!WARNING]
> **Critical Rate-Limit Discovery**: A 30-year Archive request costs **`234.81` credits** out of `600/min` — fetching just **3 cities** triggers HTTP `429 Too Many Requests`! A **10-year completed calendar range (`(currentYear - 10)-01-01` to `(currentYear - 1)-12-31`, i.e., `2016-01-01`..`2025-12-31`)** costs only **`78.28` credits** (3× cheaper, **~850 ms**, **21 KB gzip**, **0 nulls**), reflects current Mediterranean climate warming accurately, and yields **70 daily observations** per `±3 day` calendar window (`7 days × 10 years`).

#### Exact Verified Production URL (`OpenMeteoClimateApi`)
```text
https://archive-api.open-meteo.com/v1/archive
  ?latitude=41.3874
  &longitude=2.1686
  &start_date=2016-01-01
  &end_date=2025-12-31
  &daily=temperature_2m_max,temperature_2m_min,precipitation_sum
  &timezone=auto
```
- **Verified JSON Schema** (`daily.time` uses ISO dates `"YYYY-MM-DD"`, easiest for month/day extraction without timezone ambiguity!):
  ```json
  {
    "latitude": 41.37,
    "longitude": 2.15,
    "elevation": 25.0,
    "daily_units": {
      "time": "iso8601",
      "temperature_2m_max": "°C",
      "temperature_2m_min": "°C",
      "precipitation_sum": "mm"
    },
    "daily": {
      "time": ["2016-01-01", "2016-01-02", "..."],
      "temperature_2m_max": [14.2, 15.1, "..."],
      "temperature_2m_min": [7.8, 8.4, "..."],
      "precipitation_sum": [0.0, 1.2, "..."]
    }
  }
  ```
- **Verified Climate Aggregation Algorithm**:
  1. **Monthly Normals (`1..12`)**: Group every non-null day by `month = time.substring(5, 7).toInt()`:
     - `avgHigh = mean(temperature_2m_max[month])`
     - `avgLow = mean(temperature_2m_min[month])`
     - `avgPrecipMm = sum(precipitation_sum[month]) / distinctYearCount(month)` (e.g., Barcelona Dec = `40.7 mm`, Annual = `676 mm`; Pla de l'Ermita Dec = `77.1 mm`, Annual = `1,231 mm`).
  2. **Today's Daily Normal (`±3 day` circular calendar window across all 10 years)**:
     - Select all rows where `circularDayOfYearDistance(rowDate, todayDate) <= 3` (handles Dec 29–Jan 3 year wrap cleanly! Yields ~70 samples).
     - `todayNormalHigh = mean(window.max)` (e.g., Barcelona Dec 6 = `14.8°C`; Pla de l'Ermita Dec 6 = `2.1°C`).
     - `todayNormalLow = mean(window.min)` (Barcelona Dec 6 = `6.1°C`; Pla de l'Ermita Dec 6 = `-5.4°C`).
     - `todayTempDeltaFromNormal = todayForecastMax - todayNormalHigh` (matches Apple Weather's `"per sobre/sota de la mitjana diària"` comparison of daily highs!).
  3. **Optional Month-to-Date Observed Precipitation (`currentMonthObservedPrecipMm`)**:
     - **Verified Cheap Endpoint**: `https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}&daily=precipitation_sum&past_days=31&forecast_days=1&timezone=auto&timeformat=iso8601`
     - Verified HTTP `200`, `625 ms`, **`X-RateLimit-Cost: 1.0`**, `32` days, **`0` nulls**, **zero 5-day archive lag**! Sum all rows whose `time` starts with `YYYY-MM` (current month) up through today!
  4. **Room Cache Strategy (`ClimateNormalsEntity`)**:
     - Key by `String.format(Locale.US, "%.1f,%.1f", lat, lon)` (~11 km grid cell, matching ERA5-Land 9 km resolution), **30-day TTL**, storing serialized 12 monthly normals + 366-day (or daily-cached) normals so subsequent app opens take **0 network calls / < 2 ms**!
     - `baselineLabel`: `"2016–2025"` (or dynamically `"${startYear}–${endYear}"`).

---

### 2. Forecast API `past_days=1` (`Avui 00:00–23:59` + `Avui vs Ahir` + `Últimes 24 h`)

#### Empirical Verification with All 4 Models (`best_match,meteofrance_arome_france_hd,icon_eu,ecmwf_ifs025`)
```text
https://api.open-meteo.com/v1/forecast
  ?latitude=41.3874&longitude=2.1686
  &models=best_match,meteofrance_arome_france_hd,icon_eu,ecmwf_ifs025
  &current=temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,weather_code,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,cloud_cover,is_day,uv_index,visibility
  &hourly=temperature_2m,apparent_temperature,relative_humidity_2m,dew_point_2m,precipitation,precipitation_probability,weather_code,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility,cloud_cover,is_day
  &daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max
  &past_days=1&forecast_days=10&timezone=auto&timeformat=unixtime
```
- **Verified Results**:
  - **Barcelona (`41.3874, 2.1686`)**: HTTP `200`, `415 ms`, `14,100 B` gzip (`81,921 B` raw), `elevation: 25.0 m`.
  - **Pla de l'Ermita (`42.502, 0.838`)**: HTTP `200`, `463 ms`, `elevation: 2015.0 m`, all 4 models present (`24/24` yesterday + `24/24` today on AROME HD!).
  - **New York (`40.7128, -74.0060`)**: HTTP `200`, `311 ms`, `elevation: 32.0 m`, `best_match` + `ecmwf_ifs025` present (regional keys cleanly omitted, zero error).

> [!CAUTION]
> **CRITICAL INDEXING RULE FOR `WeatherFusionEngine` (`past_days=1`)**:
> Adding `&past_days=1` shifts **EVERY** array index by **1 day (`+24` hours)**:
> - `hourly.time.size == 264` (`[0..23]` = **Yesterday `00:00–23:00`**, `[24..47]` = **Today `00:00–23:00`**, `[48..263]` = Days +1..+9).
> - `daily.time.size == 11` (`[0]` = **Yesterday**, `[1]` = **Today**, `[2..10]` = next 9 days).
> - **All 4 models** (`best_match`, `arome_hd`, `icon_eu`, `ecmwf_ifs025`) return **24/24 non-null hourly values for both yesterday AND today**!
> - **Required Partitioning Rule**: Determine `todayMidnightEpoch` from `current.time` & `utc_offset_seconds` (or use `daily.time[1]` when `daily.time.size == 11`):
>   - `yesterdayTempMax = dailyMax[0]`, `yesterdayTempMin = dailyMin[0]`.
>   - `yesterdayHourly = fusedHourly.subList(0, 24)`.
>   - `bundle.daily` = days `[1..10]` (strictly 10 days starting at `Avui`!).
>   - `bundle.hourly` = starts at index `24` (**`Today 00:00`**) so Today has all 24 hours `00:00–23:59` with `isPastHour = hourEpoch < currentHourEpoch`, `isCurrentHour = hourEpoch == currentHourEpoch`, and `localHourLabel = "Ara"` ONLY when `isCurrentHour`.
>   - **`precipLast24hMm`**: Sum `fusedHourly[i].precipitationMm` for `i in (currentFullIndex - 24).coerceAtLeast(0) until currentFullIndex` (exact rolling last-24-hour total!).

---

### 3. Air Quality API `past_days=1` + Exact Primary Pollutant Sub-Indices
- **Verified Query** (HTTP `200`, `416 ms`, `hourly.time.size == 144`):
  ```text
  https://air-quality-api.open-meteo.com/v1/air-quality
    ?latitude=41.3874&longitude=2.1686
    &current=european_aqi,european_aqi_pm2_5,european_aqi_pm10,european_aqi_nitrogen_dioxide,european_aqi_ozone,pm2_5,pm10,ozone,nitrogen_dioxide
    &hourly=european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide
    &past_days=1&forecast_days=5&timezone=auto&timeformat=unixtime
  ```
- **Verified `current` Payload**:
  ```json
  {
    "european_aqi": 28,
    "european_aqi_pm2_5": 28,
    "european_aqi_pm10": 17,
    "european_aqi_nitrogen_dioxide": 21,
    "european_aqi_ozone": 24,
    "pm2_5": 9.2,
    "pm10": 12.6,
    "ozone": 68.0,
    "nitrogen_dioxide": 10.6
  }
  ```
- **Primary Pollutant Rule**: Pick the pollutant whose `european_aqi_*` sub-index is highest (above: `PM2.5 = 28`, matching `european_aqi = 28`!).

---

# Part 2C — Verified Reverse Geocoding, Copernicus Elevation & 3D Altitude Reference (Pin-Drop Picker)

### 1. Elevation & Instant Pin Weather Preview (Single Call!)
- **Dedicated Elevation Endpoint** *(verified HTTP `200`)*:
  - Single: `https://api.open-meteo.com/v1/elevation?latitude=42.5127&longitude=0.8595` → `{"elevation":[1622.0]}` (`756 ms` cold; batch 6 pts `366 ms`).
  - Field name: `val elevation: List<Double>`.
- **Faster Single-Call Pin Preview Optimization (Recommended for `inspectMapPin`)**:
  ```text
  https://api.open-meteo.com/v1/forecast
    ?latitude=42.5127&longitude=0.8595
    &current=temperature_2m,weather_code,is_day
    &timezone=auto&timeformat=unixtime
  ```
  - **Verified Response** (`HTTP 200`, **`299 ms`**, **`396 B`**):
    ```json
    {
      "latitude": 42.51,
      "longitude": 0.86,
      "utc_offset_seconds": 3600,
      "timezone": "Europe/Madrid",
      "elevation": 1622.0,
      "current": {
        "time": 1796576400,
        "interval": 900,
        "temperature_2m": 2.5,
        "weather_code": 0,
        "is_day": 0
      }
    }
    ```
  - Returns **exact Copernicus 90 m DEM `elevation` (`1622.0` m, identical to `/v1/elevation`!)**, **`timezone`**, AND **`current` temperature / weather_code / is_day** in ONE 396-byte call (`Cost: 1.0`)!

---

### 2. Reverse Geocoding Comparison (Empirically Verified Across 6 Catalan Locations + Sea)

| Test Point | Coords (`Elev`) | **Nominatim `zoom=16` (`accept-language=ca`)** *(Winner for Catalonia!)* | **BigDataCloud (`localityLanguage=ca`)** *(Best Marine Fallback!)* |
|---|---|---|---|
| **Pla de l'Ermita** | `42.5127, 0.8595` (`1622 m`) | `414 ms` — `neighbourhood="Pla de l'Ermita"`, `hamlet="Taüll"`, `city="la Vall de Boí"`, `county="Alta Ribagorça"`, `state="Catalunya"` ✅ | `262 ms` — `city="la Vall de Boí"`, `locality="la Vall de Boí"` *(misses Pla de l'Ermita & Taüll)* |
| **Durro (Vall de Boí)** | `42.502, 0.838` (`2015 m`) | `569 ms` — `hamlet="Durro"`, `village="Barruera"`, `city="la Vall de Boí"`, `county="Alta Ribagorça"` ✅ | `899 ms` — `city="la Vall de Boí"` *(misses Durro & Barruera)* |
| **Taüll** | `42.5200, 0.8489` (`1538 m`) | `712 ms` — `hamlet="Taüll"`, `city="la Vall de Boí"`, `county="Alta Ribagorça"` ✅ | `561 ms` — `city="la Vall de Boí"` |
| **Barcelona (Center)** | `41.3874, 2.1686` (`25 m`) | `690 ms` — `quarter="la Dreta de l'Eixample"`, `suburb="l'Eixample"`, `city="Barcelona"`, `county="Barcelonès"` ✅ | `530 ms` — `city="Barcelona"`, `locality="Dreta de l'Eixample"` ✅ |
| **Montserrat** | `41.5933, 1.8376` (`731 m`) | `529 ms` — `hamlet="la Colònia Gomis"`, `village="Monistrol de Montserrat"`, `county="Bages"` ✅ | `296 ms` — `city="Monistrol de Montserrat"` ✅ |
| **Pedraforca** | `42.2397, 1.7031` (`2461 m`) | `village="Gósol"`, `county="Berguedà"`, `state="Catalunya"` ✅ | `415 ms` — `city="Saldes"`, `locality="Gósol"` ✅ |
| **Mediterranean Sea** | `41.0000, 2.5000` (`0 m`) | `335 ms` — `HTTP 200` `{"error": "Unable to geocode"}` *(no address)* | `412 ms` — `locality="mar Balear"`, `city=""` ✅ |

#### Verified Production Reverse Geocoding Architecture (`inspectMapPin`)
1. **Primary — Nominatim OSM `zoom=16`** *(in parallel with the 396 B Open-Meteo pin forecast call)*:
   ```text
   https://nominatim.openstreetmap.org/reverse
     ?format=jsonv2&lat={lat}&lon={lon}&accept-language=ca&zoom=16
   ```
   - **REQUIRED Header**: `User-Agent: TempsAndroid/2.0 (Catalonia Weather App)` (OSM blocks default HTTP client user-agents with HTTP `403`).
   - **Rate-Limit Etiquette**: Only invoke when the user taps/settles a pin (debounce `>= 500 ms`; max 1 req/s).
   - **Gotcha**: Over open sea, Nominatim returns HTTP `200` with `{"error": "Unable to geocode"}` (`address == null`). Always check `dto.error == null && dto.address != null`!
   - **DO NOT use top-level `dto.name` directly at `zoom=16`** (can return street/square names like `"Carrer Major"` or `"Plaça de Catalunya"`!). Extract cleanly from `dto.address`:
     ```kotlin
     val isLargeUrban = addr.city != null && (addr.suburb != null || addr.quarter != null) &&
         addr.hamlet == null && addr.village == null
     val suggestedName = when {
         isLargeUrban -> addr.city!! // e.g. "Barcelona"
         addr.neighbourhood != null && addr.suburb == null && addr.quarter == null -> addr.neighbourhood // e.g. "Pla de l'Ermita"!
         addr.hamlet != null -> addr.hamlet // e.g. "Taüll", "Durro"
         addr.village != null -> addr.village // e.g. "Monistrol de Montserrat", "Gósol"
         addr.town != null -> addr.town
         addr.city != null -> addr.city // e.g. "la Vall de Boí"
         addr.municipality != null -> addr.municipality
         addr.county != null -> addr.county
         else -> null
     }
     val region = listOfNotNull(addr.county, addr.state).distinct().joinToString(", ")
     // e.g. "Alta Ribagorça, Catalunya" or "Barcelonès, Catalunya"
     val country = addr.country ?: ""
     ```
   - **Smart `nearbySuggestions` Generation**:
     - Collect distinct sibling/parent place names from `addr` (e.g., for `Pla de l'Ermita`, `hamlet="Taüll"` and `city="la Vall de Boí"`), enrich with Open-Meteo Geocoding results (which verified `"Pla de l'Ermita"` at `42.5127, 0.8595, 1621 m` and `"Taüll"` at `42.5203, 0.8475, 1520 m`!) AND nearest active Meteocat XEMA municipalities within `<= 15 km`!
2. **Fallback #1 — BigDataCloud Free Client API** *(if Nominatim errors, times out, or returns `"Unable to geocode"` over sea)*:
   ```text
   https://api.bigdatacloud.net/data/reverse-geocode-client
     ?latitude={lat}&longitude={lon}&localityLanguage=ca
   ```
   - Returns clean Catalan municipality (`city`) or sea name (`locality = "mar Balear"`), `principalSubdivision = "Catalunya"`, `countryName = "Espanya"`.
3. **Fallback #2 — Android `Geocoder(context, Locale("ca", "ES"))`** → **Fallback #3 — Formatted Coordinates** (`"42,51° N, 0,86° E"`).

---

### 3. Verified Real-World 3D Mountain XEMA Altitude Validation (`Pla de l'Ermita`)
Live query against Meteocat XEMA active station catalog (`yqwd-vj5e`, `codi_estat_ema='2'`) around **`Pla de l'Ermita`** (`42.5127, 0.8595`, Copernicus DEM `1.622 m`):

| Station Code | Station Name | Municipality | Horizontal Dist | Station Alt | Signed `Δ Alt` | 3D Effective Dist (`d + \|Δ\|/100×4`) | Override Allowed (`<= 15 km` & `\|Δ\| <= 300 m`)? |
|---|---|---|---|---|---|---|---|
| **`Z2`** | **Boí (2.537 m)** | La Vall de Boí | `5,57 km` | `2.537 m` | **`+915 m`** | `42,17 km` | **BLOCKED (`ALTITUDE_MISMATCH`)** — Keeps AROME HD 1.5 km (`1.622 m`), shows `Z2` as high-mountain reference! |
| `VS` | Lac Redon (2.245 m) | Vielha e Mijaran | `15,45 km` | `2.245 m` | `+623 m` | `40,37 km` | Out of range (`> 15 km`) |
| `CT` | el Pont de Suert | El Pont de Suert | `15,90 km` | `824 m` | `-798 m` | `47,82 km` | Out of range (`> 15 km`) |

This empirically validates V2's `MAX_XEMA_ELEVATION_DIFF_METERS = 300` safeguard: without it, `Z2 Boí (2.537 m)` sits only `5,57 km` horizontally from `Pla de l'Ermita` yet `915 m` higher (roughly `−6 °C` colder on an alpine summit), corrupting valley temperatures; with 3D filtering, `Z2` is gracefully demoted to an informative mountain reference (`overrideBlockedReason = ALTITUDE_MISMATCH`) while Barcelona `X4` (`0,4 km`, `33 m` vs `25 m`, `Δ +8 m`) continues overriding live temperature cleanly.
