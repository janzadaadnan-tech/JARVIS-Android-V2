package com.jarvis.assistant.futuristic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val SELECTED_SOURCE_ID = "jarvis-selected-source"
private const val SELECTED_HALO_LAYER_ID = "jarvis-selected-halo"
private const val SELECTED_CORE_LAYER_ID = "jarvis-selected-core"
private const val NEARBY_SOURCE_ID = "jarvis-nearby-source"
private const val NEARBY_LAYER_ID = "jarvis-nearby-layer"

/**
 * Production-grade interactive MapLibre GL world map wrapped safely for Jetpack Compose.
 * Supports smooth pinch-zoom, pan/drag, rotation, tilt/pitch, smooth camera flyTo transitions,
 * real vector & raster layers, GeoJSON markers, and full Android lifecycle cleanup.
 */
@Composable
fun GlobalMapLibreView(
    selectedPlace: RadarPlace,
    nearbyPois: List<RadarNearbyPoi>,
    mapLayer: RadarMapLayer,
    cameraRequestId: Int,
    cameraTargetZoom: Double,
    zoomDeltaRequest: Pair<Int, Double>?,
    resetBearingRequestId: Int,
    tiltToggleRequest: Pair<Int, Double>?,
    onMapTap: (lat: Double, lon: Double) -> Unit,
    onCameraMoved: (lat: Double, lon: Double, zoom: Double, bearing: Double) -> Unit,
    onStyleLoadingChanged: (Boolean) -> Unit,
    onMapError: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnTap by rememberUpdatedState(onMapTap)
    val currentOnCameraMoved by rememberUpdatedState(onCameraMoved)
    val currentOnLoading by rememberUpdatedState(onStyleLoadingChanged)
    val currentOnError by rememberUpdatedState(onMapError)
    val currentPlace by rememberUpdatedState(selectedPlace)
    val currentNearby by rememberUpdatedState(nearbyPois)

    val mapInitError = remember {
        runCatching {
            MapLibre.getInstance(context.applicationContext)
            null
        }.getOrElse { it.localizedMessage ?: "Map renderer unavailable on this device." }
    }

    if (mapInitError != null) {
        LaunchedEffect(mapInitError) { currentOnError(mapInitError) }
        return
    }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
        }
    }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedLayer by remember { mutableStateOf<RadarMapLayer?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> runCatching { mapView.onStart() }
                Lifecycle.Event.ON_RESUME -> runCatching { mapView.onResume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { mapView.onPause() }
                Lifecycle.Event.ON_STOP -> runCatching { mapView.onStop() }
                Lifecycle.Event.ON_DESTROY -> runCatching { mapView.onDestroy() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { mapView.onPause() }
            runCatching { mapView.onStop() }
            runCatching { mapView.onDestroy() }
        }
    }

    // Apply style changes cleanly and re-attach marker layers
    LaunchedEffect(mapRef, mapLayer) {
        val map = mapRef ?: return@LaunchedEffect
        if (loadedLayer == mapLayer) return@LaunchedEffect
        currentOnLoading(true)
        currentOnError(null)
        val styleSpec = RadarMapStyles.styleUrlFor(mapLayer)
        val builder = if (RadarMapStyles.isRemoteStyleUrl(mapLayer)) {
            Style.Builder().fromUri(styleSpec)
        } else {
            Style.Builder().fromJson(styleSpec)
        }
        runCatching {
            map.setStyle(builder) { style ->
                attachMarkerLayers(style, currentPlace, currentNearby)
                loadedLayer = mapLayer
                currentOnLoading(false)
            }
        }.onFailure { err ->
            currentOnLoading(false)
            currentOnError(err.localizedMessage ?: "Failed to load ${mapLayer.shortLabel} layer.")
        }
    }

    // Update marker GeoJSON whenever selected place or nearby POIs change
    LaunchedEffect(mapRef, loadedLayer, selectedPlace, nearbyPois) {
        val style = mapRef?.style ?: return@LaunchedEffect
        if (!style.isFullyLoaded) return@LaunchedEffect
        updateSelectedMarker(style, selectedPlace)
        updateNearbyMarkers(style, nearbyPois)
    }

    // Smoothly fly camera on explicit search / chip / selection requests
    LaunchedEffect(mapRef, cameraRequestId) {
        if (cameraRequestId <= 0) return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        val target = CameraPosition.Builder()
            .target(LatLng(selectedPlace.lat, selectedPlace.lon))
            .zoom(cameraTargetZoom)
            .build()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(target), 950)
    }

    // Explicit +/- zoom buttons
    LaunchedEffect(mapRef, zoomDeltaRequest) {
        val req = zoomDeltaRequest ?: return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        val nextZoom = (map.cameraPosition.zoom + req.second).coerceIn(1.2, 18.5)
        map.animateCamera(CameraUpdateFactory.zoomTo(nextZoom), 320)
    }

    // Compass reset north
    LaunchedEffect(mapRef, resetBearingRequestId) {
        if (resetBearingRequestId <= 0) return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        val pos = CameraPosition.Builder(map.cameraPosition).bearing(0.0).tilt(0.0).build()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 450)
    }

    // 2D / 3D tilt toggle (45° perspective for roads, buildings & terrain)
    LaunchedEffect(mapRef, tiltToggleRequest) {
        val req = tiltToggleRequest ?: return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        val pos = CameraPosition.Builder(map.cameraPosition).tilt(req.second).build()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 500)
    }

    AndroidView(
        factory = {
            mapView.apply {
                addOnDidFailLoadingMapListener { msg ->
                    currentOnLoading(false)
                    currentOnError(msg.ifBlank { "Unable to load map tiles. Check network connection." })
                }
                addOnDidFinishLoadingStyleListener {
                    currentOnLoading(false)
                    currentOnError(null)
                }
                getMapAsync { map ->
                    map.uiSettings.apply {
                        isZoomGesturesEnabled = true
                        isScrollGesturesEnabled = true
                        isRotateGesturesEnabled = true
                        isTiltGesturesEnabled = true
                        isDoubleTapGesturesEnabled = true
                        isCompassEnabled = true
                        isAttributionEnabled = true
                        isLogoEnabled = true
                    }
                    map.setMinZoomPreference(1.0)
                    map.setMaxZoomPreference(18.5)
                    map.cameraPosition = CameraPosition.Builder()
                        .target(LatLng(currentPlace.lat, currentPlace.lon))
                        .zoom(4.2)
                        .build()
                    map.addOnMapClickListener { latLng ->
                        currentOnTap(latLng.latitude, latLng.longitude)
                        true
                    }
                    map.addOnCameraIdleListener {
                        val pos = map.cameraPosition
                        val target = pos.target ?: return@addOnCameraIdleListener
                        currentOnCameraMoved(target.latitude, target.longitude, pos.zoom, pos.bearing)
                    }
                    mapRef = map
                }
            }
        },
        update = { },
        modifier = modifier
    )
}

private fun attachMarkerLayers(
    style: Style,
    selected: RadarPlace,
    nearby: List<RadarNearbyPoi>
) {
    runCatching {
        if (style.getSource(NEARBY_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(NEARBY_SOURCE_ID, nearbyCollection(nearby)))
        }
        if (style.getLayer(NEARBY_LAYER_ID) == null) {
            style.addLayer(
                CircleLayer(NEARBY_LAYER_ID, NEARBY_SOURCE_ID).withProperties(
                    circleColor("#10B981"),
                    circleRadius(5.5f),
                    circleStrokeColor("#E0F7FA"),
                    circleStrokeWidth(1.5f),
                    circleOpacity(0.9f)
                )
            )
        }
        if (style.getSource(SELECTED_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(SELECTED_SOURCE_ID, selectedCollection(selected)))
        }
        if (style.getLayer(SELECTED_HALO_LAYER_ID) == null) {
            style.addLayer(
                CircleLayer(SELECTED_HALO_LAYER_ID, SELECTED_SOURCE_ID).withProperties(
                    circleColor("#F59E0B"),
                    circleRadius(14f),
                    circleOpacity(0.28f),
                    circleStrokeColor("#00E5FF"),
                    circleStrokeWidth(1.8f)
                )
            )
        }
        if (style.getLayer(SELECTED_CORE_LAYER_ID) == null) {
            style.addLayer(
                CircleLayer(SELECTED_CORE_LAYER_ID, SELECTED_SOURCE_ID).withProperties(
                    circleColor("#F59E0B"),
                    circleRadius(6.5f),
                    circleStrokeColor("#031120"),
                    circleStrokeWidth(2f)
                )
            )
        }
    }
}

private fun updateSelectedMarker(style: Style, selected: RadarPlace) {
    (style.getSource(SELECTED_SOURCE_ID) as? GeoJsonSource)?.setGeoJson(selectedCollection(selected))
}

private fun updateNearbyMarkers(style: Style, nearby: List<RadarNearbyPoi>) {
    (style.getSource(NEARBY_SOURCE_ID) as? GeoJsonSource)?.setGeoJson(nearbyCollection(nearby))
}

private fun selectedCollection(place: RadarPlace): FeatureCollection =
    FeatureCollection.fromFeature(
        Feature.fromGeometry(Point.fromLngLat(place.lon, place.lat))
    )

private fun nearbyCollection(pois: List<RadarNearbyPoi>): FeatureCollection =
    FeatureCollection.fromFeatures(
        pois.map { poi ->
            Feature.fromGeometry(Point.fromLngLat(poi.lon, poi.lat))
        }
    )
