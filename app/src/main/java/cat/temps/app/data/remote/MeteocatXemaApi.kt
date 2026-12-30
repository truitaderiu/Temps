package cat.temps.app.data.remote

import cat.temps.app.data.remote.dto.XemaReadingDto
import cat.temps.app.data.remote.dto.XemaStationDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class XemaStation(
    val code: String,
    val name: String,
    val municipality: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Int,
)

data class XemaObservation(
    val observationEpochSeconds: Long,
    val temperatureC: Double?,
    val humidityPercent: Int?,
    val precipitationMm: Double?,
    val windSpeedKmh: Double?,
    val windGustsKmh: Double?,
    val windDirectionDeg: Int?,
    val stationPressureQfeHpa: Double?,
)

data class XemaMatch(
    val station: XemaStation,
    val distanceKm: Double,
    val observation: XemaObservation,
)

enum class XemaMapDisplayMode {
    OFF,
    DOTS,
    TEMPERATURE,
    PRECIPITATION,
    WIND,
    HUMIDITY,
    SNOW,
}

data class XemaMapObservation(
    val observationEpochSeconds: Long,
    val temperatureC: Double?,
    val tempMax30mC: Double?,
    val tempMin30mC: Double?,
    val humidityPercent: Int?,
    val precipitationMm: Double?,
    val precipMax1MinMm: Double?,
    val windSpeedKmh: Double?,
    val windGustsKmh: Double?,
    val windDirectionDeg: Int?,
    val windMastMeters: Int?,
    val stationPressureQfeHpa: Double?,
    val seaLevelPressureQnhHpa: Double?,
    val solarIrradianceWm2: Double?,
    val snowDepthCm: Double?,
)

data class XemaMapStation(
    val station: XemaStation,
    val observation: XemaMapObservation,
)

data class XemaHistoryPoint(
    val epochSeconds: Long,
    val temperatureC: Double?,
    val humidityPercent: Int?,
    val precipitationMm: Double?,
    val windSpeedKmh: Double?,
    val windGustsKmh: Double?,
)

data class XemaStationHistory(
    val stationCode: String,
    val points: List<XemaHistoryPoint>,
    val tempMinC: Double?,
    val tempMaxC: Double?,
    val totalPrecipMm: Double,
    val maxGustKmh: Double?,
)

class MeteocatXemaApi(
    private val httpClient: HttpClient,
) {
    suspend fun fetchActiveStations(): List<XemaStation> {
        val dtos: List<XemaStationDto> = httpClient.get(STATIONS_URL) {
            parameter("\$where", "codi_estat_ema='2'")
            parameter("\$limit", 500)
        }.body()
        return XemaParser.parseActiveStations(dtos)
    }

    suspend fun fetchLatestObservation(
        stationCode: String,
        nowUtc: Instant = Instant.now(),
    ): XemaObservation? {
        val sanitizedCode = stationCode.filter { it.isLetterOrDigit() }
        if (sanitizedCode.isEmpty()) return null

        val primaryRows = queryStationReadings(
            stationCode = sanitizedCode,
            sinceUtc = nowUtc.minusSeconds(PRIMARY_WINDOW_HOURS * 3600L),
        )
        XemaParser.parseLatestObservation(primaryRows)?.let { return it }

        val fallbackRows = queryStationReadings(
            stationCode = sanitizedCode,
            sinceUtc = nowUtc.minusSeconds(FALLBACK_WINDOW_HOURS * 3600L),
        )
        return XemaParser.parseLatestObservation(fallbackRows)
    }

    private suspend fun queryStationReadings(
        stationCode: String,
        sinceUtc: Instant,
    ): List<XemaReadingDto> {
        val sinceFormatted = SOCRATA_UTC_FORMATTER.format(sinceUtc)
        // CRITICAL: NEVER filter `codi_estat='V'` — live semi-hourly readings omit `codi_estat`!
        val whereClause =
            "codi_estacio='$stationCode' AND codi_variable in($VARIABLE_CODES_IN_CLAUSE) " +
                "AND data_lectura >= '$sinceFormatted'"

        return httpClient.get(READINGS_URL) {
            parameter("\$where", whereClause)
            parameter("\$order", "data_lectura DESC")
            parameter("\$limit", 60)
        }.body()
    }

    suspend fun fetchAllLatestObservations(
        nowUtc: Instant = Instant.now(),
    ): List<XemaReadingDto> {
        val primary = queryAllStationsReadings(nowUtc.minusSeconds(2L * 3600L))
        if (primary.isNotEmpty()) return primary
        return queryAllStationsReadings(nowUtc.minusSeconds(4L * 3600L))
    }

    private suspend fun queryAllStationsReadings(sinceUtc: Instant): List<XemaReadingDto> {
        val sinceFormatted = SOCRATA_UTC_FORMATTER.format(sinceUtc)
        val whereClause = "codi_variable in($BULK_VARIABLE_CODES_IN_CLAUSE) AND data_lectura >= '$sinceFormatted'"
        return httpClient.get(READINGS_URL) {
            parameter("\$select", "codi_estacio,codi_variable,data_lectura,valor_lectura,codi_estat")
            parameter("\$where", whereClause)
            parameter("\$order", "data_lectura DESC")
            parameter("\$limit", 8000)
        }.body()
    }

    suspend fun fetchStationHistory24h(
        stationCode: String,
        nowUtc: Instant = Instant.now(),
    ): List<XemaReadingDto> {
        val sanitizedCode = stationCode.filter { it.isLetterOrDigit() }
        if (sanitizedCode.isEmpty()) return emptyList()
        val sinceFormatted = SOCRATA_UTC_FORMATTER.format(nowUtc.minusSeconds(24L * 3600L))
        val whereClause =
            "codi_estacio='$sanitizedCode' AND codi_variable in($HISTORY_VARIABLE_CODES_IN_CLAUSE) " +
                "AND data_lectura >= '$sinceFormatted'"
        return httpClient.get(READINGS_URL) {
            parameter("\$select", "codi_variable,data_lectura,valor_lectura,codi_estat")
            parameter("\$where", whereClause)
            parameter("\$order", "data_lectura ASC")
            parameter("\$limit", 600)
        }.body()
    }

    companion object {
        const val STATIONS_URL = "https://analisi.transparenciacatalunya.cat/resource/yqwd-vj5e.json"
        const val READINGS_URL = "https://analisi.transparenciacatalunya.cat/resource/nzvn-apee.json"
        const val ACTIVE_STATION_STATUS = "2"
        const val DEFAULT_MAX_DISTANCE_KM = 15.0
        const val MAX_XEMA_ELEVATION_DIFF_METERS = 300
        const val MAX_VALID_CATALONIA_ALTITUDE_METERS = 3200
        internal const val MAX_SCALED_10X_ALTITUDE_METERS = 32_000
        internal const val SCALED_10X_MULTIPLE_OF_TEN_RATIO = 0.8
        const val ELEVATION_PENALTY_KM_PER_100M = 4.0
        // XEMA publishes 30-min intervals with ~25–45 min Socrata ingestion delay; 90 min avoids false cutoffs
        const val FRESHNESS_MAX_AGE_SECONDS = 5400L
        private const val PRIMARY_WINDOW_HOURS = 3L
        private const val FALLBACK_WINDOW_HOURS = 6L

        private const val VARIABLE_CODES_IN_CLAUSE =
            "'30','31','32','33','34','35','46','47','48','49','50','51','53','56'"
        private const val BULK_VARIABLE_CODES_IN_CLAUSE =
            "'30','31','32','33','34','35','36','38','40','42','46','47','48','49','50','51','53','54','56','57','72'"
        private const val HISTORY_VARIABLE_CODES_IN_CLAUSE =
            "'30','32','33','35','46','48','50','53','56'"

        private val SOCRATA_UTC_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS").withZone(ZoneOffset.UTC)
    }
}

object XemaParser {
    private const val EARTH_RADIUS_KM = 6371.0088
    private const val MS_TO_KMH = 3.6
    private val VALID_STATUS_CODES = setOf("V", "T")
    private val NAMED_ALTITUDE_REGEX = Regex("""\((\d+)\.(\d{3})\s*m\)""")

    // Verified Meteocat XEMA semi-hourly (DAT) variable codes from dataset 4fb2-n3yi
    private const val VAR_TEMP = "32"
    private const val VAR_TEMP_MAX_30M = "40"
    private const val VAR_TEMP_MIN_30M = "42"
    private const val VAR_HUMIDITY = "33"
    private const val VAR_PRESSURE_QFE = "34"
    private const val VAR_PRECIP = "35"
    private const val VAR_PRECIP_MAX_1MIN = "72"
    private const val VAR_SOLAR_IRRADIANCE = "36"
    private const val VAR_SNOW_DEPTH = "38"

    // Wind mast priority: 10m -> 6m -> 2m (values in m/s -> multiply by 3.6 for km/h)
    private const val VAR_WIND_SPEED_10M = "30"
    private const val VAR_WIND_DIR_10M = "31"
    private const val VAR_WIND_GUST_10M = "50"
    private const val VAR_WIND_GUST_DIR_10M = "51"

    private const val VAR_WIND_SPEED_6M = "48"
    private const val VAR_WIND_DIR_6M = "49"
    private const val VAR_WIND_GUST_6M = "53"
    private const val VAR_WIND_GUST_DIR_6M = "54"

    private const val VAR_WIND_SPEED_2M = "46"
    private const val VAR_WIND_DIR_2M = "47"
    private const val VAR_WIND_GUST_2M = "56"
    private const val VAR_WIND_GUST_DIR_2M = "57"

    fun parseActiveStations(dtos: List<XemaStationDto>): List<XemaStation> {
        val candidates = dtos.mapNotNull { dto ->
            if (dto.codiEstatEma != null && dto.codiEstatEma != MeteocatXemaApi.ACTIVE_STATION_STATUS) {
                return@mapNotNull null
            }
            val code = dto.codiEstacio?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val name = dto.nomEstacio?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val lat = dto.latitud?.trim()?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = dto.longitud?.trim()?.toDoubleOrNull() ?: return@mapNotNull null
            val rawAltStr = dto.altitud?.trim().orEmpty()
            val rawAltDouble = rawAltStr.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
            val municipality = dto.nomMunicipi?.trim()?.takeIf { it.isNotEmpty() } ?: name

            CandidateStation(
                code = code,
                name = name,
                municipality = municipality,
                latitude = lat,
                longitude = lon,
                rawAltStr = rawAltStr,
                rawAltDouble = rawAltDouble,
            )
        }

        if (candidates.isEmpty()) return emptyList()

        val hasDecimalSeparator = candidates.any { '.' in it.rawAltStr || ',' in it.rawAltStr }
        val hasImpossible10xValue = candidates.any {
            it.rawAltDouble > MeteocatXemaApi.MAX_VALID_CATALONIA_ALTITUDE_METERS &&
                it.rawAltDouble <= MeteocatXemaApi.MAX_SCALED_10X_ALTITUDE_METERS
        }
        val positiveInRange = candidates.filter {
            it.rawAltDouble > 0.0 && it.rawAltDouble <= MeteocatXemaApi.MAX_SCALED_10X_ALTITUDE_METERS
        }
        val multipleOfTenRatio = if (positiveInRange.isEmpty()) {
            0.0
        } else {
            positiveInRange.count { it.rawAltDouble.roundToInt() % 10 == 0 }.toDouble() / positiveInRange.size
        }
        val isScaledByTen = !hasDecimalSeparator &&
            hasImpossible10xValue &&
            multipleOfTenRatio >= MeteocatXemaApi.SCALED_10X_MULTIPLE_OF_TEN_RATIO

        return candidates.map { candidate ->
            XemaStation(
                code = candidate.code,
                name = candidate.name,
                municipality = candidate.municipality,
                latitude = candidate.latitude,
                longitude = candidate.longitude,
                altitudeMeters = normalizeRawAltitude(
                    rawAlt = candidate.rawAltDouble,
                    stationName = candidate.name,
                    isScaledByTen = isScaledByTen,
                ),
            )
        }
    }

    /**
     * Self-heals cached [XemaStation] lists if they contain Socrata ×10 scaled altitudes or
     * stripped-decimal float32 overflows. Returns the normalized list and whether any row changed.
     */
    fun normalizeCachedStations(stations: List<XemaStation>): Pair<List<XemaStation>, Boolean> {
        if (stations.isEmpty()) return stations to false

        val hasImpossible10xValue = stations.any {
            it.altitudeMeters in (MeteocatXemaApi.MAX_VALID_CATALONIA_ALTITUDE_METERS + 1)..MeteocatXemaApi.MAX_SCALED_10X_ALTITUDE_METERS
        }
        val hasCorruptOverflow = stations.any {
            it.altitudeMeters > MeteocatXemaApi.MAX_SCALED_10X_ALTITUDE_METERS || it.altitudeMeters < 0
        }
        if (!hasImpossible10xValue && !hasCorruptOverflow) {
            return stations to false
        }

        val positiveInRange = stations.filter {
            it.altitudeMeters in 1..MeteocatXemaApi.MAX_SCALED_10X_ALTITUDE_METERS
        }
        val multipleOfTenRatio = if (positiveInRange.isEmpty()) {
            0.0
        } else {
            positiveInRange.count { it.altitudeMeters % 10 == 0 }.toDouble() / positiveInRange.size
        }
        val isScaledByTen = hasImpossible10xValue &&
            multipleOfTenRatio >= MeteocatXemaApi.SCALED_10X_MULTIPLE_OF_TEN_RATIO

        var changed = false
        val normalized = stations.map { station ->
            val fixedAlt = normalizeRawAltitude(
                rawAlt = station.altitudeMeters.toDouble(),
                stationName = station.name,
                isScaledByTen = isScaledByTen,
            )
            if (fixedAlt != station.altitudeMeters) {
                changed = true
                station.copy(altitudeMeters = fixedAlt)
            } else {
                station
            }
        }
        return normalized to changed
    }

    private fun normalizeRawAltitude(
        rawAlt: Double,
        stationName: String,
        isScaledByTen: Boolean,
    ): Int = when {
        rawAlt > MeteocatXemaApi.MAX_SCALED_10X_ALTITUDE_METERS -> {
            NAMED_ALTITUDE_REGEX.find(stationName)
                ?.let { "${it.groupValues[1]}${it.groupValues[2]}".toIntOrNull() }
                ?: 0
        }
        isScaledByTen || rawAlt > MeteocatXemaApi.MAX_VALID_CATALONIA_ALTITUDE_METERS -> {
            (rawAlt / 10.0).roundToInt().coerceAtLeast(0)
        }
        else -> rawAlt.roundToInt().coerceAtLeast(0)
    }

    private data class CandidateStation(
        val code: String,
        val name: String,
        val municipality: String,
        val latitude: Double,
        val longitude: Double,
        val rawAltStr: String,
        val rawAltDouble: Double,
    )

    /**
     * Computes 3D mountain-aware effective distance (km):
     * `effectiveKm = horizontalKm + (abs(stationAlt - locationAlt) / 100.0) * 4.0`
     *
     * So a valley station 9 km away at the same elevation beats a mountaintop station
     * 5 km away but +937 m higher (9.0 km vs 42.48 km).
     */
    fun effectiveMountainDistanceKm(
        horizontalKm: Double,
        stationAltitudeMeters: Int,
        locationElevationMeters: Int?,
    ): Double {
        if (locationElevationMeters == null) return horizontalKm
        val deltaAltitudeM = abs(stationAltitudeMeters - locationElevationMeters)
        return horizontalKm + (deltaAltitudeM / 100.0) * MeteocatXemaApi.ELEVATION_PENALTY_KM_PER_100M
    }

    /**
     * Finds the best active XEMA station within [maxDistanceKm] horizontally.
     *
     * When [locationElevationMeters] is provided:
     * 1. If one or more candidates within [maxDistanceKm] are altitude-compatible
     *    (`|Δalt| <= MAX_XEMA_ELEVATION_DIFF_METERS`), they are ranked by
     *    [effectiveMountainDistanceKm] so a valley station beats a closer mountaintop.
     * 2. If NO candidate is altitude-compatible (e.g. high mountain valleys where XEMA is
     *    informational only), fall back to the horizontally nearest candidate (tie-broken by
     *    smallest altitude difference) so the same valley's station is shown.
     *
     * The returned pair always holds the station and its true horizontal distance in kilometers.
     */
    fun findNearestStation(
        latitude: Double,
        longitude: Double,
        stations: List<XemaStation>,
        maxDistanceKm: Double = MeteocatXemaApi.DEFAULT_MAX_DISTANCE_KM,
        locationElevationMeters: Int? = null,
    ): Pair<XemaStation, Double>? {
        val candidates = stations.mapNotNull { station ->
            val horizontalDistance = haversineDistanceKm(
                lat1 = latitude,
                lon1 = longitude,
                lat2 = station.latitude,
                lon2 = station.longitude,
            )
            if (horizontalDistance <= maxDistanceKm) {
                station to horizontalDistance
            } else {
                null
            }
        }
        if (candidates.isEmpty()) return null
        if (locationElevationMeters == null) {
            return candidates.minByOrNull { it.second }
        }

        val compatible = candidates.filter { (station, _) ->
            abs(station.altitudeMeters - locationElevationMeters) <=
                MeteocatXemaApi.MAX_XEMA_ELEVATION_DIFF_METERS
        }
        if (compatible.isNotEmpty()) {
            return compatible.minWithOrNull(
                compareBy<Pair<XemaStation, Double>> { (station, horiz) ->
                    effectiveMountainDistanceKm(
                        horizontalKm = horiz,
                        stationAltitudeMeters = station.altitudeMeters,
                        locationElevationMeters = locationElevationMeters,
                    )
                }.thenBy { it.second },
            )
        }

        return candidates.minWithOrNull(
            compareBy<Pair<XemaStation, Double>> { it.second }
                .thenBy { (station, _) ->
                    abs(station.altitudeMeters - locationElevationMeters)
                },
        )
    }

    /**
     * Returns up to [limit] active XEMA stations within [maxDistanceKm], sorted by horizontal distance.
     */
    fun findNearbyStations(
        latitude: Double,
        longitude: Double,
        stations: List<XemaStation>,
        maxDistanceKm: Double = 25.0,
        limit: Int = 5,
    ): List<Pair<XemaStation, Double>> = stations
        .asSequence()
        .map { station ->
            station to haversineDistanceKm(latitude, longitude, station.latitude, station.longitude)
        }
        .filter { (_, distance) -> distance <= maxDistanceKm }
        .sortedBy { (_, distance) -> distance }
        .take(limit)
        .toList()

    fun haversineDistanceKm(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2.0).pow(2) +
            cos(rLat1) * cos(rLat2) * sin(dLon / 2.0).pow(2)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_KM * c
    }

    fun parseUtcTimestampEpochSeconds(raw: String?): Long? {
        val cleaned = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            if (cleaned.endsWith("Z")) {
                Instant.parse(cleaned).epochSecond
            } else {
                LocalDateTime.parse(cleaned).toInstant(ZoneOffset.UTC).epochSecond
            }
        }.getOrNull()
    }

    fun parseLatestObservation(readings: List<XemaReadingDto>): XemaObservation? {
        if (readings.isEmpty()) return null

        val parsedRows = readings.mapNotNull { row ->
            val status = row.codiEstat?.trim()?.takeIf { it.isNotEmpty() }
            if (status != null && status !in VALID_STATUS_CODES) {
                return@mapNotNull null
            }
            val epoch = parseUtcTimestampEpochSeconds(row.dataLectura) ?: return@mapNotNull null
            val variable = row.codiVariable?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val value = row.valorLectura?.trim()?.toDoubleOrNull() ?: return@mapNotNull null
            ParsedRow(epochSeconds = epoch, variable = variable, value = value)
        }

        if (parsedRows.isEmpty()) return null

        val latestEpoch = parsedRows.maxOf { it.epochSeconds }
        val latestByVar = buildMap<String, Double> {
            for (row in parsedRows) {
                if (row.epochSeconds == latestEpoch) {
                    putIfAbsent(row.variable, row.value)
                }
            }
        }

        val temp = latestByVar[VAR_TEMP]
        val humidity = latestByVar[VAR_HUMIDITY]?.roundToInt()?.coerceIn(0, 100)
        val precip = latestByVar[VAR_PRECIP]?.coerceAtLeast(0.0)
        val qfePressure = latestByVar[VAR_PRESSURE_QFE]

        val (windSpeedMs, windDirRaw, windGustMs) = resolveWindMast(latestByVar)
        val windSpeedKmh = windSpeedMs?.coerceAtLeast(0.0)?.times(MS_TO_KMH)
        val windGustsKmh = windGustMs?.coerceAtLeast(0.0)?.times(MS_TO_KMH)
        val windDirDeg = windDirRaw?.roundToInt()?.let { ((it % 360) + 360) % 360 }

        if (temp == null && humidity == null && windSpeedKmh == null && windGustsKmh == null && precip == null) {
            return null
        }

        return XemaObservation(
            observationEpochSeconds = latestEpoch,
            temperatureC = temp,
            humidityPercent = humidity,
            precipitationMm = precip,
            windSpeedKmh = windSpeedKmh,
            windGustsKmh = windGustsKmh,
            windDirectionDeg = windDirDeg,
            stationPressureQfeHpa = qfePressure,
        )
    }

    fun computeSeaLevelPressureQnh(
        qfeHpa: Double,
        altitudeMeters: Int,
        temperatureC: Double?,
    ): Double {
        if (altitudeMeters <= 0 || !qfeHpa.isFinite()) return (qfeHpa * 10.0).roundToInt() / 10.0
        val tempC = (temperatureC ?: 15.0).coerceIn(-45.0, 50.0)
        val alt = altitudeMeters.toDouble()
        val factor = 1.0 - (0.0065 * alt) / (tempC + 0.0065 * alt + 273.15)
        if (factor <= 0.1) return (qfeHpa * 10.0).roundToInt() / 10.0
        val qnh = qfeHpa * factor.pow(-5.257)
        return (qnh * 10.0).roundToInt() / 10.0
    }

    fun parseAllLatestObservations(
        readings: List<XemaReadingDto>,
        stations: List<XemaStation>,
    ): List<XemaMapStation> {
        if (readings.isEmpty() || stations.isEmpty()) return emptyList()
        val stationByCode = stations.associateBy { it.code }
        val grouped = HashMap<String, MutableList<ParsedRow>>()

        for (row in readings) {
            val code = row.codiEstacio?.trim()?.takeIf { it.isNotEmpty() && it in stationByCode } ?: continue
            val status = row.codiEstat?.trim()?.takeIf { it.isNotEmpty() }
            if (status != null && status !in VALID_STATUS_CODES) continue
            val epoch = parseUtcTimestampEpochSeconds(row.dataLectura) ?: continue
            val variable = row.codiVariable?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val value = row.valorLectura?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
            grouped.getOrPut(code) { mutableListOf() }.add(ParsedRow(epoch, variable, value))
        }

        val result = ArrayList<XemaMapStation>(grouped.size)
        for ((code, rows) in grouped) {
            val station = stationByCode[code] ?: continue
            val latestEpoch = rows.maxOf { it.epochSeconds }
            val latestByVar = HashMap<String, Double>(16)
            for (r in rows) {
                if (r.epochSeconds == latestEpoch && !latestByVar.containsKey(r.variable)) {
                    latestByVar[r.variable] = r.value
                }
            }

            val temp = latestByVar[VAR_TEMP]
            val qfe = latestByVar[VAR_PRESSURE_QFE]
            val qnh = qfe?.let { computeSeaLevelPressureQnh(it, station.altitudeMeters, temp) }
            val wind = resolveWindMastWithHeight(latestByVar)

            val obs = XemaMapObservation(
                observationEpochSeconds = latestEpoch,
                temperatureC = temp,
                tempMax30mC = latestByVar[VAR_TEMP_MAX_30M],
                tempMin30mC = latestByVar[VAR_TEMP_MIN_30M],
                humidityPercent = latestByVar[VAR_HUMIDITY]?.roundToInt()?.coerceIn(0, 100),
                precipitationMm = latestByVar[VAR_PRECIP]?.coerceAtLeast(0.0),
                precipMax1MinMm = latestByVar[VAR_PRECIP_MAX_1MIN]?.coerceAtLeast(0.0),
                windSpeedKmh = wind.speedMs?.coerceAtLeast(0.0)?.times(MS_TO_KMH),
                windGustsKmh = wind.gustMs?.coerceAtLeast(0.0)?.times(MS_TO_KMH),
                windDirectionDeg = wind.dirDeg?.roundToInt()?.let { ((it % 360) + 360) % 360 },
                windMastMeters = wind.mastMeters,
                stationPressureQfeHpa = qfe,
                seaLevelPressureQnhHpa = qnh,
                solarIrradianceWm2 = latestByVar[VAR_SOLAR_IRRADIANCE]?.coerceAtLeast(0.0),
                snowDepthCm = latestByVar[VAR_SNOW_DEPTH]?.coerceAtLeast(0.0),
            )
            if (obs.temperatureC != null || obs.humidityPercent != null || obs.precipitationMm != null ||
                obs.windSpeedKmh != null || obs.windGustsKmh != null || obs.snowDepthCm != null
            ) {
                result.add(XemaMapStation(station = station, observation = obs))
            }
        }
        return result.sortedBy { it.station.name.lowercase() }
    }

    fun parseStationHistory24h(
        stationCode: String,
        readings: List<XemaReadingDto>,
    ): XemaStationHistory {
        val byEpoch = sortedMapOf<Long, MutableMap<String, Double>>()
        for (row in readings) {
            val status = row.codiEstat?.trim()?.takeIf { it.isNotEmpty() }
            if (status != null && status !in VALID_STATUS_CODES) continue
            val epoch = parseUtcTimestampEpochSeconds(row.dataLectura) ?: continue
            val variable = row.codiVariable?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val value = row.valorLectura?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
            byEpoch.getOrPut(epoch) { HashMap() }.putIfAbsent(variable, value)
        }

        val points = ArrayList<XemaHistoryPoint>(byEpoch.size)
        var tempMin: Double? = null
        var tempMax: Double? = null
        var totalPrecip = 0.0
        var maxGust: Double? = null

        for ((epoch, vars) in byEpoch) {
            val temp = vars[VAR_TEMP]
            val hum = vars[VAR_HUMIDITY]?.roundToInt()?.coerceIn(0, 100)
            val precip = vars[VAR_PRECIP]?.coerceAtLeast(0.0)
            val wind = resolveWindMastWithHeight(vars)
            val speedKmh = wind.speedMs?.coerceAtLeast(0.0)?.times(MS_TO_KMH)
            val gustKmh = wind.gustMs?.coerceAtLeast(0.0)?.times(MS_TO_KMH)

            if (temp != null) {
                if (tempMin == null || temp < tempMin) tempMin = temp
                if (tempMax == null || temp > tempMax) tempMax = temp
            }
            if (precip != null) totalPrecip += precip
            if (gustKmh != null && (maxGust == null || gustKmh > maxGust)) maxGust = gustKmh

            points.add(
                XemaHistoryPoint(
                    epochSeconds = epoch,
                    temperatureC = temp,
                    humidityPercent = hum,
                    precipitationMm = precip,
                    windSpeedKmh = speedKmh,
                    windGustsKmh = gustKmh,
                )
            )
        }

        return XemaStationHistory(
            stationCode = stationCode,
            points = points,
            tempMinC = tempMin,
            tempMaxC = tempMax,
            totalPrecipMm = (totalPrecip * 10.0).roundToInt() / 10.0,
            maxGustKmh = maxGust,
        )
    }

    private fun resolveWindMastWithHeight(vars: Map<String, Double>): ResolvedWind {
        if (vars.containsKey(VAR_WIND_SPEED_10M) || vars.containsKey(VAR_WIND_GUST_10M)) {
            return ResolvedWind(
                speedMs = vars[VAR_WIND_SPEED_10M],
                dirDeg = vars[VAR_WIND_DIR_10M] ?: vars[VAR_WIND_GUST_DIR_10M],
                gustMs = vars[VAR_WIND_GUST_10M],
                mastMeters = 10,
            )
        }
        if (vars.containsKey(VAR_WIND_SPEED_6M) || vars.containsKey(VAR_WIND_GUST_6M)) {
            return ResolvedWind(
                speedMs = vars[VAR_WIND_SPEED_6M],
                dirDeg = vars[VAR_WIND_DIR_6M] ?: vars[VAR_WIND_GUST_DIR_6M],
                gustMs = vars[VAR_WIND_GUST_6M],
                mastMeters = 6,
            )
        }
        if (vars.containsKey(VAR_WIND_SPEED_2M) || vars.containsKey(VAR_WIND_GUST_2M)) {
            return ResolvedWind(
                speedMs = vars[VAR_WIND_SPEED_2M],
                dirDeg = vars[VAR_WIND_DIR_2M] ?: vars[VAR_WIND_GUST_DIR_2M],
                gustMs = vars[VAR_WIND_GUST_2M],
                mastMeters = 2,
            )
        }
        return ResolvedWind(null, null, null, null)
    }

    private data class ResolvedWind(
        val speedMs: Double?,
        val dirDeg: Double?,
        val gustMs: Double?,
        val mastMeters: Int?,
    )

    private fun resolveWindMast(vars: Map<String, Double>): Triple<Double?, Double?, Double?> {
        // Priority 1: 10 m mast (30 / 31 / 50)
        if (vars.containsKey(VAR_WIND_SPEED_10M) || vars.containsKey(VAR_WIND_GUST_10M)) {
            return Triple(
                vars[VAR_WIND_SPEED_10M],
                vars[VAR_WIND_DIR_10M] ?: vars[VAR_WIND_GUST_DIR_10M],
                vars[VAR_WIND_GUST_10M],
            )
        }
        // Priority 2: 6 m mast (48 / 49 / 53)
        if (vars.containsKey(VAR_WIND_SPEED_6M) || vars.containsKey(VAR_WIND_GUST_6M)) {
            return Triple(
                vars[VAR_WIND_SPEED_6M],
                vars[VAR_WIND_DIR_6M],
                vars[VAR_WIND_GUST_6M],
            )
        }
        // Priority 3: 2 m mast (46 / 47 / 56)
        if (vars.containsKey(VAR_WIND_SPEED_2M) || vars.containsKey(VAR_WIND_GUST_2M)) {
            return Triple(
                vars[VAR_WIND_SPEED_2M],
                vars[VAR_WIND_DIR_2M],
                vars[VAR_WIND_GUST_2M],
            )
        }
        return Triple(null, null, null)
    }

    private data class ParsedRow(
        val epochSeconds: Long,
        val variable: String,
        val value: Double,
    )
}
