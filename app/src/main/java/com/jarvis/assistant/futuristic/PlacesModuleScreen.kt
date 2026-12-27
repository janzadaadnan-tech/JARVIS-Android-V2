package com.jarvis.assistant.futuristic

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.futuristic.geo.GeoMath
import com.jarvis.assistant.futuristic.geo.GeofenceEvent
import com.jarvis.assistant.futuristic.geo.GeofenceTracker
import com.jarvis.assistant.futuristic.geo.GeofenceTransition
import com.jarvis.assistant.futuristic.geo.LiveTrafficStatus
import com.jarvis.assistant.futuristic.geo.OsrmRouteClient
import com.jarvis.assistant.futuristic.geo.RouteResult
import com.jarvis.assistant.futuristic.geo.SavedLocation
import com.jarvis.assistant.futuristic.geo.SavedLocationStore
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private data class GpsFix(val lat: Double, val lon: Double, val timeMs: Long)

private const val SAVED_PLACE_RADIUS_M = 150.0
private const val GPS_MIN_TIME_MS = 5_000L
private const val GPS_MIN_DISTANCE_M = 5f
private const val GEOFENCE_LOG_LIMIT = 20

/**
 * Places & Route module: real GPS fix, saved places, geofence ENTER/EXIT events and a free OSRM
 * route estimate. Live traffic is not available, and the screen says so.
 *
 * Limits (stated in the UI):
 * - GPS updates and geofence checks run only while this screen is open.
 * - Background geofence alerts need Play Services Geofencing, which is not added yet.
 * - Route is a driving estimate from the public OSRM demo server, with no live traffic.
 */
@Composable
fun PlacesModuleScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SavedLocationStore(context.applicationContext) }
    val routeClient = remember { OsrmRouteClient() }

    var places by remember { mutableStateOf(store.load()) }
    val tracker = remember(places) { GeofenceTracker(places) }
    val trackerState = rememberUpdatedState(tracker)
    val placesState = rememberUpdatedState(places)

    var hasPermission by remember { mutableStateOf(hasLocationPermission(context)) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var fix by remember { mutableStateOf<GpsFix?>(null) }
    var gpsStatus by remember { mutableStateOf("GPS not started") }
    var geofenceLog by remember { mutableStateOf<List<String>>(emptyList()) }
    var routeText by remember { mutableStateOf<String?>(null) }
    var routing by remember { mutableStateOf(false) }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        permissionMessage = if (granted) null else "Location permission denied. GPS features stay off."
    }

    DisposableEffect(hasPermission) {
        if (!hasPermission) {
            gpsStatus = "Location permission needed"
            return@DisposableEffect onDispose { }
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (!GeoMath.isValidCoordinate(location.latitude, location.longitude)) return
                fix = GpsFix(location.latitude, location.longitude, location.time)
                gpsStatus = "GPS fix active"
                val events: List<GeofenceEvent> =
                    trackerState.value.onLocation(location.latitude, location.longitude, location.time)
                if (events.isNotEmpty()) {
                    val names = placesState.value.associate { it.id to it.name }
                    val lines = events.map { describeGeofence(it, names) }
                    geofenceLog = (lines + geofenceLog).take(GEOFENCE_LOG_LIMIT)
                }
            }

            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

            override fun onProviderEnabled(provider: String) {
                gpsStatus = "GPS listening"
            }

            override fun onProviderDisabled(provider: String) {
                gpsStatus = "GPS turned off"
            }
        }
        try {
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                gpsStatus = "GPS is turned off"
            } else {
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { last ->
                    if (GeoMath.isValidCoordinate(last.latitude, last.longitude)) {
                        fix = GpsFix(last.latitude, last.longitude, last.time)
                    }
                }
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, GPS_MIN_TIME_MS, GPS_MIN_DISTANCE_M, listener)
                gpsStatus = "GPS listening"
            }
        } catch (e: SecurityException) {
            gpsStatus = "Location permission missing"
        } catch (e: IllegalArgumentException) {
            gpsStatus = "GPS provider unavailable"
        }
        onDispose {
            runCatching { lm.removeUpdates(listener) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = "PLACES & ROUTE", color = JarvisCyan, fontSize = 18.sp)
        Text(text = gpsStatus, color = JarvisTextPrimary, fontSize = 14.sp)
        Text(text = LiveTrafficStatus.UNAVAILABLE_LABEL, color = JarvisRose, fontSize = 12.sp)
        Text(
            text = "Live GPS and geofence checks run only while this screen is open. Route is a driving estimate from the public OSRM server.",
            color = JarvisTextSecondary,
            fontSize = 12.sp
        )

        permissionMessage?.let { Text(text = it, color = JarvisRose, fontSize = 12.sp) }
        if (!hasPermission) {
            Button(onClick = { locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }) {
                Text("Allow location")
            }
        }

        val currentFix = fix
        if (currentFix != null) {
            Text(
                text = String.format(
                    Locale.US,
                    "Current position: %.5f, %.5f",
                    currentFix.lat,
                    currentFix.lon
                ),
                color = JarvisTextPrimary,
                fontSize = 13.sp
            )
        } else {
            Text(text = "No GPS fix yet.", color = JarvisTextSecondary, fontSize = 13.sp)
        }

        OutlinedButton(
            enabled = currentFix != null,
            onClick = {
                val here = fix
                if (here != null) {
                    store.save(
                        SavedLocation(
                            id = UUID.randomUUID().toString(),
                            name = "Place ${places.size + 1}",
                            lat = here.lat,
                            lon = here.lon,
                            radiusM = SAVED_PLACE_RADIUS_M
                        )
                    )
                    places = store.load()
                }
            }
        ) {
            Text("Save current location")
        }

        Text(text = "Saved places", color = JarvisCyan, fontSize = 14.sp)
        if (places.isEmpty()) {
            Text(text = "No saved places.", color = JarvisTextSecondary, fontSize = 12.sp)
        }
        places.forEach { place ->
            val distance = currentFix?.let {
                GeoMath.distanceMeters(it.lat, it.lon, place.lat, place.lon)
            }
            val distanceText = distance?.let { formatDistance(it) + " straight-line" } ?: "no GPS fix"
            Text(
                text = "${place.name} · radius ${place.radiusM.toInt()} m · $distanceText",
                color = JarvisTextPrimary,
                fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !routing && currentFix != null,
                    onClick = {
                        val here = fix
                        if (here != null) {
                            routing = true
                            routeText = null
                            scope.launch {
                                val result = routeClient.route(here.lat, here.lon, place.lat, place.lon)
                                routeText = when (result) {
                                    is RouteResult.Success -> {
                                        val minutes = (result.summary.durationSeconds / 60.0).toInt()
                                        "Driving estimate to ${place.name}: ${formatDistance(result.summary.distanceMeters)}, about $minutes min. ${LiveTrafficStatus.UNAVAILABLE_LABEL}"
                                    }
                                    is RouteResult.Failure -> "Route unavailable: ${result.reason}"
                                }
                                routing = false
                            }
                        }
                    }
                ) {
                    Text("Route")
                }
                OutlinedButton(
                    onClick = {
                        store.remove(place.id)
                        places = store.load()
                    }
                ) {
                    Text("Remove")
                }
            }
        }

        routeText?.let { Text(text = it, color = JarvisTextPrimary, fontSize = 12.sp) }

        Text(text = "Geofence events (while this screen is open)", color = JarvisCyan, fontSize = 14.sp)
        if (geofenceLog.isEmpty()) {
            Text(text = "No geofence events yet.", color = JarvisTextSecondary, fontSize = 12.sp)
        } else {
            geofenceLog.forEach { line ->
                Text(text = line, color = JarvisTextPrimary, fontSize = 12.sp)
            }
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

private fun describeGeofence(event: GeofenceEvent, names: Map<String, String>): String {
    val verb = if (event.transition == GeofenceTransition.ENTER) "Entered" else "Left"
    return "$verb ${names[event.locationId] ?: event.locationId}"
}

private fun formatDistance(meters: Double): String =
    if (meters < 1000.0) {
        String.format(Locale.US, "%.0f m", meters)
    } else {
        String.format(Locale.US, "%.1f km", meters / 1000.0)
    }
