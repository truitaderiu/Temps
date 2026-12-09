package cat.temps.app.data.climate

import cat.temps.app.data.remote.dto.OpenMeteoClimateArchiveResponse
import cat.temps.app.data.remote.dto.OpenMeteoMtdPrecipResponse
import cat.temps.app.domain.model.ClimateAverages
import cat.temps.app.domain.model.MonthlyClimateNormal
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round

/**
 * Compact cached climatology payload stored in Room (`climate_normals`, 30-day TTL).
 *
 * Stores all 12 [monthlyNormals] PLUS precomputed ±3-day circular daily normals for all 366
 * day-of-year slots so any date during the 30-day TTL yields exact daily normals instantaneously
 * offline.
 */
@Serializable
data class ClimateNormalsCachePayload(
    val baselineLabel: String,
    val monthlyNormals: List<MonthlyClimateNormal>,
    val dayOfYearHighs: List<Double>, // size 366 (index = dayOfYear - 1)
    val dayOfYearLows: List<Double>,  // size 366 (index = dayOfYear - 1)
)

object ClimateNormalsCalculator {

    private const val DAILY_WINDOW_RADIUS_DAYS = 3
    private const val DAYS_IN_NON_LEAP_YEAR = 365
    private const val DAYS_IN_LEAP_YEAR = 366

    fun gridKey(latitude: Double, longitude: Double): String =
        String.format(Locale.US, "%.1f,%.1f", latitude, longitude)

    /**
     * Aggregates a 10-year [OpenMeteoClimateArchiveResponse] into a [ClimateNormalsCachePayload].
     * Returns `null` if the archive response contains insufficient valid rows.
     */
    fun buildCachePayload(
        response: OpenMeteoClimateArchiveResponse,
        startYear: Int,
        endYear: Int,
    ): ClimateNormalsCachePayload? {
        val daily = response.daily ?: return null
        if (daily.time.isEmpty()) return null

        val monthHighSum = DoubleArray(13)
        val monthHighCount = IntArray(13)
        val monthLowSum = DoubleArray(13)
        val monthLowCount = IntArray(13)
        val monthPrecipSum = DoubleArray(13)
        val monthDistinctYears = Array(13) { mutableSetOf<Int>() }

        // Accumulate raw daily values per normalized day-of-year (1..366)
        val rawDoyHighSum = DoubleArray(DAYS_IN_LEAP_YEAR + 1)
        val rawDoyHighCount = IntArray(DAYS_IN_LEAP_YEAR + 1)
        val rawDoyLowSum = DoubleArray(DAYS_IN_LEAP_YEAR + 1)
        val rawDoyLowCount = IntArray(DAYS_IN_LEAP_YEAR + 1)

        var totalValidRows = 0
        for (i in daily.time.indices) {
            val date = runCatching { LocalDate.parse(daily.time[i]) }.getOrNull() ?: continue
            val month = date.monthValue
            val year = date.year
            val doy = date.dayOfYear.coerceIn(1, DAYS_IN_LEAP_YEAR)

            val maxT = daily.temperature2mMax.getOrNull(i)
            val minT = daily.temperature2mMin.getOrNull(i)
            val precip = daily.precipitationSum.getOrNull(i)

            if (maxT != null) {
                monthHighSum[month] += maxT
                monthHighCount[month]++
                rawDoyHighSum[doy] += maxT
                rawDoyHighCount[doy]++
                totalValidRows++
            }
            if (minT != null) {
                monthLowSum[month] += minT
                monthLowCount[month]++
                rawDoyLowSum[doy] += minT
                rawDoyLowCount[doy]++
            }
            if (precip != null) {
                monthPrecipSum[month] += precip.coerceAtLeast(0.0)
                monthDistinctYears[month].add(year)
            }
        }

        if (totalValidRows == 0) return null

        val monthlyNormals = (1..12).map { m ->
            val avgHigh = if (monthHighCount[m] > 0) monthHighSum[m] / monthHighCount[m] else 0.0
            val avgLow = if (monthLowCount[m] > 0) monthLowSum[m] / monthLowCount[m] else 0.0
            val yearCount = monthDistinctYears[m].size.coerceAtLeast(1)
            val avgPrecip = monthPrecipSum[m] / yearCount
            MonthlyClimateNormal(
                month = m,
                avgHigh = round1(avgHigh),
                avgLow = round1(avgLow),
                avgPrecipMm = round1(avgPrecip),
            )
        }

        // Smooth each day-of-year (1..366) with a ±3-day circular calendar window across all years
        val dayOfYearHighs = MutableList(DAYS_IN_LEAP_YEAR) { 0.0 }
        val dayOfYearLows = MutableList(DAYS_IN_LEAP_YEAR) { 0.0 }

        for (targetDoy in 1..DAYS_IN_LEAP_YEAR) {
            var hSum = 0.0
            var hCount = 0
            var lSum = 0.0
            var lCount = 0

            for (candidateDoy in 1..DAYS_IN_LEAP_YEAR) {
                if (circularDoyDistance(candidateDoy, targetDoy) <= DAILY_WINDOW_RADIUS_DAYS) {
                    hSum += rawDoyHighSum[candidateDoy]
                    hCount += rawDoyHighCount[candidateDoy]
                    lSum += rawDoyLowSum[candidateDoy]
                    lCount += rawDoyLowCount[candidateDoy]
                }
            }

            val fallbackMonth = approxMonthForDoy(targetDoy)
            val fallbackNormal = monthlyNormals[fallbackMonth - 1]
            dayOfYearHighs[targetDoy - 1] = round1(
                if (hCount > 0) hSum / hCount else fallbackNormal.avgHigh,
            )
            dayOfYearLows[targetDoy - 1] = round1(
                if (lCount > 0) lSum / lCount else fallbackNormal.avgLow,
            )
        }

        return ClimateNormalsCachePayload(
            baselineLabel = "$startYear–$endYear",
            monthlyNormals = monthlyNormals,
            dayOfYearHighs = dayOfYearHighs,
            dayOfYearLows = dayOfYearLows,
        )
    }

    /**
     * Evaluates a cached [ClimateNormalsCachePayload] for a specific [todayDate],
     * optional [todayForecastHigh], and optional [currentMonthObservedPrecipMm].
     */
    fun toClimateAverages(
        payload: ClimateNormalsCachePayload,
        todayDate: LocalDate,
        todayForecastHigh: Double? = null,
        currentMonthObservedPrecipMm: Double? = null,
    ): ClimateAverages {
        val monthIdx = todayDate.monthValue.coerceIn(1, 12)
        val doyIdx = (todayDate.dayOfYear - 1).coerceIn(0, DAYS_IN_LEAP_YEAR - 1)
        val monthNormal = payload.monthlyNormals.firstOrNull { it.month == monthIdx }
            ?: MonthlyClimateNormal(month = monthIdx, avgHigh = 0.0, avgLow = 0.0, avgPrecipMm = 0.0)

        val normalHigh = payload.dayOfYearHighs.getOrNull(doyIdx) ?: monthNormal.avgHigh
        val normalLow = payload.dayOfYearLows.getOrNull(doyIdx) ?: monthNormal.avgLow
        val delta = if (todayForecastHigh != null) round1(todayForecastHigh - normalHigh) else 0.0

        return ClimateAverages(
            todayNormalHigh = normalHigh,
            todayNormalLow = normalLow,
            todayTempDeltaFromNormal = delta,
            currentMonthIndex = monthIdx,
            currentMonthNormalPrecipMm = monthNormal.avgPrecipMm,
            currentMonthObservedPrecipMm = currentMonthObservedPrecipMm?.let { round1(it.coerceAtLeast(0.0)) },
            monthlyNormals = payload.monthlyNormals,
            baselineLabel = payload.baselineLabel,
        )
    }

    /**
     * Sums month-to-date observed precipitation for [todayDate]'s `YYYY-MM` prefix
     * (all days in the current calendar month up to and including [todayDate]).
     */
    fun sumMonthToDatePrecipMm(
        response: OpenMeteoMtdPrecipResponse,
        todayDate: LocalDate,
    ): Double? {
        val daily = response.daily ?: return null
        if (daily.time.isEmpty()) return null
        var sum = 0.0
        var matchedDays = 0
        for (i in daily.time.indices) {
            val date = runCatching { LocalDate.parse(daily.time[i]) }.getOrNull() ?: continue
            if (date.year == todayDate.year &&
                date.monthValue == todayDate.monthValue &&
                !date.isAfter(todayDate)
            ) {
                val precip = daily.precipitationSum.getOrNull(i) ?: continue
                sum += precip.coerceAtLeast(0.0)
                matchedDays++
            }
        }
        return if (matchedDays > 0) round1(sum) else null
    }

    internal fun circularDoyDistance(doyA: Int, doyB: Int): Int {
        val diff = abs(doyA - doyB)
        val yearLen = if (maxOf(doyA, doyB) == DAYS_IN_LEAP_YEAR) DAYS_IN_LEAP_YEAR else DAYS_IN_NON_LEAP_YEAR
        return min(diff, yearLen - diff)
    }

    private fun approxMonthForDoy(doy: Int): Int =
        LocalDate.ofYearDay(2024, doy.coerceIn(1, DAYS_IN_LEAP_YEAR)).monthValue

    private fun round1(value: Double): Double = round(value * 10.0) / 10.0
}
