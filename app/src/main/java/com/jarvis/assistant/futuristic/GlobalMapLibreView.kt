package com.jarvis.assistant.futuristic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import com.jarvis.assistant.futuristic.cctv.CameraFeed
import com.jarvis.assistant.futuristic.cctv.CameraType
import com.jarvis.assistant.futuristic.nav.GeoPoint
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.fillExtrusionBase
import org.maplibre.android.style.layers.PropertyFactory.fillExtrusionColor
import org.maplibre.android.style.layers.PropertyFactory.fillExtrusionHeight
import org.maplibre.android.style.layers.PropertyFactory.fillExtrusionOpacity
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.LineString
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
private const val ROUTE_SOURCE_ID = "jarvis-route-source"
private const val ROUTE_LAYER_ID = "jarvis-route-line"
private const val ROUTE_ENDS_SOURCE_ID = "jarvis-route-ends-source"
private const val ROUTE_START_LAYER_ID = "jarvis-route-start"
private const val ROUTE_END_LAYER_ID = "jarvis-route-end"
private const val CAMERA_SOURCE_ID = "jarvis-camera-source"
private const val CAMERA_LAYER_ID = "jarvis-camera-pins"
private const val BUILDINGS_SOURCE_ID = "jarvis-buildings-source"
private const val BUILDINGS_LAYER_ID = "jarvis-3d-buildings"
private const val OPENFREEMAP_TILEJSON = "https://tiles.openfreemap.org/planet"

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
    modifier: Modifier = Modifier,
    cameras: List<CameraFeed> = emptyList(),
    onCameraTap: (String) -> Unit = {},
    routePoints: List<GeoPoint> = emptyList(),
    show3d: Boolean = false,
    initialZoom: Double = 4.2,
    onUserPanned: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnTap by rememberUpdatedState(onMapTap)
    val currentOnCameraMoved by rememberUpdatedState(onCameraMoved)
    val currentOnLoading by rememberUpdatedState(onStyleLoadingChanged)
    val currentOnError by rememberUpdatedState(onMapError)
    val currentPlace by rememberUpdatedState(selectedPlace)
    val currentNearby by rememberUpdatedState(nearbyPois)
    val currentCameras by rememberUpdatedState(cameras)
    val currentRoute by rememberUpdatedState(routePoints)
    val currentShow3d by rememberUpdatedState(show3d)
    val currentOnCameraTap by rememberUpdatedState(onCameraTap)
    val currentOnPanned by rememberUpdatedState(onUserPanned)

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
                attachOverlayLayers(style)
                updateRoute(style, currentRoute)
                updateCameras(style, currentCameras)
                updateBuildings(style, currentShow3d)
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

    LaunchedEffect(mapRef, loadedLayer, cameras) {
        val style = mapRef?.style ?: return@LaunchedEffect
        if (style.isFullyLoaded) updateCameras(style, cameras)
    }

    LaunchedEffect(mapRef, loadedLayer, show3d) {
        val style = mapRef?.style ?: return@LaunchedEffect
        if (style.isFullyLoaded) updateBuildings(style, show3d)
    }

    // Draw the route and bring both ends into view.
    LaunchedEffect(mapRef, loadedLayer, routePoints) {
        val map = mapRef ?: return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        if (!style.isFullyLoaded) return@LaunchedEffect
        updateRoute(style, routePoints)
        if (routePoints.distinct().size < 2) return@LaunchedEffect
        runCatching {
            val bounds = LatLngBounds.Builder()
            routePoints.forEach { bounds.include(LatLng(it.lat, it.lon)) }
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 90), 950)
        }
    }

    // Smoothly fly camera on explicit search / chip / selection requests
    LaunchedEffect(mapRef, cameraRequestId) {
        if (cameraRequestId <= 0) return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        val target = CameraPosition.Builder()
            .target(LatLng(selectedPlace.lat, selectedPlace.lon))
            .zoom(cameraTargetZoom)
            .apply { if (show3d) tilt(55.0) }
            .build()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(target), 950)
    }

    // Explicit +/- zoom buttons
    LaunchedEffect(mapRef, zoomDeltaRequest) {
        val req = zoomDeltaRequest ?: return@LaunchedEffect
        val map = mapRef ?: return@LaunchedEffect
        val nextZoom = (map.cameraPosition.zoom + req.second).coerceIn(1.2, 20.0)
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
                        // Top centre keeps the compass clear of the zoom buttons.
                        compassGravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        isAttributionEnabled = true
                        isLogoEnabled = true
                    }
                    map.setMinZoomPreference(1.0)
                    map.setMaxZoomPreference(20.0)
                    map.cameraPosition = CameraPosition.Builder()
                        .target(LatLng(currentPlace.lat, currentPlace.lon))
                        .zoom(initialZoom)
                        .tilt(if (currentShow3d) 55.0 else 0.0)
                        .build()
                    map.addOnCameraMoveStartedListener { reason ->
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) currentOnPanned()
                    }
                    map.addOnMapClickListener { latLng ->
                        val cameraId = map.queryRenderedFeatures(map.projection.toScreenLocation(latLng), CAMERA_LAYER_ID)
                            .firstOrNull()?.getStringProperty("id")
                        if (cameraId != null) currentOnCameraTap(cameraId)
                        else currentOnTap(latLng.latitude, latLng.longitude)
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

private fun cameraIconName(type: CameraType): String = "jarvis-cam-${type.name.lowercase()}"

/** A small pin with a camera body and lens, tinted per camera type. */
private fun cameraIcon(colorHex: String): Bitmap {
    val bitmap = Bitmap.createBitmap(72, 88, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.parseColor("#E6031120")
    canvas.drawCircle(36f, 36f, 32f, paint)
    canvas.drawRect(34f, 66f, 38f, 88f, paint)
    paint.color = android.graphics.Color.parseColor(colorHex)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 4f
    canvas.drawCircle(36f, 36f, 31f, paint)
    paint.style = Paint.Style.FILL
    canvas.drawRoundRect(RectF(16f, 24f, 48f, 48f), 5f, 5f, paint)
    canvas.drawRect(48f, 30f, 58f, 42f, paint)
    paint.color = android.graphics.Color.parseColor("#031120")
    canvas.drawCircle(31f, 36f, 7f, paint)
    return bitmap
}

private fun attachOverlayLayers(style: Style) {
    runCatching {
        if (style.getSource(ROUTE_SOURCE_ID) == null) style.addSource(GeoJsonSource(ROUTE_SOURCE_ID))
        if (style.getLayer(ROUTE_LAYER_ID) == null) {
            style.addLayer(
                LineLayer(ROUTE_LAYER_ID, ROUTE_SOURCE_ID).withProperties(
                    lineColor("#00f0ff"),
                    lineWidth(5.5f),
                    lineCap(Property.LINE_CAP_ROUND),
                    lineJoin(Property.LINE_JOIN_ROUND)
                )
            )
        }
        listOf(
            Triple(ROUTE_START_LAYER_ID, ROUTE_ENDS_SOURCE_ID + "-start", "#10B981"),
            Triple(ROUTE_END_LAYER_ID, ROUTE_ENDS_SOURCE_ID + "-end", "#F43F5E")
        ).forEach { (layerId, sourceId, color) ->
            if (style.getSource(sourceId) == null) style.addSource(GeoJsonSource(sourceId))
            if (style.getLayer(layerId) == null) {
                style.addLayer(
                    CircleLayer(layerId, sourceId).withProperties(
                        circleColor(color),
                        circleRadius(8f),
                        circleStrokeColor("#E0F7FA"),
                        circleStrokeWidth(2.5f)
                    )
                )
            }
        }
        CameraType.entries.forEach { style.addImage(cameraIconName(it), cameraIcon(it.color)) }
        if (style.getSource(CAMERA_SOURCE_ID) == null) style.addSource(GeoJsonSource(CAMERA_SOURCE_ID))
        if (style.getLayer(CAMERA_LAYER_ID) == null) {
            style.addLayer(
                SymbolLayer(CAMERA_LAYER_ID, CAMERA_SOURCE_ID).withProperties(
                    iconImage(Expression.get("icon")),
                    iconAllowOverlap(true),
                    iconIgnorePlacement(true)
                )
            )
        }
    }
}

private fun updateRoute(style: Style, points: List<GeoPoint>) {
    val line = style.getSource(ROUTE_SOURCE_ID) as? GeoJsonSource ?: return
    val start = style.getSource(ROUTE_ENDS_SOURCE_ID + "-start") as? GeoJsonSource
    val end = style.getSource(ROUTE_ENDS_SOURCE_ID + "-end") as? GeoJsonSource
    if (points.size < 2) {
        val empty = FeatureCollection.fromFeatures(emptyList<Feature>())
        line.setGeoJson(empty)
        start?.setGeoJson(empty)
        end?.setGeoJson(empty)
        return
    }
    val path = points.map { Point.fromLngLat(it.lon, it.lat) }
    line.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(path))))
    start?.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(path.first())))
    end?.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(path.last())))
}

private fun updateCameras(style: Style, cameras: List<CameraFeed>) {
    val source = style.getSource(CAMERA_SOURCE_ID) as? GeoJsonSource ?: return
    source.setGeoJson(
        FeatureCollection.fromFeatures(
            cameras.map { camera ->
                Feature.fromGeometry(Point.fromLngLat(camera.lon, camera.lat)).apply {
                    addStringProperty("id", camera.id)
                    addStringProperty("icon", cameraIconName(camera.type))
                }
            }
        )
    )
}

/** Extruded OpenStreetMap buildings for the 3D view. The Street style already brings its own. */
private fun updateBuildings(style: Style, show3d: Boolean) {
    runCatching {
        if (!show3d) {
            style.removeLayer(BUILDINGS_LAYER_ID)
            return
        }
        if (style.getLayer("building-3d") != null || style.getLayer(BUILDINGS_LAYER_ID) != null) return
        val sourceId = if (style.getSource("openmaptiles") != null) {
            "openmaptiles"
        } else {
            if (style.getSource(BUILDINGS_SOURCE_ID) == null) {
                style.addSource(VectorSource(BUILDINGS_SOURCE_ID, OPENFREEMAP_TILEJSON))
            }
            BUILDINGS_SOURCE_ID
        }
        val layer = FillExtrusionLayer(BUILDINGS_LAYER_ID, sourceId)
            .withSourceLayer("building")
            .withProperties(
                fillExtrusionColor("#1B4F72"),
                fillExtrusionHeight(Expression.get("render_height")),
                fillExtrusionBase(Expression.get("render_min_height")),
                fillExtrusionOpacity(0.85f)
            )
        layer.setMinZoom(14f)
        // Below the route and pins so they stay visible on top of buildings.
        if (style.getLayer(ROUTE_LAYER_ID) != null) style.addLayerBelow(layer, ROUTE_LAYER_ID)
        else style.addLayer(layer)
    }
}
