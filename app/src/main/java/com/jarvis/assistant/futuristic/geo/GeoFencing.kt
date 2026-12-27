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
 * Turns real location fixes into ENTER/EXIT events. The first fix for each location only sets the
 * baseline state, so no alert fires until the device actually crosses the fence boundary.
 */
class GeofenceTracker(locations: List<SavedLocation>) {

    private val fences: Map<String, SavedLocation> = locations.associateBy { it.id }
    private val insideState = mutableMapOf<String, Boolean>()

    fun onLocation(lat: Double, lon: Double, timestampMs: Long): List<GeofenceEvent> {
        require(GeoMath.isValidCoordinate(lat, lon)) { "invalid coordinate" }
        val events = mutableListOf<GeofenceEvent>()
        for (fence in fences.values) {
            val nowInside = GeoMath.distanceMeters(lat, lon, fence.lat, fence.lon) <= fence.radiusM
            val wasInside = insideState[fence.id]
            insideState[fence.id] = nowInside
            if (wasInside != null && wasInside != nowInside) {
                val transition = if (nowInside) GeofenceTransition.ENTER else GeofenceTransition.EXIT
                events += GeofenceEvent(fence.id, transition, timestampMs)
            }
        }
        return events
    }
}
