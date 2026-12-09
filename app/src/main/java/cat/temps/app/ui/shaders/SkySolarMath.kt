package cat.temps.app.ui.shaders

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import cat.temps.app.ui.icons.WeatherVisualCondition
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sin

/**
 * Computes a continuous normalized solar elevation value in [-1f, +1f]:
 * - `-1f`: solar midnight (deep night)
 * - `0f`: exact sunrise / sunset horizon crossing (twilight)
 * - `+1f`: solar noon (zenith)
 *
 * Gracefully folds timestamps across 24-hour cycles if cached weather data is slightly stale,
 * and falls back safely if sunrise/sunset timestamps are invalid.
 */
fun computeSolarElevationNormalized(
    nowEpochSeconds: Long,
    sunriseEpochSeconds: Long,
    sunsetEpochSeconds: Long,
): Float {
    if (sunriseEpochSeconds <= 0L || sunsetEpochSeconds <= 0L || sunsetEpochSeconds <= sunriseEpochSeconds) {
        return 0.5f
    }

    val dayLength = (sunsetEpochSeconds - sunriseEpochSeconds).toDouble().coerceIn(3_600.0, 82_800.0)
    val solarNoon = sunriseEpochSeconds.toDouble() + dayLength * 0.5
    val period = 86_400.0

    var relativeNow = nowEpochSeconds.toDouble()
    val deltaFromNoon = relativeNow - solarNoon
    if (abs(deltaFromNoon) > period * 0.5) {
        relativeNow -= round(deltaFromNoon / period) * period
    }

    val sunrise = sunriseEpochSeconds.toDouble()
    val sunset = sunsetEpochSeconds.toDouble()

    val rawElevation = if (relativeNow in sunrise..sunset) {
        val dayPhase = ((relativeNow - sunrise) / dayLength).coerceIn(0.0, 1.0)
        sin(dayPhase * PI)
    } else {
        val nightHalfLength = ((period - dayLength) * 0.5).coerceAtLeast(1_800.0)
        val distanceIntoNight = if (relativeNow < sunrise) {
            sunrise - relativeNow
        } else {
            relativeNow - sunset
        }
        val nightPhase = (distanceIntoNight / nightHalfLength).coerceIn(0.0, 1.0)
        -sin(nightPhase * PI * 0.5)
    }

    if (rawElevation.isNaN() || rawElevation.isInfinite()) return 0.5f
    return rawElevation.toFloat().coerceIn(-1f, 1f)
}

/**
 * Returns a 3-stop atmospheric sky gradient (top zenith -> mid sky -> bottom horizon)
 * matching an authentic Apple Weather palette. Deep nights use rich atmospheric midnight
 * navy (`#0A1633` -> `#15284E`), never flat pitch black.
 */
fun weatherCardGradientColors(
    condition: WeatherVisualCondition,
    solarElevationNormalized: Float,
): List<Color> {
    val palette = resolveSkyVisualState(condition, solarElevationNormalized)
    return listOf(palette.topColor, palette.midColor, palette.bottomColor)
}

internal data class SkyVisualState(
    val topColor: Color,
    val midColor: Color,
    val bottomColor: Color,
    val cloudTopColor: Color,
    val cloudBottomColor: Color,
    val cloudDensity: Float,
    val cloudSpeed: Float,
    val starIntensity: Float,
    val sunGlowIntensity: Float,
    val sunElevationForHalo: Float,
    val twilightGlow: Float,
    val fogIntensity: Float,
    val rainIntensity: Float,
    val snowIntensity: Float,
    val lightningIntensity: Float,
)

internal fun resolveSkyVisualState(
    condition: WeatherVisualCondition,
    solarElevationNormalized: Float,
): SkyVisualState {
    val clamped = solarElevationNormalized.coerceIn(-1f, 1f)
    // Keep explicit day/night visual conditions harmonized even when device clock & API isDay skew slightly.
    val effectiveElevation = when (condition) {
        WeatherVisualCondition.CLEAR_DAY,
        WeatherVisualCondition.PARTLY_CLOUDY_DAY,
        -> clamped.coerceAtLeast(-0.04f)

        WeatherVisualCondition.CLEAR_NIGHT,
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        -> clamped.coerceAtMost(0.04f)

        else -> clamped
    }

    val dayFactor = smoothstep(-0.18f, 0.34f, effectiveElevation)
    val nightFactor = 1f - dayFactor
    val twilightFactor = (1f - abs((effectiveElevation - 0.01f) / 0.28f)).coerceIn(0f, 1f)
    val crispTwilight = twilightFactor * twilightFactor * (3f - 2f * twilightFactor)

    val (top, mid, bottom) = when (condition) {
        WeatherVisualCondition.CLEAR_DAY -> blendSkyTriplet(
            day = Triple(Color(0xFF14509E), Color(0xFF2B75CA), Color(0xFF5BA3E6)),
            twilight = Triple(Color(0xFF1A3168), Color(0xFF4C5582), Color(0xFFD08262)),
            night = Triple(Color(0xFF0A1633), Color(0xFF102042), Color(0xFF15284E)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight,
        )

        WeatherVisualCondition.CLEAR_NIGHT -> blendSkyTriplet(
            day = Triple(Color(0xFF14509E), Color(0xFF2B75CA), Color(0xFF5BA3E6)),
            twilight = Triple(Color(0xFF13244D), Color(0xFF273966), Color(0xFF5E4E6E)),
            night = Triple(Color(0xFF0A1633), Color(0xFF102042), Color(0xFF15284E)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.85f,
        )

        WeatherVisualCondition.PARTLY_CLOUDY_DAY -> blendSkyTriplet(
            day = Triple(Color(0xFF215A99), Color(0xFF3E7AB8), Color(0xFF72A3CE)),
            twilight = Triple(Color(0xFF223663), Color(0xFF525A7D), Color(0xFFC2836B)),
            night = Triple(Color(0xFF0C1A38), Color(0xFF15284C), Color(0xFF1E3661)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.9f,
        )

        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT -> blendSkyTriplet(
            day = Triple(Color(0xFF215A99), Color(0xFF3E7AB8), Color(0xFF72A3CE)),
            twilight = Triple(Color(0xFF172850), Color(0xFF2B3E68), Color(0xFF525478)),
            night = Triple(Color(0xFF0C1A38), Color(0xFF14274B), Color(0xFF1D345E)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.7f,
        )

        WeatherVisualCondition.OVERCAST -> blendSkyTriplet(
            day = Triple(Color(0xFF3A4E66), Color(0xFF51667E), Color(0xFF6B8096)),
            twilight = Triple(Color(0xFF28344B), Color(0xFF424A62), Color(0xFF645F70)),
            night = Triple(Color(0xFF141F35), Color(0xFF1D2C47), Color(0xFF283B5A)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.55f,
        )

        WeatherVisualCondition.FOG -> blendSkyTriplet(
            day = Triple(Color(0xFF4D6073), Color(0xFF6A7D90), Color(0xFF889AA9)),
            twilight = Triple(Color(0xFF323E52), Color(0xFF4F596C), Color(0xFF737480)),
            night = Triple(Color(0xFF182438), Color(0xFF25354B), Color(0xFF33465E)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.4f,
        )

        WeatherVisualCondition.DRIZZLE -> blendSkyTriplet(
            day = Triple(Color(0xFF2D435C), Color(0xFF415975), Color(0xFF58718C)),
            twilight = Triple(Color(0xFF223047), Color(0xFF36455E), Color(0xFF4F5970)),
            night = Triple(Color(0xFF121E33), Color(0xFF1B2C46), Color(0xFF253A59)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.35f,
        )

        WeatherVisualCondition.RAIN -> blendSkyTriplet(
            day = Triple(Color(0xFF263B54), Color(0xFF37506B), Color(0xFF4C6682)),
            twilight = Triple(Color(0xFF1D2B42), Color(0xFF2E3F59), Color(0xFF44526A)),
            night = Triple(Color(0xFF101B2E), Color(0xFF182942), Color(0xFF223654)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.3f,
        )

        WeatherVisualCondition.HEAVY_RAIN -> blendSkyTriplet(
            day = Triple(Color(0xFF1D2E45), Color(0xFF2B405B), Color(0xFF3C536E)),
            twilight = Triple(Color(0xFF17243A), Color(0xFF25354E), Color(0xFF36465E)),
            night = Triple(Color(0xFF0D1628), Color(0xFF15233A), Color(0xFF1E304D)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.2f,
        )

        WeatherVisualCondition.SNOW -> blendSkyTriplet(
            day = Triple(Color(0xFF496482), Color(0xFF6682A0), Color(0xFF8AA4BC)),
            twilight = Triple(Color(0xFF2E405E), Color(0xFF4A5B7A), Color(0xFF747D94)),
            night = Triple(Color(0xFF15243D), Color(0xFF203554), Color(0xFF2D476B)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.4f,
        )

        WeatherVisualCondition.THUNDERSTORM -> blendSkyTriplet(
            day = Triple(Color(0xFF1A223B), Color(0xFF263152), Color(0xFF354268)),
            twilight = Triple(Color(0xFF141B32), Color(0xFF212B4A), Color(0xFF303B5E)),
            night = Triple(Color(0xFF0B1124), Color(0xFF141D38), Color(0xFF1F2B4D)),
            dayFactor = dayFactor,
            twilightFactor = crispTwilight * 0.2f,
        )
    }

    val cloudTopBase = when (condition) {
        WeatherVisualCondition.CLEAR_DAY,
        WeatherVisualCondition.PARTLY_CLOUDY_DAY,
        -> lerp(Color(0xFFFFD8BD), Color(0xFFF6FAFF), dayFactor)

        WeatherVisualCondition.CLEAR_NIGHT,
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        -> Color(0xFF4A6491)

        WeatherVisualCondition.OVERCAST -> lerp(Color(0xFF3B4F70), Color(0xFFC2D0DF), dayFactor)
        WeatherVisualCondition.FOG -> lerp(Color(0xFF4C607B), Color(0xFFD5E0EA), dayFactor)
        WeatherVisualCondition.DRIZZLE,
        WeatherVisualCondition.RAIN,
        -> lerp(Color(0xFF334766), Color(0xFF93A8BE), dayFactor)

        WeatherVisualCondition.HEAVY_RAIN -> lerp(Color(0xFF293B57), Color(0xFF758BA3), dayFactor)
        WeatherVisualCondition.SNOW -> lerp(Color(0xFF536C8F), Color(0xFFDCE7F2), dayFactor)
        WeatherVisualCondition.THUNDERSTORM -> lerp(Color(0xFF273152), Color(0xFF5A688A), dayFactor)
    }

    val cloudBottomBase = when (condition) {
        WeatherVisualCondition.CLEAR_DAY,
        WeatherVisualCondition.PARTLY_CLOUDY_DAY,
        -> lerp(Color(0xFF6B6580), Color(0xFFB5CDE6), dayFactor)

        WeatherVisualCondition.CLEAR_NIGHT,
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        -> Color(0xFF1E3154)

        WeatherVisualCondition.OVERCAST -> lerp(Color(0xFF1C2942), Color(0xFF6D8096), dayFactor)
        WeatherVisualCondition.FOG -> lerp(Color(0xFF2A3B54), Color(0xFF9FB0C0), dayFactor)
        WeatherVisualCondition.DRIZZLE,
        WeatherVisualCondition.RAIN,
        -> lerp(Color(0xFF18263D), Color(0xFF536880), dayFactor)

        WeatherVisualCondition.HEAVY_RAIN -> lerp(Color(0xFF121D30), Color(0xFF3D5169), dayFactor)
        WeatherVisualCondition.SNOW -> lerp(Color(0xFF253957), Color(0xFFA6BCD1), dayFactor)
        WeatherVisualCondition.THUNDERSTORM -> lerp(Color(0xFF111830), Color(0xFF2D3759), dayFactor)
    }

    val cloudDensity = when (condition) {
        WeatherVisualCondition.CLEAR_DAY -> 0.10f
        WeatherVisualCondition.CLEAR_NIGHT -> 0.08f
        WeatherVisualCondition.PARTLY_CLOUDY_DAY -> 0.48f
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT -> 0.44f
        WeatherVisualCondition.OVERCAST -> 0.84f
        WeatherVisualCondition.FOG -> 0.68f
        WeatherVisualCondition.DRIZZLE -> 0.78f
        WeatherVisualCondition.RAIN -> 0.86f
        WeatherVisualCondition.HEAVY_RAIN -> 0.95f
        WeatherVisualCondition.SNOW -> 0.76f
        WeatherVisualCondition.THUNDERSTORM -> 0.98f
    }

    val cloudSpeed = when (condition) {
        WeatherVisualCondition.CLEAR_DAY,
        WeatherVisualCondition.CLEAR_NIGHT,
        -> 0.012f

        WeatherVisualCondition.PARTLY_CLOUDY_DAY,
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        -> 0.022f

        WeatherVisualCondition.FOG -> 0.010f
        WeatherVisualCondition.OVERCAST,
        WeatherVisualCondition.SNOW,
        -> 0.026f

        WeatherVisualCondition.DRIZZLE,
        WeatherVisualCondition.RAIN,
        -> 0.036f

        WeatherVisualCondition.HEAVY_RAIN,
        WeatherVisualCondition.THUNDERSTORM,
        -> 0.052f
    }

    val starVisibility = when (condition) {
        WeatherVisualCondition.CLEAR_NIGHT -> 1.0f
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT -> 0.68f
        WeatherVisualCondition.CLEAR_DAY -> 0.75f * smoothstep(0.02f, -0.35f, effectiveElevation)
        WeatherVisualCondition.PARTLY_CLOUDY_DAY -> 0.45f * smoothstep(0.02f, -0.35f, effectiveElevation)
        else -> 0.0f
    } * smoothstep(0.08f, -0.25f, effectiveElevation).coerceAtLeast(
        if (condition == WeatherVisualCondition.CLEAR_NIGHT || condition == WeatherVisualCondition.PARTLY_CLOUDY_NIGHT) {
            0.55f
        } else {
            0f
        }
    )

    val sunGlow = when (condition) {
        WeatherVisualCondition.CLEAR_DAY -> (0.55f + 0.45f * dayFactor) * (1f - nightFactor * 0.85f)
        WeatherVisualCondition.PARTLY_CLOUDY_DAY -> (0.38f + 0.30f * dayFactor) * (1f - nightFactor * 0.85f)
        WeatherVisualCondition.FOG -> 0.18f * dayFactor
        else -> 0.0f
    }

    val twilightGlow = when (condition) {
        WeatherVisualCondition.CLEAR_DAY,
        WeatherVisualCondition.CLEAR_NIGHT,
        WeatherVisualCondition.PARTLY_CLOUDY_DAY,
        WeatherVisualCondition.PARTLY_CLOUDY_NIGHT,
        -> crispTwilight * 0.85f

        WeatherVisualCondition.OVERCAST,
        WeatherVisualCondition.FOG,
        -> crispTwilight * 0.35f

        else -> crispTwilight * 0.18f
    }

    val fogIntensity = when (condition) {
        WeatherVisualCondition.FOG -> 0.85f
        WeatherVisualCondition.DRIZZLE -> 0.20f
        WeatherVisualCondition.SNOW -> 0.25f
        else -> 0.0f
    }

    val rainIntensity = when (condition) {
        WeatherVisualCondition.DRIZZLE -> 0.38f
        WeatherVisualCondition.RAIN -> 0.72f
        WeatherVisualCondition.HEAVY_RAIN -> 1.0f
        WeatherVisualCondition.THUNDERSTORM -> 0.95f
        else -> 0.0f
    }

    val snowIntensity = if (condition == WeatherVisualCondition.SNOW) 0.92f else 0.0f
    val lightningIntensity = if (condition == WeatherVisualCondition.THUNDERSTORM) 1.0f else 0.0f

    return SkyVisualState(
        topColor = top,
        midColor = mid,
        bottomColor = bottom,
        cloudTopColor = cloudTopBase,
        cloudBottomColor = cloudBottomBase,
        cloudDensity = cloudDensity,
        cloudSpeed = cloudSpeed,
        starIntensity = starVisibility.coerceIn(0f, 1f),
        sunGlowIntensity = sunGlow.coerceIn(0f, 1f),
        sunElevationForHalo = effectiveElevation.coerceIn(-0.2f, 1f),
        twilightGlow = twilightGlow.coerceIn(0f, 1f),
        fogIntensity = fogIntensity,
        rainIntensity = rainIntensity,
        snowIntensity = snowIntensity,
        lightningIntensity = lightningIntensity,
    )
}

private fun blendSkyTriplet(
    day: Triple<Color, Color, Color>,
    twilight: Triple<Color, Color, Color>,
    night: Triple<Color, Color, Color>,
    dayFactor: Float,
    twilightFactor: Float,
): Triple<Color, Color, Color> {
    val baseTop = lerp(night.first, day.first, dayFactor)
    val baseMid = lerp(night.second, day.second, dayFactor)
    val baseBottom = lerp(night.third, day.third, dayFactor)

    return Triple(
        lerp(baseTop, twilight.first, twilightFactor),
        lerp(baseMid, twilight.second, twilightFactor),
        lerp(baseBottom, twilight.third, twilightFactor),
    )
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge0 == edge1) return if (x < edge0) 0f else 1f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
