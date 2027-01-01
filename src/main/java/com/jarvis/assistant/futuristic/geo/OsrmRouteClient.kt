package com.jarvis.assistant.futuristic.geo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class RouteSummary(val distanceMeters: Double, val durationSeconds: Double)

sealed class RouteResult {
    data class Success(val summary: RouteSummary) : RouteResult()
    data class Failure(val reason: String) : RouteResult()
}

/** Shown wherever traffic would appear. No live traffic source is connected, so no traffic data is ever drawn. */
object LiveTrafficStatus {
    const val UNAVAILABLE_LABEL = "LIVE TRAFFIC UNAVAILABLE"
}

/**
 * Free driving route lookup through an OSRM HTTP server. The public demo server has no
 * availability guarantee and a fair-use policy; [baseUrl] can point to a self-hosted instance.
 * Durations are free-flow estimates from OSM data, not live traffic.
 */
class OsrmRouteClient(private val baseUrl: String = DEFAULT_BASE_URL) {

    fun buildUrl(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): String {
        require(GeoMath.isValidCoordinate(fromLat, fromLon) && GeoMath.isValidCoordinate(toLat, toLon)) {
            "invalid coordinate"
        }
        return "${baseUrl.trimEnd('/')}/route/v1/driving/$fromLon,$fromLat;$toLon,$toLat?overview=false"
    }

    suspend fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): RouteResult =
        withContext(Dispatchers.IO) {
            val url = buildUrl(fromLat, fromLon, toLat, toLon)
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
            }
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    return@withContext RouteResult.Failure("Routing server returned HTTP ${connection.responseCode}")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parse(body)
            } catch (error: IOException) {
                RouteResult.Failure("Routing server unreachable: ${error.message ?: "network error"}")
            } finally {
                connection.disconnect()
            }
        }

    companion object {
        const val DEFAULT_BASE_URL = "https://router.project-osrm.org"
        private const val TIMEOUT_MS = 10_000

        fun parse(json: String): RouteResult {
            return try {
                val root = JSONObject(json)
                val code = root.optString("code")
                if (code != "Ok") {
                    RouteResult.Failure("No route found ($code)")
                } else {
                    val route = root.getJSONArray("routes").getJSONObject(0)
                    RouteResult.Success(
                        RouteSummary(
                            distanceMeters = route.getDouble("distance"),
                            durationSeconds = route.getDouble("duration")
                        )
                    )
                }
            } catch (error: Exception) {
                RouteResult.Failure("Unexpected routing response")
            }
        }

        /** Rounds to the nearest minute, so 40 seconds reads as "1 min", not "0 min". */
        fun formatDuration(seconds: Double): String {
            val minutes = Math.round(seconds / 60.0)
            return when {
                seconds < 30.0 -> "under 1 min"
                minutes < 60 -> "$minutes min"
                else -> "${minutes / 60} h ${minutes % 60} min"
            }
        }
    }
}
