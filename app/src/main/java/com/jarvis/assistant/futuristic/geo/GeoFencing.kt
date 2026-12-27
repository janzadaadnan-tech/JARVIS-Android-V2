package com.jarvis.assistant.futuristic.geo

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0

    /** Great-circle distance (haversine), in meters. */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(a)))
    }
}

/** A saved place with a geofence radius. */
data class SavedLocation(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val radiusM: Double
) {
    init {
        require(id.isNotBlank()) { "location id is required" }
        require(GeoMath.isValidCoordinate(lat, lon)) { "invalid coordinate" }
        require(radiusM.isFinite() && radiusM > 0) { "radius must be positive" }
    }
}

enum class GeofenceTransition { ENTER, EXIT }

data class GeofenceEvent(val locationId: String, val transition: GeofenceTransition, val timestampMs: Long)

/**
 * Turns real location fixes into ENTER/EXIT events.
 *
 * - The first fix for each place only sets the baseline, so no alert fires until the device
 *   actually crosses the boundary.
 * - Hysteresis: ENTER happens when the fix is inside the radius. EXIT only happens once the fix is
 *   beyond the radius plus a buffer equal to the reported accuracy (minimum [MIN_EXIT_BUFFER_M]).
 *   Without this, GPS jitter on the boundary produces repeated false ENTER/EXIT pairs.
 * - Fixes whose accuracy is worse than [MAX_ACCURACY_FACTOR] times the radius are ignored, because
 *   they cannot tell inside from outside.
 */
class GeofenceTracker(locations: List<SavedLocation>) {

    private val fences: Map<String, SavedLocation> = locations.associateBy { it.id }
    private val insideState = mutableMapOf<String, Boolean>()

    fun onLocation(lat: Double, lon: Double, timestampMs: Long, accuracyM: Float? = null): List<GeofenceEvent> {
        require(GeoMath.isValidCoordinate(lat, lon)) { "invalid coordinate" }
        val accuracy = accuracyM?.takeIf { it.isFinite() && it >= 0f }?.toDouble() ?: 0.0
        val events = mutableListOf<GeofenceEvent>()
        for (fence in fences.values) {
            if (accuracy > fence.radiusM * MAX_ACCURACY_FACTOR) continue
            val distance = GeoMath.distanceMeters(lat, lon, fence.lat, fence.lon)
            val wasInside = insideState[fence.id]
            val nowInside = if (wasInside == true) {
                distance <= fence.radiusM + maxOf(MIN_EXIT_BUFFER_M, accuracy)
            } else {
                distance <= fence.radiusM
            }
            insideState[fence.id] = nowInside
            if (wasInside != null && wasInside != nowInside) {
                val transition = if (nowInside) GeofenceTransition.ENTER else GeofenceTransition.EXIT
                events += GeofenceEvent(fence.id, transition, timestampMs)
            }
        }
        return events
    }

    companion object {
        const val MIN_EXIT_BUFFER_M = 20.0
        const val MAX_ACCURACY_FACTOR = 2.0
    }
}
