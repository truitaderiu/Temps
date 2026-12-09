package cat.temps.app.data.fusion

import cat.temps.app.data.astronomy.MoonAstronomyEngine
import cat.temps.app.data.astronomy.SolarAstronomyEngine
import cat.temps.app.data.remote.MeteocatXemaApi
import cat.temps.app.data.remote.XemaMatch
import cat.temps.app.data.remote.dto.OpenMeteoAirQualityResponse
import cat.temps.app.data.remote.dto.OpenMeteoDailyDto
import cat.temps.app.data.remote.dto.OpenMeteoForecastResponse
import cat.temps.app.data.remote.dto.OpenMeteoHourlyDto
import cat.temps.app.domain.model.AirQualityData
import cat.temps.app.domain.model.ClimateAverages
import cat.temps.app.domain.model.CurrentWeather
import cat.temps.app.domain.model.DailyForecast
import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.HourlyAqiPoint
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.HourlyModelBreakdown
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.model.WeatherModelSource
import cat.temps.app.domain.model.XemaOverrideBlockedReason
import cat.temps.app.domain.model.XemaTelemetry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure Kotlin, deterministic hybrid meteorological fusion engine for Temps V2.
 *
 * Implements:
 * 1. Full calendar day retention (`00:00–23:59`) for today (`Avui`) with `isPastHour`,
 *    `isCurrentHour`, `"Ara"` labeling, plus `yesterdayHourly` & `precipLast24hMm` when `past_days=1`.
 * 2. Temporal splicing: AROME HD (1.5 km, earlier today + hours 0..47 from now) ->
 *    ECMWF IFS (0.25 deg, hours 48+), with automatic per-field / per-hour fallback to
 *    ICON-EU -> ECMWF -> best_match.
 * 3. Multi-model uncertainty & dispersion (temp min/max/stdDev, precip min/max) and
 *    ForecastConfidence classification (HIGH / MEDIUM / LOW).
 * 4. Altitude-aware 3D Meteocat XEMA ground-truth telemetry & conditional current-weather override
 *    (<= 15 km, abs(deltaAltitude) <= 300 m, <= 60 min old, preserving Open-Meteo MSL pressure).
 * 5. Automatic Jean Meeus Lunar (`moonData`) and Solar Civil Twilight (`solarTwilight`) synthesis.
 */
class WeatherFusionEngine {

    fun fuse(
        city: SavedCity,
        forecast: OpenMeteoForecastResponse,
        airQuality: OpenMeteoAirQualityResponse?,
        xemaMatch: XemaMatch?,
        xemaOverrideEnabled: Boolean,
        nowEpochSeconds: Long = Instant.now().epochSecond,
        climateAverages: ClimateAverages? = null,
        locationElevationOverrideMeters: Int? = null,
    ): WeatherBundle {
        val zoneId = resolveZoneId(forecast.timezone, city.timezone)
        val resolvedCity = if (!forecast.timezone.isNullOrBlank() && city.timezone != forecast.timezone) {
            city.copy(timezone = forecast.timezone)
        } else {
            city
        }

        val locationElevationMeters = locationElevationOverrideMeters ?: forecast.elevation?.roundToInt()

        val hourlyDto = forecast.hourly ?: OpenMeteoHourlyDto()
        val dailyDto = forecast.daily ?: OpenMeteoDailyDto()

        val todayDate = Instant.ofEpochSecond(nowEpochSeconds).atZone(zoneId).toLocalDate()
        val yesterdayDate = todayDate.minusDays(1)
        val todayStartEpoch = todayDate.atStartOfDay(zoneId).toEpochSecond()
        val yesterdayStartEpoch = yesterdayDate.atStartOfDay(zoneId).toEpochSecond()

        val currentHourIndex = findCurrentHourIndex(hourlyDto.time, nowEpochSeconds)
        val currentHourEpoch = hourlyDto.time.getOrNull(currentHourIndex) ?: nowEpochSeconds

        val (hourlyForecasts, yesterdayHourly, allHourlyInWindow) = buildHourlyForecasts(
            dto = hourlyDto,
            currentHourIndex = currentHourIndex,
            todayStartEpoch = todayStartEpoch,
            yesterdayStartEpoch = yesterdayStartEpoch,
            zoneId = zoneId,
        )

        val precipLast24hMm = computePrecipLast24hMm(
            allHourly = allHourlyInWindow,
            currentHourEpoch = currentHourEpoch,
        )

        val hourlyByDate: Map<LocalDate, List<HourlyForecast>> = hourlyForecasts.groupBy { point ->
            Instant.ofEpochSecond(point.epochSeconds).atZone(zoneId).toLocalDate()
        }

        val (dailyForecasts, yesterdayDailyMinMax) = buildDailyForecasts(
            dto = dailyDto,
            hourlyByDate = hourlyByDate,
            todayDate = todayDate,
            yesterdayDate = yesterdayDate,
            zoneId = zoneId,
        )

        val yesterdayTempMax = yesterdayDailyMinMax?.second
            ?: yesterdayHourly.maxOfOrNull { it.temperature }
        val yesterdayTempMin = yesterdayDailyMinMax?.first
            ?: yesterdayHourly.minOfOrNull { it.temperature }

        val pressureTrend = computePressureTrend(
            dto = hourlyDto,
            currentHourIndex = currentHourIndex,
        )

        val moonData = MoonAstronomyEngine.computeMoonData(
            latitude = resolvedCity.latitude,
            longitude = resolvedCity.longitude,
            nowEpochSeconds = nowEpochSeconds,
            zoneId = zoneId,
        )
        val solarTwilight = SolarAstronomyEngine.computeTwilight(
            latitude = resolvedCity.latitude,
            longitude = resolvedCity.longitude,
            date = todayDate,
            zoneId = zoneId,
        )

        val todayDaily = dailyForecasts.firstOrNull { it.dateIso == todayDate.toString() }
            ?: dailyForecasts.firstOrNull()
        val currentHourForecast = hourlyForecasts.firstOrNull { it.isCurrentHour }
            ?: hourlyForecasts.firstOrNull()

        val baseCurrent = buildBaseCurrentWeather(
            forecast = forecast,
            currentHourForecast = currentHourForecast,
            pressureTrend = pressureTrend,
            todayDaily = todayDaily,
            fallbackSunriseEpoch = solarTwilight.sunriseEpochSeconds,
            fallbackSunsetEpoch = solarTwilight.sunsetEpochSeconds,
        )

        val (finalCurrent, xemaTelemetry) = applyXemaFusion(
            baseCurrent = baseCurrent,
            xemaMatch = xemaMatch,
            xemaOverrideEnabled = xemaOverrideEnabled,
            nowEpochSeconds = nowEpochSeconds,
            locationElevationMeters = locationElevationMeters,
        )

        // When live XEMA observation is active, anchor the "Ara" hourly slot to ground-truth
        // while keeping raw NWP modelBreakdown curves untouched for Meteorologist Mode.
        val syncedHourlyForecasts = if (finalCurrent.isXemaOverride) {
            hourlyForecasts.map { h ->
                if (h.isCurrentHour) {
                    h.copy(
                        temperature = finalCurrent.temperature,
                        humidityPercent = finalCurrent.humidityPercent,
                        dewPoint = finalCurrent.dewPoint,
                        windSpeedKmh = finalCurrent.windSpeedKmh,
                        windGustsKmh = finalCurrent.windGustsKmh,
                        windDirectionDegrees = finalCurrent.windDirectionDegrees,
                    )
                } else {
                    h
                }
            }
        } else {
            hourlyForecasts
        }

        val clampedDailyForecasts = clampTodayDailyToCurrent(
            daily = dailyForecasts,
            currentTemperature = finalCurrent.temperature,
            todayDateIso = todayDate.toString(),
        )

        val reconciledClimateAverages = climateAverages?.let { averages ->
            val todayHigh = clampedDailyForecasts.firstOrNull { it.dateIso == todayDate.toString() }?.tempMax
                ?: clampedDailyForecasts.firstOrNull()?.tempMax
                ?: finalCurrent.temperature
            averages.copy(
                todayTempDeltaFromNormal = roundToOneDecimal(todayHigh - averages.todayNormalHigh),
            )
        }

        val airQualityData = airQuality?.let {
            buildAirQualityData(
                dto = it,
                todayStartEpoch = todayStartEpoch,
                currentHourEpoch = currentHourEpoch,
                zoneId = zoneId,
            )
        }

        val upcomingFromNow = sliceFromCurrentHour(hourlyForecasts)
        val overallConfidence = computeOverallConfidence(upcomingFromNow)
        val hasArome = upcomingFromNow.take(SHORT_RANGE_HOURS)
            .any { it.modelBreakdown.primarySource == WeatherModelSource.AROME_HD }
        val hasIcon = upcomingFromNow.take(SHORT_RANGE_HOURS)
            .any { it.modelBreakdown.primarySource == WeatherModelSource.ICON_EU }

        val activeModelSummary = buildActiveModelSummary(
            isXemaActive = xemaTelemetry?.isActiveOverride == true,
            hasArome = hasArome,
            hasIcon = hasIcon,
        )

        return WeatherBundle(
            city = resolvedCity,
            fetchedAtEpochSeconds = nowEpochSeconds,
            current = finalCurrent,
            hourly = syncedHourlyForecasts,
            daily = clampedDailyForecasts,
            airQuality = airQualityData,
            xemaTelemetry = xemaTelemetry,
            confidence = overallConfidence,
            activeModelSummary = activeModelSummary,
            locationElevationMeters = locationElevationMeters,
            yesterdayTempMax = yesterdayTempMax,
            yesterdayTempMin = yesterdayTempMin,
            yesterdayHourly = yesterdayHourly,
            moonData = moonData,
            solarTwilight = solarTwilight,
            climateAverages = reconciledClimateAverages,
            precipLast24hMm = precipLast24hMm,
        )
    }

    /**
     * Reconciles a cached [WeatherBundle] instantaneously when the user toggles the
     * `Sensors XEMA (Catalunya)` setting without waiting for a network round-trip.
     * Enforces the 300 m altitude safety guard even when toggled back on.
     */
    fun reconcileXemaSetting(
        bundle: WeatherBundle,
        xemaOverrideEnabled: Boolean,
    ): WeatherBundle {
        val telemetry = bundle.xemaTelemetry
        if (telemetry == null) {
            val clamped = clampTodayDailyToCurrent(bundle.daily, bundle.current.temperature)
            return if (clamped === bundle.daily) bundle else bundle.copy(daily = clamped)
        }
        val ageSeconds = bundle.fetchedAtEpochSeconds - telemetry.observationEpochSeconds
        val isFresh = ageSeconds in -MAX_CLOCK_SKEW_SECONDS..MeteocatXemaApi.FRESHNESS_MAX_AGE_SECONDS
        val effectiveLocationElevation = telemetry.locationElevationMeters ?: bundle.locationElevationMeters
        val elevationDiff = telemetry.elevationDifferenceMeters
            ?: effectiveLocationElevation?.let { telemetry.altitudeMeters - it }
        val isAltitudeCompatible = elevationDiff == null ||
            abs(elevationDiff) <= MeteocatXemaApi.MAX_XEMA_ELEVATION_DIFF_METERS

        val desiredActive = xemaOverrideEnabled && isFresh && isAltitudeCompatible
        val desiredBlockedReason = resolveBlockedReason(
            xemaOverrideEnabled = xemaOverrideEnabled,
            isAltitudeCompatible = isAltitudeCompatible,
            isFresh = isFresh,
        )

        if (telemetry.isActiveOverride == desiredActive &&
            bundle.current.isXemaOverride == desiredActive &&
            telemetry.overrideBlockedReason == desiredBlockedReason
        ) {
            val clamped = clampTodayDailyToCurrent(bundle.daily, bundle.current.temperature)
            return if (clamped === bundle.daily) bundle else bundle.copy(daily = clamped)
        }

        val upcomingFromNow = sliceFromCurrentHour(bundle.hourly)
        val hasArome = upcomingFromNow.take(SHORT_RANGE_HOURS)
            .any { it.modelBreakdown.primarySource == WeatherModelSource.AROME_HD }
        val hasIcon = upcomingFromNow.take(SHORT_RANGE_HOURS)
            .any { it.modelBreakdown.primarySource == WeatherModelSource.ICON_EU }

        val currentHour = bundle.hourly.firstOrNull { it.isCurrentHour } ?: bundle.hourly.firstOrNull()

        val updatedCurrent = if (desiredActive) {
            val newTemp = telemetry.xemaTemp ?: bundle.current.temperature
            val newHumidity = telemetry.xemaHumidity ?: bundle.current.humidityPercent
            val newDewPoint = if (telemetry.xemaTemp != null && telemetry.xemaHumidity != null) {
                computeDewPointCelsius(newTemp, newHumidity)
            } else {
                bundle.current.dewPoint
            }
            bundle.current.copy(
                temperature = newTemp,
                humidityPercent = newHumidity,
                dewPoint = newDewPoint,
                windSpeedKmh = telemetry.xemaWindSpeedKmh ?: bundle.current.windSpeedKmh,
                windGustsKmh = telemetry.xemaWindGustsKmh ?: bundle.current.windGustsKmh,
                windDirectionDegrees = telemetry.xemaWindDirectionDeg ?: bundle.current.windDirectionDegrees,
                isXemaOverride = true,
            )
        } else {
            val modelTemp = telemetry.modelComparisonTemp ?: bundle.current.temperature
            val modelHumidity = telemetry.modelComparisonHumidity ?: bundle.current.humidityPercent
            val modelDewPoint = currentHour?.dewPoint
                ?: computeDewPointCelsius(modelTemp, modelHumidity)
            bundle.current.copy(
                temperature = modelTemp,
                humidityPercent = modelHumidity,
                dewPoint = modelDewPoint,
                windSpeedKmh = currentHour?.windSpeedKmh ?: bundle.current.windSpeedKmh,
                windGustsKmh = telemetry.modelComparisonGustsKmh ?: bundle.current.windGustsKmh,
                windDirectionDegrees = currentHour?.windDirectionDegrees
                    ?: bundle.current.windDirectionDegrees,
                isXemaOverride = false,
            )
        }

        val updatedHourly = bundle.hourly.map { h ->
            if (h.isCurrentHour) {
                h.copy(
                    temperature = updatedCurrent.temperature,
                    humidityPercent = updatedCurrent.humidityPercent,
                    dewPoint = updatedCurrent.dewPoint,
                    windSpeedKmh = updatedCurrent.windSpeedKmh,
                    windGustsKmh = updatedCurrent.windGustsKmh,
                    windDirectionDegrees = updatedCurrent.windDirectionDegrees,
                )
            } else {
                h
            }
        }

        val updatedDaily = clampTodayDailyToCurrent(
            daily = bundle.daily,
            currentTemperature = updatedCurrent.temperature,
        )

        return bundle.copy(
            current = updatedCurrent,
            hourly = updatedHourly,
            daily = updatedDaily,
            xemaTelemetry = telemetry.copy(
                isActiveOverride = desiredActive,
                locationElevationMeters = effectiveLocationElevation,
                elevationDifferenceMeters = elevationDiff,
                overrideBlockedReason = desiredBlockedReason,
            ),
            activeModelSummary = buildActiveModelSummary(
                isXemaActive = desiredActive,
                hasArome = hasArome,
                hasIcon = hasIcon,
            ),
        )
    }

    private fun clampTodayDailyToCurrent(
        daily: List<DailyForecast>,
        currentTemperature: Double,
        todayDateIso: String? = null,
    ): List<DailyForecast> {
        if (daily.isEmpty()) return daily
        val todayIdx = todayDateIso?.let { iso ->
            daily.indexOfFirst { it.dateIso == iso }
        }?.takeIf { it >= 0 } ?: 0

        val today = daily[todayIdx]
        val clampedMax = maxOf(today.tempMax, currentTemperature)
        val clampedMin = minOf(today.tempMin, currentTemperature)
        if (clampedMax == today.tempMax && clampedMin == today.tempMin) {
            return daily
        }

        return daily.toMutableList().apply {
            this[todayIdx] = today.copy(
                tempMax = clampedMax,
                tempMin = clampedMin,
            )
        }
    }

    private fun buildHourlyForecasts(
        dto: OpenMeteoHourlyDto,
        currentHourIndex: Int,
        todayStartEpoch: Long,
        yesterdayStartEpoch: Long,
        zoneId: ZoneId,
    ): Triple<List<HourlyForecast>, List<HourlyForecast>, List<HourlyForecast>> {
        if (dto.time.isEmpty()) return Triple(emptyList(), emptyList(), emptyList())

        val safeCurrentIndex = currentHourIndex.coerceIn(0, dto.time.lastIndex)
        val firstRelevantIndex = dto.time.indexOfFirst { it >= yesterdayStartEpoch }
            .takeIf { it >= 0 }
            ?: 0

        val allBuilt = buildList(dto.time.size - firstRelevantIndex) {
            for (idx in firstRelevantIndex until dto.time.size) {
                add(
                    buildSingleHourlyForecast(
                        dto = dto,
                        idx = idx,
                        currentHourIndex = safeCurrentIndex,
                        zoneId = zoneId,
                    ),
                )
            }
        }

        val yesterdayHours = allBuilt.filter {
            it.epochSeconds in yesterdayStartEpoch until todayStartEpoch
        }
        val todayAndFutureHours = allBuilt.filter { it.epochSeconds >= todayStartEpoch }

        // Fallback if synthetic test fixture timestamps don't align with local calendar day
        val resolvedHourly = if (todayAndFutureHours.isNotEmpty()) {
            todayAndFutureHours
        } else {
            allBuilt.drop((safeCurrentIndex - firstRelevantIndex).coerceAtLeast(0))
        }

        return Triple(resolvedHourly, yesterdayHours, allBuilt)
    }

    private fun buildSingleHourlyForecast(
        dto: OpenMeteoHourlyDto,
        idx: Int,
        currentHourIndex: Int,
        zoneId: ZoneId,
    ): HourlyForecast {
        val epoch = dto.time[idx]
        val hoursFromNow = idx - currentHourIndex
        val isShortRange = hoursFromNow < SHORT_RANGE_HOURS
        val isCurrentHour = idx == currentHourIndex
        val isPastHour = idx < currentHourIndex

        // Raw per-model values
        val aromeTemp = dto.temperature2mAromeHd.at(idx)
        val iconTemp = dto.temperature2mIconEu.at(idx)
        val ecmwfTemp = dto.temperature2mEcmwf.at(idx)
        val bestTemp = dto.temperature2mBestMatch.at(idx)

        val aromePrecip = dto.precipitationAromeHd.at(idx)
        val iconPrecip = dto.precipitationIconEu.at(idx)
        val ecmwfPrecip = dto.precipitationEcmwf.at(idx)
        val bestPrecip = dto.precipitationBestMatch.at(idx)

        // Temporal splicing:
        // - Earlier today & hours 0..47 from now: AROME HD (1.5 km) -> ICON-EU (7 km) -> ECMWF IFS -> best_match
        // - Hours 48+ from now:                   ECMWF IFS (0.25 deg) -> best_match -> ICON-EU
        val primarySource: WeatherModelSource
        val temperature: Double
        val apparentTemperature: Double
        val humidityPercent: Int
        val dewPoint: Double
        val precipMm: Double
        val windSpeedKmh: Double
        val windGustsKmh: Double
        val windDirectionDeg: Int
        val weatherCode: Int
        val pressureHpa: Double
        val cloudCoverPercent: Int
        val precipProbability: Int

        if (isShortRange) {
            primarySource = when {
                aromeTemp != null -> WeatherModelSource.AROME_HD
                iconTemp != null -> WeatherModelSource.ICON_EU
                else -> WeatherModelSource.ECMWF_IFS
            }
            temperature = firstNonNull(aromeTemp, iconTemp, ecmwfTemp, bestTemp) ?: 0.0
            apparentTemperature = firstNonNull(
                dto.apparentTemperatureAromeHd.at(idx),
                dto.apparentTemperatureIconEu.at(idx),
                dto.apparentTemperatureEcmwf.at(idx),
                dto.apparentTemperatureBestMatch.at(idx),
            ) ?: temperature
            humidityPercent = (firstNonNull(
                dto.relativeHumidity2mAromeHd.at(idx),
                dto.relativeHumidity2mIconEu.at(idx),
                dto.relativeHumidity2mEcmwf.at(idx),
                dto.relativeHumidity2mBestMatch.at(idx),
            ) ?: 50).coerceIn(0, 100)
            dewPoint = firstNonNull(
                dto.dewPoint2mAromeHd.at(idx),
                dto.dewPoint2mIconEu.at(idx),
                dto.dewPoint2mEcmwf.at(idx),
                dto.dewPoint2mBestMatch.at(idx),
            ) ?: computeDewPointCelsius(temperature, humidityPercent)
            precipMm = (firstNonNull(aromePrecip, iconPrecip, ecmwfPrecip, bestPrecip) ?: 0.0)
                .coerceAtLeast(0.0)
            windSpeedKmh = (firstNonNull(
                dto.windSpeed10mAromeHd.at(idx),
                dto.windSpeed10mIconEu.at(idx),
                dto.windSpeed10mEcmwf.at(idx),
                dto.windSpeed10mBestMatch.at(idx),
            ) ?: 0.0).coerceAtLeast(0.0)
            windGustsKmh = (firstNonNull(
                dto.windGusts10mAromeHd.at(idx),
                dto.windGusts10mIconEu.at(idx),
                dto.windGusts10mEcmwf.at(idx),
                dto.windGusts10mBestMatch.at(idx),
            ) ?: windSpeedKmh).coerceAtLeast(windSpeedKmh)
            windDirectionDeg = normalizeDegrees(
                firstNonNull(
                    dto.windDirection10mAromeHd.at(idx),
                    dto.windDirection10mIconEu.at(idx),
                    dto.windDirection10mEcmwf.at(idx),
                    dto.windDirection10mBestMatch.at(idx),
                ) ?: 0,
            )
            // AROME omits weather_code, pressure_msl, cloud_cover, precip_probability;
            // fallback cleanly to ICON-EU -> ECMWF -> best_match.
            weatherCode = firstNonNull(
                dto.weatherCodeAromeHd.at(idx),
                dto.weatherCodeIconEu.at(idx),
                dto.weatherCodeEcmwf.at(idx),
                dto.weatherCodeBestMatch.at(idx),
            ) ?: 0
            pressureHpa = firstNonNull(
                dto.pressureMslAromeHd.at(idx),
                dto.pressureMslIconEu.at(idx),
                dto.pressureMslEcmwf.at(idx),
                dto.pressureMslBestMatch.at(idx),
            ) ?: DEFAULT_PRESSURE_HPA
            cloudCoverPercent = (firstNonNull(
                dto.cloudCoverAromeHd.at(idx),
                dto.cloudCoverIconEu.at(idx),
                dto.cloudCoverEcmwf.at(idx),
                dto.cloudCoverBestMatch.at(idx),
            ) ?: 0).coerceIn(0, 100)
            precipProbability = (firstNonNull(
                dto.precipitationProbabilityAromeHd.at(idx),
                dto.precipitationProbabilityIconEu.at(idx),
                dto.precipitationProbabilityEcmwf.at(idx),
                dto.precipitationProbabilityBestMatch.at(idx),
            ) ?: 0).coerceIn(0, 100)
        } else {
            primarySource = WeatherModelSource.ECMWF_IFS
            temperature = firstNonNull(ecmwfTemp, bestTemp, iconTemp) ?: 0.0
            apparentTemperature = firstNonNull(
                dto.apparentTemperatureEcmwf.at(idx),
                dto.apparentTemperatureBestMatch.at(idx),
                dto.apparentTemperatureIconEu.at(idx),
            ) ?: temperature
            humidityPercent = (firstNonNull(
                dto.relativeHumidity2mEcmwf.at(idx),
                dto.relativeHumidity2mBestMatch.at(idx),
                dto.relativeHumidity2mIconEu.at(idx),
            ) ?: 50).coerceIn(0, 100)
            dewPoint = firstNonNull(
                dto.dewPoint2mEcmwf.at(idx),
                dto.dewPoint2mBestMatch.at(idx),
                dto.dewPoint2mIconEu.at(idx),
            ) ?: computeDewPointCelsius(temperature, humidityPercent)
            precipMm = (firstNonNull(ecmwfPrecip, bestPrecip, iconPrecip) ?: 0.0)
                .coerceAtLeast(0.0)
            windSpeedKmh = (firstNonNull(
                dto.windSpeed10mEcmwf.at(idx),
                dto.windSpeed10mBestMatch.at(idx),
                dto.windSpeed10mIconEu.at(idx),
            ) ?: 0.0).coerceAtLeast(0.0)
            windGustsKmh = (firstNonNull(
                dto.windGusts10mEcmwf.at(idx),
                dto.windGusts10mBestMatch.at(idx),
                dto.windGusts10mIconEu.at(idx),
            ) ?: windSpeedKmh).coerceAtLeast(windSpeedKmh)
            windDirectionDeg = normalizeDegrees(
                firstNonNull(
                    dto.windDirection10mEcmwf.at(idx),
                    dto.windDirection10mBestMatch.at(idx),
                    dto.windDirection10mIconEu.at(idx),
                ) ?: 0,
            )
            weatherCode = firstNonNull(
                dto.weatherCodeEcmwf.at(idx),
                dto.weatherCodeBestMatch.at(idx),
                dto.weatherCodeIconEu.at(idx),
            ) ?: 0
            pressureHpa = firstNonNull(
                dto.pressureMslEcmwf.at(idx),
                dto.pressureMslBestMatch.at(idx),
                dto.pressureMslIconEu.at(idx),
            ) ?: DEFAULT_PRESSURE_HPA
            cloudCoverPercent = (firstNonNull(
                dto.cloudCoverEcmwf.at(idx),
                dto.cloudCoverBestMatch.at(idx),
                dto.cloudCoverIconEu.at(idx),
            ) ?: 0).coerceIn(0, 100)
            precipProbability = (firstNonNull(
                dto.precipitationProbabilityEcmwf.at(idx),
                dto.precipitationProbabilityBestMatch.at(idx),
                dto.precipitationProbabilityIconEu.at(idx),
            ) ?: 0).coerceIn(0, 100)
        }

        // UV index and visibility are ONLY emitted by best_match globally.
        val uvIndex = (dto.uvIndexBestMatch.at(idx) ?: 0.0).coerceAtLeast(0.0)
        val visibilityMeters = (dto.visibilityBestMatch.at(idx) ?: DEFAULT_VISIBILITY_METERS)
            .coerceAtLeast(0.0)
        val isDay = (firstNonNull(
            dto.isDayBestMatch.at(idx),
            dto.isDayEcmwf.at(idx),
            dto.isDayIconEu.at(idx),
            dto.isDayAromeHd.at(idx),
        ) ?: 1) == 1

        // Ensemble dispersion across available models
        val tempSamples = buildEnsembleSamples(aromeTemp, iconTemp, ecmwfTemp, bestTemp)
        val precipSamples = buildEnsembleSamples(aromePrecip, iconPrecip, ecmwfPrecip, bestPrecip)
            .map { it.coerceAtLeast(0.0) }

        val tempMinSpread = tempSamples.minOrNull() ?: temperature
        val tempMaxSpread = tempSamples.maxOrNull() ?: temperature
        val tempStdDev = populationStdDev(tempSamples)
        val precipMinSpread = precipSamples.minOrNull() ?: precipMm
        val precipMaxSpread = precipSamples.maxOrNull() ?: precipMm
        val precipSpread = precipMaxSpread - precipMinSpread

        val hourConfidence = classifyConfidence(
            tempStdDev = tempStdDev,
            precipSpread = precipSpread,
        )

        val localHourLabel = if (isCurrentHour) {
            "Ara"
        } else {
            formatLocalHour(epoch, zoneId)
        }

        return HourlyForecast(
            epochSeconds = epoch,
            localHourLabel = localHourLabel,
            temperature = temperature,
            apparentTemperature = apparentTemperature,
            precipMm = precipMm,
            precipProbability = precipProbability,
            weatherCode = weatherCode,
            isDay = isDay,
            windSpeedKmh = windSpeedKmh,
            windGustsKmh = windGustsKmh,
            windDirectionDegrees = windDirectionDeg,
            humidityPercent = humidityPercent,
            dewPoint = dewPoint,
            pressureHpa = pressureHpa,
            uvIndex = uvIndex,
            visibilityMeters = visibilityMeters,
            cloudCoverPercent = cloudCoverPercent,
            modelBreakdown = HourlyModelBreakdown(
                aromeTemp = aromeTemp,
                ecmwfTemp = ecmwfTemp,
                iconTemp = iconTemp,
                tempMinSpread = tempMinSpread,
                tempMaxSpread = tempMaxSpread,
                tempStdDev = tempStdDev,
                aromePrecip = aromePrecip,
                ecmwfPrecip = ecmwfPrecip,
                iconPrecip = iconPrecip,
                precipMinSpread = precipMinSpread,
                precipMaxSpread = precipMaxSpread,
                primarySource = primarySource,
            ),
            confidence = hourConfidence,
            isPastHour = isPastHour,
            isCurrentHour = isCurrentHour,
        )
    }

    private fun computePrecipLast24hMm(
        allHourly: List<HourlyForecast>,
        currentHourEpoch: Long,
    ): Double? {
        if (allHourly.isEmpty()) return null
        val windowStart = currentHourEpoch - 23L * 3600L
        val recentSlots = allHourly.filter { it.epochSeconds in windowStart..currentHourEpoch }
        if (recentSlots.isEmpty()) return null
        val total = recentSlots.sumOf { it.precipMm }.coerceAtLeast(0.0)
        return round(total * 100.0) / 100.0
    }

    private fun buildDailyForecasts(
        dto: OpenMeteoDailyDto,
        hourlyByDate: Map<LocalDate, List<HourlyForecast>>,
        todayDate: LocalDate,
        yesterdayDate: LocalDate,
        zoneId: ZoneId,
    ): Pair<List<DailyForecast>, Pair<Double, Double>?> {
        if (dto.time.isEmpty()) return emptyList<DailyForecast>() to null

        var yesterdayMinMax: Pair<Double, Double>? = null
        val futureDays = mutableListOf<DailyForecast>()

        for (idx in dto.time.indices) {
            val dayEpoch = dto.time[idx]
            val localDate = Instant.ofEpochSecond(dayEpoch).atZone(zoneId).toLocalDate()
            val daysFromToday = ChronoUnit.DAYS.between(todayDate, localDate)
            val isShortRangeDay = daysFromToday <= 1L

            val rawMax = if (isShortRangeDay) {
                firstNonNull(
                    dto.temperature2mMaxAromeHd.at(idx),
                    dto.temperature2mMaxIconEu.at(idx),
                    dto.temperature2mMaxEcmwf.at(idx),
                    dto.temperature2mMaxBestMatch.at(idx),
                )
            } else {
                firstNonNull(
                    dto.temperature2mMaxEcmwf.at(idx),
                    dto.temperature2mMaxBestMatch.at(idx),
                    dto.temperature2mMaxIconEu.at(idx),
                )
            } ?: 0.0

            val rawMin = if (isShortRangeDay) {
                firstNonNull(
                    dto.temperature2mMinAromeHd.at(idx),
                    dto.temperature2mMinIconEu.at(idx),
                    dto.temperature2mMinEcmwf.at(idx),
                    dto.temperature2mMinBestMatch.at(idx),
                )
            } else {
                firstNonNull(
                    dto.temperature2mMinEcmwf.at(idx),
                    dto.temperature2mMinBestMatch.at(idx),
                    dto.temperature2mMinIconEu.at(idx),
                )
            } ?: rawMax

            val tempMin = minOf(rawMin, rawMax)
            val tempMax = maxOf(rawMin, rawMax)

            if (localDate == yesterdayDate) {
                yesterdayMinMax = tempMin to tempMax
                continue
            }
            if (localDate.isBefore(todayDate)) {
                continue
            }

            val weatherCode = if (isShortRangeDay) {
                firstNonNull(
                    dto.weatherCodeAromeHd.at(idx),
                    dto.weatherCodeIconEu.at(idx),
                    dto.weatherCodeEcmwf.at(idx),
                    dto.weatherCodeBestMatch.at(idx),
                )
            } else {
                firstNonNull(
                    dto.weatherCodeEcmwf.at(idx),
                    dto.weatherCodeBestMatch.at(idx),
                    dto.weatherCodeIconEu.at(idx),
                )
            } ?: 0

            val precipSumMm = (if (isShortRangeDay) {
                firstNonNull(
                    dto.precipitationSumAromeHd.at(idx),
                    dto.precipitationSumIconEu.at(idx),
                    dto.precipitationSumEcmwf.at(idx),
                    dto.precipitationSumBestMatch.at(idx),
                )
            } else {
                firstNonNull(
                    dto.precipitationSumEcmwf.at(idx),
                    dto.precipitationSumBestMatch.at(idx),
                    dto.precipitationSumIconEu.at(idx),
                )
            } ?: 0.0).coerceAtLeast(0.0)

            val precipProbMax = (if (isShortRangeDay) {
                firstNonNull(
                    dto.precipitationProbabilityMaxAromeHd.at(idx),
                    dto.precipitationProbabilityMaxIconEu.at(idx),
                    dto.precipitationProbabilityMaxEcmwf.at(idx),
                    dto.precipitationProbabilityMaxBestMatch.at(idx),
                )
            } else {
                firstNonNull(
                    dto.precipitationProbabilityMaxEcmwf.at(idx),
                    dto.precipitationProbabilityMaxBestMatch.at(idx),
                    dto.precipitationProbabilityMaxIconEu.at(idx),
                )
            } ?: 0).coerceIn(0, 100)

            val windSpeedMax = (if (isShortRangeDay) {
                firstNonNull(
                    dto.windSpeed10mMaxAromeHd.at(idx),
                    dto.windSpeed10mMaxIconEu.at(idx),
                    dto.windSpeed10mMaxEcmwf.at(idx),
                    dto.windSpeed10mMaxBestMatch.at(idx),
                )
            } else {
                firstNonNull(
                    dto.windSpeed10mMaxEcmwf.at(idx),
                    dto.windSpeed10mMaxBestMatch.at(idx),
                    dto.windSpeed10mMaxIconEu.at(idx),
                )
            } ?: 0.0).coerceAtLeast(0.0)

            val windGustsMax = (if (isShortRangeDay) {
                firstNonNull(
                    dto.windGusts10mMaxAromeHd.at(idx),
                    dto.windGusts10mMaxIconEu.at(idx),
                    dto.windGusts10mMaxEcmwf.at(idx),
                    dto.windGusts10mMaxBestMatch.at(idx),
                )
            } else {
                firstNonNull(
                    dto.windGusts10mMaxEcmwf.at(idx),
                    dto.windGusts10mMaxBestMatch.at(idx),
                    dto.windGusts10mMaxIconEu.at(idx),
                )
            } ?: windSpeedMax).coerceAtLeast(windSpeedMax)

            val uvIndexMax = (dto.uvIndexMaxBestMatch.at(idx) ?: 0.0).coerceAtLeast(0.0)
            val sunrise = firstNonNull(
                dto.sunriseBestMatch.at(idx),
                dto.sunriseEcmwf.at(idx),
                dto.sunriseIconEu.at(idx),
                dto.sunriseAromeHd.at(idx),
            ) ?: dayEpoch
            val sunset = firstNonNull(
                dto.sunsetBestMatch.at(idx),
                dto.sunsetEcmwf.at(idx),
                dto.sunsetIconEu.at(idx),
                dto.sunsetAromeHd.at(idx),
            ) ?: (dayEpoch + 12 * 3600L)

            val dayHours = hourlyByDate[localDate].orEmpty()
            val dayConfidence = if (dayHours.isNotEmpty()) {
                val avgStd = dayHours.map { it.modelBreakdown.tempStdDev }.average()
                val maxPrecipSpread = dayHours.maxOf {
                    it.modelBreakdown.precipMaxSpread - it.modelBreakdown.precipMinSpread
                }
                classifyConfidence(avgStd, maxPrecipSpread)
            } else {
                when {
                    daysFromToday <= 2L -> ForecastConfidence.HIGH
                    daysFromToday <= 6L -> ForecastConfidence.MEDIUM
                    else -> ForecastConfidence.LOW
                }
            }

            val dayLabel = if (localDate == todayDate) {
                "Avui"
            } else {
                catalanDayLabel(localDate.dayOfWeek)
            }

            futureDays.add(
                DailyForecast(
                    dateIso = localDate.toString(),
                    dayLabel = dayLabel,
                    weatherCode = weatherCode,
                    tempMin = tempMin,
                    tempMax = tempMax,
                    precipProbabilityMax = precipProbMax,
                    precipSumMm = precipSumMm,
                    uvIndexMax = uvIndexMax,
                    windSpeedMaxKmh = windSpeedMax,
                    windGustsMaxKmh = windGustsMax,
                    sunriseEpochSeconds = sunrise,
                    sunsetEpochSeconds = sunset,
                    confidence = dayConfidence,
                ),
            )
        }

        return futureDays to yesterdayMinMax
    }

    private fun computePressureTrend(
        dto: OpenMeteoHourlyDto,
        currentHourIndex: Int,
    ): PressureTrend {
        if (dto.time.isEmpty()) return PressureTrend.STEADY
        val idx = currentHourIndex.coerceIn(0, dto.time.lastIndex)

        fun pressureAt(i: Int): Double? = firstNonNull(
            dto.pressureMslIconEu.at(i),
            dto.pressureMslEcmwf.at(i),
            dto.pressureMslBestMatch.at(i),
            dto.pressureMslAromeHd.at(i),
        )

        val currentPressure = pressureAt(idx) ?: return PressureTrend.STEADY
        val delta = when {
            idx >= 3 && pressureAt(idx - 3) != null -> currentPressure - pressureAt(idx - 3)!!
            idx + 3 <= dto.time.lastIndex && pressureAt(idx + 3) != null -> pressureAt(idx + 3)!! - currentPressure
            else -> 0.0
        }

        return when {
            delta >= PRESSURE_TREND_THRESHOLD_HPA -> PressureTrend.RISING
            delta <= -PRESSURE_TREND_THRESHOLD_HPA -> PressureTrend.FALLING
            else -> PressureTrend.STEADY
        }
    }

    private fun buildBaseCurrentWeather(
        forecast: OpenMeteoForecastResponse,
        currentHourForecast: HourlyForecast?,
        pressureTrend: PressureTrend,
        todayDaily: DailyForecast?,
        fallbackSunriseEpoch: Long,
        fallbackSunsetEpoch: Long,
    ): CurrentWeather {
        val currentDto = forecast.current
        // Prioritize our high-res fused AROME HD/ECMWF temperature for `current` when available
        // so hero and "Ara" never diverge between coarse `best_match` current and AROME HD hourly.
        val hasFusedHourlyTemp = currentHourForecast != null && (
            currentHourForecast.modelBreakdown.aromeTemp != null ||
                currentHourForecast.modelBreakdown.iconTemp != null ||
                currentHourForecast.modelBreakdown.ecmwfTemp != null
            )
        val temp = if (hasFusedHourlyTemp) {
            currentHourForecast!!.temperature
        } else {
            currentDto?.temperature2m ?: currentHourForecast?.temperature ?: 0.0
        }
        val apparent = currentDto?.apparentTemperature ?: currentHourForecast?.apparentTemperature ?: temp
        val humidity = (currentDto?.relativeHumidity2m ?: currentHourForecast?.humidityPercent ?: 50)
            .coerceIn(0, 100)
        val dewPoint = currentDto?.dewPoint2m
            ?: currentHourForecast?.dewPoint
            ?: computeDewPointCelsius(temp, humidity)
        val windSpeed = (currentDto?.windSpeed10m ?: currentHourForecast?.windSpeedKmh ?: 0.0)
            .coerceAtLeast(0.0)
        val windGusts = (currentDto?.windGusts10m ?: currentHourForecast?.windGustsKmh ?: windSpeed)
            .coerceAtLeast(windSpeed)
        val windDir = normalizeDegrees(
            currentDto?.windDirection10m ?: currentHourForecast?.windDirectionDegrees ?: 0,
        )
        val pressureMsl = currentDto?.pressureMsl
            ?: currentHourForecast?.pressureHpa
            ?: DEFAULT_PRESSURE_HPA
        val uvIndex = (currentDto?.uvIndex ?: currentHourForecast?.uvIndex ?: 0.0)
            .coerceAtLeast(0.0)
        val visibility = (currentDto?.visibility ?: currentHourForecast?.visibilityMeters ?: DEFAULT_VISIBILITY_METERS)
            .coerceAtLeast(0.0)
        val cloudCover = (currentDto?.cloudCover ?: currentHourForecast?.cloudCoverPercent ?: 0)
            .coerceIn(0, 100)
        val precip = (currentDto?.precipitation ?: currentHourForecast?.precipMm ?: 0.0)
            .coerceAtLeast(0.0)
        val wmoCode = currentDto?.weatherCode ?: currentHourForecast?.weatherCode ?: 0
        val isDay = when (currentDto?.isDay) {
            1 -> true
            0 -> false
            else -> currentHourForecast?.isDay ?: true
        }

        val sunriseEpoch = todayDaily?.sunriseEpochSeconds?.takeIf { it > 0L } ?: fallbackSunriseEpoch
        val sunsetEpoch = todayDaily?.sunsetEpochSeconds?.takeIf { it > 0L } ?: fallbackSunsetEpoch

        return CurrentWeather(
            temperature = temp,
            apparentTemperature = apparent,
            conditionWmoCode = wmoCode,
            isDay = isDay,
            humidityPercent = humidity,
            dewPoint = dewPoint,
            windSpeedKmh = windSpeed,
            windGustsKmh = windGusts,
            windDirectionDegrees = windDir,
            pressureHpa = pressureMsl,
            pressureTrend = pressureTrend,
            uvIndex = uvIndex,
            visibilityMeters = visibility,
            cloudCoverPercent = cloudCover,
            precipLastHourMm = precip,
            isXemaOverride = false,
            sunriseEpochSeconds = sunriseEpoch,
            sunsetEpochSeconds = sunsetEpoch,
        )
    }

    private fun applyXemaFusion(
        baseCurrent: CurrentWeather,
        xemaMatch: XemaMatch?,
        xemaOverrideEnabled: Boolean,
        nowEpochSeconds: Long,
        locationElevationMeters: Int?,
    ): Pair<CurrentWeather, XemaTelemetry?> {
        if (xemaMatch == null || xemaMatch.distanceKm > MeteocatXemaApi.DEFAULT_MAX_DISTANCE_KM) {
            return baseCurrent to null
        }

        val obs = xemaMatch.observation
        val ageSeconds = nowEpochSeconds - obs.observationEpochSeconds
        val isFresh = ageSeconds in -MAX_CLOCK_SKEW_SECONDS..MeteocatXemaApi.FRESHNESS_MAX_AGE_SECONDS
        val elevationDifferenceMeters = locationElevationMeters?.let { locElev ->
            xemaMatch.station.altitudeMeters - locElev
        }
        val isAltitudeCompatible = elevationDifferenceMeters == null ||
            abs(elevationDifferenceMeters) <= MeteocatXemaApi.MAX_XEMA_ELEVATION_DIFF_METERS

        val isActiveOverride = xemaOverrideEnabled && isFresh && isAltitudeCompatible
        val blockedReason = resolveBlockedReason(
            xemaOverrideEnabled = xemaOverrideEnabled,
            isAltitudeCompatible = isAltitudeCompatible,
            isFresh = isFresh,
        )

        val telemetry = XemaTelemetry(
            stationCode = xemaMatch.station.code,
            stationName = xemaMatch.station.name,
            municipality = xemaMatch.station.municipality,
            distanceKm = roundToOneDecimal(xemaMatch.distanceKm),
            altitudeMeters = xemaMatch.station.altitudeMeters,
            observationEpochSeconds = obs.observationEpochSeconds,
            xemaTemp = obs.temperatureC,
            xemaHumidity = obs.humidityPercent,
            xemaWindSpeedKmh = obs.windSpeedKmh,
            xemaWindGustsKmh = obs.windGustsKmh,
            xemaWindDirectionDeg = obs.windDirectionDeg,
            modelComparisonTemp = baseCurrent.temperature,
            modelComparisonHumidity = baseCurrent.humidityPercent,
            modelComparisonGustsKmh = baseCurrent.windGustsKmh,
            isActiveOverride = isActiveOverride,
            locationElevationMeters = locationElevationMeters,
            elevationDifferenceMeters = elevationDifferenceMeters,
            overrideBlockedReason = blockedReason,
        )

        if (!isActiveOverride) {
            return baseCurrent to telemetry
        }

        val fusedTemp = obs.temperatureC ?: baseCurrent.temperature
        val fusedHumidity = obs.humidityPercent ?: baseCurrent.humidityPercent
        val fusedDewPoint = if (obs.temperatureC != null && obs.humidityPercent != null) {
            computeDewPointCelsius(fusedTemp, fusedHumidity)
        } else {
            baseCurrent.dewPoint
        }
        val fusedWindSpeed = obs.windSpeedKmh ?: baseCurrent.windSpeedKmh
        val fusedWindGusts = obs.windGustsKmh?.coerceAtLeast(fusedWindSpeed)
            ?: baseCurrent.windGustsKmh.coerceAtLeast(fusedWindSpeed)
        val fusedWindDir = obs.windDirectionDeg ?: baseCurrent.windDirectionDegrees

        // CRITICAL: Keep Open-Meteo sea-level pressure (`pressureHpa` = MSL / QNH);
        // NEVER overwrite it with raw XEMA station QFE pressure (variable 34).
        val overridden = baseCurrent.copy(
            temperature = fusedTemp,
            humidityPercent = fusedHumidity,
            dewPoint = fusedDewPoint,
            windSpeedKmh = fusedWindSpeed,
            windGustsKmh = fusedWindGusts,
            windDirectionDegrees = fusedWindDir,
            isXemaOverride = true,
        )

        return overridden to telemetry
    }

    private fun buildAirQualityData(
        dto: OpenMeteoAirQualityResponse,
        todayStartEpoch: Long,
        currentHourEpoch: Long,
        zoneId: ZoneId,
    ): AirQualityData? {
        val hourly = dto.hourly
        val hourlyPoints = buildList {
            if (hourly != null) {
                for (i in hourly.time.indices) {
                    val epoch = hourly.time[i]
                    if (epoch < todayStartEpoch) continue
                    val aqi = hourly.europeanAqi.at(i) ?: continue
                    val label = if (epoch == currentHourEpoch) {
                        "Ara"
                    } else {
                        formatLocalHour(epoch, zoneId)
                    }
                    add(
                        HourlyAqiPoint(
                            epochSeconds = epoch,
                            localHourLabel = label,
                            europeanAqi = aqi,
                            pm25 = hourly.pm25.at(i),
                            pm10 = hourly.pm10.at(i),
                            ozone = hourly.ozone.at(i),
                            nitrogenDioxide = hourly.nitrogenDioxide.at(i),
                        ),
                    )
                }
            }
        }

        val currentPoint = hourlyPoints.firstOrNull { it.epochSeconds == currentHourEpoch }
            ?: hourlyPoints.firstOrNull()
        val currentAqi = dto.current?.europeanAqi ?: currentPoint?.europeanAqi ?: return null
        val primaryPollutant = resolvePrimaryPollutant(dto.current)
        return AirQualityData(
            europeanAqi = currentAqi,
            pm25 = dto.current?.pm25 ?: currentPoint?.pm25,
            pm10 = dto.current?.pm10 ?: currentPoint?.pm10,
            ozone = dto.current?.ozone ?: currentPoint?.ozone,
            nitrogenDioxide = dto.current?.nitrogenDioxide ?: currentPoint?.nitrogenDioxide,
            hourlyAqi = hourlyPoints,
            primaryPollutant = primaryPollutant,
        )
    }

    private fun resolvePrimaryPollutant(current: cat.temps.app.data.remote.dto.AirQualityCurrentDto?): String? {
        if (current == null) return null
        val candidates = listOfNotNull(
            current.europeanAqiPm25?.let { "PM2.5" to it },
            current.europeanAqiPm10?.let { "PM10" to it },
            current.europeanAqiOzone?.let { "O₃" to it },
            current.europeanAqiNitrogenDioxide?.let { "NO₂" to it },
        )
        return candidates.maxByOrNull { it.second }?.first
    }

    private fun sliceFromCurrentHour(hourly: List<HourlyForecast>): List<HourlyForecast> {
        val currentIdx = hourly.indexOfFirst { it.isCurrentHour }
        return if (currentIdx > 0) hourly.drop(currentIdx) else hourly
    }

    private fun computeOverallConfidence(upcomingHourly: List<HourlyForecast>): ForecastConfidence {
        if (upcomingHourly.isEmpty()) return ForecastConfidence.MEDIUM
        val window = upcomingHourly.take(OVERALL_CONFIDENCE_WINDOW_HOURS)
        val avgStdDev = window.map { it.modelBreakdown.tempStdDev }.average()
        val maxPrecipSpread = window.maxOf {
            it.modelBreakdown.precipMaxSpread - it.modelBreakdown.precipMinSpread
        }
        return classifyConfidence(avgStdDev, maxPrecipSpread)
    }

    companion object {
        const val SHORT_RANGE_HOURS = 48
        private const val OVERALL_CONFIDENCE_WINDOW_HOURS = 24
        private const val HIGH_TEMP_STD_MAX = 1.2
        private const val MEDIUM_TEMP_STD_MAX = 2.5
        private const val HIGH_PRECIP_SPREAD_MAX = 1.0
        private const val MEDIUM_PRECIP_SPREAD_MAX = 3.5
        private const val PRESSURE_TREND_THRESHOLD_HPA = 1.0
        private const val DEFAULT_PRESSURE_HPA = 1013.25
        private const val DEFAULT_VISIBILITY_METERS = 10_000.0
        private const val MAX_CLOCK_SKEW_SECONDS = 1800L

        fun resolveBlockedReason(
            xemaOverrideEnabled: Boolean,
            isAltitudeCompatible: Boolean,
            isFresh: Boolean,
        ): XemaOverrideBlockedReason? = when {
            !xemaOverrideEnabled -> XemaOverrideBlockedReason.DISABLED_BY_USER
            !isAltitudeCompatible -> XemaOverrideBlockedReason.ALTITUDE_MISMATCH
            !isFresh -> XemaOverrideBlockedReason.STALE_READING
            else -> null
        }

        fun classifyConfidence(
            tempStdDev: Double,
            precipSpread: Double,
        ): ForecastConfidence = when {
            tempStdDev > MEDIUM_TEMP_STD_MAX || precipSpread > MEDIUM_PRECIP_SPREAD_MAX ->
                ForecastConfidence.LOW
            tempStdDev > HIGH_TEMP_STD_MAX || precipSpread > HIGH_PRECIP_SPREAD_MAX ->
                ForecastConfidence.MEDIUM
            else -> ForecastConfidence.HIGH
        }

        fun populationStdDev(values: List<Double>): Double {
            if (values.size <= 1) return 0.0
            val mean = values.average()
            val variance = values.sumOf { (it - mean).pow(2) } / values.size
            return sqrt(variance)
        }

        fun buildActiveModelSummary(
            isXemaActive: Boolean,
            hasArome: Boolean,
            hasIcon: Boolean,
        ): String = when {
            isXemaActive && hasArome -> "XEMA + AROME HD · ECMWF"
            isXemaActive && hasIcon -> "XEMA + ICON-EU · ECMWF"
            isXemaActive -> "XEMA + ECMWF IFS"
            hasArome -> "AROME HD 1,5 km → ECMWF"
            hasIcon -> "ICON-EU 7 km → ECMWF"
            else -> "ECMWF IFS · Global"
        }

        fun catalanDayLabel(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
            DayOfWeek.MONDAY -> "Dl."
            DayOfWeek.TUESDAY -> "Dt."
            DayOfWeek.WEDNESDAY -> "Dc."
            DayOfWeek.THURSDAY -> "Dj."
            DayOfWeek.FRIDAY -> "Dv."
            DayOfWeek.SATURDAY -> "Ds."
            DayOfWeek.SUNDAY -> "Dg."
        }

        fun computeDewPointCelsius(tempC: Double, relativeHumidityPercent: Int): Double {
            val rh = relativeHumidityPercent.coerceIn(1, 100) / 100.0
            val a = 17.625
            val b = 243.04
            val gamma = ln(rh) + (a * tempC) / (b + tempC)
            val dew = (b * gamma) / (a - gamma)
            return roundToOneDecimal(dew.coerceAtMost(tempC))
        }

        private fun buildEnsembleSamples(
            arome: Double?,
            icon: Double?,
            ecmwf: Double?,
            bestMatch: Double?,
        ): List<Double> {
            val primary = listOfNotNull(arome, icon, ecmwf)
            return if (primary.size < 2 && bestMatch != null) {
                primary + bestMatch
            } else {
                primary
            }
        }

        private fun findCurrentHourIndex(times: List<Long>, nowEpochSeconds: Long): Int {
            if (times.isEmpty()) return 0
            var candidate = 0
            for (i in times.indices) {
                if (times[i] <= nowEpochSeconds) {
                    candidate = i
                } else {
                    break
                }
            }
            return candidate
        }

        private fun resolveZoneId(primary: String?, fallback: String?): ZoneId {
            for (raw in listOf(primary, fallback, "Europe/Madrid")) {
                if (!raw.isNullOrBlank()) {
                    runCatching { ZoneId.of(raw) }.getOrNull()?.let { return it }
                }
            }
            return ZoneOffset.UTC
        }

        private fun formatLocalHour(epochSeconds: Long, zoneId: ZoneId): String {
            val hour = Instant.ofEpochSecond(epochSeconds).atZone(zoneId).hour
            return String.format(Locale.US, "%02d", hour)
        }

        private fun normalizeDegrees(deg: Int): Int = ((deg % 360) + 360) % 360

        private fun roundToOneDecimal(value: Double): Double = round(value * 10.0) / 10.0

        private fun <T> List<T?>?.at(index: Int): T? =
            if (this != null && index in indices) this[index] else null

        private fun <T> firstNonNull(vararg values: T?): T? = values.firstOrNull { it != null }
    }
}
