package cat.temps.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class WeatherBundle(
    val city: SavedCity,
    val fetchedAtEpochSeconds: Long,
    val current: CurrentWeather,
    val hourly: List<HourlyForecast>,
    val daily: List<DailyForecast>,
    val airQuality: AirQualityData?,
    val xemaTelemetry: XemaTelemetry?,
    val confidence: ForecastConfidence,
    val activeModelSummary: String,
    val locationElevationMeters: Int? = null,
    val yesterdayTempMax: Double? = null,
    val yesterdayTempMin: Double? = null,
    val yesterdayHourly: List<HourlyForecast> = emptyList(),
    val moonData: MoonData? = null,
    val solarTwilight: SolarTwilightTimes? = null,
    val climateAverages: ClimateAverages? = null,
    val precipLast24hMm: Double? = null,
)

@Serializable
data class CurrentWeather(
    val temperature: Double,
    val apparentTemperature: Double,
    val conditionWmoCode: Int,
    val isDay: Boolean,
    val humidityPercent: Int,
    val dewPoint: Double,
    val windSpeedKmh: Double,
    val windGustsKmh: Double,
    val windDirectionDegrees: Int,
    val pressureHpa: Double,
    val pressureTrend: PressureTrend,
    val uvIndex: Double,
    val visibilityMeters: Double,
    val cloudCoverPercent: Int,
    val precipLastHourMm: Double,
    val isXemaOverride: Boolean,
    val sunriseEpochSeconds: Long,
    val sunsetEpochSeconds: Long,
)

@Serializable
data class HourlyForecast(
    val epochSeconds: Long,
    val localHourLabel: String,
    val temperature: Double,
    val apparentTemperature: Double,
    val precipMm: Double,
    val precipProbability: Int,
    val weatherCode: Int,
    val isDay: Boolean,
    val windSpeedKmh: Double,
    val windGustsKmh: Double,
    val windDirectionDegrees: Int,
    val humidityPercent: Int,
    val dewPoint: Double,
    val pressureHpa: Double,
    val uvIndex: Double,
    val visibilityMeters: Double,
    val cloudCoverPercent: Int,
    val modelBreakdown: HourlyModelBreakdown,
    val confidence: ForecastConfidence,
    val isPastHour: Boolean = false,
    val isCurrentHour: Boolean = false,
)

@Serializable
data class HourlyModelBreakdown(
    val aromeTemp: Double?,
    val ecmwfTemp: Double?,
    val iconTemp: Double?,
    val tempMinSpread: Double,
    val tempMaxSpread: Double,
    val tempStdDev: Double,
    val aromePrecip: Double?,
    val ecmwfPrecip: Double?,
    val iconPrecip: Double?,
    val precipMinSpread: Double,
    val precipMaxSpread: Double,
    val primarySource: WeatherModelSource,
)

@Serializable
data class DailyForecast(
    val dateIso: String,
    val dayLabel: String,
    val weatherCode: Int,
    val tempMin: Double,
    val tempMax: Double,
    val precipProbabilityMax: Int,
    val precipSumMm: Double,
    val uvIndexMax: Double,
    val windSpeedMaxKmh: Double,
    val windGustsMaxKmh: Double,
    val sunriseEpochSeconds: Long,
    val sunsetEpochSeconds: Long,
    val confidence: ForecastConfidence,
)

@Serializable
data class AirQualityData(
    val europeanAqi: Int,
    val pm25: Double?,
    val pm10: Double?,
    val ozone: Double?,
    val nitrogenDioxide: Double?,
    val hourlyAqi: List<HourlyAqiPoint>,
    val primaryPollutant: String? = null,
)

@Serializable
data class HourlyAqiPoint(
    val epochSeconds: Long,
    val localHourLabel: String,
    val europeanAqi: Int,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val ozone: Double? = null,
    val nitrogenDioxide: Double? = null,
)

@Serializable
enum class XemaOverrideBlockedReason {
    DISABLED_BY_USER,
    STALE_READING,
    ALTITUDE_MISMATCH,
}

@Serializable
data class XemaTelemetry(
    val stationCode: String,
    val stationName: String,
    val municipality: String,
    val distanceKm: Double,
    val altitudeMeters: Int,
    val observationEpochSeconds: Long,
    val xemaTemp: Double?,
    val xemaHumidity: Int?,
    val xemaWindSpeedKmh: Double?,
    val xemaWindGustsKmh: Double?,
    val xemaWindDirectionDeg: Int?,
    val modelComparisonTemp: Double?,
    val modelComparisonHumidity: Int?,
    val modelComparisonGustsKmh: Double?,
    val isActiveOverride: Boolean,
    val locationElevationMeters: Int? = null,
    val elevationDifferenceMeters: Int? = null,
    val overrideBlockedReason: XemaOverrideBlockedReason? = null,
)

@Serializable
data class RadarTimeline(
    val host: String,
    val pastFrames: List<RadarFrame>,
    val nowcastFrames: List<RadarFrame>,
    val generatedAtEpochSeconds: Long,
) {
    val allFrames: List<RadarFrame>
        get() = pastFrames + nowcastFrames
}

@Serializable
data class RadarFrame(
    val timeEpochSeconds: Long,
    val path: String,
    val isNowcast: Boolean,
)
