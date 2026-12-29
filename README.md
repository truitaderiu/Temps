# Temps

Aplicació meteorològica nativa per a Android en català, dissenyada amb Jetpack Compose i enfocada a oferir previsions precises i detallades per a Catalunya i arreu.

## Què inclou

- **Fusió multimodel:** combina **AROME HD** (1,5 km per a les primeres 48 h), **ECMWF IFS** i **ICON-EU** via Open-Meteo, amb indicadors de confiança i dispersió entre models.
- **Telemetria en directe XEMA (Meteocat):** detecció automàtica de l'estació meteorològica més propera a Catalunya, amb comparativa entre observació real i model, i opció de correcció local.
- **Radar de precipitació:** mapa interactiu amb dades de **RainViewer** (passat i *nowcast*) i selector d'ubicació sobre el mapa.
- **Interfície dinàmica:** fons de cel generats amb *shaders* segons l'hora solar i l'estat del temps, fase lunar realista amb textura LRO i targetes interactives amb gràfics detallats (temperatura, sensació, precipitació, vent, índex UV, humitat, pressió, visibilitat, qualitat de l'aire, sol, lluna i mitjanes climàtiques).
- **Widgets de pantalla d'inici:** widgets configurables fets amb Jetpack Glance (4×2 i compacte).
- **Actualitzacions des de l'app (OTA):** des del menú `··· → Cerca actualitzacions` comprova si hi ha una nova versió a GitHub Releases, descarrega l'APK signat i llança l'instal·lador d'Android sense necessitat d'USB.
- **100% en català** i sense anuncis.

## Tecnologies

- **Kotlin** · **Jetpack Compose** · **Material 3** · **Jetpack Glance**
- **Ktor** · **Room** · **DataStore** · **WorkManager**
- **Fonts de dades:** Open-Meteo (AROME HD, ECMWF IFS, ICON-EU, qualitat de l'aire i normals climàtiques), Meteocat XEMA i RainViewer.
- **Requisits:** Android 14+ (`minSdk 34`), JDK 17.

## Compilació

```bash
./gradlew assembleDebug
```

## Publicació de noves versions d'Android

Les noves versions es compilen i es publiquen automàticament a GitHub Releases amb el workflow `.github/workflows/release-android.yml` en fer *push* d'un tag `v*` (requereix el secret `TEMPS_KEYSTORE_BASE64` configurat al repositori):

```bash
git tag v1.2.0 && git push origin v1.2.0
```
