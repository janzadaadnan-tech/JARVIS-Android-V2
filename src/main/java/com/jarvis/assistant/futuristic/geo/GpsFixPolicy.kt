package com.jarvis.assistant.futuristic.geo

/**
 * One real location reading from a provider. Nothing here is synthesised: every candidate comes
 * from LocationManager.
 */
data class GpsCandidate(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float?,
    val timeMs: Long,
    val provider: String
)

enum class GpsState { NO_PERMISSION, LOCATION_OFF, SEARCHING, FIX, NO_FIX_TIMEOUT }

data class GpsStatus(val state: GpsState, val message: String)

/**
 * Pure rules for choosing the displayed fix and describing GPS state.
 * Kept free of Android types so the behaviour can be unit tested on the JVM.
 */
object GpsFixPolicy {

    /** No fix after this long shows a troubleshooting message instead of "searching". */
    const val NO_FIX_TIMEOUT_MS = 30_000L

    /** A fix older than this is replaced by any newer reading. */
    const val STALE_FIX_MS = 2 * 60_000L

    /** Provider name strings as defined by LocationManager (kept as plain text for tests). */
    const val PROVIDER_GPS = "gps"
    const val PROVIDER_NETWORK = "network"

    private const val UNKNOWN_ACCURACY = Float.MAX_VALUE

    /**
     * Returns the reading to show. A newer reading replaces the current one when it is at least as
     * accurate. A more accurate reading always wins. Otherwise the current reading is kept until
     * it goes stale, so network noise does not keep overwriting a good GPS fix.
     */
    fun better(current: GpsCandidate?, candidate: GpsCandidate): GpsCandidate {
        if (current == null) return candidate
        val candidateAccuracy = candidate.accuracyM ?: UNKNOWN_ACCURACY
        val currentAccuracy = current.accuracyM ?: UNKNOWN_ACCURACY
        val candidateIsNewer = candidate.timeMs >= current.timeMs
        return when {
            candidateIsNewer && candidateAccuracy <= currentAccuracy -> candidate
            candidateAccuracy < currentAccuracy -> candidate
            candidate.timeMs - current.timeMs > STALE_FIX_MS -> candidate
            else -> current
        }
    }

    fun isApproximate(provider: String): Boolean = provider != PROVIDER_GPS

    fun evaluate(
        permissionGranted: Boolean,
        anyProviderEnabled: Boolean,
        fix: GpsCandidate?,
        waitedMs: Long
    ): GpsStatus {
        if (!permissionGranted) {
            return GpsStatus(GpsState.NO_PERMISSION, "Location permission is not granted.")
        }
        if (!anyProviderEnabled) {
            return GpsStatus(GpsState.LOCATION_OFF, "Location is turned off on this phone. Turn Location on to get a fix.")
        }
        if (fix != null) {
            val source = if (isApproximate(fix.provider)) "network (approximate)" else "GPS"
            return GpsStatus(GpsState.FIX, "Live fix from $source.")
        }
        if (waitedMs < NO_FIX_TIMEOUT_MS) {
            return GpsStatus(GpsState.SEARCHING, "Searching for a location fix…")
        }
        return GpsStatus(
            GpsState.NO_FIX_TIMEOUT,
            "No fix after ${NO_FIX_TIMEOUT_MS / 1000} s. Move near a window or outdoors, and set Location mode to High accuracy."
        )
    }

    fun formatAccuracy(accuracyM: Float?): String =
        accuracyM?.let { "±${it.toInt()} m" } ?: "accuracy unknown"
}
