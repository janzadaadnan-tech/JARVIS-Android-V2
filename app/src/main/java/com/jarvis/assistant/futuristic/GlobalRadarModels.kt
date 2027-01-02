package com.jarvis.assistant.futuristic

import kotlin.math.abs

/**
 * Map style layers for Global Radar (Module 2/12).
 * All built-in layers use legitimate, attributed public services requiring zero API keys.
 */
enum class RadarMapLayer(
    val label: String,
    val shortLabel: String,
    val attribution: String,
    val requiresPaidKey: Boolean = false
) {
    TACTICAL_DARK(
        label = "Tactical Dark (Vector)",
        shortLabel = "Tactical",
        attribution = "© OpenFreeMap © OpenMapTiles © OpenStreetMap contributors"
    ),
    STREET(
        label = "Standard Street (Vector)",
        shortLabel = "Street",
        attribution = "© OpenFreeMap © OpenMapTiles © OpenStreetMap contributors"
    ),
    TERRAIN(
        label = "Terrain / Topo (Contours)",
        shortLabel = "Terrain",
        attribution = "Map data: © OpenStreetMap contributors, SRTM | Style: © OpenTopoMap (CC-BY-SA)"
    ),
    SATELLITE(
        label = "Satellite Hybrid (Esri World Imagery)",
        shortLabel = "Satellite",
        attribution = "Imagery © Esri, Maxar, Earthstar Geographics and the GIS User Community"
    )
}

enum class RadarOverlayMode(val label: String) {
    REAL_MAP("Real Earth Map"),
    TACTICAL_OVERLAY("Tactical Radar Overlay")
}

/**
 * Real geocoded or tapped location. Never invents fields — nullable values indicate
 * data not returned by the provider.
 */
data class RadarPlace(
    val displayName: String,
    val primaryName: String,
    val country: String? = null,
    val region: String? = null,
    val lat: Double,
    val lon: Double,
    val timezoneId: String? = null,
    val elevationMeters: Double? = null,
    val population: Long? = null,
    val placeType: String? = null,
    val sourceLabel: String = "Offline Catalog",
    val isLiveVerified: Boolean = false
) {
    fun formattedCoords(): String {
        val latHem = if (lat >= 0.0) "N" else "S"
        val lonHem = if (lon >= 0.0) "E" else "W"
        return String.format(java.util.Locale.US, "%.4f° %s, %.4f° %s", abs(lat), latHem, abs(lon), lonHem)
    }

    fun subtitle(): String = listOfNotNull(
        region?.takeIf { it.isNotBlank() && !it.equals(primaryName, ignoreCase = true) },
        country?.takeIf { it.isNotBlank() }
    ).joinToString(", ").ifBlank { placeType?.replaceFirstChar { it.uppercase() } ?: "Selected Coordinates" }
}

/**
 * Live weather + timezone + elevation snapshot returned by Open-Meteo (zero API key required).
 */
data class RadarLiveMetrics(
    val temperatureC: Double? = null,
    val feelsLikeC: Double? = null,
    val humidityPercent: Int? = null,
    val windKph: Double? = null,
    val conditionLabel: String? = null,
    val isDay: Boolean? = null,
    val timezoneId: String? = null,
    val timezoneAbbrev: String? = null,
    val localTimeIso: String? = null,
    val elevationMeters: Double? = null,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
    val sourceName: String = "Open-Meteo",
    val sourceUrl: String = "https://open-meteo.com/"
)

/**
 * Nearby real place returned by Nominatim/Photon or Android Geocoder search.
 */
data class RadarNearbyPoi(
    val name: String,
    val category: String,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double
)

/**
 * Optional map provider readiness reported by Worker `/radar/config` (booleans only, zero keys).
 */
data class RadarProviderStatus(
    val paidHighResSatelliteConfigured: Boolean = false,
    val paid3dTerrainConfigured: Boolean = false,
    val checkedAtMillis: Long? = null
)

/**
 * Builds valid, legitimate MapLibre GL style JSON strings for vector/raster layers
 * without hardcoding any API keys.
 */
object RadarMapStyles {

    const val OPENFREEMAP_DARK_STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
    const val OPENFREEMAP_LIBERTY_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    const val OPENTOPOMAP_TILE_TEMPLATE = "https://tile.opentopomap.org/{z}/{x}/{y}.png"
    private const val ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services"
    const val ESRI_IMAGERY_TILE_TEMPLATE = "$ESRI/World_Imagery/MapServer/tile/{z}/{y}/{x}"
    const val ESRI_ROADS_TILE_TEMPLATE = "$ESRI/Reference/World_Transportation/MapServer/tile/{z}/{y}/{x}"
    const val ESRI_LABELS_TILE_TEMPLATE = "$ESRI/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}"

    /**
     * Style reference passed to `MapLibreMap.setStyle(...)`:
     * returns either a remote Style URL or an inline MapLibre Style JSON document.
     */
    fun isRemoteStyleUrl(layer: RadarMapLayer): Boolean =
        layer == RadarMapLayer.TACTICAL_DARK || layer == RadarMapLayer.STREET

    fun styleUrlFor(layer: RadarMapLayer): String = when (layer) {
        RadarMapLayer.TACTICAL_DARK -> OPENFREEMAP_DARK_STYLE_URL
        RadarMapLayer.STREET -> OPENFREEMAP_LIBERTY_STYLE_URL
        RadarMapLayer.TERRAIN -> buildRasterStyleJson(
            name = "JARVIS OpenTopoMap",
            tileUrl = OPENTOPOMAP_TILE_TEMPLATE,
            attribution = layer.attribution,
            maxZoom = 17,
            backgroundHex = "#0B1926"
        )
        RadarMapLayer.SATELLITE -> buildRasterStyleJson(
            name = "JARVIS Satellite Hybrid",
            tileUrl = ESRI_IMAGERY_TILE_TEMPLATE,
            attribution = layer.attribution,
            // Deeper Esri levels are missing in many places; the map over-zooms this level instead.
            maxZoom = 18,
            backgroundHex = "#030B14",
            // 128 makes MapLibre fetch one level deeper, which keeps imagery sharp on dense phone screens.
            tileSize = 128,
            overlayTiles = listOf(ESRI_ROADS_TILE_TEMPLATE, ESRI_LABELS_TILE_TEMPLATE)
        )
    }

    fun buildRasterStyleJson(
        name: String,
        tileUrl: String,
        attribution: String,
        maxZoom: Int,
        backgroundHex: String,
        tileSize: Int = 256,
        overlayTiles: List<String> = emptyList()
    ): String {
        val escapedName = name.replace("\"", "\\\"")
        val escapedTile = tileUrl.replace("\"", "\\\"")
        val escapedAttr = attribution.replace("\"", "\\\"")
        val overlaySources = overlayTiles.mapIndexed { i, url ->
            """, "jarvis-overlay-$i": { "type": "raster", "tiles": ["$url"], "tileSize": 256, "maxzoom": $maxZoom }"""
        }.joinToString("")
        val overlayLayers = List(overlayTiles.size) { i ->
            """, { "id": "jarvis-overlay-layer-$i", "type": "raster", "source": "jarvis-overlay-$i", "paint": { "raster-fade-duration": 150 } }"""
        }.joinToString("")
        return """
            {
              "version": 8,
              "name": "$escapedName",
              "sources": {
                "jarvis-raster": {
                  "type": "raster",
                  "tiles": ["$escapedTile"],
                  "tileSize": $tileSize,
                  "minzoom": 0,
                  "maxzoom": $maxZoom,
                  "attribution": "$escapedAttr"
                }$overlaySources
              },
              "layers": [
                {
                  "id": "background",
                  "type": "background",
                  "paint": { "background-color": "$backgroundHex" }
                },
                {
                  "id": "jarvis-raster-layer",
                  "type": "raster",
                  "source": "jarvis-raster",
                  "paint": { "raster-fade-duration": 150 }
                }$overlayLayers
              ]
            }
        """.trimIndent()
    }
}
