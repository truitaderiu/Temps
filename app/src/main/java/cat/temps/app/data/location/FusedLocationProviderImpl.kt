package cat.temps.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.SystemClock
import androidx.core.content.ContextCompat
import cat.temps.app.domain.model.GeoCoordinates
import cat.temps.app.domain.repository.LocationProvider
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class FusedLocationProviderImpl(
    private val context: Context,
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context.applicationContext),
) : LocationProvider {

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    override fun hasLocationPermission(): Boolean {
        val fine = hasFineLocationPermission()
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    override fun hasBackgroundLocationPermission(): Boolean =
        hasLocationPermission() && ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentCoordinates(
        highAccuracy: Boolean,
        maxAgeMs: Long,
        maxLastKnownAgeMs: Long,
    ): Result<GeoCoordinates> {
        if (!hasLocationPermission()) {
            return Result.failure(SecurityException("Location permission not granted"))
        }

        val preferHighAccuracy = highAccuracy && hasFineLocationPermission()
        val primaryPriority = if (preferHighAccuracy) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        val current = fetchCurrentLocation(
            priority = primaryPriority,
            maxAgeMs = maxAgeMs,
            timeoutMs = CURRENT_LOCATION_TIMEOUT_MS,
        ) ?: if (preferHighAccuracy) {
            // Indoors / weak GPS fallback: try balanced Wi-Fi/cell fix before falling back to cache
            fetchCurrentLocation(
                priority = Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                maxAgeMs = maxAgeMs,
                timeoutMs = BALANCED_FALLBACK_TIMEOUT_MS,
            )
        } else {
            null
        }

        if (current != null) {
            return Result.success(current.toGeoCoordinates())
        }

        val lastKnown = fetchLastKnownLocation()
        if (lastKnown != null && isLocationFresh(lastKnown, maxLastKnownAgeMs)) {
            return Result.success(lastKnown.toGeoCoordinates())
        }

        return Result.failure(IllegalStateException("Unable to determine fresh device location"))
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocation(
        priority: Int,
        maxAgeMs: Long,
        timeoutMs: Long,
    ): Location? {
        val tokenSource = CancellationTokenSource()
        val request = CurrentLocationRequest.Builder()
            .setPriority(priority)
            .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
            .setMaxUpdateAgeMillis(maxAgeMs)
            .setDurationMillis(timeoutMs)
            .build()
        return try {
            withTimeoutOrNull(timeoutMs + 1_000L) {
                fusedClient.getCurrentLocation(request, tokenSource.token).await()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } finally {
            tokenSource.cancel()
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchLastKnownLocation(): Location? = try {
        withTimeoutOrNull(LAST_LOCATION_TIMEOUT_MS) {
            fusedClient.lastLocation.await()
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private fun Location.toGeoCoordinates(): GeoCoordinates = GeoCoordinates(
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = if (hasAltitude()) altitude else null,
    )

    companion object {
        private const val CURRENT_LOCATION_TIMEOUT_MS = 10_000L
        private const val BALANCED_FALLBACK_TIMEOUT_MS = 5_000L
        private const val LAST_LOCATION_TIMEOUT_MS = 3_000L

        internal fun isLocationFresh(
            location: Location,
            maxAgeMs: Long,
            nowElapsedRealtimeNanos: Long = SystemClock.elapsedRealtimeNanos(),
            nowWallClockMs: Long = System.currentTimeMillis(),
        ): Boolean {
            if (maxAgeMs == Long.MAX_VALUE) return true
            val ageMs = computeLocationAgeMs(
                elapsedRealtimeNanos = location.elapsedRealtimeNanos,
                wallClockTimeMs = location.time,
                nowElapsedRealtimeNanos = nowElapsedRealtimeNanos,
                nowWallClockMs = nowWallClockMs,
            )
            return ageMs in 0L..maxAgeMs
        }

        internal fun computeLocationAgeMs(
            elapsedRealtimeNanos: Long,
            wallClockTimeMs: Long,
            nowElapsedRealtimeNanos: Long,
            nowWallClockMs: Long,
        ): Long = if (elapsedRealtimeNanos > 0L && nowElapsedRealtimeNanos >= elapsedRealtimeNanos) {
            (nowElapsedRealtimeNanos - elapsedRealtimeNanos) / 1_000_000L
        } else if (wallClockTimeMs > 0L) {
            (nowWallClockMs - wallClockTimeMs).coerceAtLeast(0L)
        } else {
            Long.MAX_VALUE
        }
    }
}
