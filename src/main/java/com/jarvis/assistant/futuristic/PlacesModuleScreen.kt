package com.jarvis.assistant.futuristic

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jarvis.assistant.futuristic.geo.GeoMath
import com.jarvis.assistant.futuristic.geo.GeofenceEvent
import com.jarvis.assistant.futuristic.geo.GeofenceTracker
import com.jarvis.assistant.futuristic.geo.GeofenceTransition
import com.jarvis.assistant.futuristic.geo.GpsCandidate
import com.jarvis.assistant.futuristic.geo.GpsFixPolicy
import com.jarvis.assistant.futuristic.geo.GpsState
import com.jarvis.assistant.futuristic.geo.LiveTrafficStatus
import com.jarvis.assistant.futuristic.geo.LocationFeed
import com.jarvis.assistant.futuristic.geo.OsrmRouteClient
import com.jarvis.assistant.futuristic.geo.RouteResult
import com.jarvis.assistant.futuristic.geo.SavedLocation
import com.jarvis.assistant.futuristic.geo.SavedLocationStore
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private const val SAVED_PLACE_RADIUS_M = 150.0
private const val GEOFENCE_LOG_LIMIT = 20
private const val CLOCK_TICK_MS = 1_000L

/**
 * Places & Route module.
 *
 * - GPS and network readings come from LocationManager (see [LocationFeed]). Nothing is faked: no
 *   coordinate is shown or saved until a real reading arrives.
 * - Updates run only while this screen is started (ON_START to ON_STOP), so they stop in the
 *   background.
 * - A reading older than [GpsFixPolicy.STALE_FIX_MS] is shown as last-known and cannot be saved or
 *   routed from, because it may be far from where the phone is now.
 * - Live traffic is not available. The screen says so.
 */
@Composable
fun PlacesModuleScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val store = remember { SavedLocationStore(context.applicationContext) }
    val routeClient = remember { OsrmRouteClient() }

    var places by remember { mutableStateOf(store.load()) }
    val tracker = remember(places) { GeofenceTracker(places) }
    val trackerHolder = rememberUpdatedState(tracker)
    val placesHolder = rememberUpdatedState(places)

    val fixHolder = remember { mutableStateOf<GpsCandidate?>(null) }
    val geofenceHolder = remember { mutableStateOf<List<String>>(emptyList()) }
    val feed = remember {
        LocationFeed(context.applicationContext) { candidate ->
            fixHolder.value = GpsFixPolicy.better(fixHolder.value, candidate)
            val events = trackerHolder.value.onLocation(
                candidate.lat, candidate.lon, candidate.timeMs, candidate.accuracyM
            )
            if (events.isNotEmpty()) {
                val names = placesHolder.value.associate { it.id to it.name }
                val lines = events.map { describeGeofence(it, names) }
                geofenceHolder.value = (lines + geofenceHolder.value).take(GEOFENCE_LOG_LIMIT)
            }
        }
    }

    var hasLocation by remember { mutableStateOf(feed.hasLocationPermission()) }
    var hasPrecise by remember { mutableStateOf(feed.hasPrecisePermission()) }
    var permissionDenied by remember { mutableStateOf(false) }
    var providersOn by remember { mutableStateOf(feed.anyProviderEnabled()) }
    var startedAtMs by remember { mutableStateOf(0L) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var routeText by remember { mutableStateOf<String?>(null) }
    var routing by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasLocation = result.values.any { it }
        hasPrecise = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
        permissionDenied = !hasLocation
    }

    // Start updates while the screen is visible; stop when it is hidden or removed.
    DisposableEffect(lifecycleOwner, hasLocation) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (hasLocation) {
                    startedAtMs = System.currentTimeMillis()
                    feed.start()
                }
                Lifecycle.Event.ON_STOP -> feed.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (hasLocation && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startedAtMs = System.currentTimeMillis()
            feed.start()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            feed.stop()
        }
    }

    // Clock for "searching" time, staleness and provider state.
    LaunchedEffect(hasLocation) {
        while (isActive) {
            nowMs = System.currentTimeMillis()
            providersOn = feed.anyProviderEnabled()
            delay(CLOCK_TICK_MS)
        }
    }

    val rawFix = fixHolder.value
    val fresh = rawFix?.takeIf { nowMs - it.timeMs <= GpsFixPolicy.STALE_FIX_MS }
    val status = GpsFixPolicy.evaluate(
        permissionGranted = hasLocation,
        anyProviderEnabled = providersOn,
        fix = fresh,
        waitedMs = if (startedAtMs == 0L) 0L else nowMs - startedAtMs
    )
    val statusColor = when (status.state) {
        GpsState.FIX -> JarvisCyan
        GpsState.NO_FIX_TIMEOUT, GpsState.LOCATION_OFF, GpsState.NO_PERMISSION -> JarvisRose
        GpsState.SEARCHING -> JarvisTextSecondary
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(text = "PLACES & ROUTE", color = JarvisCyan, fontSize = 18.sp)

        // Live GPS status
        Text(text = "GPS: ${status.message}", color = statusColor, fontSize = 13.sp)
        if (hasLocation && !hasPrecise) {
            Text(
                text = "Approximate location only. Allow precise location in Android settings for GPS accuracy.",
                color = JarvisTextSecondary,
                fontSize = 12.sp
            )
        }

        if (!hasLocation) {
            Button(onClick = {
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            }) {
                Text("Allow location")
            }
        }
        if (permissionDenied) {
            Text(
                text = "Location permission was denied, so GPS cannot work. Enable Location for JARVIS in app settings.",
                color = JarvisRose,
                fontSize = 12.sp
            )
            OutlinedButton(onClick = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }) {
                Text("Open app settings")
            }
        }

        // Current coordinates (real readings only)
        if (fresh != null) {
            val ageSeconds = ((nowMs - fresh.timeMs) / 1000L).coerceAtLeast(0L)
            Text(
                text = String.format(Locale.US, "Lat %.6f, Lon %.6f", fresh.lat, fresh.lon),
                color = JarvisTextPrimary,
                fontSize = 14.sp
            )
            Text(
                text = "${GpsFixPolicy.formatAccuracy(fresh.accuracyM)} · updated ${ageSeconds}s ago",
                color = JarvisTextSecondary,
                fontSize = 12.sp
            )
        } else if (rawFix != null) {
            val ageMin = ((nowMs - rawFix.timeMs) / 60_000L).coerceAtLeast(0L)
            Text(
                text = String.format(Locale.US, "Last known (about %d min old): Lat %.5f, Lon %.5f", ageMin, rawFix.lat, rawFix.lon),
                color = JarvisTextSecondary,
                fontSize = 12.sp
            )
        }

        Button(
            enabled = fresh != null,
            onClick = {
                val here = fresh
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

        // Saved places
        Text(text = "Saved places", color = JarvisCyan, fontSize = 14.sp)
        if (places.isEmpty()) {
            Text(text = "No saved places yet.", color = JarvisTextSecondary, fontSize = 12.sp)
        }
        places.forEach { place ->
            val distance = fresh?.let { GeoMath.distanceMeters(it.lat, it.lon, place.lat, place.lon) }
            val distanceText = distance?.let { formatDistance(it) + " straight-line" } ?: "needs a live fix"
            Text(
                text = "${place.name} · radius ${place.radiusM.toInt()} m · $distanceText",
                color = JarvisTextPrimary,
                fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !routing && fresh != null,
                    onClick = {
                        val here = fresh
                        if (here != null) {
                            routing = true
                            routeText = null
                            scope.launch {
                                val result = routeClient.route(here.lat, here.lon, place.lat, place.lon)
                                routeText = when (result) {
                                    is RouteResult.Success ->
                                        "Driving estimate to ${place.name}: ${formatDistance(result.summary.distanceMeters)}, " +
                                            "about ${OsrmRouteClient.formatDuration(result.summary.durationSeconds)}. " +
                                            LiveTrafficStatus.UNAVAILABLE_LABEL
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
                    Text("Delete")
                }
            }
        }

        // Live traffic status (always visible: no live traffic source is connected)
        Text(text = LiveTrafficStatus.UNAVAILABLE_LABEL, color = JarvisRose, fontSize = 12.sp)
        routeText?.let { Text(text = it, color = JarvisTextPrimary, fontSize = 12.sp) }

        // Geofence event history
        Text(text = "Geofence events (while this screen is open)", color = JarvisCyan, fontSize = 14.sp)
        val geofenceLog = geofenceHolder.value
        if (geofenceLog.isEmpty()) {
            Text(
                text = "No ENTER or EXIT events yet. Events need a live, reasonably accurate fix.",
                color = JarvisTextSecondary,
                fontSize = 12.sp
            )
        } else {
            geofenceLog.forEach { line ->
                Text(text = line, color = JarvisTextPrimary, fontSize = 12.sp)
            }
        }
        Text(
            text = "Background geofence alerts are not active. They need Play Services Geofencing, which is not added yet.",
            color = JarvisTextSecondary,
            fontSize = 11.sp
        )
    }
}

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
