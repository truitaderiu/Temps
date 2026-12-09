package cat.temps.app

import cat.temps.app.domain.model.ForecastConfidence
import cat.temps.app.domain.model.PressureTrend
import cat.temps.app.domain.model.WindUnit
import cat.temps.app.ui.icons.WeatherVisualCondition
import cat.temps.app.ui.icons.WmoWeatherMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WmoWeatherMapperTest {

    @Test
    fun allStandardWmoCodesMapToValidIconsAndDescriptions() {
        val standardCodes = listOf(
            0, 1, 2, 3,
            45, 48,
            51, 53, 55, 56, 57,
            61, 63, 65, 66, 67,
            71, 73, 75, 77,
            80, 81, 82, 85, 86,
            95, 96, 99,
        )
        for (code in standardCodes) {
            val day = WmoWeatherMapper.map(code, isDay = true)
            val night = WmoWeatherMapper.map(code, isDay = false)
            assertNotEquals("Expected known description for WMO $code", R.string.wmo_unknown, day.descriptionRes)
            assertEquals("Day and night descriptions should match for WMO $code", day.descriptionRes, night.descriptionRes)
            assertNotEquals(0, day.iconRes)
            assertNotEquals(0, night.iconRes)
        }
    }

    @Test
    fun clearAndPartlyCloudyDifferentiateDayAndNight() {
        val clearDay = WmoWeatherMapper.map(0, isDay = true)
        val clearNight = WmoWeatherMapper.map(0, isDay = false)
        assertEquals(WeatherVisualCondition.CLEAR_DAY, clearDay.visualCondition)
        assertEquals(WeatherVisualCondition.CLEAR_NIGHT, clearNight.visualCondition)
        assertNotEquals(clearDay.iconRes, clearNight.iconRes)

        val showerDay = WmoWeatherMapper.map(80, isDay = true)
        val showerNight = WmoWeatherMapper.map(80, isDay = false)
        assertNotEquals(showerDay.iconRes, showerNight.iconRes)
    }

    @Test
    fun unknownWmoCodeFallsBackGracefully() {
        val fallback = WmoWeatherMapper.map(999, isDay = true)
        assertEquals(R.string.wmo_unknown, fallback.descriptionRes)
        assertEquals(WeatherVisualCondition.PARTLY_CLOUDY_DAY, fallback.visualCondition)
    }

    @Test
    fun catalanCompassDirectionsAreAccurate() {
        assertEquals(R.string.compass_n, WmoWeatherMapper.compassDirectionRes(0))
        assertEquals(R.string.compass_n, WmoWeatherMapper.compassDirectionRes(359))
        assertEquals(R.string.compass_ne, WmoWeatherMapper.compassDirectionRes(45))
        assertEquals(R.string.compass_e, WmoWeatherMapper.compassDirectionRes(90))
        assertEquals(R.string.compass_se, WmoWeatherMapper.compassDirectionRes(135))
        assertEquals(R.string.compass_s, WmoWeatherMapper.compassDirectionRes(180))
        assertEquals(R.string.compass_sw, WmoWeatherMapper.compassDirectionRes(225))
        assertEquals(R.string.compass_w, WmoWeatherMapper.compassDirectionRes(270))
        assertEquals(R.string.compass_nw, WmoWeatherMapper.compassDirectionRes(315))
        assertEquals(R.string.compass_w, WmoWeatherMapper.compassDirectionRes(-90))
    }

    @Test
    fun windUnitConversionsAndLabelMappings() {
        assertEquals(36.0, WindUnit.KMH.convertFromKmh(36.0), 0.001)
        assertEquals(10.0, WindUnit.MS.convertFromKmh(36.0), 0.001)
        assertEquals(19.438, WindUnit.KT.convertFromKmh(36.0), 0.01)

        assertEquals(R.string.confidence_high, WmoWeatherMapper.confidenceLabelRes(ForecastConfidence.HIGH))
        assertEquals(R.string.pressure_rising, WmoWeatherMapper.pressureTrendLabelRes(PressureTrend.RISING))
        assertEquals(R.string.unit_ms, WmoWeatherMapper.windUnitLabelRes(WindUnit.MS))
    }
}
