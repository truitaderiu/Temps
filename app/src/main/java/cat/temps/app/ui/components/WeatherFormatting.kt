package cat.temps.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import cat.temps.app.R
import cat.temps.app.domain.model.DailyForecast
import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.MoonPhaseType
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.WeatherModelSource
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.theme.TempsColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class WeatherMetricType(@StringRes val labelRes: Int) {
    TEMPERATURE(R.string.metric_temperature),
    PRECIPITATION(R.string.metric_precipitation),
    WIND(R.string.metric_wind),
    UV(R.string.metric_uv),
    HUMIDITY(R.string.metric_humidity),
    PRESSURE(R.string.metric_pressure),
    VISIBILITY(R.string.metric_visibility),
    AIR_QUALITY(R.string.metric_air_quality),
}

sealed interface HourlyStripSlot {
    val epochSeconds: Long

    data class Hour(
        val forecast: HourlyForecast,
        val isNow: Boolean,
        val isPast: Boolean,
        val isDayBoundary: Boolean,
    ) : HourlyStripSlot {
        override val epochSeconds: Long get() = forecast.epochSeconds
    }

    data class SunEvent(
        override val epochSeconds: Long,
        val isSunrise: Boolean,
        val isPast: Boolean,
    ) : HourlyStripSlot
}

object WeatherFormatting {
    private val catalanLocale: Locale = Locale.forLanguageTag("ca-ES")
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", catalanLocale)
    private val hourFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH", catalanLocale)

    fun safeZoneId(timezone: String): ZoneId = runCatching {
        ZoneId.of(timezone)
    }.getOrElse { ZoneId.systemDefault() }

    fun formatTemperature(tempC: Double): String = "${tempC.roundToInt()}°"

    fun formatDecimal1(value: Double): String = String.format(catalanLocale, "%.1f", value)

    fun formatSignedDecimal1(value: Double, suffix: String = ""): String {
        val sign = if (value > 0.05) "+" else ""
        return "$sign${String.format(catalanLocale, "%.1f", value)}$suffix"
    }

    fun formatSignedInt(value: Int, suffix: String = ""): String {
        val sign = if (value > 0) "+" else ""
        return "$sign$value$suffix"
    }

    fun formatWindSpeedValue(kmh: Double, unit: WindUnit): String {
        val converted = unit.convertFromKmh(kmh)
        return when (unit) {
            WindUnit.MS -> String.format(catalanLocale, "%.1f", converted)
            WindUnit.KMH, WindUnit.KT -> converted.roundToInt().toString()
        }
    }

    fun formatWindWithUnit(kmh: Double, unit: WindUnit, unitLabel: String): String =
        "${formatWindSpeedValue(kmh, unit)} $unitLabel"

    fun formatPrecipMm(mm: Double): String = when {
        mm <= 0.0 -> "0 mm"
        mm < 10.0 -> "${String.format(catalanLocale, "%.1f", mm)} mm"
        else -> "${mm.roundToInt()} mm"
    }

    fun formatVisibilityKm(meters: Double): String {
        val km = (meters / 1000.0).coerceAtLeast(0.0)
        return when {
            km < 1.0 -> "${meters.roundToInt()} m"
            km < 10.0 -> "${String.format(catalanLocale, "%.1f", km)} km"
            else -> "${km.roundToInt()} km"
        }
    }

    fun formatPressureInteger(hpa: Double): String {
        val rounded = hpa.roundToInt()
        return String.format(catalanLocale, "%,d", rounded)
    }

    fun formatSignedTempDelta(deltaC: Double): String {
        val rounded = deltaC.roundToInt()
        return when {
            rounded > 0 -> "+${rounded}°"
            rounded < 0 -> "${rounded}°"
            else -> "0°"
        }
    }

    fun todayHours(
        hourly: List<HourlyForecast>,
        todayDateIso: String?,
        timezone: String,
    ): List<HourlyForecast> {
        if (hourly.isEmpty()) return emptyList()
        val zone = safeZoneId(timezone)
        val targetDate = todayDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: Instant.now().atZone(zone).toLocalDate()
        val matching = hourly.filter {
            Instant.ofEpochSecond(it.epochSeconds).atZone(zone).toLocalDate() == targetDate
        }
        return if (matching.isNotEmpty()) matching else hourly.take(24)
    }

    /**
     * Returns today's calendar hours starting at 00:00 (so earlier hours remain inspectable)
     * continuing through "Ara" and up to [futureHours] hours ahead (crossing into tomorrow).
     */
    fun hourlyStripHours(
        hourly: List<HourlyForecast>,
        todayDateIso: String?,
        timezone: String,
        futureHours: Int = 24,
    ): List<HourlyForecast> {
        if (hourly.isEmpty()) return emptyList()
        val zone = safeZoneId(timezone)
        val nowIdx = hourly.indexOfFirst { it.isCurrentHour }.takeIf { it >= 0 }
            ?: Instant.now().epochSecond.let { nowSec ->
                hourly.indexOfFirst { it.epochSeconds >= nowSec - 1800L }.coerceAtLeast(0)
            }
        val targetDate = todayDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: Instant.now().atZone(zone).toLocalDate()
        val todayStartIdx = hourly.indexOfFirst {
            Instant.ofEpochSecond(it.epochSeconds).atZone(zone).toLocalDate() == targetDate
        }
        val startIdx = if (todayStartIdx in 0..nowIdx) todayStartIdx else nowIdx
        val endExclusive = (nowIdx + futureHours + 1).coerceAtMost(hourly.size)
        val slice = hourly.subList(startIdx, endExclusive)
        return if (slice.isNotEmpty()) slice else hourly.take((futureHours + 1).coerceAtMost(hourly.size))
    }

    /**
     * Builds the hourly forecast strip interleaving exact sunrise/sunset event columns
     * from [daily] (today and tomorrow) between the enclosing hourly slots.
     */
    fun buildHourlyStripSlots(
        hourly: List<HourlyForecast>,
        daily: List<DailyForecast>,
        todayDateIso: String?,
        timezone: String,
        futureHours: Int = 24,
        nowEpochSeconds: Long = Instant.now().epochSecond,
    ): List<HourlyStripSlot> {
        val stripHours = hourlyStripHours(hourly, todayDateIso, timezone, futureHours)
        if (stripHours.isEmpty()) return emptyList()

        val zone = safeZoneId(timezone)
        val hasExplicitNow = stripHours.any { it.isCurrentHour }
        val nowIdx = if (hasExplicitNow) {
            stripHours.indexOfFirst { it.isCurrentHour }
        } else {
            stripHours.indexOfFirst { it.epochSeconds >= nowEpochSeconds - 1800L }.coerceAtLeast(0)
        }

        val sunEvents = daily.take(2).flatMap { day ->
            buildList {
                if (day.sunriseEpochSeconds > 0L) add(day.sunriseEpochSeconds to true)
                if (day.sunsetEpochSeconds > 0L) add(day.sunsetEpochSeconds to false)
            }
        }
            .distinctBy { it.first to it.second }
            .sortedBy { it.first }

        val slots = ArrayList<HourlyStripSlot>(stripHours.size + sunEvents.size)
        for (i in stripHours.indices) {
            val hour = stripHours[i]
            val isNow = if (hasExplicitNow) hour.isCurrentHour else i == nowIdx
            val isPast = hour.isPastHour || (!isNow && i < nowIdx)
            val isDayBoundary = if (i > nowIdx) {
                val prevDate = Instant.ofEpochSecond(stripHours[i - 1].epochSeconds).atZone(zone).toLocalDate()
                val curDate = Instant.ofEpochSecond(hour.epochSeconds).atZone(zone).toLocalDate()
                curDate != prevDate
            } else {
                false
            }
            slots.add(
                HourlyStripSlot.Hour(
                    forecast = hour,
                    isNow = isNow,
                    isPast = isPast,
                    isDayBoundary = isDayBoundary,
                ),
            )

            val nextEpoch = stripHours.getOrNull(i + 1)?.epochSeconds
            if (nextEpoch != null) {
                for ((eventEpoch, isSunrise) in sunEvents) {
                    if (eventEpoch in hour.epochSeconds until nextEpoch) {
                        slots.add(
                            HourlyStripSlot.SunEvent(
                                epochSeconds = eventEpoch,
                                isSunrise = isSunrise,
                                isPast = eventEpoch < nowEpochSeconds,
                            ),
                        )
                    }
                }
            }
        }
        return slots
    }

    fun upcomingHours(
        hourly: List<HourlyForecast>,
        count: Int = 24,
    ): List<HourlyForecast> {
        if (hourly.isEmpty()) return emptyList()
        val currentIdx = hourly.indexOfFirst { it.isCurrentHour }
        val startIdx = when {
            currentIdx >= 0 -> currentIdx
            else -> hourly.indexOfFirst { !it.isPastHour }.coerceAtLeast(0)
        }
        val slice = hourly.drop(startIdx).take(count)
        return if (slice.isNotEmpty()) slice else hourly.take(count)
    }

    fun formatTime(epochSeconds: Long, timezone: String): String {
        if (epochSeconds <= 0L) return "--:--"
        return Instant.ofEpochSecond(epochSeconds)
            .atZone(safeZoneId(timezone))
            .format(timeFormatter)
    }

    fun formatHour(epochSeconds: Long, timezone: String): String {
        if (epochSeconds <= 0L) return "--"
        return Instant.ofEpochSecond(epochSeconds)
            .atZone(safeZoneId(timezone))
            .format(hourFormatter)
    }

    fun formatCurrentCityTime(timezone: String, nowEpochSeconds: Long = Instant.now().epochSecond): String =
        formatTime(nowEpochSeconds, timezone)

    fun dayNumberFromIso(dateIso: String): String = runCatching {
        LocalDate.parse(dateIso).dayOfMonth.toString()
    }.getOrDefault("")

    fun hourlyForDay(
        hourly: List<HourlyForecast>,
        day: DailyForecast,
        timezone: String,
    ): List<HourlyForecast> {
        val zone = safeZoneId(timezone)
        val targetDate = runCatching { LocalDate.parse(day.dateIso) }.getOrNull()
        if (targetDate == null) return hourly.take(24)
        val matching = hourly.filter {
            Instant.ofEpochSecond(it.epochSeconds).atZone(zone).toLocalDate() == targetDate
        }
        return if (matching.isNotEmpty()) matching else hourly.take(24)
    }

    fun dayIndexForEpoch(
        daily: List<DailyForecast>,
        epochSeconds: Long,
        timezone: String,
    ): Int {
        if (daily.isEmpty() || epochSeconds <= 0L) return 0
        val zone = safeZoneId(timezone)
        val dateIso = Instant.ofEpochSecond(epochSeconds).atZone(zone).toLocalDate().toString()
        val idx = daily.indexOfFirst { it.dateIso == dateIso }
        return if (idx >= 0) idx else 0
    }

    @StringRes
    fun uvCategoryRes(uv: Double): Int = when {
        uv < 3.0 -> R.string.uv_low
        uv < 6.0 -> R.string.uv_moderate
        uv < 8.0 -> R.string.uv_high
        uv < 11.0 -> R.string.uv_very_high
        else -> R.string.uv_extreme
    }

    @StringRes
    fun uvAdviceRes(uv: Double): Int = when {
        uv < 3.0 -> R.string.uv_advice_low
        uv < 6.0 -> R.string.uv_advice_moderate
        uv < 8.0 -> R.string.uv_advice_high
        uv < 11.0 -> R.string.uv_advice_very_high
        else -> R.string.uv_advice_extreme
    }

    fun uvAccentColor(uv: Double): Color = when {
        uv < 3.0 -> Color(0xFF34C759)
        uv < 6.0 -> Color(0xFFFFD60A)
        uv < 8.0 -> Color(0xFFFF9F0A)
        uv < 11.0 -> Color(0xFFFF453A)
        else -> Color(0xFFBF5AF2)
    }

    @StringRes
    fun aqiCategoryRes(eaqi: Int): Int = when {
        eaqi <= 20 -> R.string.aqi_good
        eaqi <= 40 -> R.string.aqi_fair
        eaqi <= 60 -> R.string.aqi_moderate
        eaqi <= 80 -> R.string.aqi_poor
        eaqi <= 100 -> R.string.aqi_very_poor
        else -> R.string.aqi_extremely_poor
    }

    fun aqiAccentColor(eaqi: Int): Color = when {
        eaqi <= 20 -> Color(0xFF50F0E6)
        eaqi <= 40 -> Color(0xFF50CCAA)
        eaqi <= 60 -> Color(0xFFF0E641)
        eaqi <= 80 -> Color(0xFFFF8F24)
        eaqi <= 100 -> Color(0xFFFF453A)
        else -> Color(0xFF960064)
    }

    @StringRes
    fun visibilitySummaryRes(meters: Double): Int = when {
        meters >= 15_000.0 -> R.string.visibility_clear
        meters >= 8_000.0 -> R.string.visibility_good
        meters >= 3_000.0 -> R.string.visibility_moderate
        else -> R.string.visibility_poor
    }

    @StringRes
    fun feelsLikeSummaryRes(actualTemp: Double, apparentTemp: Double): Int {
        val diff = apparentTemp - actualTemp
        return when {
            abs(diff) < 1.5 -> R.string.feels_like_similar
            diff > 0 -> R.string.feels_like_warmer
            else -> R.string.feels_like_cooler
        }
    }

    fun confidenceColor(confidence: ForecastConfidence): Color = when (confidence) {
        ForecastConfidence.HIGH -> TempsColors.AccentGreen
        ForecastConfidence.MEDIUM -> TempsColors.AccentGold
        ForecastConfidence.LOW -> TempsColors.AccentRed
    }

    fun pressureTrendArrow(trend: PressureTrend): String = when (trend) {
        PressureTrend.RISING -> "↑"
        PressureTrend.STEADY -> "→"
        PressureTrend.FALLING -> "↓"
    }

    fun pressureTrendSymbol(trend: PressureTrend): String = when (trend) {
        PressureTrend.RISING -> "↑"
        PressureTrend.STEADY -> "="
        PressureTrend.FALLING -> "↓"
    }

    @StringRes
    fun compassDirection16Res(degrees: Int): Int {
        val normalized = ((degrees % 360) + 360) % 360
        return when (((normalized + 11.25) / 22.5).toInt() % 16) {
            0 -> R.string.compass_n
            1 -> R.string.compass_nne
            2 -> R.string.compass_ne
            3 -> R.string.compass_ene
            4 -> R.string.compass_e
            5 -> R.string.compass_ese
            6 -> R.string.compass_se
            7 -> R.string.compass_sse
            8 -> R.string.compass_s
            9 -> R.string.compass_ssw
            10 -> R.string.compass_sw
            11 -> R.string.compass_wsw
            12 -> R.string.compass_w
            13 -> R.string.compass_wnw
            14 -> R.string.compass_nw
            else -> R.string.compass_nnw
        }
    }

    @StringRes
    fun moonPhaseNameRes(phaseType: MoonPhaseType): Int = when (phaseType) {
        MoonPhaseType.NEW_MOON -> R.string.moon_phase_new
        MoonPhaseType.WAXING_CRESCENT -> R.string.moon_phase_waxing_crescent
        MoonPhaseType.FIRST_QUARTER -> R.string.moon_phase_first_quarter
        MoonPhaseType.WAXING_GIBBOUS -> R.string.moon_phase_waxing_gibbous
        MoonPhaseType.FULL_MOON -> R.string.moon_phase_full
        MoonPhaseType.WANING_GIBBOUS -> R.string.moon_phase_waning_gibbous
        MoonPhaseType.LAST_QUARTER -> R.string.moon_phase_last_quarter
        MoonPhaseType.WANING_CRESCENT -> R.string.moon_phase_waning_crescent
    }

    @StringRes
    fun aqiDescriptionRes(eaqi: Int): Int = when {
        eaqi <= 20 -> R.string.aqi_desc_good
        eaqi <= 40 -> R.string.aqi_desc_fair
        eaqi <= 60 -> R.string.aqi_desc_moderate
        eaqi <= 80 -> R.string.aqi_desc_poor
        eaqi <= 100 -> R.string.aqi_desc_very_poor
        else -> R.string.aqi_desc_extremely_poor
    }

    @StringRes
    fun visibilitySummaryV2Res(meters: Double): Int = when {
        meters >= 16_000.0 -> R.string.visibility_clear_v2
        meters >= 8_000.0 -> R.string.visibility_good_v2
        meters >= 3_000.0 -> R.string.visibility_mist_v2
        meters >= 1_000.0 -> R.string.visibility_reduced_v2
        else -> R.string.visibility_fog_v2
    }

    @StringRes
    fun feelsLikeSummaryV2Res(
        actualTemp: Double,
        apparentTemp: Double,
        windSpeedKmh: Double,
        humidityPercent: Int,
    ): Int {
        val diff = apparentTemp - actualTemp
        return when {
            diff <= -1.5 && windSpeedKmh >= 12.0 -> R.string.feels_like_cooler_wind
            diff >= 1.5 && humidityPercent >= 55 -> R.string.feels_like_warmer_humidity
            abs(diff) < 1.5 -> R.string.feels_like_similar_v2
            diff > 0 -> R.string.feels_like_warmer
            else -> R.string.feels_like_cooler
        }
    }

    @StringRes
    fun modelSourceLabelRes(source: WeatherModelSource): Int = when (source) {
        WeatherModelSource.AROME_HD -> R.string.model_arome
        WeatherModelSource.ECMWF_IFS -> R.string.model_ecmwf
        WeatherModelSource.ICON_EU -> R.string.model_icon
        WeatherModelSource.XEMA -> R.string.model_xema
    }

    fun modelSourceColor(source: WeatherModelSource): Color = when (source) {
        WeatherModelSource.AROME_HD -> Color(0xFF5AC8FA)
        WeatherModelSource.ECMWF_IFS -> Color(0xFFFFD60A)
        WeatherModelSource.ICON_EU -> Color(0xFFBF5AF2)
        WeatherModelSource.XEMA -> Color(0xFF34C759)
    }

    /**
     * Authentic Apple Weather continuous thermal spectrum mapping Celsius temperature to color.
     */
    fun tempToThermalColor(tempC: Double): Color {
        val stops = listOf(
            -5.0 to Color(0xFF3B82F6),
            2.0 to Color(0xFF38BDF8),
            9.0 to Color(0xFF22D3EE),
            15.0 to Color(0xFF4ADE80),
            20.0 to Color(0xFFFACC15),
            26.0 to Color(0xFFFB923C),
            33.0 to Color(0xFFF97316),
            40.0 to Color(0xFFEF4444),
        )
        if (tempC <= stops.first().first) return stops.first().second
        if (tempC >= stops.last().first) return stops.last().second
        for (i in 0 until stops.lastIndex) {
            val (t0, c0) = stops[i]
            val (t1, c1) = stops[i + 1]
            if (tempC in t0..t1) {
                val fraction = ((tempC - t0) / (t1 - t0)).toFloat().coerceIn(0f, 1f)
                return lerp(c0, c1, fraction)
            }
        }
        return stops.last().second
    }
}
