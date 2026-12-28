package cat.temps.app

import cat.temps.app.domain.model.DailyForecast
import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.HourlyModelBreakdown
import cat.temps.app.domain.model.WeatherModelSource
import cat.temps.app.ui.components.HourlyStripSlot
import cat.temps.app.ui.components.WeatherFormatting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HourlyStripAndFormattingTest {

    private val zone = ZoneId.of("Europe/Madrid")
    private val today = LocalDate.of(2026, 12, 28)

    private fun makeHourly(
        day: LocalDate,
        hour: Int,
        isCurrentHour: Boolean = false,
        isPastHour: Boolean = false,
    ): HourlyForecast {
        val epoch = day.atTime(hour, 0).atZone(zone).toEpochSecond()
        return HourlyForecast(
            epochSeconds = epoch,
            localHourLabel = if (isCurrentHour) "Ara" else "%02d".format(hour),
            temperature = 14.0,
            apparentTemperature = 13.0,
            precipMm = 0.0,
            precipProbability = 0,
            weatherCode = 1,
            isDay = hour in 8..17,
            windSpeedKmh = 10.0,
            windGustsKmh = 18.0,
            windDirectionDegrees = 225,
            humidityPercent = 65,
            dewPoint = 7.5,
            pressureHpa = 1018.0,
            uvIndex = 1.0,
            visibilityMeters = 20_000.0,
            cloudCoverPercent = 20,
            modelBreakdown = HourlyModelBreakdown(
                aromeTemp = 14.0,
                ecmwfTemp = 14.0,
                iconTemp = 14.0,
                tempMinSpread = 13.5,
                tempMaxSpread = 14.5,
                tempStdDev = 0.3,
                aromePrecip = 0.0,
                ecmwfPrecip = 0.0,
                iconPrecip = 0.0,
                precipMinSpread = 0.0,
                precipMaxSpread = 0.0,
                primarySource = WeatherModelSource.AROME_HD,
            ),
            confidence = ForecastConfidence.HIGH,
            isPastHour = isPastHour,
            isCurrentHour = isCurrentHour,
        )
    }

    private fun buildTwoDaysHourly(currentHourOfToday: Int): List<HourlyForecast> {
        val list = mutableListOf<HourlyForecast>()
        for (h in 0..23) {
            list.add(
                makeHourly(
                    day = today,
                    hour = h,
                    isCurrentHour = h == currentHourOfToday,
                    isPastHour = h < currentHourOfToday,
                ),
            )
        }
        val tomorrow = today.plusDays(1)
        for (h in 0..23) {
            list.add(
                makeHourly(
                    day = tomorrow,
                    hour = h,
                    isCurrentHour = false,
                    isPastHour = false,
                ),
            )
        }
        return list
    }

    @Test
    fun dayNumberFromIso_stripsLeadingZero() {
        assertEquals("6", WeatherFormatting.dayNumberFromIso("2026-12-06"))
        assertEquals("28", WeatherFormatting.dayNumberFromIso("2026-12-28"))
        assertEquals("", WeatherFormatting.dayNumberFromIso("invalid"))
    }

    @Test
    fun hourlyStripHours_at22h_includesPastTodayAnd24hAheadIntoTomorrow() {
        val hourly = buildTwoDaysHourly(currentHourOfToday = 22)
        val result = WeatherFormatting.hourlyStripHours(
            hourly = hourly,
            todayDateIso = today.toString(),
            timezone = zone.id,
            futureHours = 24,
        )

        // 00..21 (22 past) + 22 (Ara) + 23..22 tomorrow (24 future) = 47 items
        assertEquals(47, result.size)
        assertEquals(today.atTime(0, 0).atZone(zone).toEpochSecond(), result.first().epochSeconds)
        assertEquals(today.plusDays(1).atTime(22, 0).atZone(zone).toEpochSecond(), result.last().epochSeconds)
        val nowIdx = result.indexOfFirst { it.isCurrentHour }
        assertEquals(22, nowIdx)
        assertEquals(24, result.size - 1 - nowIdx)
    }

    @Test
    fun hourlyStripHours_at00h_includesNowAnd24hAheadIntoTomorrow() {
        val hourly = buildTwoDaysHourly(currentHourOfToday = 0)
        val result = WeatherFormatting.hourlyStripHours(
            hourly = hourly,
            todayDateIso = today.toString(),
            timezone = zone.id,
            futureHours = 24,
        )

        // 00 (Ara) + 01..23 today + 00 tomorrow (24 future) = 25 items
        assertEquals(25, result.size)
        assertTrue(result.first().isCurrentHour)
        assertEquals(today.plusDays(1).atTime(0, 0).atZone(zone).toEpochSecond(), result.last().epochSeconds)
    }

    @Test
    fun buildHourlyStripSlots_interleavesSunriseAndSunsetInChronologicalOrder() {
        val hourly = buildTwoDaysHourly(currentHourOfToday = 12)
        val tomorrow = today.plusDays(1)
        val todaySunrise = today.atTime(8, 12).atZone(zone).toEpochSecond()
        val todaySunset = today.atTime(17, 29).atZone(zone).toEpochSecond()
        val tomorrowSunrise = tomorrow.atTime(8, 13).atZone(zone).toEpochSecond()
        val tomorrowSunset = tomorrow.atTime(17, 30).atZone(zone).toEpochSecond()
        val nowEpoch = today.atTime(12, 15).atZone(zone).toEpochSecond()

        val daily = listOf(
            DailyForecast(
                dateIso = today.toString(),
                dayLabel = "Avui",
                weatherCode = 1,
                tempMin = 8.0,
                tempMax = 15.0,
                precipProbabilityMax = 0,
                precipSumMm = 0.0,
                uvIndexMax = 2.0,
                windSpeedMaxKmh = 12.0,
                windGustsMaxKmh = 20.0,
                sunriseEpochSeconds = todaySunrise,
                sunsetEpochSeconds = todaySunset,
                confidence = ForecastConfidence.HIGH,
            ),
            DailyForecast(
                dateIso = tomorrow.toString(),
                dayLabel = "Dt.",
                weatherCode = 2,
                tempMin = 9.0,
                tempMax = 16.0,
                precipProbabilityMax = 10,
                precipSumMm = 0.0,
                uvIndexMax = 2.0,
                windSpeedMaxKmh = 14.0,
                windGustsMaxKmh = 22.0,
                sunriseEpochSeconds = tomorrowSunrise,
                sunsetEpochSeconds = tomorrowSunset,
                confidence = ForecastConfidence.HIGH,
            ),
        )

        val slots = WeatherFormatting.buildHourlyStripSlots(
            hourly = hourly,
            daily = daily,
            todayDateIso = today.toString(),
            timezone = zone.id,
            futureHours = 24,
            nowEpochSeconds = nowEpoch,
        )

        val nowSlots = slots.filterIsInstance<HourlyStripSlot.Hour>().filter { it.isNow }
        assertEquals(1, nowSlots.size)

        val sunSlots = slots.filterIsInstance<HourlyStripSlot.SunEvent>()
        assertEquals(3, sunSlots.size)

        // Today sunrise (08:12) is past; today sunset (17:29) and tomorrow sunrise (08:13) are future
        assertTrue(sunSlots[0].isSunrise)
        assertTrue(sunSlots[0].isPast)
        assertFalse(sunSlots[1].isSunrise)
        assertFalse(sunSlots[1].isPast)
        assertTrue(sunSlots[2].isSunrise)
        assertFalse(sunSlots[2].isPast)

        // Confirm chronological interleaving between enclosing hours
        val sunsetIdx = slots.indexOfFirst { it is HourlyStripSlot.SunEvent && !it.isSunrise }
        assertEquals(today.atTime(17, 0).atZone(zone).toEpochSecond(), slots[sunsetIdx - 1].epochSeconds)
        assertEquals(today.atTime(18, 0).atZone(zone).toEpochSecond(), slots[sunsetIdx + 1].epochSeconds)
    }
}
