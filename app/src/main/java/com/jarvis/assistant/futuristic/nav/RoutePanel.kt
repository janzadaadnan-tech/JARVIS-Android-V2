package com.jarvis.assistant.futuristic.nav

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.futuristic.GlobalGeocodingClient
import com.jarvis.assistant.futuristic.RadarPlace
import com.jarvis.assistant.futuristic.RadarSession
import com.jarvis.assistant.futuristic.geo.GpsCandidate
import com.jarvis.assistant.futuristic.geo.GpsFixPolicy
import com.jarvis.assistant.futuristic.geo.LocationFeed
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/** Route planner: origin is the live GPS fix (or a manual pin), destination is typed or spoken. */
@Composable
fun RoutePanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val geocoder = remember { GlobalGeocodingClient() }
    var query by remember { mutableStateOf(RadarSession.destination?.primaryName.orEmpty()) }
    var matches by remember { mutableStateOf<List<RadarPlace>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var routes by remember { mutableStateOf<List<PlannedRoute>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }

    var fix by remember { mutableStateOf<GpsCandidate?>(null) }
    val feed = remember { LocationFeed(context.applicationContext) { fix = GpsFixPolicy.better(fix, it) } }
    var hasLocation by remember { mutableStateOf(feed.hasLocationPermission()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasLocation = result.values.any { it }
    }
    DisposableEffect(hasLocation) {
        if (hasLocation) feed.start()
        onDispose { feed.stop() }
    }

    fun currentOrigin(): GeoPoint? = RadarSession.manualOrigin
        ?: fix?.takeIf { System.currentTimeMillis() - it.timeMs <= GpsFixPolicy.STALE_FIX_MS }?.let { GeoPoint(it.lat, it.lon) }

    // The link must match the route on screen even if the phone has moved since.
    var routedFrom by remember { mutableStateOf(RadarSession.route?.points?.firstOrNull()) }

    fun planTo(destination: RadarPlace) {
        RadarSession.destination = destination
        val origin = currentOrigin()
        if (origin == null) {
            error = "Aap ki location abhi nahi mili. Location on karein, ya map par pin rakh kar 'Pin se shuru' dabayein."
            return
        }
        job?.cancel()
        job = scope.launch {
            busy = true
            error = null
            routes = emptyList()
            RadarSession.route = null
            val target = GeoPoint(destination.lat, destination.lon)
            RoutePlanner.fetch(RadarSession.travelMode, origin, target).fold(
                onSuccess = {
                    routedFrom = origin
                    routes = it
                    RadarSession.route = it.first()
                },
                onFailure = { error = "Route nahi mila: ${it.message ?: "network error"}" }
            )
            busy = false
        }
    }

    fun search(text: String) {
        val destinationText = RoutePlanner.cleanDestination(text)
        if (destinationText.isEmpty()) return
        query = destinationText
        focus.clearFocus()
        scope.launch {
            busy = true
            error = null
            val origin = currentOrigin()
            val (results, note) = geocoder.searchNear(
                destinationText,
                origin?.lat ?: RadarSession.selectedPlace.lat,
                origin?.lon ?: RadarSession.selectedPlace.lon,
                limit = 5
            )
            busy = false
            matches = results
            if (results.isEmpty()) error = note ?: "Jagah nahi mili." else planTo(results.first())
        }
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { search(it) }
        }
    }

    Surface(
        color = JarvisSurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag("route_panel")
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("LIVE NAVIGATION", color = JarvisCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            val origin = RadarSession.manualOrigin
            Text(
                text = when {
                    origin != null -> String.format(Locale.US, "Shuru: pin %.5f, %.5f", origin.lat, origin.lon)
                    fix != null -> String.format(Locale.US, "Shuru: meri location %.5f, %.5f (%s)", fix!!.lat, fix!!.lon, GpsFixPolicy.formatAccuracy(fix!!.accuracyM))
                    hasLocation -> "Location dhoondh raha hoon…"
                    else -> "Location permission chahiye."
                },
                color = JarvisTextSecondary,
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasLocation) {
                    Button(onClick = {
                        permission.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    }) { Text("Allow location") }
                }
                OutlinedButton(onClick = {
                    RadarSession.manualOrigin = GeoPoint(RadarSession.selectedPlace.lat, RadarSession.selectedPlace.lon)
                }) { Text("Pin se shuru", color = JarvisCyan, fontSize = 12.sp) }
                if (origin != null) {
                    OutlinedButton(onClick = { RadarSession.manualOrigin = null }) {
                        Text("Meri location", color = JarvisCyan, fontSize = 12.sp)
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Kahan jana hai?") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = {
                        runCatching {
                            voice.launch(
                                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                            )
                        }.onFailure { error = "Voice input is phone par available nahi." }
                    }) { Icon(Icons.Rounded.Mic, contentDescription = "Speak destination", tint = JarvisCyan) }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search(query) }),
                modifier = Modifier.fillMaxWidth().testTag("route_destination_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                TravelMode.entries.forEach { mode ->
                    val active = RadarSession.travelMode == mode
                    OutlinedButton(
                        onClick = {
                            RadarSession.travelMode = mode
                            RadarSession.destination?.let { planTo(it) }
                        },
                        border = BorderStroke(1.dp, if (active) JarvisCyan else JarvisTextSecondary)
                    ) { Text(mode.label, fontSize = 12.sp, color = if (active) JarvisCyan else JarvisTextSecondary) }
                }
            }
            Button(onClick = { search(query) }, enabled = !busy) { Text(if (busy) "Route bana raha hoon…" else "Rasta dikhao") }

            if (matches.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    matches.forEach { place ->
                        val active = place == RadarSession.destination
                        OutlinedButton(onClick = { planTo(place) }) {
                            Text(
                                listOfNotNull(place.primaryName, place.region).joinToString(", "),
                                fontSize = 11.sp,
                                color = if (active) JarvisAmber else JarvisTextPrimary
                            )
                        }
                    }
                }
            }
            error?.let { Text(it, color = JarvisAmber, fontSize = 12.sp) }

            if (routes.size > 1) {
                val shortest = routes.minBy { it.distanceMeters }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { RadarSession.route = routes.first() }) { Text("Fastest", color = JarvisCyan, fontSize = 12.sp) }
                    OutlinedButton(onClick = { RadarSession.route = shortest }) { Text("Shortest", color = JarvisCyan, fontSize = 12.sp) }
                }
            }

            // The route answer is exactly two lines: directions, then the Google Maps link.
            val route = RadarSession.route
            val from = routedFrom
            val to = RadarSession.destination
            if (route != null && from != null && to != null) {
                val link = RoutePlanner.googleMapsLink(RadarSession.travelMode, from, GeoPoint(to.lat, to.lon))
                Text(
                    RoutePlanner.summaryLine(route, RadarSession.travelMode),
                    color = JarvisTextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.testTag("route_summary")
                )
                Text(
                    link,
                    color = JarvisElectricBlue,
                    fontSize = 12.sp,
                    maxLines = 1,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
                        .padding(vertical = 6.dp)
                        .testTag("route_maps_link")
                )
            }
        }
    }
}
