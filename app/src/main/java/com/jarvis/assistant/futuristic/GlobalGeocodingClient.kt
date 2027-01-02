package com.jarvis.assistant.futuristic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.LinkedHashMap
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real geographical data client for Global Radar (Module 2/12).
 * Uses strictly HTTPS, legitimate public endpoints with zero hardcoded API keys:
 * - Forward geocoding: Open-Meteo Geocoding API + Photon (landmarks/addresses/multilingual)
 * - Reverse geocoding: OpenStreetMap Nominatim (custom User-Agent, 1.1s throttle, LRU cache)
 * - Live weather, timezone, elevation: Open-Meteo Forecast API (`timezone=auto`)
 * - Nearby POIs: Photon spatial search + haversine distance
 * - Optional Worker `/radar/config`: checks boolean availability of paid satellite/3D keys
 */
class GlobalGeocodingClient {

    private val nominatimMutex = Mutex()
    private var lastNominatimCallMs = 0L

    private val reverseCache = object : LinkedHashMap<String, RadarPlace>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RadarPlace>?): Boolean =
            size > 60
    }

    suspend fun searchPlaces(query: String, limit: Int = 8): Pair<List<RadarPlace>, String?> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext WorldCityCatalog.locations.take(limit).map { it.toOfflineRadarPlace() } to null
            }

            val combined = mutableListOf<RadarPlace>()
            var lastError: String? = null

            // 1. Open-Meteo Geocoding (fast, returns timezone + elevation + population)
            runCatching {
                val enc = URLEncoder.encode(trimmed, "UTF-8")
                val url = "https://geocoding-api.open-meteo.com/v1/search?name=$enc&count=$limit&language=en&format=json"
                parseOpenMeteoSearchResponse(httpGet(url))
            }.onSuccess { list ->
                combined.addAll(list)
            }.onFailure { err ->
                lastError = err.localizedMessage ?: "Open-Meteo geocoding unavailable."
            }

            // 2. Photon fallback/enrichment for landmarks, addresses & multilingual scripts
            if (combined.size < 3) {
                runCatching {
                    val enc = URLEncoder.encode(trimmed, "UTF-8")
                    val url = "https://photon.komoot.io/api/?q=$enc&limit=$limit"
                    parsePhotonResponse(httpGet(url), originLat = null, originLon = null)
                }.onSuccess { list ->
                    list.forEach { candidate ->
                        val duplicate = combined.any { existing ->
                            haversineKm(existing.lat, existing.lon, candidate.lat, candidate.lon) < 5.0 &&
                                existing.primaryName.equals(candidate.primaryName, ignoreCase = true)
                        }
                        if (!duplicate) combined.add(candidate)
                    }
                }.onFailure { err ->
                    if (lastError == null) lastError = err.localizedMessage ?: "Photon geocoding unavailable."
                }
            }

            if (combined.isNotEmpty()) {
                return@withContext combined.take(limit) to null
            }

            // 3. Honest offline fallback from WorldCityCatalog
            val offline = WorldCityCatalog.search(trimmed).take(limit).map { it.toOfflineRadarPlace() }
            if (offline.isNotEmpty()) {
                return@withContext offline to "Live geocoding unavailable — showing offline city catalog."
            }
            emptyList<RadarPlace>() to (lastError ?: "No matching locations found for \"$trimmed\".")
        }

    /**
     * Forward search biased to [biasLat]/[biasLon], so local names (markets, neighbourhoods)
     * resolve near the user. Falls back to [searchPlaces] when Nominatim has nothing.
     */
    suspend fun searchNear(query: String, biasLat: Double, biasLon: Double, limit: Int = 8): Pair<List<RadarPlace>, String?> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            val found = if (trimmed.isEmpty()) emptyList() else runCatching {
                nominatimMutex.withLock {
                    val waitMs = 1_100L - (System.currentTimeMillis() - lastNominatimCallMs)
                    if (waitMs > 0L) kotlinx.coroutines.delay(waitMs)
                    lastNominatimCallMs = System.currentTimeMillis()
                    val url = String.format(
                        Locale.US,
                        "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&accept-language=en&limit=%d&viewbox=%.4f,%.4f,%.4f,%.4f&q=%s",
                        limit, biasLon - 1.0, biasLat + 1.0, biasLon + 1.0, biasLat - 1.0,
                        URLEncoder.encode(trimmed, "UTF-8")
                    )
                    orderForBias(parseNominatimSearchResponse(httpGet(url)), biasLat, biasLon)
                }
            }.getOrDefault(emptyList())
            if (found.isNotEmpty()) found to null else searchPlaces(trimmed, limit)
        }

    suspend fun reverseGeocode(lat: Double, lon: Double): Pair<RadarPlace, String?> =
        withContext(Dispatchers.IO) {
            val cacheKey = String.format(Locale.US, "%.3f,%.3f", lat, lon)
            synchronized(reverseCache) {
                reverseCache[cacheKey]?.let { return@withContext it to null }
            }

            val fallback = RadarPlace(
                displayName = String.format(Locale.US, "%.4f°, %.4f°", lat, lon),
                primaryName = "Selected Point",
                lat = lat,
                lon = lon,
                sourceLabel = "GPS Coordinates (Reverse geocode pending/offline)",
                isLiveVerified = false
            )

            // Respect Nominatim usage policy: max 1 req/sec, custom User-Agent, user-initiated taps only.
            val result = runCatching {
                nominatimMutex.withLock {
                    val waitMs = 1_100L - (System.currentTimeMillis() - lastNominatimCallMs)
                    if (waitMs > 0L) kotlinx.coroutines.delay(waitMs)
                    lastNominatimCallMs = System.currentTimeMillis()
                    val url = String.format(
                        Locale.US,
                        "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f&zoom=17&addressdetails=1&accept-language=en",
                        lat, lon
                    )
                    parseNominatimReverseResponse(httpGet(url), lat, lon)
                }
            }

            result.fold(
                onSuccess = { place ->
                    synchronized(reverseCache) { reverseCache[cacheKey] = place }
                    place to null
                },
                onFailure = { err ->
                    fallback to (err.localizedMessage ?: "Reverse geocoding unavailable.")
                }
            )
        }

    suspend fun fetchLiveMetrics(lat: Double, lon: Double): Result<RadarLiveMetrics> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.5f&longitude=%.5f&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m,is_day&timezone=auto",
                    lat, lon
                )
                parseOpenMeteoWeatherResponse(httpGet(url))
            }
        }

    suspend fun fetchNearbyPois(lat: Double, lon: Double, query: String = "landmark"): Result<List<RadarNearbyPoi>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val enc = URLEncoder.encode(query.ifBlank { "landmark" }, "UTF-8")
                val url = String.format(
                    Locale.US,
                    "https://photon.komoot.io/api/?q=$enc&lat=%.5f&lon=%.5f&limit=6",
                    lat, lon
                )
                parsePhotonNearbyPois(httpGet(url), lat, lon)
            }
        }

    suspend fun fetchWorkerRadarConfig(workerBaseUrl: String): RadarProviderStatus =
        withContext(Dispatchers.IO) {
            if (!workerBaseUrl.startsWith("https://")) return@withContext RadarProviderStatus()
            runCatching {
                val url = workerBaseUrl.trimEnd('/') + "/radar/config"
                val json = JSONObject(httpGet(url))
                RadarProviderStatus(
                    paidHighResSatelliteConfigured = json.optBoolean("paidSatelliteConfigured", false),
                    paid3dTerrainConfigured = json.optBoolean("paidTerrain3dConfigured", false),
                    checkedAtMillis = System.currentTimeMillis()
                )
            }.getOrDefault(RadarProviderStatus())
        }

    private fun httpGet(urlStr: String): String {
        require(urlStr.startsWith("https://")) { "Only HTTPS endpoints are permitted." }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code from geocoding/weather service.")
            }
            return body
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val USER_AGENT = "JARVIS-Android-V2/3.2 (com.jarvis.assistant)"

        fun parseOpenMeteoSearchResponse(rawJson: String): List<RadarPlace> {
            val root = JSONObject(rawJson)
            val results = root.optJSONArray("results") ?: return emptyList()
            return buildList {
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty()) continue
                    val country = obj.optString("country").takeIf { it.isNotBlank() }
                    val admin1 = obj.optString("admin1").takeIf { it.isNotBlank() }
                    val lat = obj.optDouble("latitude", Double.NaN)
                    val lon = obj.optDouble("longitude", Double.NaN)
                    if (lat.isNaN() || lon.isNaN()) continue
                    val display = listOfNotNull(name, admin1, country).distinct().joinToString(", ")
                    add(
                        RadarPlace(
                            displayName = display,
                            primaryName = name,
                            country = country,
                            region = admin1,
                            lat = lat,
                            lon = lon,
                            timezoneId = obj.optString("timezone").takeIf { it.isNotBlank() },
                            elevationMeters = obj.optDouble("elevation", Double.NaN).takeIf { !it.isNaN() },
                            population = obj.optLong("population", -1L).takeIf { it > 0L },
                            placeType = obj.optString("feature_code").takeIf { it.isNotBlank() },
                            sourceLabel = "Open-Meteo Geocoding (Live)",
                            isLiveVerified = true
                        )
                    )
                }
            }
        }

        fun parsePhotonResponse(
            rawJson: String,
            originLat: Double?,
            originLon: Double?
        ): List<RadarPlace> {
            val root = JSONObject(rawJson)
            val features = root.optJSONArray("features") ?: return emptyList()
            return buildList {
                for (i in 0 until features.length()) {
                    val feat = features.optJSONObject(i) ?: continue
                    val coords = feat.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                    if (coords.length() < 2) continue
                    val lon = coords.optDouble(0, Double.NaN)
                    val lat = coords.optDouble(1, Double.NaN)
                    if (lat.isNaN() || lon.isNaN()) continue
                    val props = feat.optJSONObject("properties") ?: continue
                    val primary = props.optString("name")
                        .ifBlank { props.optString("city") }
                        .ifBlank { props.optString("country") }
                        .trim()
                    if (primary.isEmpty()) continue
                    val state = props.optString("state").takeIf { it.isNotBlank() }
                    val city = props.optString("city").takeIf { it.isNotBlank() }
                    val country = props.optString("country").takeIf { it.isNotBlank() }
                    val region = listOfNotNull(city, state).distinct().joinToString(", ").takeIf { it.isNotBlank() }
                    val display = listOfNotNull(primary, state, country).distinct().joinToString(", ")
                    val distOk = originLat == null || originLon == null ||
                        haversineKm(originLat, originLon, lat, lon) <= 150.0
                    if (!distOk) continue
                    add(
                        RadarPlace(
                            displayName = display,
                            primaryName = primary,
                            country = country,
                            region = region,
                            lat = lat,
                            lon = lon,
                            placeType = props.optString("osm_value").takeIf { it.isNotBlank() },
                            sourceLabel = "Photon / OpenStreetMap (Live)",
                            isLiveVerified = true
                        )
                    )
                }
            }
        }

        fun parsePhotonNearbyPois(rawJson: String, originLat: Double, originLon: Double): List<RadarNearbyPoi> {
            return parsePhotonResponse(rawJson, originLat, originLon)
                .map { p ->
                    RadarNearbyPoi(
                        name = p.primaryName,
                        category = p.placeType?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Place",
                        lat = p.lat,
                        lon = p.lon,
                        distanceKm = haversineKm(originLat, originLon, p.lat, p.lon)
                    )
                }
                .sortedBy { it.distanceKm }
                .take(6)
        }

        fun parseNominatimSearchResponse(rawJson: String): List<RadarPlace> {
            val results = org.json.JSONArray(rawJson)
            return (0 until results.length()).mapNotNull { i ->
                val obj = results.optJSONObject(i) ?: return@mapNotNull null
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                if (lat.isNaN() || lon.isNaN()) return@mapNotNull null
                val display = obj.optString("display_name")
                val primary = obj.optString("name").ifBlank { display.substringBefore(',') }.trim()
                if (primary.isEmpty()) return@mapNotNull null
                val address = obj.optJSONObject("address")
                RadarPlace(
                    displayName = display.ifBlank { primary },
                    primaryName = primary,
                    country = address?.optString("country")?.takeIf { it.isNotBlank() },
                    region = address?.optString("state")?.takeIf { it.isNotBlank() },
                    lat = lat,
                    lon = lon,
                    placeType = obj.optString("addresstype").ifBlank { obj.optString("type") }.takeIf { it.isNotBlank() },
                    sourceLabel = "OpenStreetMap Nominatim (Live)",
                    isLiveVerified = true
                )
            }
        }

        /** Countries, states and cities keep the provider's ranking; local places are ordered by distance. */
        fun orderForBias(places: List<RadarPlace>, lat: Double, lon: Double): List<RadarPlace> =
            if (places.firstOrNull()?.placeType?.lowercase() in setOf("country", "state", "city")) places
            else places.sortedBy { haversineKm(lat, lon, it.lat, it.lon) }

        /** Camera zoom for a search result: country ~5, city ~12, market or street ~17. */
        fun zoomForPlaceType(placeType: String?): Double {
            val type = placeType?.lowercase().orEmpty()
            return when {
                type == "country" || type.startsWith("pcl") -> 5.0
                type == "state" || type == "region" || type == "province" || type == "adm1" -> 7.0
                type in setOf("city", "town", "county", "district", "municipality") || type.startsWith("ppl") -> 12.0
                type in setOf("village", "suburb", "neighbourhood", "quarter", "city_district") -> 14.5
                else -> 17.0
            }
        }

        fun parseNominatimReverseResponse(rawJson: String, fallbackLat: Double, fallbackLon: Double): RadarPlace {
            val root = JSONObject(rawJson)
            val err = root.optString("error")
            if (err.isNotBlank()) {
                return RadarPlace(
                    displayName = String.format(Locale.US, "Open Ocean / Unmapped (%.3f°, %.3f°)", fallbackLat, fallbackLon),
                    primaryName = "Open Water / Remote Area",
                    lat = fallbackLat,
                    lon = fallbackLon,
                    sourceLabel = "OpenStreetMap Nominatim (Live)",
                    isLiveVerified = true
                )
            }
            val addr = root.optJSONObject("address")
            val primary = root.optString("name").takeIf { it.isNotBlank() }
                ?: addr?.optString("city")?.takeIf { it.isNotBlank() }
                ?: addr?.optString("town")?.takeIf { it.isNotBlank() }
                ?: addr?.optString("village")?.takeIf { it.isNotBlank() }
                ?: addr?.optString("state")?.takeIf { it.isNotBlank() }
                ?: addr?.optString("country")?.takeIf { it.isNotBlank() }
                ?: "Selected Location"
            val region = listOfNotNull(
                addr?.optString("county")?.takeIf { it.isNotBlank() && !it.equals(primary, ignoreCase = true) },
                addr?.optString("state")?.takeIf { it.isNotBlank() && !it.equals(primary, ignoreCase = true) }
            ).distinct().joinToString(", ").takeIf { it.isNotBlank() }
            val country = addr?.optString("country")?.takeIf { it.isNotBlank() }
            val display = root.optString("display_name").takeIf { it.isNotBlank() }
                ?: listOfNotNull(primary, region, country).distinct().joinToString(", ")
            return RadarPlace(
                displayName = display,
                primaryName = primary,
                country = country,
                region = region,
                lat = root.optDouble("lat", fallbackLat),
                lon = root.optDouble("lon", fallbackLon),
                placeType = root.optString("type").takeIf { it.isNotBlank() },
                sourceLabel = "OpenStreetMap Nominatim (Live)",
                isLiveVerified = true
            )
        }

        fun parseOpenMeteoWeatherResponse(rawJson: String): RadarLiveMetrics {
            val root = JSONObject(rawJson)
            val current = root.optJSONObject("current")
            val code = current?.optInt("weather_code", -1) ?: -1
            return RadarLiveMetrics(
                temperatureC = current?.optDouble("temperature_2m", Double.NaN)?.takeIf { !it.isNaN() },
                feelsLikeC = current?.optDouble("apparent_temperature", Double.NaN)?.takeIf { !it.isNaN() },
                humidityPercent = current?.optInt("relative_humidity_2m", -1)?.takeIf { it in 0..100 },
                windKph = current?.optDouble("wind_speed_10m", Double.NaN)?.takeIf { !it.isNaN() },
                conditionLabel = wmoCodeToCondition(code),
                isDay = current?.optInt("is_day", -1)?.let { if (it == 0) false else if (it == 1) true else null },
                timezoneId = root.optString("timezone").takeIf { it.isNotBlank() },
                timezoneAbbrev = root.optString("timezone_abbreviation").takeIf { it.isNotBlank() },
                localTimeIso = current?.optString("time")?.takeIf { it.isNotBlank() },
                elevationMeters = root.optDouble("elevation", Double.NaN).takeIf { !it.isNaN() },
                fetchedAtMillis = System.currentTimeMillis(),
                sourceName = "Open-Meteo",
                sourceUrl = "https://open-meteo.com/"
            )
        }

        fun wmoCodeToCondition(code: Int): String = when (code) {
            0 -> "Clear sky"
            1 -> "Mainly clear"
            2 -> "Partly cloudy"
            3 -> "Overcast"
            45, 48 -> "Fog / Rime fog"
            51, 53, 55 -> "Drizzle"
            56, 57 -> "Freezing drizzle"
            61, 63, 65 -> "Rain"
            66, 67 -> "Freezing rain"
            71, 73, 75 -> "Snowfall"
            77 -> "Snow grains"
            80, 81, 82 -> "Rain showers"
            85, 86 -> "Snow showers"
            95 -> "Thunderstorm"
            96, 99 -> "Thunderstorm with hail"
            else -> "Conditions reported"
        }

        fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }

        fun WorldLocation.toOfflineRadarPlace(): RadarPlace = RadarPlace(
            displayName = "$city, $country",
            primaryName = city,
            country = country,
            region = region,
            lat = lat,
            lon = lon,
            placeType = "city",
            sourceLabel = "Offline City Catalog",
            isLiveVerified = false
        )
    }
}
