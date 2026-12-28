package cat.temps.app.work

import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cat.temps.app.TempsApplication
import cat.temps.app.data.repository.WeatherRepositoryImpl
import cat.temps.app.domain.repository.LocationProvider
import java.util.concurrent.TimeUnit

/**
 * Silent periodic background worker that refreshes GPS coordinates (when permitted)
 * and all saved cities' weather caches every 30 minutes, then notifies the Glance widget.
 * Never posts user-visible notifications.
 */
class WeatherSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val application = applicationContext as? TempsApplication ?: return Result.failure()
        val container = application.appContainer

        if (container.locationProvider.hasLocationPermission()) {
            container.locationProvider.getCurrentCoordinates(
                highAccuracy = false,
                maxAgeMs = LocationProvider.BACKGROUND_MAX_AGE_MS,
                maxLastKnownAgeMs = LocationProvider.BACKGROUND_MAX_LAST_KNOWN_AGE_MS,
            ).onSuccess { coords ->
                container.weatherRepository.upsertCurrentLocationCity(
                    latitude = coords.latitude,
                    longitude = coords.longitude,
                )
            }
        }

        val refreshResult = container.weatherRepository.refreshAllSavedCities()

        runCatching {
            val intent = Intent(WeatherRepositoryImpl.ACTION_WEATHER_UPDATED)
                .setPackage(applicationContext.packageName)
            applicationContext.sendBroadcast(intent)
        }

        return when {
            refreshResult.isSuccess -> Result.success()
            runAttemptCount < MAX_RETRY_ATTEMPTS -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "temps_periodic_weather_sync"
        private const val SYNC_INTERVAL_MINUTES = 30L
        private const val MAX_RETRY_ATTEMPTS = 3

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<WeatherSyncWorker>(
                repeatInterval = SYNC_INTERVAL_MINUTES,
                repeatIntervalTimeUnit = TimeUnit.MINUTES,
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
