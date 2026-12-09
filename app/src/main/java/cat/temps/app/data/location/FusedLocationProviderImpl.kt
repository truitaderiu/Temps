package cat.temps.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import cat.temps.app.domain.model.GeoCoordinates
import cat.temps.app.domain.repository.LocationProvider
import com.google.android.gms.location.FusedLocationProviderClient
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

    override fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentCoordinates(): Result<GeoCoordinates> {
        if (!hasLocationPermission()) {
            return Result.failure(SecurityException("Location permission not granted"))
        }

        val current = fetchCurrentLocation()
        if (current != null) {
            return Result.success(
                GeoCoordinates(
                    latitude = current.latitude,
                    longitude = current.longitude,
                    altitudeMeters = if (current.hasAltitude()) current.altitude else null,
                ),
            )
        }

        val lastKnown = fetchLastKnownLocation()
        if (lastKnown != null) {
            return Result.success(
                GeoCoordinates(
                    latitude = lastKnown.latitude,
                    longitude = lastKnown.longitude,
                    altitudeMeters = if (lastKnown.hasAltitude()) lastKnown.altitude else null,
                ),
            )
        }

        return Result.failure(IllegalStateException("Unable to determine device location"))
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocation(): Location? {
        val tokenSource = CancellationTokenSource()
        return try {
            withTimeoutOrNull(CURRENT_LOCATION_TIMEOUT_MS) {
                fusedClient.getCurrentLocation(
                    Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                    tokenSource.token,
                ).await()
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

    companion object {
        private const val CURRENT_LOCATION_TIMEOUT_MS = 10_000L
        private const val LAST_LOCATION_TIMEOUT_MS = 3_000L
    }
}
