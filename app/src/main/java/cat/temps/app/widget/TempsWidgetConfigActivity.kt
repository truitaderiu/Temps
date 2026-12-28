package cat.temps.app.widget

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cat.temps.app.TempsApplication
import cat.temps.app.domain.model.SavedCity
import cat.temps.app.domain.model.WeatherBundle
import cat.temps.app.domain.repository.LocationProvider
import cat.temps.app.ui.theme.TempsColors
import cat.temps.app.ui.theme.TempsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ConfigBgTop = Color(0xFF091326)
private val ConfigBgBottom = Color(0xFF0F1E3A)
private val ConfigCardBg = Color(0x38192B4D)
private val ConfigBorder = Color(0x2EFFFFFF)
private val ConfigAccentBlue = Color(0xFF0A84FF)

private enum class PreviewWallpaper(val label: String) {
    NIGHT("Nit"),
    SUNSET("Capvespre"),
    BRIGHT("Clar"),
}

/**
 * Jetpack Compose dark-glass configuration activity for both `2×2` Small and `4×2` Medium
 * Temps home screen widgets (also reconfigurable anytime via launcher widget settings).
 *
 * Allows choosing:
 * 1. **Fons del giny**: `Transparent`, `Vidre translúcid`, or `Cel dinàmic (Apple)` with a live
 *    WYSIWYG widget preview rendered directly over selectable simulated wallpapers.
 * 2. **Ubicació**: `Ubicació actual` (follows primary/GPS city) or any saved city.
 */
class TempsWidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android AppWidget contract: default to CANCELED if user exits before confirming
        setResult(Activity.RESULT_CANCELED)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val providerClassName = runCatching {
            AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider?.className
        }.getOrNull()
        val isSmallWidget = providerClassName == TempsSmallWidgetReceiver::class.java.name
        val defaultStyle = if (isSmallWidget) {
            WidgetBackgroundStyle.TRANSPARENT
        } else {
            WidgetBackgroundStyle.DYNAMIC_SKY
        }

        val initialConfig = TempsWidgetPreferences.getConfig(
            context = this,
            appWidgetId = appWidgetId,
            defaultBackground = defaultStyle,
        )

        val appContainer = (application as TempsApplication).appContainer

        setContent {
            TempsTheme {
                WidgetConfigScreen(
                    isSmallWidget = isSmallWidget,
                    initialConfig = initialConfig,
                    savedCitiesFlow = appContainer.weatherRepository.observeSavedCities(),
                    locationProvider = appContainer.locationProvider,
                    onLoadBundle = { selectedCityId, cities ->
                        val cached = TempsWidgetRenderer.loadWeatherForWidget(
                            context = applicationContext,
                            configuredCityId = selectedCityId,
                        )
                        if (cached != null) {
                            cached
                        } else {
                            // Attempt lightweight fetch if user picked a saved city not cached yet
                            val targetCity = if (!selectedCityId.isNullOrBlank()) {
                                cities.firstOrNull { it.id == selectedCityId }
                            } else {
                                cities.sortedWith(
                                    compareByDescending<SavedCity> { it.isCurrentLocation }
                                        .thenBy { it.sortOrder },
                                ).firstOrNull()
                            }
                            if (targetCity != null) {
                                appContainer.weatherRepository.getWeather(
                                    city = targetCity,
                                    forceRefresh = false,
                                ).getOrNull()
                            } else {
                                null
                            }
                        }
                    },
                    onSave = { finalConfig ->
                        TempsWidgetPreferences.saveConfig(
                            context = applicationContext,
                            appWidgetId = appWidgetId,
                            config = finalConfig,
                        )
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val manager = GlanceAppWidgetManager(applicationContext)
                                val glanceId = manager.getGlanceIdBy(appWidgetId)
                                if (isSmallWidget) {
                                    TempsSmallWidget().update(applicationContext, glanceId)
                                } else {
                                    TempsWidget().update(applicationContext, glanceId)
                                }
                            }.onFailure {
                                runCatching {
                                    if (isSmallWidget) {
                                        TempsSmallWidget().updateAll(applicationContext)
                                    } else {
                                        TempsWidget().updateAll(applicationContext)
                                    }
                                }
                            }
                        }
                        val resultIntent = Intent().putExtra(
                            AppWidgetManager.EXTRA_APPWIDGET_ID,
                            appWidgetId,
                        )
                        setResult(Activity.RESULT_OK, resultIntent)
                        finish()
                    },
                    onCancel = { finish() },
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    isSmallWidget: Boolean,
    initialConfig: WidgetInstanceConfig,
    savedCitiesFlow: kotlinx.coroutines.flow.Flow<List<SavedCity>>,
    locationProvider: LocationProvider,
    onLoadBundle: suspend (cityId: String?, cities: List<SavedCity>) -> WeatherBundle?,
    onSave: suspend (WidgetInstanceConfig) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedCities by savedCitiesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedStyle by remember { mutableStateOf(initialConfig.backgroundStyle) }
    var selectedCityId by remember { mutableStateOf(initialConfig.cityId) }
    var previewWallpaper by remember { mutableStateOf(PreviewWallpaper.SUNSET) }
    var previewBundle by remember { mutableStateOf<WeatherBundle?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var hasForegroundLocation by remember { mutableStateOf(locationProvider.hasLocationPermission()) }
    var hasBackgroundLocation by remember { mutableStateOf(locationProvider.hasBackgroundLocationPermission()) }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasBackgroundLocation = granted || locationProvider.hasBackgroundLocationPermission()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasForegroundLocation = locationProvider.hasLocationPermission()
        hasBackgroundLocation = locationProvider.hasBackgroundLocationPermission()
    }

    LaunchedEffect(selectedCityId, savedCities) {
        previewBundle = withContext(Dispatchers.IO) {
            onLoadBundle(selectedCityId, savedCities)
        }
    }

    val previewBitmap = remember(previewBundle, selectedStyle, isSmallWidget) {
        if (isSmallWidget) {
            TempsWidgetRenderer.renderSmallWidgetBitmap(
                context = context,
                bundle = previewBundle,
                style = selectedStyle,
                widthDp = 164f,
                heightDp = 164f,
            ).asImageBitmap()
        } else {
            TempsWidgetRenderer.renderMediumWidgetBitmap(
                context = context,
                bundle = previewBundle,
                style = selectedStyle,
                widthDp = 328f,
                heightDp = 158f,
            ).asImageBitmap()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ConfigBgTop, ConfigBgBottom),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isSmallWidget) "Giny Temps (2×2)" else "Giny Temps (4×2)",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 21.sp,
                        ),
                        color = TempsColors.TextPrimary,
                    )
                    Text(
                        text = "Personalitza l'aspecte i la ubicació",
                        style = MaterialTheme.typography.bodySmall,
                        color = TempsColors.TextSecondary,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.75.dp, ConfigBorder, CircleShape)
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel·la",
                        tint = TempsColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Scrollable preview + configuration sections
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Live WYSIWYG Widget Preview over selectable simulated wallpaper
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "PREVISUALITZACIÓ",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 0.8.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = TempsColors.TextTertiary,
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PreviewWallpaper.entries.forEach { wp ->
                                val active = previewWallpaper == wp
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (active) Color.White.copy(alpha = 0.22f)
                                            else Color.White.copy(alpha = 0.08f),
                                        )
                                        .border(
                                            0.75.dp,
                                            if (active) Color.White.copy(alpha = 0.45f) else ConfigBorder,
                                            CircleShape,
                                        )
                                        .clickable { previewWallpaper = wp }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = wp.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (active) Color.White else TempsColors.TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(216.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .border(1.dp, ConfigBorder, RoundedCornerShape(26.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SimulatedWallpaperBackdrop(
                            wallpaper = previewWallpaper,
                            modifier = Modifier.fillMaxSize(),
                        )

                        if (isSmallWidget) {
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = "Previsualització giny 2×2",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.size(164.dp),
                            )
                        } else {
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = "Previsualització giny 4×2",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(158.dp),
                            )
                        }
                    }
                }

                // Section 1: Fons del giny
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "FONS DEL WIDGET",
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = TempsColors.TextTertiary,
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(ConfigCardBg)
                            .border(1.dp, ConfigBorder, RoundedCornerShape(20.dp)),
                    ) {
                        BackgroundOptionRow(
                            title = "Transparent",
                            subtitle = "Sense fons, amb ombra nítida sobre qualsevol pantalla",
                            icon = Icons.Rounded.Visibility,
                            selected = selectedStyle == WidgetBackgroundStyle.TRANSPARENT,
                            onClick = { selectedStyle = WidgetBackgroundStyle.TRANSPARENT },
                        )
                        ConfigDivider()
                        BackgroundOptionRow(
                            title = "Vidre translúcid",
                            subtitle = "Fons fosc esmerilat subtil amb vora fina",
                            icon = Icons.Rounded.BlurOn,
                            selected = selectedStyle == WidgetBackgroundStyle.FROSTED_GLASS,
                            onClick = { selectedStyle = WidgetBackgroundStyle.FROSTED_GLASS },
                        )
                        ConfigDivider()
                        BackgroundOptionRow(
                            title = "Cel dinàmic (Apple)",
                            subtitle = "Degradat atmosfèric adaptat al temps i a l'hora solar",
                            icon = Icons.Rounded.AutoAwesome,
                            selected = selectedStyle == WidgetBackgroundStyle.DYNAMIC_SKY,
                            onClick = { selectedStyle = WidgetBackgroundStyle.DYNAMIC_SKY },
                        )
                    }
                }

                // Section 2: Ubicació
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "UBICACIÓ",
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = TempsColors.TextTertiary,
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(ConfigCardBg)
                            .border(1.dp, ConfigBorder, RoundedCornerShape(20.dp)),
                    ) {
                        CityOptionRow(
                            title = "Ubicació actual",
                            subtitle = "Segueix automàticament la ubicació principal o GPS",
                            isGps = true,
                            selected = selectedCityId == null,
                            onClick = { selectedCityId = null },
                        )

                        val explicitCities = savedCities.filterNot { it.isCurrentLocation }
                        explicitCities.forEach { city ->
                            ConfigDivider()
                            val locationDetail = listOf(city.region, city.country)
                                .filter { it.isNotBlank() }
                                .distinct()
                                .joinToString(" · ")
                            CityOptionRow(
                                title = city.name,
                                subtitle = locationDetail,
                                isGps = false,
                                selected = selectedCityId == city.id,
                                onClick = { selectedCityId = city.id },
                            )
                        }
                    }

                    if (selectedCityId == null && hasForegroundLocation && !hasBackgroundLocation) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(ConfigAccentBlue.copy(alpha = 0.14f))
                                .border(
                                    1.dp,
                                    ConfigAccentBlue.copy(alpha = 0.35f),
                                    RoundedCornerShape(16.dp),
                                )
                                .clickable {
                                    bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = ConfigAccentBlue,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ubicació en segon pla",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                    ),
                                    color = Color.White,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Activa «Permet sempre» perquè el giny actualitzi la població automàticament.",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp,
                                    ),
                                    color = TempsColors.TextSecondary,
                                )
                            }
                            Text(
                                text = "Activa",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                ),
                                color = ConfigAccentBlue,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }

            // Bottom confirm bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ConfigAccentBlue)
                        .clickable(enabled = !isSaving) {
                            isSaving = true
                            scope.launch {
                                onSave(
                                    WidgetInstanceConfig(
                                        backgroundStyle = selectedStyle,
                                        cityId = selectedCityId,
                                    ),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.2.dp,
                            color = Color.White,
                        )
                    } else {
                        Text(
                            text = "Aplica el giny",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                            ),
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimulatedWallpaperBackdrop(
    wallpaper: PreviewWallpaper,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        when (wallpaper) {
            PreviewWallpaper.NIGHT -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF0A1228),
                            Color(0xFF1A2952),
                            Color(0xFF2B2246),
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h),
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x554E7BFF), Color.Transparent),
                        center = Offset(w * 0.22f, h * 0.25f),
                        radius = w * 0.55f,
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x44A855F7), Color.Transparent),
                        center = Offset(w * 0.80f, h * 0.78f),
                        radius = w * 0.50f,
                    ),
                )
            }

            PreviewWallpaper.SUNSET -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF1C386E),
                            Color(0xFF8C537A),
                            Color(0xFFE08D63),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w * 0.35f, h),
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x55FFD699), Color.Transparent),
                        center = Offset(w * 0.75f, h * 0.85f),
                        radius = w * 0.65f,
                    ),
                )
            }

            PreviewWallpaper.BRIGHT -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF7EC8F8),
                            Color(0xFFBEE3F8),
                            Color(0xFFEBF4FA),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(0f, h),
                    ),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x99FFFFFF), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.22f),
                        radius = w * 0.55f,
                    ),
                )
            }
        }
    }
}

@Composable
private fun BackgroundOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (selected) ConfigAccentBlue.copy(alpha = 0.24f)
                    else Color.White.copy(alpha = 0.08f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) TempsColors.AccentCyan else TempsColors.TextSecondary,
                modifier = Modifier.size(19.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                ),
                color = TempsColors.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = TempsColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        SelectionCheckCircle(selected = selected)
    }
}

@Composable
private fun CityOptionRow(
    title: String,
    subtitle: String,
    isGps: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (isGps) Icons.Rounded.MyLocation else Icons.Rounded.LocationOn,
            contentDescription = null,
            tint = if (isGps) TempsColors.AccentCyan else TempsColors.TextSecondary,
            modifier = Modifier.size(19.dp),
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                ),
                color = TempsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = TempsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        SelectionCheckCircle(selected = selected)
    }
}

@Composable
private fun SelectionCheckCircle(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) ConfigAccentBlue else Color.Transparent)
            .border(
                width = 1.5.dp,
                color = if (selected) ConfigAccentBlue else Color.White.copy(alpha = 0.35f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun ConfigDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(0.5.dp)
            .background(Color.White.copy(alpha = 0.12f)),
    )
}
