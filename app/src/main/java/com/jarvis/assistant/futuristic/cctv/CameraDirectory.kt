package com.jarvis.assistant.futuristic.cctv

import android.content.Context
import com.jarvis.assistant.data.security.SecureStore
import com.jarvis.assistant.futuristic.GlobalGeocodingClient.Companion.haversineKm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** The user's own cameras and the optional Windy key, kept encrypted on the phone. */
class PrivateCameraStore(context: Context) {
    private val store = SecureStore(context.applicationContext)

    fun load(): List<CameraFeed> = store.getString(KEY_CAMERAS)?.let { CameraParsers.decodePrivate(it) }.orEmpty()

    fun add(camera: CameraFeed) = save(load() + camera)

    fun remove(id: String) = save(load().filterNot { it.id == id })

    private fun save(cameras: List<CameraFeed>) = store.putString(KEY_CAMERAS, CameraParsers.encodePrivate(cameras))

    var windyKey: String
        get() = store.getString(KEY_WINDY).orEmpty()
        set(value) {
            if (value.isBlank()) store.remove(KEY_WINDY) else store.putString(KEY_WINDY, value.trim())
        }

    private companion object {
        const val KEY_CAMERAS = "jarvis_private_cameras"
        const val KEY_WINDY = "jarvis_windy_webcam_key"
    }
}

data class CameraSearchResult(val cameras: List<CameraFeed>, val notes: List<String>)

/**
 * Looks up cameras around one point from public sources only. Nothing is scanned or guessed, and a
 * camera without a published feed is listed by location alone.
 */
object CameraDirectory {

    const val RADIUS_M = 15_000

    suspend fun findNear(lat: Double, lon: Double, windyKey: String): CameraSearchResult =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val tasks = mutableListOf(
                    "OpenStreetMap" to async { runCatching { CameraParsers.parseOverpass(get(overpassUrl(lat, lon))) } }
                )
                if (haversineKm(lat, lon, 51.5074, -0.1278) < 40) {
                    tasks += "TfL" to async {
                        runCatching { CameraParsers.parseTfl(get("https://api.tfl.gov.uk/Place/Type/JamCam")) }
                    }
                }
                if (haversineKm(lat, lon, 1.3521, 103.8198) < 40) {
                    tasks += "data.gov.sg" to async {
                        runCatching { CameraParsers.parseSingapore(get("https://api.data.gov.sg/v1/transport/traffic-images")) }
                    }
                }
                if (windyKey.isNotBlank()) {
                    tasks += "Windy" to async {
                        runCatching {
                            val url = String.format(
                                Locale.US,
                                "https://api.windy.com/webcams/api/v3/webcams?nearby=%.5f,%.5f,30&limit=30&include=location,player,urls",
                                lat, lon
                            )
                            CameraParsers.parseWindy(get(url, mapOf("x-windy-api-key" to windyKey)))
                        }
                    }
                }
                val found = mutableListOf<CameraFeed>()
                val notes = mutableListOf<String>()
                tasks.forEach { (source, task) ->
                    task.await().fold(
                        onSuccess = { found += it },
                        onFailure = { notes += "$source: ${it.message ?: "unavailable"}" }
                    )
                }
                val radiusKm = RADIUS_M / 1000.0
                CameraSearchResult(
                    cameras = found
                        .filter { it.distanceKm(lat, lon) <= if (it.source == "Windy Webcams") 30.0 else radiusKm }
                        .sortedWith(compareBy<CameraFeed> { it.kind == FeedKind.NONE }.thenBy { it.distanceKm(lat, lon) })
                        .take(80),
                    notes = notes
                )
            }
        }

    fun overpassUrl(lat: Double, lon: Double): String {
        val around = String.format(Locale.US, "(around:%d,%.5f,%.5f)", RADIUS_M, lat, lon)
        val query = "[out:json][timeout:25];(" +
            "node[\"man_made\"=\"surveillance\"]$around;" +
            "node[\"surveillance:type\"=\"camera\"]$around;" +
            "node[\"highway\"=\"speed_camera\"]$around;" +
            "nwr[\"contact:webcam\"]$around;" +
            "nwr[\"url:webcam\"]$around;" +
            "nwr[\"webcam\"]$around;" +
            ");out center 200;"
        return "https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(query, "UTF-8")
    }

    private fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 25_000
            setRequestProperty("User-Agent", "JARVIS-Android-V2 (com.jarvis.assistant)")
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        try {
            val code = connection.responseCode
            check(code == HttpURLConnection.HTTP_OK) { "HTTP $code" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
