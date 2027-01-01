package com.jarvis.assistant.futuristic.geo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat

/**
 * Starts and stops real location updates from LocationManager.
 *
 * Listens to both the GPS and the network provider. Relying on GPS alone is why a phone can show
 * no fix for a long time indoors or on a cold start, while other apps already have a position from
 * the network provider. Every reading is passed to [onReading] as it arrives. Nothing is synthesised.
 *
 * Call [start] when the screen becomes visible and [stop] when it is hidden, so no updates run in
 * the background.
 */
class LocationFeed(
    private val context: Context,
    private val onReading: (GpsCandidate) -> Unit
) {

    private var manager: LocationManager? = null
    private val listeners = mutableListOf<LocationListener>()

    /** True when either coarse or precise location is granted. */
    fun hasLocationPermission(): Boolean =
        isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
            isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasPrecisePermission(): Boolean = isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun anyProviderEnabled(): Boolean {
        val lm = context.getSystemService(LocationManager::class.java) ?: return false
        return runCatching {
            lm.isProviderEnabled(GpsFixPolicy.PROVIDER_GPS) || lm.isProviderEnabled(GpsFixPolicy.PROVIDER_NETWORK)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun start() {
        stop()
        if (!hasLocationPermission()) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        manager = lm
        for (provider in listOf(GpsFixPolicy.PROVIDER_GPS, GpsFixPolicy.PROVIDER_NETWORK)) {
            try {
                if (!lm.isProviderEnabled(provider)) continue
                lm.getLastKnownLocation(provider)?.let { emit(it) }
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) = emit(location)
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                lm.requestLocationUpdates(provider, MIN_TIME_MS, MIN_DISTANCE_M, listener)
                listeners += listener
            } catch (error: SecurityException) {
                // Permission was revoked while the screen was open. Nothing more to request.
            } catch (error: IllegalArgumentException) {
                // This device does not have the provider.
            }
        }
    }

    fun stop() {
        val lm = manager ?: return
        listeners.forEach { listener -> runCatching { lm.removeUpdates(listener) } }
        listeners.clear()
        manager = null
    }

    private fun emit(location: Location) {
        if (!GeoMath.isValidCoordinate(location.latitude, location.longitude)) return
        onReading(
            GpsCandidate(
                lat = location.latitude,
                lon = location.longitude,
                accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                timeMs = location.time,
                provider = location.provider ?: "unknown"
            )
        )
    }

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val MIN_TIME_MS = 3_000L
        private const val MIN_DISTANCE_M = 0f
    }
}
