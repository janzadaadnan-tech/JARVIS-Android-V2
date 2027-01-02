package com.jarvis.assistant.futuristic.nav

import com.jarvis.assistant.futuristic.geo.OsrmRouteClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Keyless walking / cycling / driving routes from the FOSSGIS OSRM servers (OpenStreetMap data,
 * fair-use service). The public project-osrm demo only serves cars, so it is not used for foot or bike.
 */
enum class TravelMode(val label: String, val server: String, val googleMode: String, val urduSuffix: String) {
    FOOT("Paidal / Walk", "routed-foot", "walking", "paidal"),
    BIKE("Cycle / Bike", "routed-bike", "bicycling", "bike se"),
    CAR("Car / Gaari", "routed-car", "driving", "gaari se")
}

data class GeoPoint(val lat: Double, val lon: Double)

data class RouteStep(val distanceMeters: Double, val type: String, val modifier: String)

data class PlannedRoute(
    val points: List<GeoPoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<RouteStep>
)

object RoutePlanner {

    private const val BASE = "https://routing.openstreetmap.de"
    private const val MAX_TURNS = 5

    fun buildUrl(mode: TravelMode, from: GeoPoint, to: GeoPoint): String =
        "$BASE/${mode.server}/route/v1/driving/${from.lon},${from.lat};${to.lon},${to.lat}" +
            "?overview=full&geometries=geojson&steps=true&alternatives=true"

    /** All routes the server returned, fastest first. */
    fun parse(json: String): List<PlannedRoute> {
        val root = JSONObject(json)
        if (root.optString("code") != "Ok") return emptyList()
        val routes = root.optJSONArray("routes") ?: return emptyList()
        return (0 until routes.length()).mapNotNull { r ->
            val route = routes.optJSONObject(r) ?: return@mapNotNull null
            val coords = route.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
            val points = (0 until coords.length()).mapNotNull { i ->
                val pair = coords.optJSONArray(i) ?: return@mapNotNull null
                GeoPoint(pair.getDouble(1), pair.getDouble(0))
            }
            val steps = mutableListOf<RouteStep>()
            val legs = route.optJSONArray("legs")
            for (l in 0 until (legs?.length() ?: 0)) {
                val legSteps = legs?.optJSONObject(l)?.optJSONArray("steps") ?: continue
                for (s in 0 until legSteps.length()) {
                    val step = legSteps.optJSONObject(s) ?: continue
                    val maneuver = step.optJSONObject("maneuver")
                    steps += RouteStep(
                        distanceMeters = step.optDouble("distance", 0.0),
                        type = maneuver?.optString("type").orEmpty(),
                        modifier = maneuver?.optString("modifier").orEmpty()
                    )
                }
            }
            PlannedRoute(points, route.optDouble("distance", 0.0), route.optDouble("duration", 0.0), steps)
        }.filter { it.points.size >= 2 }
    }

    suspend fun fetch(mode: TravelMode, from: GeoPoint, to: GeoPoint): Result<List<PlannedRoute>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = (URL(buildUrl(mode, from, to)).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("User-Agent", "JARVIS-Android-V2 (com.jarvis.assistant)")
                }
                try {
                    val code = connection.responseCode
                    check(code == HttpURLConnection.HTTP_OK) { "Routing server returned HTTP $code" }
                    val routes = parse(connection.inputStream.bufferedReader().use { it.readText() })
                    check(routes.isNotEmpty()) { "No route found" }
                    routes
                } finally {
                    connection.disconnect()
                }
            }
        }

    fun formatDistance(meters: Double): String =
        if (meters < 1000) "${Math.round(meters)} m" else String.format(Locale.US, "%.1f km", meters / 1000.0)

    private fun turnWord(step: RouteStep): String? = when {
        step.type == "roundabout" || step.type == "rotary" -> "roundabout se niklo"
        step.modifier == "uturn" -> "U-turn lo"
        step.type == "depart" || step.type == "arrive" -> null
        step.modifier == "left" || step.modifier == "sharp left" -> "left muro"
        step.modifier == "right" || step.modifier == "sharp right" -> "right muro"
        step.modifier == "slight left" && step.type != "new name" -> "halka left"
        step.modifier == "slight right" && step.type != "new name" -> "halka right"
        else -> null
    }

    /** Line 1 of the route answer: short directions, total distance and ETA. */
    fun summaryLine(route: PlannedRoute, mode: TravelMode): String {
        val segments = mutableListOf<Pair<String?, Double>>()
        route.steps.filter { it.type != "arrive" }.forEach { step ->
            val turn = turnWord(step)
            val last = segments.lastOrNull()
            if (turn == null && last != null) {
                segments[segments.lastIndex] = last.first to (last.second + step.distanceMeters)
            } else {
                segments += turn to step.distanceMeters
            }
        }
        val text = StringBuilder()
        segments.take(MAX_TURNS + 1).forEachIndexed { index, (turn, distance) ->
            when {
                index == 0 -> text.append("Seedha ${formatDistance(distance)}")
                else -> text.append(", phir $turn, ${formatDistance(distance)} seedha")
            }
        }
        if (segments.size > MAX_TURNS + 1) text.append(", phir route follow karo")
        if (text.isEmpty()) text.append("Seedha jao")
        return "$text — Total ${formatDistance(route.distanceMeters)}, " +
            "${OsrmRouteClient.formatDuration(route.durationSeconds)} ${mode.urduSuffix}."
    }

    /** Line 2 of the route answer. */
    fun googleMapsLink(mode: TravelMode, from: GeoPoint, to: GeoPoint): String =
        String.format(
            Locale.US,
            "https://www.google.com/maps/dir/?api=1&origin=%.6f,%.6f&destination=%.6f,%.6f&travelmode=%s",
            from.lat, from.lon, to.lat, to.lon, mode.googleMode
        )

    private val leadingFiller = Regex(
        """^(?:(?:mujhe|muje|mujhay|hamein|meri\s+live\s+location\s+nikalo|jarvis|مجھے|मुझे)[\s,]+)+""",
        RegexOption.IGNORE_CASE
    )
    private val trailingFiller = Regex(
        """[\s,]+(?:(?:tak\s+)?(?:ka\s+)?(?:rasta|raasta|route)(?:\s+(?:batao|dikhao|bata\s+do))?|(?:tak\s+)?(?:jana|jaana|janaa)(?:\s+(?:hai|he))?|(?:tak\s+)?le\s+chalo|جانا(?:\s+ہے)?|जाना(?:\s+है)?)[\s.?!۔।]*$""",
        RegexOption.IGNORE_CASE
    )

    /** "mujhe Quaidabad jana hai" -> "Quaidabad". */
    fun cleanDestination(spoken: String): String =
        spoken.trim().replace(leadingFiller, "").replace(trailingFiller, "").trim()
}
