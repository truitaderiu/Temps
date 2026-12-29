package cat.temps.app.di

import android.content.Context
import cat.temps.app.data.fusion.WeatherFusionEngine
import cat.temps.app.data.local.TempsDatabase
import cat.temps.app.data.location.FusedLocationProviderImpl
import cat.temps.app.data.remote.HttpClientFactory
import cat.temps.app.data.remote.MeteocatXemaApi
import cat.temps.app.data.remote.OpenMeteoAirQualityApi
import cat.temps.app.data.remote.OpenMeteoClimateApi
import cat.temps.app.data.remote.OpenMeteoForecastApi
import cat.temps.app.data.remote.OpenMeteoGeocodingApi
import cat.temps.app.data.remote.OpenMeteoMapGridApi
import cat.temps.app.data.remote.RainViewerApi
import cat.temps.app.data.remote.ReverseGeocodingApi
import cat.temps.app.data.repository.MapGridRepositoryImpl
import cat.temps.app.data.repository.RadarRepositoryImpl
import cat.temps.app.data.repository.SettingsRepositoryImpl
import cat.temps.app.data.repository.WeatherRepositoryImpl
import cat.temps.app.data.repository.XemaMapRepository
import cat.temps.app.data.update.AppUpdateManager
import cat.temps.app.domain.repository.LocationProvider
import cat.temps.app.domain.repository.MapGridRepository
import cat.temps.app.domain.repository.RadarRepository
import cat.temps.app.domain.repository.SettingsRepository
import cat.temps.app.domain.repository.WeatherRepository
import cat.temps.app.work.WeatherSyncWorker
import io.ktor.client.HttpClient

/**
 * Lightweight manual dependency injection container for Temps V2.
 */
class AppContainer(
    context: Context,
) {
    val applicationContext: Context = context.applicationContext

    private val httpClient: HttpClient by lazy { HttpClientFactory.create() }
    private val database: TempsDatabase by lazy { TempsDatabase.create(applicationContext) }
    private val fusionEngine: WeatherFusionEngine by lazy { WeatherFusionEngine() }

    private val forecastApi: OpenMeteoForecastApi by lazy { OpenMeteoForecastApi(httpClient) }
    private val airQualityApi: OpenMeteoAirQualityApi by lazy { OpenMeteoAirQualityApi(httpClient) }
    private val geocodingApi: OpenMeteoGeocodingApi by lazy { OpenMeteoGeocodingApi(httpClient) }
    private val climateApi: OpenMeteoClimateApi by lazy { OpenMeteoClimateApi(httpClient) }
    private val mapGridApi: OpenMeteoMapGridApi by lazy { OpenMeteoMapGridApi(httpClient) }
    private val reverseGeocodingApi: ReverseGeocodingApi by lazy { ReverseGeocodingApi(httpClient) }
    private val xemaApi: MeteocatXemaApi by lazy { MeteocatXemaApi(httpClient) }
    private val rainViewerApi: RainViewerApi by lazy { RainViewerApi(httpClient) }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepositoryImpl(applicationContext)
    }

    val weatherRepository: WeatherRepository by lazy {
        WeatherRepositoryImpl(
            context = applicationContext,
            forecastApi = forecastApi,
            airQualityApi = airQualityApi,
            geocodingApi = geocodingApi,
            xemaApi = xemaApi,
            savedCityDao = database.savedCityDao(),
            weatherCacheDao = database.weatherCacheDao(),
            xemaStationDao = database.xemaStationDao(),
            settingsRepository = settingsRepository,
            fusionEngine = fusionEngine,
            climateApi = climateApi,
            climateNormalsDao = database.climateNormalsDao(),
            reverseGeocodingApi = reverseGeocodingApi,
        )
    }

    val radarRepository: RadarRepository by lazy {
        RadarRepositoryImpl(rainViewerApi = rainViewerApi)
    }

    val mapGridRepository: MapGridRepository by lazy {
        MapGridRepositoryImpl(mapGridApi = mapGridApi)
    }

    val xemaMapRepository: XemaMapRepository by lazy {
        XemaMapRepository(
            xemaApi = xemaApi,
            xemaStationDao = database.xemaStationDao(),
        )
    }

    val locationProvider: LocationProvider by lazy {
        FusedLocationProviderImpl(context = applicationContext)
    }

    val appUpdateManager: AppUpdateManager by lazy {
        AppUpdateManager(context = applicationContext, httpClient = httpClient)
    }

    fun scheduleBackgroundSync() {
        WeatherSyncWorker.schedule(applicationContext)
    }
}
