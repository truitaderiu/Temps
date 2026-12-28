package cat.temps.app.domain.repository

import cat.temps.app.domain.model.GeoCoordinates

interface LocationProvider {
    fun hasLocationPermission(): Boolean
    fun hasBackgroundLocationPermission(): Boolean
    suspend fun getCurrentCoordinates(
        highAccuracy: Boolean = true,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        maxLastKnownAgeMs: Long = DEFAULT_MAX_LAST_KNOWN_AGE_MS,
    ): Result<GeoCoordinates>

    companion object {
        const val DEFAULT_MAX_AGE_MS = 60_000L
        const val DEFAULT_MAX_LAST_KNOWN_AGE_MS = 15 * 60_000L
        const val BACKGROUND_MAX_AGE_MS = 5 * 60_000L
        const val BACKGROUND_MAX_LAST_KNOWN_AGE_MS = 30 * 60_000L
        const val FORCE_FRESH_MAX_AGE_MS = 10_000L
    }
}
