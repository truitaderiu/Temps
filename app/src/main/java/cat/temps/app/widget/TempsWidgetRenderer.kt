package cat.temps.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import cat.temps.app.R
import cat.temps.app.TempsApplication
import cat.temps.app.domain.model.HourlyForecast
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.ui.icons.WeatherVisualCondition
import cat.temps.app.ui.icons.WmoWeatherMapper
import cat.temps.app.ui.shaders.computeSolarElevationNormalized
import cat.temps.app.ui.shaders.weatherCardGradientColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Shared data loader and high-DPI 1:1 Apple Weather Canvas bitmap renderer for both
 * `2×2` Small and `4×2` Medium Glance widgets (and the live preview inside `TempsWidgetConfigActivity`).
 *
 * Rendering onto exact-sized (`SizeMode.Exact`) ARGB_8888 bitmaps delivers:
 * - Authentic bundled `TempsFontFamily` typography (`font_light`, `font_regular`, `font_medium`, `font_semibold`)
 * - Tabular numerals (`tnum`) across all digits & hourly columns
 * - True Gaussian optical drop shadows behind text and polychrome weather icons in Transparent mode
 * - Zero dead empty space on Samsung One UI / Pixel Launcher at any widget aspect ratio
 */
internal object TempsWidgetRenderer {

    // Safe RemoteViews IPC bitmap pixel budget (~960 KB raw ARGB_8888 max)
    private const val MAX_BITMAP_PIXELS = 240_000f
    private const val WIDGET_CORNER_RADIUS_DP = 24f

    private val CyanPrecipArgb = 0xFF5AC8FA.toInt()
    private val WhiteArgb = 0xFFFFFFFF.toInt()
    private val FallbackSkyColors = listOf(
        Color(0xFF0A1633),
        Color(0xFF102042),
        Color(0xFF15284E),
    )

    private val HourFormatter24: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH", Locale.forLanguageTag("ca-ES"))

    suspend fun loadWeatherForWidget(
        context: Context,
        configuredCityId: String?,
    ): WeatherBundle? = runCatching {
        withTimeoutOrNull(4_000L) {
            val app = context.applicationContext as? TempsApplication ?: return@withTimeoutOrNull null
            val repo = app.appContainer.weatherRepository

            if (!configuredCityId.isNullOrBlank()) {
                val explicit = repo.observeWeather(configuredCityId).first()
                if (explicit != null) return@withTimeoutOrNull explicit
            }

            val cities = repo.observeSavedCities().first()
            if (cities.isEmpty()) return@withTimeoutOrNull null

            val prioritized = cities.sortedWith(
                compareByDescending<SavedCity> { it.isCurrentLocation }
                    .thenBy { it.sortOrder },
            )
            for (city in prioritized) {
                val cached = repo.observeWeather(city.id).first()
                if (cached != null) return@withTimeoutOrNull cached
            }
            null
        }
    }.getOrNull()

    fun buildSmallAccessibilityDescription(context: Context, bundle: WeatherBundle?): String {
        if (bundle == null) return context.getString(R.string.widget_empty)
        val current = bundle.current
        val info = WmoWeatherMapper.map(current.conditionWmoCode, current.isDay)
        val condition = context.getString(info.descriptionRes)
        val today = bundle.daily.firstOrNull()
        val hi = (today?.tempMax ?: current.temperature).roundToInt()
        val lo = (today?.tempMin ?: current.temperature).roundToInt()
        return "${bundle.city.name}, ${current.temperature.roundToInt()} graus, $condition, màxima $hi graus, mínima $lo graus"
    }

    fun buildMediumAccessibilityDescription(context: Context, bundle: WeatherBundle?): String {
        if (bundle == null) return context.getString(R.string.widget_empty)
        return "${buildSmallAccessibilityDescription(context, bundle)}, previsió de les pròximes 6 hores"
    }

    /**
     * Renders the 1:1 Apple Weather `2×2` Small Widget at exact `(widthDp, heightDp)` dimensions.
     */
    fun renderSmallWidgetBitmap(
        context: Context,
        bundle: WeatherBundle?,
        style: WidgetBackgroundStyle,
        widthDp: Float,
        heightDp: Float,
    ): Bitmap {
        val safeW = widthDp.coerceIn(100f, 360f)
        val safeH = heightDp.coerceIn(100f, 360f)
        val scale = computeSafeRenderScale(context, safeW, safeH)
        val bmpW = (safeW * scale).roundToInt().coerceAtLeast(120)
        val bmpH = (safeH * scale).roundToInt().coerceAtLeast(120)

        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val fonts = loadFonts(context)
        drawWidgetBackdrop(
            canvas = canvas,
            widthPx = bmpW.toFloat(),
            heightPx = bmpH.toFloat(),
            scale = scale,
            style = style,
            bundle = bundle,
        )

        if (bundle == null) {
            drawEmptyContent(
                context = context,
                canvas = canvas,
                widthPx = bmpW.toFloat(),
                heightPx = bmpH.toFloat(),
                scale = scale,
                style = style,
                fonts = fonts,
                compact = true,
            )
            return bitmap
        }

        val isTransparent = style == WidgetBackgroundStyle.TRANSPARENT
        val current = bundle.current
        val weatherInfo = WmoWeatherMapper.map(current.conditionWmoCode, current.isDay)
        val conditionText = context.getString(weatherInfo.descriptionRes)
        val today = bundle.daily.firstOrNull()
        val highInt = (today?.tempMax ?: current.temperature).roundToInt()
        val lowInt = (today?.tempMin ?: current.temperature).roundToInt()
        val isXemaActive = bundle.xemaTelemetry?.isActiveOverride == true || current.isXemaOverride

        val padH = (safeW * 0.088f).coerceIn(11f, 16f) * scale
        val padV = (safeH * 0.082f).coerceIn(10f, 15f) * scale
        val availW = (bmpW - padH * 2f).coerceAtLeast(40f)

        // 1. Top cluster: City (+ GPS arrow or XEMA dot) tightly above big temperature
        val citySp = (safeH * 0.102f).coerceIn(14.5f, 17.5f)
        val cityPaint = createTextPaint(
            typeface = fonts.semiBold,
            sizePx = citySp * scale,
            colorArgb = WhiteArgb,
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.5f * scale else 1.5f * scale,
            shadowDyPx = if (isTransparent) 1.1f * scale else 0.5f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x38,
        )

        val badgeWidthPx = when {
            bundle.city.isCurrentLocation -> 14.5f * scale
            isXemaActive -> 10.5f * scale
            else -> 0f
        }
        val cityDisplay = TextUtils.ellipsize(
            bundle.city.name,
            cityPaint,
            (availW - badgeWidthPx).coerceAtLeast(24f),
            TextUtils.TruncateAt.END,
        ).toString()

        val cityFm = cityPaint.fontMetrics
        val cityBaselineY = padV - cityFm.ascent
        canvas.drawText(cityDisplay, padH, cityBaselineY, cityPaint)

        val cityMeasuredW = cityPaint.measureText(cityDisplay)
        val badgeCenterY = cityBaselineY + (cityFm.ascent + cityFm.descent) * 0.44f
        if (bundle.city.isCurrentLocation) {
            drawGpsArrow(
                canvas = canvas,
                leftPx = padH + cityMeasuredW + 4.5f * scale,
                centerYPx = badgeCenterY,
                sizePx = 9.5f * scale,
                isTransparent = isTransparent,
                scale = scale,
            )
        } else if (isXemaActive) {
            drawXemaDot(
                canvas = canvas,
                centerXPx = padH + cityMeasuredW + 6.5f * scale,
                centerYPx = badgeCenterY,
                radiusPx = 3.0f * scale,
            )
        }

        // Big temperature tucked tightly right beneath city name (zero bloated top padding!)
        val tempSp = (safeH * 0.315f).coerceIn(42f, 54f)
        val tempPaint = createTextPaint(
            typeface = if (isTransparent) fonts.regular else fonts.light,
            sizePx = tempSp * scale,
            colorArgb = WhiteArgb,
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 6.0f * scale else 2.2f * scale,
            shadowDyPx = if (isTransparent) 1.9f * scale else 0.8f * scale,
            shadowAlpha = if (isTransparent) 0xA8 else 0x38,
            tabular = true,
        )
        val tempText = "${current.temperature.roundToInt()}°"
        val tempBounds = Rect()
        tempPaint.getTextBounds(tempText, 0, tempText.length, tempBounds)
        val cityBottomY = cityBaselineY + cityFm.descent
        val tempTopGap = 2.0f * scale
        // Align visual glyph top (`-tempBounds.top`) cleanly right below city line
        val tempBaselineY = cityBottomY + tempTopGap - tempBounds.top.toFloat()
        canvas.drawText(tempText, padH - 1.5f * scale, tempBaselineY, tempPaint)

        // 2. Bottom cluster anchored cleanly to bottom edge: Icon -> Condition -> High/Low
        val hlSp = (safeH * 0.079f).coerceIn(11.5f, 13.4f)
        val hlPaint = createTextPaint(
            typeface = fonts.semiBold,
            sizePx = hlSp * scale,
            colorArgb = if (isTransparent) WhiteArgb else colorWithAlpha(WhiteArgb, 0.90f),
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.2f * scale else 1.2f * scale,
            shadowDyPx = if (isTransparent) 1.0f * scale else 0.5f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x36,
            tabular = true,
        )

        val fullHighLow = "Màx. $highInt°  Mín. $lowInt°"
        val compactHighLow = "M:$highInt°  m:$lowInt°"
        val highLowText = if (hlPaint.measureText(fullHighLow) <= availW) fullHighLow else compactHighLow
        val hlFm = hlPaint.fontMetrics
        val hlBaselineY = bmpH - padV - hlFm.descent
        canvas.drawText(highLowText, padH, hlBaselineY, hlPaint)

        val condSp = (safeH * 0.084f).coerceIn(12.2f, 14.2f)
        val condPaint = createTextPaint(
            typeface = if (isTransparent) fonts.semiBold else fonts.medium,
            sizePx = condSp * scale,
            colorArgb = if (isTransparent) WhiteArgb else colorWithAlpha(WhiteArgb, 0.96f),
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.4f * scale else 1.2f * scale,
            shadowDyPx = if (isTransparent) 1.0f * scale else 0.5f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x36,
        )
        val condDisplay = TextUtils.ellipsize(
            conditionText,
            condPaint,
            availW,
            TextUtils.TruncateAt.END,
        ).toString()
        val condFm = condPaint.fontMetrics
        val condGap = 2.0f * scale
        val condBaselineY = hlBaselineY + hlFm.ascent - condGap - condFm.descent
        canvas.drawText(condDisplay, padH, condBaselineY, condPaint)

        // Polychrome WMO weather icon cleanly above condition text
        val iconSizePx = ((safeH * 0.145f).coerceIn(19.5f, 24.5f) * scale).roundToInt()
        val iconGap = 3.5f * scale
        val iconBottomY = condBaselineY + condFm.ascent - iconGap
        // Guarantee icon never overlaps big temp on ultra-short cells
        val minIconTopY = tempBaselineY + tempBounds.bottom + 2.5f * scale
        val iconTopY = (iconBottomY - iconSizePx).coerceAtLeast(minIconTopY)
        drawWeatherDrawable(
            context = context,
            canvas = canvas,
            resId = weatherInfo.iconRes,
            leftPx = padH,
            topPx = iconTopY,
            sizePx = iconSizePx,
            withDropShadow = isTransparent,
            scale = scale,
        )

        return bitmap
    }

    /**
     * Renders the 1:1 Apple Weather `4×2` Medium Widget at exact `(widthDp, heightDp)` dimensions:
     * Top split row (City + Big Temp | Icon + Condition + High/Low) + subtle hairline divider +
     * full-width 6 upcoming hours evenly spaced across the bottom with zero wasted chasm!
     */
    fun renderMediumWidgetBitmap(
        context: Context,
        bundle: WeatherBundle?,
        style: WidgetBackgroundStyle,
        widthDp: Float,
        heightDp: Float,
    ): Bitmap {
        val safeW = widthDp.coerceIn(210f, 520f)
        val safeH = heightDp.coerceIn(105f, 300f)
        val scale = computeSafeRenderScale(context, safeW, safeH)
        val bmpW = (safeW * scale).roundToInt().coerceAtLeast(240)
        val bmpH = (safeH * scale).roundToInt().coerceAtLeast(120)

        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val fonts = loadFonts(context)
        drawWidgetBackdrop(
            canvas = canvas,
            widthPx = bmpW.toFloat(),
            heightPx = bmpH.toFloat(),
            scale = scale,
            style = style,
            bundle = bundle,
        )

        if (bundle == null) {
            drawEmptyContent(
                context = context,
                canvas = canvas,
                widthPx = bmpW.toFloat(),
                heightPx = bmpH.toFloat(),
                scale = scale,
                style = style,
                fonts = fonts,
                compact = false,
            )
            return bitmap
        }

        val isTransparent = style == WidgetBackgroundStyle.TRANSPARENT
        val current = bundle.current
        val weatherInfo = WmoWeatherMapper.map(current.conditionWmoCode, current.isDay)
        val conditionText = context.getString(weatherInfo.descriptionRes)
        val today = bundle.daily.firstOrNull()
        val highInt = (today?.tempMax ?: current.temperature).roundToInt()
        val lowInt = (today?.tempMin ?: current.temperature).roundToInt()
        val isXemaActive = bundle.xemaTelemetry?.isActiveOverride == true || current.isXemaOverride

        val padH = (safeW * 0.048f).coerceIn(13f, 18f) * scale
        val padV = (safeH * 0.072f).coerceIn(9.5f, 14f) * scale
        val availW = (bmpW - padH * 2f).coerceAtLeast(120f)

        // ---- TOP SPLIT ROW ----
        val citySp = (safeH * 0.102f).coerceIn(15.0f, 17.5f)
        val cityPaint = createTextPaint(
            typeface = fonts.semiBold,
            sizePx = citySp * scale,
            colorArgb = WhiteArgb,
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.5f * scale else 1.5f * scale,
            shadowDyPx = if (isTransparent) 1.1f * scale else 0.5f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x38,
        )

        val leftMaxW = availW * 0.50f
        val badgeW = when {
            bundle.city.isCurrentLocation -> 15f * scale
            isXemaActive -> 11f * scale
            else -> 0f
        }
        val cityDisplay = TextUtils.ellipsize(
            bundle.city.name,
            cityPaint,
            (leftMaxW - badgeW).coerceAtLeast(40f),
            TextUtils.TruncateAt.END,
        ).toString()

        val cityFm = cityPaint.fontMetrics
        val cityBaselineY = padV - cityFm.ascent
        canvas.drawText(cityDisplay, padH, cityBaselineY, cityPaint)

        val cityMeasuredW = cityPaint.measureText(cityDisplay)
        val badgeCenterY = cityBaselineY + (cityFm.ascent + cityFm.descent) * 0.44f
        if (bundle.city.isCurrentLocation) {
            drawGpsArrow(
                canvas = canvas,
                leftPx = padH + cityMeasuredW + 4.5f * scale,
                centerYPx = badgeCenterY,
                sizePx = 9.8f * scale,
                isTransparent = isTransparent,
                scale = scale,
            )
        } else if (isXemaActive) {
            drawXemaDot(
                canvas = canvas,
                centerXPx = padH + cityMeasuredW + 6.5f * scale,
                centerYPx = badgeCenterY,
                radiusPx = 3.1f * scale,
            )
        }

        // Top-Left: Big thin/light temperature directly underneath city name
        val tempSp = (safeH * 0.270f).coerceIn(37f, 48f)
        val tempPaint = createTextPaint(
            typeface = if (isTransparent) fonts.regular else fonts.light,
            sizePx = tempSp * scale,
            colorArgb = WhiteArgb,
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 5.8f * scale else 2.0f * scale,
            shadowDyPx = if (isTransparent) 1.8f * scale else 0.8f * scale,
            shadowAlpha = if (isTransparent) 0xA8 else 0x38,
            tabular = true,
        )
        val tempText = "${current.temperature.roundToInt()}°"
        val tempBounds = Rect()
        tempPaint.getTextBounds(tempText, 0, tempText.length, tempBounds)
        val tempBaselineY = cityBaselineY + cityFm.descent + 1.5f * scale - tempBounds.top.toFloat()
        canvas.drawText(tempText, padH - 1.5f * scale, tempBaselineY, tempPaint)
        val leftClusterBottomY = tempBaselineY + tempBounds.bottom

        // Top-Right (right-aligned): Polychrome WMO Icon -> Condition -> High/Low
        val rightEdgeX = bmpW - padH
        val rightMaxW = availW * 0.54f
        val rightIconPx = ((safeH * 0.150f).coerceIn(21f, 26.5f) * scale).roundToInt()

        val condSp = (safeH * 0.082f).coerceIn(12.2f, 14.0f)
        val condPaint = createTextPaint(
            typeface = if (isTransparent) fonts.semiBold else fonts.medium,
            sizePx = condSp * scale,
            colorArgb = if (isTransparent) WhiteArgb else colorWithAlpha(WhiteArgb, 0.96f),
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.4f * scale else 1.2f * scale,
            shadowDyPx = if (isTransparent) 1.0f * scale else 0.5f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x36,
        )
        val condDisplay = TextUtils.ellipsize(
            conditionText,
            condPaint,
            rightMaxW,
            TextUtils.TruncateAt.END,
        ).toString()

        val hlSp = (safeH * 0.076f).coerceIn(11.4f, 13.0f)
        val hlPaint = createTextPaint(
            typeface = if (isTransparent) fonts.semiBold else fonts.medium,
            sizePx = hlSp * scale,
            colorArgb = if (isTransparent) WhiteArgb else colorWithAlpha(WhiteArgb, 0.88f),
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.2f * scale else 1.2f * scale,
            shadowDyPx = if (isTransparent) 1.0f * scale else 0.5f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x36,
            tabular = true,
        )
        val fullHighLow = "Màx. $highInt°  Mín. $lowInt°"
        val hlDisplay = if (hlPaint.measureText(fullHighLow) <= rightMaxW) {
            fullHighLow
        } else {
            "M:$highInt°  m:$lowInt°"
        }

        val condFm = condPaint.fontMetrics
        val hlFm = hlPaint.fontMetrics
        val hlBaselineY = leftClusterBottomY
        val condBaselineY = hlBaselineY + hlFm.ascent - 1.8f * scale - condFm.descent
        val rightIconTopY = (condBaselineY + condFm.ascent - 3.0f * scale - rightIconPx)
            .coerceAtLeast(padV - 1.5f * scale)

        drawWeatherDrawable(
            context = context,
            canvas = canvas,
            resId = weatherInfo.iconRes,
            leftPx = rightEdgeX - rightIconPx,
            topPx = rightIconTopY,
            sizePx = rightIconPx,
            withDropShadow = isTransparent,
            scale = scale,
        )

        val condW = condPaint.measureText(condDisplay)
        canvas.drawText(condDisplay, rightEdgeX - condW, condBaselineY, condPaint)

        val hlW = hlPaint.measureText(hlDisplay)
        canvas.drawText(hlDisplay, rightEdgeX - hlW, hlBaselineY, hlPaint)

        // ---- SUBTLE HAIRLINE DIVIDER + 6 UPCOMING HOURS STRIP ----
        val nowEpoch = System.currentTimeMillis() / 1000L
        val upcomingHours = selectSixUpcomingHours(bundle.hourly, nowEpoch)
        if (upcomingHours.isNotEmpty()) {
            val topSectionEndY = maxOf(leftClusterBottomY, hlBaselineY + hlFm.descent)
            val bottomAvailableTopY = topSectionEndY + 5.5f * scale
            val dividerY = bottomAvailableTopY + 1.5f * scale

            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isTransparent) 0x52FFFFFF else 0x2BFFFFFF
                strokeWidth = (0.75f * scale).coerceAtLeast(1f)
                if (isTransparent) {
                    setShadowLayer(2f * scale, 0f, 0.8f * scale, 0x80000000.toInt())
                }
            }
            canvas.drawLine(padH, dividerY, bmpW - padH, dividerY, dividerPaint)

            val stripTopY = dividerY + 5.5f * scale
            val stripBottomY = bmpH - padV

            val anyPrecip = upcomingHours.any { it.precipProbability >= 20 }
            val hourSp = (safeH * 0.074f).coerceIn(11.0f, 12.6f)
            val precipSp = (safeH * 0.062f).coerceIn(9.5f, 10.6f)
            val slotTempSp = (safeH * 0.090f).coerceIn(13.5f, 15.5f)

            val hourPaint = createTextPaint(
                typeface = fonts.semiBold,
                sizePx = hourSp * scale,
                colorArgb = if (isTransparent) WhiteArgb else colorWithAlpha(WhiteArgb, 0.82f),
                isTransparent = isTransparent,
                shadowRadiusPx = if (isTransparent) 3.0f * scale else 1.0f * scale,
                shadowDyPx = if (isTransparent) 0.9f * scale else 0.4f * scale,
                shadowAlpha = if (isTransparent) 0xB8 else 0x30,
                tabular = true,
            )
            val precipPaint = createTextPaint(
                typeface = fonts.bold,
                sizePx = precipSp * scale,
                colorArgb = CyanPrecipArgb,
                isTransparent = isTransparent,
                shadowRadiusPx = if (isTransparent) 3.0f * scale else 1.2f * scale,
                shadowDyPx = if (isTransparent) 0.9f * scale else 0.4f * scale,
                shadowAlpha = if (isTransparent) 0xC8 else 0x40,
                tabular = true,
            )
            val slotTempPaint = createTextPaint(
                typeface = fonts.semiBold,
                sizePx = slotTempSp * scale,
                colorArgb = WhiteArgb,
                isTransparent = isTransparent,
                shadowRadiusPx = if (isTransparent) 3.2f * scale else 1.2f * scale,
                shadowDyPx = if (isTransparent) 1.0f * scale else 0.4f * scale,
                shadowAlpha = if (isTransparent) 0xB8 else 0x36,
                tabular = true,
            )

            val hourFm = hourPaint.fontMetrics
            val precipFm = precipPaint.fontMetrics
            val slotTempFm = slotTempPaint.fontMetrics

            val hourBaselineY = stripTopY - hourFm.ascent
            val slotTempBaselineY = stripBottomY - slotTempFm.descent
            val precipHeightPx = if (anyPrecip) (precipFm.descent - precipFm.ascent) + 1.0f * scale else 0f

            val middleStartY = hourBaselineY + hourFm.descent + 1.5f * scale
            val middleEndY = slotTempBaselineY + slotTempFm.ascent - 1.5f * scale - precipHeightPx
            val middleSpace = (middleEndY - middleStartY).coerceAtLeast(16f * scale)
            val hourlyIconPx = minOf(
                ((safeH * 0.138f).coerceIn(19f, 23.5f) * scale),
                middleSpace,
            ).roundToInt().coerceAtLeast(14)

            val iconTopY = middleStartY + (middleSpace - hourlyIconPx) * 0.5f
            val precipBaselineY = slotTempBaselineY + slotTempFm.ascent - 1.5f * scale - precipFm.descent

            val zone = safeZoneId(bundle.city.timezone)
            val colCount = upcomingHours.size
            val colWidth = availW / colCount.toFloat()

            upcomingHours.forEachIndexed { idx, hour ->
                val centerX = padH + colWidth * (idx + 0.5f)

                val hourLabel = formatMediumHourLabel(hour, zone)
                val hw = hourPaint.measureText(hourLabel)
                canvas.drawText(hourLabel, centerX - hw * 0.5f, hourBaselineY, hourPaint)

                val iconRes = WmoWeatherMapper.iconResFor(hour.weatherCode, hour.isDay)
                drawWeatherDrawable(
                    context = context,
                    canvas = canvas,
                    resId = iconRes,
                    leftPx = centerX - hourlyIconPx * 0.5f,
                    topPx = iconTopY,
                    sizePx = hourlyIconPx,
                    withDropShadow = isTransparent,
                    scale = scale,
                )

                if (hour.precipProbability >= 20) {
                    val pText = "${hour.precipProbability}%"
                    val pw = precipPaint.measureText(pText)
                    canvas.drawText(pText, centerX - pw * 0.5f, precipBaselineY, precipPaint)
                }

                val tText = "${hour.temperature.roundToInt()}°"
                val tw = slotTempPaint.measureText(tText)
                canvas.drawText(tText, centerX - tw * 0.5f, slotTempBaselineY, slotTempPaint)
            }
        }

        return bitmap
    }

    private fun drawWidgetBackdrop(
        canvas: Canvas,
        widthPx: Float,
        heightPx: Float,
        scale: Float,
        style: WidgetBackgroundStyle,
        bundle: WeatherBundle?,
    ) {
        if (style == WidgetBackgroundStyle.TRANSPARENT) return

        val cornerRadiusPx = WIDGET_CORNER_RADIUS_DP * scale
        val rect = RectF(0f, 0f, widthPx, heightPx)
        val clipPath = Path().apply {
            addRoundRect(rect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)

        when (style) {
            WidgetBackgroundStyle.FROSTED_GLASS -> {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        0f,
                        heightPx,
                        intArrayOf(0x64121E34, 0x560C1528),
                        null,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(rect, bgPaint)

                // Soft frosted upper specular sheen
                val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        widthPx * 0.5f,
                        heightPx * 0.6f,
                        intArrayOf(0x1EFFFFFF, 0x00FFFFFF),
                        null,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(rect, sheenPaint)
            }

            WidgetBackgroundStyle.DYNAMIC_SKY -> {
                val (colors, condition) = resolveSkyPalette(bundle)
                val argbColors = IntArray(colors.size) { colors[it].toArgb() }
                val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        0f,
                        heightPx,
                        argbColors,
                        null,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(rect, skyPaint)

                // Authentic atmospheric detail: subtle warm sun halo by day, crisp starlight by night
                if (condition == WeatherVisualCondition.CLEAR_DAY ||
                    condition == WeatherVisualCondition.PARTLY_CLOUDY_DAY
                ) {
                    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            widthPx * 0.85f,
                            heightPx * 0.14f,
                            maxOf(widthPx, heightPx) * 0.65f,
                            intArrayOf(0x28FFF7DE, 0x00FFF7DE),
                            null,
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.drawRect(rect, haloPaint)
                } else if (condition == WeatherVisualCondition.CLEAR_NIGHT ||
                    condition == WeatherVisualCondition.PARTLY_CLOUDY_NIGHT
                ) {
                    val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
                    val starCoords = floatArrayOf(
                        0.16f, 0.14f, 0.55f,
                        0.38f, 0.09f, 0.38f,
                        0.62f, 0.19f, 0.60f,
                        0.82f, 0.11f, 0.45f,
                        0.91f, 0.28f, 0.34f,
                        0.26f, 0.30f, 0.30f,
                        0.73f, 0.07f, 0.52f,
                    )
                    var i = 0
                    while (i + 2 < starCoords.size) {
                        val sx = widthPx * starCoords[i]
                        val sy = heightPx * starCoords[i + 1]
                        val alpha = (starCoords[i + 2] * 255f).roundToInt().coerceIn(0, 255)
                        starPaint.color = (alpha shl 24) or 0xE8F1FF
                        canvas.drawCircle(sx, sy, 0.9f * scale, starPaint)
                        i += 3
                    }
                }
            }

            WidgetBackgroundStyle.TRANSPARENT -> Unit
        }

        canvas.restore()

        // Crisp 1dp hairline rim on glass & dynamic sky cards
        val borderWidth = (if (style == WidgetBackgroundStyle.FROSTED_GLASS) 1.0f else 0.75f) * scale
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = borderWidth
            color = if (style == WidgetBackgroundStyle.FROSTED_GLASS) 0x3DFFFFFF else 0x24FFFFFF
        }
        val inset = borderWidth * 0.5f
        canvas.drawRoundRect(
            RectF(inset, inset, widthPx - inset, heightPx - inset),
            cornerRadiusPx - inset,
            cornerRadiusPx - inset,
            borderPaint,
        )
    }

    private fun drawEmptyContent(
        context: Context,
        canvas: Canvas,
        widthPx: Float,
        heightPx: Float,
        scale: Float,
        style: WidgetBackgroundStyle,
        fonts: WidgetFonts,
        compact: Boolean,
    ) {
        val isTransparent = style == WidgetBackgroundStyle.TRANSPARENT
        val iconPx = ((if (compact) 30f else 34f) * scale).roundToInt()
        val titlePaint = createTextPaint(
            typeface = fonts.semiBold,
            sizePx = (if (compact) 15f else 17f) * scale,
            colorArgb = WhiteArgb,
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.5f * scale else 1.2f * scale,
            shadowDyPx = if (isTransparent) 1.0f * scale else 0.5f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x36,
        )
        val subPaint = createTextPaint(
            typeface = fonts.medium,
            sizePx = (if (compact) 11.5f else 12.5f) * scale,
            colorArgb = if (isTransparent) WhiteArgb else colorWithAlpha(WhiteArgb, 0.80f),
            isTransparent = isTransparent,
            shadowRadiusPx = if (isTransparent) 3.0f * scale else 1.0f * scale,
            shadowDyPx = if (isTransparent) 0.9f * scale else 0.4f * scale,
            shadowAlpha = if (isTransparent) 0xB8 else 0x30,
        )

        val title = context.getString(R.string.app_name)
        val subtitle = if (compact) "Obre Temps" else context.getString(R.string.widget_empty)

        val titleH = titlePaint.fontMetrics.let { it.descent - it.ascent }
        val subH = subPaint.fontMetrics.let { it.descent - it.ascent }
        val totalH = iconPx + 6f * scale + titleH + 3f * scale + subH
        val startY = (heightPx - totalH) * 0.5f

        drawWeatherDrawable(
            context = context,
            canvas = canvas,
            resId = R.drawable.ic_weather_partly_cloudy_day,
            leftPx = (widthPx - iconPx) * 0.5f,
            topPx = startY,
            sizePx = iconPx,
            withDropShadow = isTransparent,
            scale = scale,
        )

        val titleW = titlePaint.measureText(title)
        val titleBaselineY = startY + iconPx + 6f * scale - titlePaint.fontMetrics.ascent
        canvas.drawText(title, (widthPx - titleW) * 0.5f, titleBaselineY, titlePaint)

        val ellipsizedSub = TextUtils.ellipsize(
            subtitle,
            subPaint,
            (widthPx - 24f * scale).coerceAtLeast(40f),
            TextUtils.TruncateAt.END,
        ).toString()
        val subW = subPaint.measureText(ellipsizedSub)
        val subBaselineY = titleBaselineY + titlePaint.fontMetrics.descent + 3f * scale - subPaint.fontMetrics.ascent
        canvas.drawText(ellipsizedSub, (widthPx - subW) * 0.5f, subBaselineY, subPaint)
    }

    private fun drawWeatherDrawable(
        context: Context,
        canvas: Canvas,
        @DrawableRes resId: Int,
        leftPx: Float,
        topPx: Float,
        sizePx: Int,
        withDropShadow: Boolean,
        scale: Float,
    ) {
        val drawable = ContextCompat.getDrawable(context, resId)?.mutate() ?: return
        val safeSize = sizePx.coerceAtLeast(8)

        if (!withDropShadow) {
            val l = leftPx.roundToInt()
            val t = topPx.roundToInt()
            drawable.setBounds(l, t, l + safeSize, t + safeSize)
            drawable.draw(canvas)
            return
        }

        // Render icon offscreen so we can draw a crisp blurred alpha drop shadow beneath it
        val iconBmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val iconCanvas = Canvas(iconBmp)
        drawable.setBounds(0, 0, safeSize, safeSize)
        drawable.draw(iconCanvas)

        val shadowAlpha = runCatching { iconBmp.extractAlpha() }.getOrNull()
        if (shadowAlpha != null) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x8F000000.toInt()
                maskFilter = BlurMaskFilter((2.8f * scale).coerceAtLeast(1.5f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawBitmap(shadowAlpha, leftPx, topPx + 1.4f * scale, shadowPaint)
            shadowAlpha.recycle()
        }
        canvas.drawBitmap(iconBmp, leftPx, topPx, null)
        iconBmp.recycle()
    }

    private fun drawGpsArrow(
        canvas: Canvas,
        leftPx: Float,
        centerYPx: Float,
        sizePx: Float,
        isTransparent: Boolean,
        scale: Float,
    ) {
        val half = sizePx * 0.5f
        val top = centerYPx - half
        val path = Path().apply {
            // Classic iOS north-east navigation arrow (`location.fill`)
            moveTo(leftPx, top + sizePx * 0.47f)
            lineTo(leftPx + sizePx, top)
            lineTo(leftPx + sizePx * 0.53f, top + sizePx)
            lineTo(leftPx + sizePx * 0.45f, top + sizePx * 0.55f)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = WhiteArgb
            style = Paint.Style.FILL
            if (isTransparent) {
                setShadowLayer(2.6f * scale, 0f, 1.0f * scale, 0xB8000000.toInt())
            }
        }
        canvas.drawPath(path, paint)
    }

    private fun drawXemaDot(
        canvas: Canvas,
        centerXPx: Float,
        centerYPx: Float,
        radiusPx: Float,
    ) {
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x555AC8FA
            style = Paint.Style.FILL
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CyanPrecipArgb
            style = Paint.Style.FILL
        }
        canvas.drawCircle(centerXPx, centerYPx, radiusPx * 1.75f, haloPaint)
        canvas.drawCircle(centerXPx, centerYPx, radiusPx, corePaint)
    }

    private fun resolveSkyPalette(bundle: WeatherBundle?): Pair<List<Color>, WeatherVisualCondition> {
        if (bundle == null) return FallbackSkyColors to WeatherVisualCondition.CLEAR_NIGHT
        val nowEpoch = System.currentTimeMillis() / 1000L
        val current = bundle.current
        val condition = WmoWeatherMapper.visualConditionFor(current.conditionWmoCode, current.isDay)
        val solarElev = computeSolarElevationNormalized(
            nowEpochSeconds = nowEpoch,
            sunriseEpochSeconds = current.sunriseEpochSeconds,
            sunsetEpochSeconds = current.sunsetEpochSeconds,
        )
        return weatherCardGradientColors(condition, solarElev) to condition
    }

    private fun selectSixUpcomingHours(
        hourly: List<HourlyForecast>,
        nowEpochSeconds: Long,
    ): List<HourlyForecast> {
        if (hourly.isEmpty()) return emptyList()
        val upcoming = hourly.filter { it.epochSeconds >= nowEpochSeconds - 1_800L }
        return when {
            upcoming.size >= 6 -> upcoming.take(6)
            upcoming.isNotEmpty() -> upcoming
            else -> hourly.takeLast(6)
        }
    }

    private fun formatMediumHourLabel(hour: HourlyForecast, zone: ZoneId): String {
        val raw = hour.localHourLabel.trim()
        if (raw.isNotEmpty() && raw.all { it.isDigit() }) {
            return "${raw}h"
        }
        if (hour.epochSeconds > 0L) {
            return runCatching {
                val h = Instant.ofEpochSecond(hour.epochSeconds).atZone(zone).format(HourFormatter24)
                "${h}h"
            }.getOrDefault(raw)
        }
        return raw
    }

    private fun safeZoneId(timezone: String): ZoneId =
        runCatching { ZoneId.of(timezone) }.getOrElse { ZoneId.systemDefault() }

    private fun computeSafeRenderScale(context: Context, widthDp: Float, heightDp: Float): Float {
        val targetDensity = context.resources.displayMetrics.density.coerceIn(2.0f, 3.0f)
        val estimatedPixels = (widthDp * targetDensity) * (heightDp * targetDensity)
        return if (estimatedPixels > MAX_BITMAP_PIXELS) {
            (targetDensity * sqrt(MAX_BITMAP_PIXELS / estimatedPixels)).coerceAtLeast(1.35f)
        } else {
            targetDensity
        }
    }

    private fun createTextPaint(
        typeface: Typeface,
        sizePx: Float,
        colorArgb: Int,
        isTransparent: Boolean,
        shadowRadiusPx: Float,
        shadowDyPx: Float,
        shadowAlpha: Int,
        tabular: Boolean = false,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.typeface = typeface
        this.textSize = sizePx
        this.color = colorArgb
        if (tabular) {
            fontFeatureSettings = "tnum"
        }
        if (shadowRadiusPx > 0f && shadowAlpha > 0) {
            val shadowColor = (shadowAlpha.coerceIn(0, 255) shl 24)
            setShadowLayer(shadowRadiusPx, 0f, shadowDyPx, shadowColor)
        }
        // Subtle crispness boost on transparent surfaces
        if (isTransparent) {
            isFakeBoldText = false
        }
    }

    private fun colorWithAlpha(argb: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt()
        return (a shl 24) or (argb and 0x00FFFFFF)
    }

    private fun loadFonts(context: Context): WidgetFonts {
        val light = runCatching { ResourcesCompat.getFont(context, R.font.font_light) }.getOrNull()
            ?: Typeface.create("sans-serif-light", Typeface.NORMAL)
        val regular = runCatching { ResourcesCompat.getFont(context, R.font.font_regular) }.getOrNull()
            ?: Typeface.DEFAULT
        val medium = runCatching { ResourcesCompat.getFont(context, R.font.font_medium) }.getOrNull()
            ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val semiBold = runCatching { ResourcesCompat.getFont(context, R.font.font_semibold) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD
        val bold = runCatching { ResourcesCompat.getFont(context, R.font.font_bold) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD
        return WidgetFonts(
            light = light,
            regular = regular,
            medium = medium,
            semiBold = semiBold,
            bold = bold,
        )
    }

    private data class WidgetFonts(
        val light: Typeface,
        val regular: Typeface,
        val medium: Typeface,
        val semiBold: Typeface,
        val bold: Typeface,
    )
}
