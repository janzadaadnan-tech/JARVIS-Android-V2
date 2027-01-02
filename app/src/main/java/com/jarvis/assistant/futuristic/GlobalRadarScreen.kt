package com.jarvis.assistant.futuristic

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.futuristic.cctv.CameraDirectory
import com.jarvis.assistant.futuristic.cctv.CameraFeed
import com.jarvis.assistant.futuristic.cctv.CameraPanel
import com.jarvis.assistant.futuristic.cctv.LiveViewDialog
import com.jarvis.assistant.futuristic.cctv.PrivateCameraStore
import com.jarvis.assistant.futuristic.nav.RoutePanel
import com.jarvis.assistant.futuristic.GlobalGeocodingClient.Companion.toOfflineRadarPlace
import com.jarvis.assistant.network.IntelSource
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The same live map serves the RADAR, NAV and CCTV tabs; only the panel below it changes. */
enum class RadarScreenMode { RADAR, NAV, CCTV }

/**
 * Upgraded Global Radar (Iron Man Suite Module 2/12):
 * Real interactive MapLibre GL world map (OpenFreeMap Dark/Street, OpenTopoMap Terrain,
 * Esri World Imagery Satellite Hybrid) with non-blocking cyan Tactical Radar HUD overlay,
 * live forward & reverse geocoding, multilingual voice search, live Open-Meteo weather/timezone,
 * nearby POIs, regional news, and preserved offline globe fallback.
 */
@Composable
fun GlobalRadarScreen(
    isLoadingIntel: Boolean,
    lastIntelSummary: String?,
    lastIntelSources: List<IntelSource>,
    lastIntelQuery: String,
    lastIntelFetchedAtMillis: Long?,
    onFetchWeather: (String) -> Unit,
    onFetchIntel: (String) -> Unit,
    workerBaseUrl: String = JarvisConfig.DEFAULT_WORKER_URL,
    mode: RadarScreenMode = RadarScreenMode.RADAR,
    onOpenModule: (FuturisticModule) -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val geocoder = remember { GlobalGeocodingClient() }

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember {
        mutableStateOf(WorldCityCatalog.locations.take(10).map { it.toOfflineRadarPlace() })
    }
    var isSearching by remember { mutableStateOf(false) }
    var searchNote by remember { mutableStateOf<String?>(null) }

    var selectedPlace by RadarSession::selectedPlace
    var mapLayer by RadarSession::mapLayer
    var overlayMode by remember { mutableStateOf(RadarOverlayMode.TACTICAL_OVERLAY) }
    var useLegacyGlobeFallback by remember { mutableStateOf(false) }
    var legacyAutoSpin by remember { mutableStateOf(false) }

    var cameraRequestId by remember { mutableIntStateOf(0) }
    var cameraTargetZoom by remember { mutableDoubleStateOf(5.2) }
    var zoomDeltaRequest by remember { mutableStateOf<Pair<Int, Double>?>(null) }
    var resetBearingRequestId by remember { mutableIntStateOf(0) }
    var is3dTiltEnabled by RadarSession::is3d
    var tiltToggleRequest by remember { mutableStateOf<Pair<Int, Double>?>(null) }

    var liveCameraLat by remember { mutableDoubleStateOf(selectedPlace.lat) }
    var liveCameraLon by remember { mutableDoubleStateOf(selectedPlace.lon) }
    var liveCameraZoom by remember { mutableDoubleStateOf(RadarSession.zoom) }
    var isMapExpanded by remember { mutableStateOf(false) }
    val cameraStore = remember { PrivateCameraStore(context) }
    var cameras by remember { mutableStateOf<List<CameraFeed>>(emptyList()) }
    var cameraNotes by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoadingCameras by remember { mutableStateOf(false) }
    var cameraRefresh by remember { mutableIntStateOf(0) }
    var openCamera by remember { mutableStateOf<CameraFeed?>(null) }
    var tapJob by remember { mutableStateOf<Job?>(null) }
    var liveCameraBearing by remember { mutableDoubleStateOf(0.0) }

    var isStyleLoading by remember { mutableStateOf(true) }
    var mapError by remember { mutableStateOf<String?>(null) }

    var liveMetrics by remember { mutableStateOf<RadarLiveMetrics?>(null) }
    var isLoadingMetrics by remember { mutableStateOf(false) }
    var metricsError by remember { mutableStateOf<String?>(null) }

    var nearbyPois by remember { mutableStateOf<List<RadarNearbyPoi>>(emptyList()) }
    var isLoadingPois by remember { mutableStateOf(false) }
    var isReverseGeocoding by remember { mutableStateOf(false) }

    var providerStatus by remember { mutableStateOf(RadarProviderStatus()) }

    fun loadLiveTelemetry(place: RadarPlace) {
        scope.launch {
            isLoadingMetrics = true
            metricsError = null
            geocoder.fetchLiveMetrics(place.lat, place.lon).fold(
                onSuccess = { metrics ->
                    liveMetrics = metrics
                    isLoadingMetrics = false
                },
                onFailure = { err ->
                    metricsError = err.localizedMessage ?: "Live weather/timezone unavailable."
                    isLoadingMetrics = false
                }
            )
        }
    }

    fun selectAndFlyTo(place: RadarPlace, zoom: Double) {
        tapJob?.cancel()
        isReverseGeocoding = false
        liveMetrics = null
        selectedPlace = place
        cameraTargetZoom = zoom
        cameraRequestId++
        nearbyPois = emptyList()
        loadLiveTelemetry(place)
    }

    fun runSearch(rawQuery: String) {
        val q = rawQuery.trim()
        focusManager.clearFocus()
        if (q.isEmpty()) {
            searchResults = WorldCityCatalog.locations.take(10).map { it.toOfflineRadarPlace() }
            searchNote = null
            return
        }
        scope.launch {
            isSearching = true
            searchNote = null
            val (results, err) = geocoder.searchNear(q, selectedPlace.lat, selectedPlace.lon, limit = 8)
            isSearching = false
            searchResults = results
            searchNote = err
            if (results.isNotEmpty()) {
                val top = results.first()
                useLegacyGlobeFallback = false
                selectAndFlyTo(top, GlobalGeocodingClient.zoomForPlaceType(top.placeType))
            }
        }
    }

    fun handleMapTap(lat: Double, lon: Double) {
        val provisional = RadarPlace(
            displayName = String.format(Locale.US, "%.4f°, %.4f°", lat, lon),
            primaryName = "Identifying location…",
            lat = lat,
            lon = lon,
            sourceLabel = "GPS Coordinates",
            isLiveVerified = false
        )
        selectedPlace = provisional
        nearbyPois = emptyList()
        liveMetrics = null
        tapJob?.cancel()
        tapJob = scope.launch {
            isReverseGeocoding = true
            val (result, err) = geocoder.reverseGeocode(lat, lon)
            // The pin stays exactly where it was tapped; only the name comes from the geocoder.
            val resolved = result.copy(lat = lat, lon = lon)
            selectedPlace = resolved
            searchNote = err
            isReverseGeocoding = false
            loadLiveTelemetry(resolved)
        }
    }

    fun loadNearbyPlaces() {
        scope.launch {
            isLoadingPois = true
            geocoder.fetchNearbyPois(selectedPlace.lat, selectedPlace.lon, "landmark").fold(
                onSuccess = { list ->
                    nearbyPois = list
                    isLoadingPois = false
                },
                onFailure = { err ->
                    searchNote = err.localizedMessage ?: "Nearby places unavailable."
                    isLoadingPois = false
                }
            )
        }
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                searchQuery = spoken
                runSearch(spoken)
            }
        }
    }

    val startVoiceSearch: () -> Unit = {
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak country, city, or landmark (EN / UR / HI)")
            }
            voiceSearchLauncher.launch(intent)
        }.onFailure {
            searchNote = "Voice search unavailable on this device — type a location instead."
        }
    }

    LaunchedEffect(Unit) {
        loadLiveTelemetry(selectedPlace)
        providerStatus = geocoder.fetchWorkerRadarConfig(workerBaseUrl)
    }

    // Cameras around whatever point is selected, refreshed after the point settles.
    LaunchedEffect(selectedPlace.lat, selectedPlace.lon, cameraRefresh) {
        val lat = selectedPlace.lat
        val lon = selectedPlace.lon
        cameras = emptyList()
        cameraNotes = emptyList()
        isLoadingCameras = true
        delay(700)
        val mine = cameraStore.load().filter { it.distanceKm(lat, lon) <= CameraDirectory.RADIUS_M / 1000.0 }
        cameras = mine
        val found = CameraDirectory.findNear(lat, lon, cameraStore.windyKey)
        cameras = mine + found.cameras
        cameraNotes = found.notes
        isLoadingCameras = false
    }

    // True while the map is being dragged away from the pin.
    var userPanned by remember { mutableStateOf(false) }

    BackHandler(enabled = isMapExpanded) { isMapExpanded = false }

    openCamera?.let { camera ->
        LiveViewDialog(
            camera = camera,
            distanceKm = camera.distanceKm(selectedPlace.lat, selectedPlace.lon),
            onDismiss = { openCamera = null }
        )
    }

    val openDirections: () -> Unit = {
        val navUri = Uri.parse(
            String.format(
                Locale.US,
                "google.navigation:q=%.5f,%.5f",
                selectedPlace.lat,
                selectedPlace.lon
            )
        )
        val osmFallback = Uri.parse(
            String.format(
                Locale.US,
                "https://www.openstreetmap.org/directions?to=%.5f,%.5f",
                selectedPlace.lat,
                selectedPlace.lon
            )
        )
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, navUri))
        }.onFailure {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, osmFallback)) }
        }
    }

    val openInMaps: () -> Unit = {
        val label = Uri.encode(selectedPlace.primaryName)
        val geoUri = Uri.parse(
            String.format(
                Locale.US,
                "geo:%.5f,%.5f?q=%.5f,%.5f(%s)",
                selectedPlace.lat,
                selectedPlace.lon,
                selectedPlace.lat,
                selectedPlace.lon,
                label
            )
        )
        val osmFallback = Uri.parse(
            String.format(
                Locale.US,
                "https://www.openstreetmap.org/?mlat=%.5f&mlon=%.5f#map=12/%.5f/%.5f",
                selectedPlace.lat,
                selectedPlace.lon,
                selectedPlace.lat,
                selectedPlace.lon
            )
        )
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
        }.onFailure {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, osmFallback)) }
        }
    }

    val mapCardContent: @Composable (Modifier) -> Unit = { mod ->
        Box(
            modifier = mod
                .background(Color(0xFF020914), RoundedCornerShape(18.dp))
                .border(1.2.dp, JarvisCyan.copy(alpha = 0.52f), RoundedCornerShape(18.dp))
        ) {
            if (useLegacyGlobeFallback) {
                LegacyRadarGlobeView(
                    selectedLat = selectedPlace.lat,
                    selectedLon = selectedPlace.lon,
                    autoSpin = legacyAutoSpin,
                    onDragStoppedSpin = { legacyAutoSpin = false },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                GlobalMapLibreView(
                    selectedPlace = selectedPlace,
                    nearbyPois = nearbyPois,
                    mapLayer = mapLayer,
                    cameraRequestId = cameraRequestId,
                    cameraTargetZoom = cameraTargetZoom,
                    zoomDeltaRequest = zoomDeltaRequest,
                    resetBearingRequestId = resetBearingRequestId,
                    tiltToggleRequest = tiltToggleRequest,
                    onMapTap = ::handleMapTap,
                    onCameraMoved = { lat, lon, zoom, bearing ->
                        liveCameraLat = lat
                        liveCameraLon = lon
                        liveCameraZoom = zoom
                        RadarSession.zoom = zoom
                        liveCameraBearing = bearing
                    },
                    onStyleLoadingChanged = { loading -> isStyleLoading = loading },
                    onMapError = { err -> mapError = err },
                    modifier = Modifier.fillMaxSize(),
                    cameras = cameras,
                    onCameraTap = { id -> openCamera = cameras.firstOrNull { it.id == id } },
                    routePoints = if (mode == RadarScreenMode.NAV) RadarSession.route?.points.orEmpty() else emptyList(),
                    show3d = is3dTiltEnabled,
                    initialZoom = RadarSession.zoom,
                    onUserPanned = { userPanned = true }
                )
            }

            // Non-blocking holographic HUD overlay (Canvas has zero pointerInput!)
            if (overlayMode == RadarOverlayMode.TACTICAL_OVERLAY && !useLegacyGlobeFallback) {
                TacticalRadarHudOverlay(modifier = Modifier.fillMaxSize())
            }

            // Top-left live telemetry badge
            Surface(
                color = Color(0xCC041022),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, JarvisCyan.copy(alpha = 0.45f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) {
                    Text(
                        text = if (useLegacyGlobeFallback) "OFFLINE GLOBE FALLBACK"
                        else if (overlayMode == RadarOverlayMode.TACTICAL_OVERLAY) "HUD OVERLAY (VISUAL)"
                        else "REAL EARTH • ${mapLayer.shortLabel.uppercase()}",
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (useLegacyGlobeFallback) JarvisAmber else JarvisCyan
                    )
                    Text(
                        text = String.format(Locale.US, "PIN %.4f°, %.4f°", selectedPlace.lat, selectedPlace.lon),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = JarvisTextPrimary
                    )
                    Text(
                        text = if (userPanned) String.format(Locale.US, "CENTER %.4f°, %.4f°  Z%.1f", liveCameraLat, liveCameraLon, liveCameraZoom)
                        else String.format(Locale.US, "Z%.1f", liveCameraZoom),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = JarvisTextSecondary
                    )
                }
            }

            // Right-edge compact map controls (all 48.dp touch targets)
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
            ) {
                MapControlButton(
                    icon = if (isMapExpanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = if (isMapExpanded) "Collapse map" else "Fullscreen map",
                    testTag = "radar_fullscreen_toggle",
                    onClick = { isMapExpanded = !isMapExpanded }
                )
                if (!useLegacyGlobeFallback) {
                    MapControlButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Zoom in",
                        testTag = "radar_zoom_in",
                        onClick = {
                            zoomDeltaRequest = ((zoomDeltaRequest?.first ?: 0) + 1) to 1.2
                        }
                    )
                    MapControlButton(
                        icon = Icons.Rounded.Remove,
                        contentDescription = "Zoom out",
                        testTag = "radar_zoom_out",
                        onClick = {
                            zoomDeltaRequest = ((zoomDeltaRequest?.first ?: 0) + 1) to -1.2
                        }
                    )
                    MapControlButton(
                        icon = Icons.Rounded.ViewInAr,
                        contentDescription = "Toggle 3D tilt",
                        active = is3dTiltEnabled,
                        testTag = "radar_tilt_toggle",
                        onClick = {
                            is3dTiltEnabled = !is3dTiltEnabled
                            // Buildings only exist from street level, so 3D flies in close.
                            if (is3dTiltEnabled && liveCameraZoom < 15.5) {
                                selectAndFlyTo(selectedPlace, 16.5)
                            } else {
                                tiltToggleRequest = ((tiltToggleRequest?.first ?: 0) + 1) to if (is3dTiltEnabled) 55.0 else 0.0
                            }
                        }
                    )
                    MapControlButton(
                        icon = Icons.Rounded.Explore,
                        contentDescription = "Reset north and tilt",
                        testTag = "radar_compass_reset",
                        onClick = {
                            is3dTiltEnabled = false
                            resetBearingRequestId++
                        }
                    )
                    MapControlButton(
                        icon = Icons.Rounded.MyLocation,
                        contentDescription = "Recenter on selected place",
                        testTag = "radar_recenter",
                        onClick = {
                            userPanned = false
                            selectAndFlyTo(selectedPlace, liveCameraZoom.coerceAtLeast(6.0))
                        }
                    )
                }
            }

            // Style loading indicator
            if (isStyleLoading && !useLegacyGlobeFallback) {
                Surface(
                    color = Color(0xCC041022),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        CircularProgressIndicator(color = JarvisCyan, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Loading map tiles…", fontSize = 10.sp, color = JarvisTextPrimary)
                    }
                }
            }

            // Map tile failure notice with one-tap offline globe fallback
            if (!mapError.isNullOrBlank() && !useLegacyGlobeFallback) {
                Surface(
                    color = Color(0xE61F0B12),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, JarvisRose.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = mapError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = JarvisTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = JarvisAmber.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .clickable { useLegacyGlobeFallback = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text("Offline Globe", fontSize = 10.sp, color = JarvisAmber, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    val controlsAndIntelPanel: @Composable (Modifier) -> Unit = { mod ->
        LazyColumn(
            modifier = mod.imePadding(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (mode == RadarScreenMode.NAV) {
                item { RoutePanel() }
            }
            if (mode == RadarScreenMode.CCTV) {
                item {
                    CameraPanel(
                        placeName = selectedPlace.primaryName,
                        lat = selectedPlace.lat,
                        lon = selectedPlace.lon,
                        cameras = cameras,
                        notes = cameraNotes,
                        loading = isLoadingCameras,
                        store = cameraStore,
                        onOpen = { openCamera = it },
                        onChanged = { cameraRefresh++ }
                    )
                }
            }

            // Geocoding / search status note
            if (!searchNote.isNullOrBlank()) {
                item {
                    Text(
                        text = searchNote.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = JarvisAmber
                    )
                }
            }

            // Search results / quick city hub chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(searchResults, key = { "${it.primaryName}_${it.lat}_${it.lon}" }) { place ->
                        val active = place.primaryName == selectedPlace.primaryName &&
                            kotlin.math.abs(place.lat - selectedPlace.lat) < 0.01
                        Surface(
                            color = if (active) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (active) JarvisCyan else JarvisSurfaceBorder),
                            modifier = Modifier
                                .clickable {
                                    useLegacyGlobeFallback = false
                                    selectAndFlyTo(place, GlobalGeocodingClient.zoomForPlaceType(place.placeType))
                                }
                                .testTag("radar_place_chip")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = if (place.isLiveVerified) JarvisEmerald else JarvisTextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = place.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) JarvisCyan else JarvisTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Selected Location Detail Card
            item {
                Surface(
                    color = JarvisSurfaceElevated,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isReverseGeocoding) "Resolving coordinates…" else selectedPlace.primaryName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = JarvisCyan,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = selectedPlace.subtitle(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = JarvisTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = if (selectedPlace.isLiveVerified) JarvisEmerald.copy(alpha = 0.16f) else JarvisAmber.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (selectedPlace.isLiveVerified) "LIVE GEO" else "OFFLINE",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedPlace.isLiveVerified) JarvisEmerald else JarvisAmber,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = "${selectedPlace.formattedCoords()} • ${selectedPlace.sourceLabel}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = JarvisTextMuted
                        )

                        Text(
                            text = if (isLoadingCameras) "CCTV: dhoondh raha hoon…" else "CCTV nearby: ${cameras.size} — list dekhne ke liye tap karein",
                            fontSize = 11.sp,
                            color = JarvisAmber,
                            modifier = Modifier
                                .clickable { onOpenModule(FuturisticModule.CCTV) }
                                .padding(vertical = 4.dp)
                        )

                        // Real Weather, Timezone & Elevation Metrics
                        if (isLoadingMetrics) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = JarvisCyan, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Fetching live weather & timezone…", style = MaterialTheme.typography.labelSmall, color = JarvisTextSecondary)
                            }
                        } else if (liveMetrics != null) {
                            val m = liveMetrics!!
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                m.temperatureC?.let {
                                    RadarMetricPill("TEMP", String.format(Locale.US, "%.1f°C", it), JarvisCyan)
                                }
                                m.conditionLabel?.let {
                                    RadarMetricPill("SKY", it, JarvisTextPrimary)
                                }
                                m.humidityPercent?.let {
                                    RadarMetricPill("HUMIDITY", "$it%", JarvisElectricBlue)
                                }
                                m.windKph?.let {
                                    RadarMetricPill("WIND", String.format(Locale.US, "%.0f km/h", it), JarvisEmerald)
                                }
                                (m.timezoneAbbrev ?: m.timezoneId ?: selectedPlace.timezoneId)?.let {
                                    RadarMetricPill("TIMEZONE", it, JarvisAmber)
                                }
                                (m.elevationMeters ?: selectedPlace.elevationMeters)?.let {
                                    RadarMetricPill("ELEV", "${it.toInt()} m", JarvisTextSecondary)
                                }
                                selectedPlace.population?.let { pop ->
                                    RadarMetricPill("POP", formatPopulation(pop), JarvisTextSecondary)
                                }
                            }
                            Text(
                                text = "Live Verified • Open-Meteo${m.localTimeIso?.let { " • Local: ${it.replace('T', ' ')}" } ?: ""}",
                                fontSize = 10.sp,
                                color = JarvisEmerald
                            )
                        } else if (!metricsError.isNullOrBlank()) {
                            Text(metricsError.orEmpty(), fontSize = 10.sp, color = JarvisAmber)
                        }

                        // Action Buttons Row 1: Weather & Regional News (Worker /intel)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onFetchWeather(selectedPlace.primaryName) },
                                enabled = !isLoadingIntel,
                                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("radar_weather_button")
                            ) {
                                Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Briefing", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onFetchIntel("latest news in ${selectedPlace.primaryName} ${selectedPlace.country.orEmpty()}") },
                                enabled = !isLoadingIntel,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("radar_intel_button")
                            ) {
                                Icon(Icons.Rounded.Public, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("News", color = JarvisCyan, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }

                        // Action Buttons Row 2: Directions, Open in Maps, Nearby POIs
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = openDirections,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("radar_directions_button")
                            ) {
                                Icon(Icons.Rounded.Directions, contentDescription = null, tint = JarvisEmerald, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Directions", color = JarvisEmerald, fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = openInMaps,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("radar_open_maps_button")
                            ) {
                                Icon(Icons.Rounded.Map, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Maps", color = JarvisCyan, fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { loadNearbyPlaces() },
                                enabled = !isLoadingPois,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("radar_nearby_button")
                            ) {
                                if (isLoadingPois) {
                                    CircularProgressIndicator(color = JarvisAmber, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Nearby", color = JarvisAmber, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Nearby POIs when fetched
            if (nearbyPois.isNotEmpty()) {
                item {
                    Surface(
                        color = JarvisSurfaceElevated,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, JarvisSurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("NEARBY PLACES (OpenStreetMap / Photon)", style = MaterialTheme.typography.labelSmall, color = JarvisEmerald, fontWeight = FontWeight.Bold)
                            nearbyPois.forEach { poi ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectAndFlyTo(
                                                RadarPlace(
                                                    displayName = poi.name,
                                                    primaryName = poi.name,
                                                    country = selectedPlace.country,
                                                    lat = poi.lat,
                                                    lon = poi.lon,
                                                    placeType = poi.category,
                                                    sourceLabel = "Photon / OpenStreetMap (Live)",
                                                    isLiveVerified = true
                                                ),
                                                zoom = 14.2
                                            )
                                        }
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(poi.name, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(poi.category, fontSize = 10.sp, color = JarvisTextMuted)
                                    }
                                    Text(
                                        String.format(Locale.US, "%.1f km", poi.distanceKm),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = JarvisCyan
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Worker /intel Regional News or Briefing Response
            if (isLoadingIntel) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        CircularProgressIndicator(color = JarvisCyan, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Querying live intelligence feed…", color = JarvisTextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (!lastIntelSummary.isNullOrBlank()) {
                item {
                    val timestamp = remember(lastIntelFetchedAtMillis) {
                        if (lastIntelFetchedAtMillis != null && lastIntelFetchedAtMillis > 0L) {
                            SimpleDateFormat("HH:mm:ss z", Locale.US).format(Date(lastIntelFetchedAtMillis))
                        } else "Live"
                    }
                    Surface(
                        color = JarvisSurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, JarvisSurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = lastIntelQuery.ifBlank { selectedPlace.displayName },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = JarvisCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(timestamp, style = MaterialTheme.typography.labelSmall, color = JarvisTextMuted)
                            }
                            Text(lastIntelSummary, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                            if (lastIntelSources.isNotEmpty()) {
                                Text("Verified Sources", style = MaterialTheme.typography.labelSmall, color = JarvisAmber)
                                lastIntelSources.take(5).forEach { src ->
                                    Surface(
                                        color = Color(0xFF06162A),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (src.url.startsWith("https://")) {
                                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url))) }
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = src.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = JarvisElectricBlue,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Provider Attribution & Optional Paid Key Status Disclosure
            item {
                Surface(
                    color = Color(0xFF061120),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, JarvisSurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("DATA & PROVIDER STATUS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = JarvisCyan)
                        Text(
                            text = "Active Layer: ${mapLayer.label} • ${mapLayer.attribution}",
                            fontSize = 10.sp,
                            color = JarvisTextSecondary
                        )
                        Text(
                            text = if (providerStatus.paidHighResSatelliteConfigured || providerStatus.paid3dTerrainConfigured) {
                                "Optional Worker high-res imagery/3D key detected. Free public layers remain active by default."
                            } else {
                                "Built-in maps use free OpenFreeMap, OpenTopoMap & Esri World Imagery (no API key required). 3D view shows OpenStreetMap building shapes; photorealistic 3D tiles need a paid provider key."
                            },
                            fontSize = 10.sp,
                            color = JarvisTextMuted
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("global_radar_screen")
    ) {
        // Header + Real Map / Tactical HUD Overlay Toggle
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "GLOBAL EARTH RADAR",
                style = MaterialTheme.typography.titleSmall,
                color = JarvisCyan,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = "${selectedPlace.primaryName} • Tap anywhere to inspect",
                style = MaterialTheme.typography.labelSmall,
                color = JarvisTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            HeaderButton("ROUTE / NAV", mode == RadarScreenMode.NAV, "radar_route_nav_button") {
                onOpenModule(FuturisticModule.NAV)
            }
            Spacer(Modifier.width(6.dp))
            HeaderButton("LIVE CAMS", mode == RadarScreenMode.CCTV, "radar_live_cams_button") {
                onOpenModule(FuturisticModule.CCTV)
            }
            Spacer(Modifier.width(6.dp))
            Surface(
                color = if (overlayMode == RadarOverlayMode.TACTICAL_OVERLAY) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (overlayMode == RadarOverlayMode.TACTICAL_OVERLAY) JarvisCyan else JarvisSurfaceBorder
                ),
                modifier = Modifier
                    .clickable {
                        overlayMode = if (overlayMode == RadarOverlayMode.TACTICAL_OVERLAY) {
                            RadarOverlayMode.REAL_MAP
                        } else {
                            RadarOverlayMode.TACTICAL_OVERLAY
                        }
                    }
                    .testTag("radar_overlay_toggle")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = if (overlayMode == RadarOverlayMode.TACTICAL_OVERLAY) Icons.Rounded.Radar else Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = JarvisCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (overlayMode == RadarOverlayMode.TACTICAL_OVERLAY) "HUD ON" else "REAL MAP",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = JarvisCyan
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Map Layer Switcher Strip + Offline Globe Toggle
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            RadarMapLayer.entries.forEach { layer ->
                val active = !useLegacyGlobeFallback && mapLayer == layer
                Surface(
                    color = if (active) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (active) JarvisCyan else JarvisSurfaceBorder),
                    modifier = Modifier
                        .clickable {
                            useLegacyGlobeFallback = false
                            mapLayer = layer
                        }
                        .testTag("radar_layer_${layer.name.lowercase()}")
                ) {
                    Text(
                        text = layer.shortLabel,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) JarvisCyan else JarvisTextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                    )
                }
            }
            Surface(
                color = if (useLegacyGlobeFallback) JarvisAmber.copy(alpha = 0.22f) else JarvisSurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (useLegacyGlobeFallback) JarvisAmber else JarvisSurfaceBorder),
                modifier = Modifier
                    .clickable {
                        useLegacyGlobeFallback = !useLegacyGlobeFallback
                        if (useLegacyGlobeFallback) legacyAutoSpin = true
                    }
                    .testTag("radar_legacy_globe_toggle")
            ) {
                Text(
                    text = if (useLegacyGlobeFallback) "3D Globe ✓" else "Offline Globe",
                    fontSize = 11.sp,
                    color = if (useLegacyGlobeFallback) JarvisAmber else JarvisTextMuted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Global search stays above the map.
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Country, city, market…", maxLines = 1) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = JarvisCyan) },
            trailingIcon = {
                IconButton(onClick = startVoiceSearch) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Voice search location", tint = JarvisEmerald)
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { userPanned = false; runSearch(searchQuery) }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = JarvisCyan,
                unfocusedBorderColor = JarvisSurfaceBorder,
                focusedTextColor = JarvisTextPrimary,
                unfocusedTextColor = JarvisTextPrimary
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("radar_search_input")
        )
        Spacer(Modifier.height(6.dp))

        val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

        // Responsive Portrait vs Landscape Split
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isWide = maxWidth >= 680.dp
            val availableHeight = maxHeight
            // While typing in the NAV or CCTV panel the map shrinks so the field stays visible.
            val typingInPanel = keyboardOpen && mode != RadarScreenMode.RADAR
            if (isWide) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    mapCardContent(Modifier.weight(0.58f).fillMaxHeight())
                    if (!isMapExpanded) controlsAndIntelPanel(Modifier.weight(0.42f).fillMaxHeight())
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    mapCardContent(
                        Modifier
                            .fillMaxWidth()
                            .height(
                                when {
                                    isMapExpanded -> availableHeight
                                    typingInPanel -> 90.dp
                                    else -> (availableHeight * 0.58f).coerceIn(270.dp, 460.dp)
                                }
                            )
                    )
                    if (!isMapExpanded) {
                        controlsAndIntelPanel(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderButton(label: String, active: Boolean, tag: String, onClick: () -> Unit) {
    Surface(
        color = if (active) JarvisCyan.copy(alpha = 0.22f) else JarvisSurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (active) JarvisCyan else JarvisSurfaceBorder),
        modifier = Modifier.clickable(onClick = onClick).testTag(tag)
    ) {
        Text(
            label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = JarvisCyan,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun MapControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) JarvisCyan.copy(alpha = 0.28f) else Color(0xCC041022),
        shape = CircleShape,
        border = BorderStroke(1.dp, if (active) JarvisCyan else JarvisCyan.copy(alpha = 0.42f)),
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) JarvisAmber else JarvisCyan,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun RadarMetricPill(label: String, value: String, color: Color) {
    Surface(
        color = Color(0xFF06162A),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.8.dp, JarvisSurfaceBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, fontSize = 9.sp, color = JarvisTextMuted, fontFamily = FontFamily.Monospace)
            Text(value, fontSize = 11.sp, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/**
 * Purely visual holographic scanning rings & faint sweep overlay.
 * Consumes ZERO touch events so map zoom, pan, drag, rotate, tilt, and tap remain fully responsive.
 */
@Composable
private fun TacticalRadarHudOverlay(modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "hud_sweep")
    val sweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep_angle"
    )
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.44f

        drawCircle(color = JarvisCyan.copy(alpha = 0.22f), radius = r, center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
        drawCircle(color = JarvisCyan.copy(alpha = 0.14f), radius = r * 0.66f, center = Offset(cx, cy), style = Stroke(0.8.dp.toPx()))
        drawCircle(color = JarvisCyan.copy(alpha = 0.12f), radius = r * 0.33f, center = Offset(cx, cy), style = Stroke(0.8.dp.toPx()))

        // Subtle center reticle
        val cross = 10.dp.toPx()
        drawLine(JarvisCyan.copy(alpha = 0.38f), Offset(cx - cross, cy), Offset(cx + cross, cy), 1.dp.toPx())
        drawLine(JarvisCyan.copy(alpha = 0.38f), Offset(cx, cy - cross), Offset(cx, cy + cross), 1.dp.toPx())

        // Rotating sweep arm
        val rad = sweep * PI.toFloat() / 180f
        drawLine(
            color = JarvisCyan.copy(alpha = 0.34f),
            start = Offset(cx, cy),
            end = Offset(cx + cos(rad) * r, cy + sin(rad) * r),
            strokeWidth = 1.4.dp.toPx()
        )
    }
}

private fun formatPopulation(pop: Long): String = when {
    pop >= 1_000_000L -> String.format(Locale.US, "%.1fM", pop / 1_000_000.0)
    pop >= 1_000L -> String.format(Locale.US, "%.0fK", pop / 1_000.0)
    else -> pop.toString()
}
