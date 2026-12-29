package cat.temps.app

import android.Manifest
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import cat.temps.app.data.repository.XemaMapRepository
import cat.temps.app.domain.repository.MapGridRepository
import cat.temps.app.ui.screens.CityListScreen
import cat.temps.app.ui.screens.WeatherPagerScreen
import cat.temps.app.ui.theme.TempsTheme
import cat.temps.app.ui.viewmodel.WeatherViewModel
import cat.temps.app.ui.viewmodel.WeatherViewModelFactory

private const val ROUTE_PAGER = "pager"
private const val ROUTE_CITIES = "cities"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val appContainer = (application as TempsApplication).appContainer

        setContent {
            TempsTheme {
                val weatherViewModel: WeatherViewModel = viewModel(
                    factory = WeatherViewModelFactory(appContainer),
                )
                TempsAppRoot(
                    viewModel = weatherViewModel,
                    mapGridRepository = appContainer.mapGridRepository,
                    xemaMapRepository = appContainer.xemaMapRepository,
                )
            }
        }
    }
}

@Composable
private fun TempsAppRoot(
    viewModel: WeatherViewModel,
    mapGridRepository: MapGridRepository,
    xemaMapRepository: XemaMapRepository,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    var permissionRequested by rememberSaveable { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }

    // Request runtime GPS location once on first launch (non-blocking; Barcelona is shown seamlessly if denied)
    LaunchedEffect(Unit) {
        if (!uiState.hasLocationPermission && !permissionRequested) {
            permissionRequested = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                )
            )
        }
    }

    // Refresh GPS coordinates & permission state whenever the user returns to the app
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onAppResumed()
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_PAGER,
        enterTransition = {
            fadeIn(animationSpec = tween(240)) + scaleIn(
                initialScale = 0.96f,
                animationSpec = tween(240),
            )
        },
        exitTransition = {
            fadeOut(animationSpec = tween(200))
        },
        popEnterTransition = {
            fadeIn(animationSpec = tween(240)) + scaleIn(
                initialScale = 0.96f,
                animationSpec = tween(240),
            )
        },
        popExitTransition = {
            fadeOut(animationSpec = tween(200)) + scaleOut(
                targetScale = 0.96f,
                animationSpec = tween(200),
            )
        },
    ) {
        composable(route = ROUTE_PAGER) {
            WeatherPagerScreen(
                uiState = uiState,
                viewModel = viewModel,
                mapGridRepository = mapGridRepository,
                xemaMapRepository = xemaMapRepository,
                onNavigateToCityList = {
                    navController.navigate(ROUTE_CITIES) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(route = ROUTE_CITIES) {
            CityListScreen(
                uiState = uiState,
                viewModel = viewModel,
                onCitySelected = {
                    if (!navController.popBackStack()) {
                        navController.navigate(ROUTE_PAGER) {
                            popUpTo(ROUTE_CITIES) { inclusive = true }
                        }
                    }
                },
            )
        }
    }
}
