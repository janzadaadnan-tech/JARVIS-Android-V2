package com.jarvis.assistant.futuristic.cctv

import com.jarvis.assistant.futuristic.GlobalGeocodingClient.Companion.haversineKm
import org.json.JSONArray
import org.json.JSONObject

enum class CameraType(val label: String, val color: String) {
    PUBLIC("Public", "#00f0ff"),
    TRAFFIC("Traffic", "#10B981"),
    COMMERCIAL("Commercial", "#F59E0B"),
    PRIVATE("Private", "#F43F5E")
}

/** How a feed can be shown. NONE means only the camera's location is known. */
enum class FeedKind { NONE, RTSP, HLS, VIDEO_CLIP, IMAGE, MJPEG, YOUTUBE, WEB }

data class CameraFeed(
    val id: String,
    val name: String,
    val type: CameraType,
    val lat: Double,
    val lon: Double,
    val kind: FeedKind = FeedKind.NONE,
    val url: String = "",
    val source: String,
    val username: String = "",
    val password: String = ""
) {
    fun distanceKm(fromLat: Double, fromLon: Double): Double = haversineKm(fromLat, fromLon, lat, lon)

    /** Shown before a stream is opened. Never claims LIVE for something that has not played. */
    fun listStatus(): String = when {
        kind == FeedKind.NONE && type == CameraType.PRIVATE -> "Private CCTV — Login/Credentials Required"
        kind == FeedKind.NONE -> "No public feed available"
        kind == FeedKind.IMAGE -> "SNAPSHOT"
        kind == FeedKind.VIDEO_CLIP -> "RECENT CLIP"
        else -> "TAP TO CHECK"
    }
}

object CameraParsers {

    private val youtubeId = Regex(
        """(?:youtube\.com/(?:watch\?(?:[^#]*&)?v=|live/|embed/|shorts/)|youtu\.be/)([A-Za-z0-9_-]{11})"""
    )

    fun youtubeVideoId(url: String): String? = youtubeId.find(url)?.groupValues?.get(1)

    fun isPrivateLanHost(host: String): Boolean {
        val h = host.lowercase()
        if (h.endsWith(".local")) return true
        val parts = h.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4 || h.split(".").size != 4 || parts.any { it !in 0..255 }) return false
        return parts[0] == 10 || (parts[0] == 192 && parts[1] == 168) || (parts[0] == 172 && parts[1] in 16..31)
    }

    private fun hostOf(url: String): String = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")

    /** Works out how to play a user-provided URL. NONE means the URL is not usable in this app. */
    fun kindForUrl(url: String): FeedKind {
        val lower = url.trim().lowercase()
        val path = lower.substringBefore('?')
        return when {
            lower.startsWith("rtsp://") -> FeedKind.RTSP
            youtubeVideoId(url) != null -> FeedKind.YOUTUBE
            lower.startsWith("https://") && path.endsWith(".m3u8") -> FeedKind.HLS
            lower.startsWith("https://") && path.endsWith(".mp4") -> FeedKind.VIDEO_CLIP
            lower.startsWith("https://") && (path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png")) -> FeedKind.IMAGE
            lower.startsWith("https://") && ("mjpg" in lower || "mjpeg" in lower) -> FeedKind.MJPEG
            lower.startsWith("https://") -> FeedKind.WEB
            // Plain http is allowed only for cameras on the home network, read by our own MJPEG reader.
            lower.startsWith("http://") && isPrivateLanHost(hostOf(url.trim())) -> FeedKind.MJPEG
            else -> FeedKind.NONE
        }
    }

    fun parseOverpass(raw: String): List<CameraFeed> {
        val elements = JSONObject(raw).optJSONArray("elements") ?: return emptyList()
        return (0 until elements.length()).mapNotNull { i ->
            val element = elements.optJSONObject(i) ?: return@mapNotNull null
            val tags = element.optJSONObject("tags") ?: return@mapNotNull null
            val center = element.optJSONObject("center") ?: element
            val lat = center.optDouble("lat", Double.NaN)
            val lon = center.optDouble("lon", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) return@mapNotNull null
            val feedUrl = listOf("contact:webcam", "webcam", "url:webcam")
                .map { tags.optString(it).trim() }
                .firstOrNull { it.startsWith("https://") }
                .orEmpty()
            val zone = tags.optString("surveillance:zone").lowercase()
            val access = tags.optString("surveillance").lowercase()
            val type = when {
                "traffic" in zone -> CameraType.TRAFFIC
                zone in setOf("shop", "bank", "atm", "fuel", "parking", "restaurant", "mall") -> CameraType.COMMERCIAL
                feedUrl.isBlank() && (access == "indoor" || access == "private") -> CameraType.PRIVATE
                else -> CameraType.PUBLIC
            }
            val id = "osm-${element.optString("type", "node")}-${element.optLong("id")}"
            CameraFeed(
                id = id,
                name = tags.optString("name").ifBlank { tags.optString("operator") }.ifBlank { "CCTV #${element.optLong("id")}" },
                type = type,
                lat = lat,
                lon = lon,
                kind = if (feedUrl.isBlank()) FeedKind.NONE else kindForUrl(feedUrl),
                url = feedUrl,
                source = "OpenStreetMap"
            )
        }
    }

    /** Transport for London JamCams: official open traffic cameras (recent clips). */
    fun parseTfl(raw: String): List<CameraFeed> {
        val list = JSONArray(raw)
        return (0 until list.length()).mapNotNull { i ->
            val cam = list.optJSONObject(i) ?: return@mapNotNull null
            val props = cam.optJSONArray("additionalProperties") ?: return@mapNotNull null
            val values = (0 until props.length()).mapNotNull { props.optJSONObject(it) }
                .associate { it.optString("key") to it.optString("value") }
            if (values["available"] == "false") return@mapNotNull null
            val video = values["videoUrl"].orEmpty()
            val image = values["imageUrl"].orEmpty()
            val url = video.ifBlank { image }
            if (!url.startsWith("https://")) return@mapNotNull null
            CameraFeed(
                id = cam.optString("id"),
                name = cam.optString("commonName"),
                type = CameraType.TRAFFIC,
                lat = cam.optDouble("lat"),
                lon = cam.optDouble("lon"),
                kind = if (video.isNotBlank()) FeedKind.VIDEO_CLIP else FeedKind.IMAGE,
                url = url,
                source = "TfL JamCam"
            )
        }
    }

    /** Singapore LTA traffic images from data.gov.sg (snapshots). */
    fun parseSingapore(raw: String): List<CameraFeed> {
        val cameras = JSONObject(raw).optJSONArray("items")?.optJSONObject(0)?.optJSONArray("cameras")
            ?: return emptyList()
        return (0 until cameras.length()).mapNotNull { i ->
            val cam = cameras.optJSONObject(i) ?: return@mapNotNull null
            val location = cam.optJSONObject("location") ?: return@mapNotNull null
            val url = cam.optString("image")
            if (!url.startsWith("https://")) return@mapNotNull null
            CameraFeed(
                id = "sg-${cam.optString("camera_id")}",
                name = "LTA Traffic Cam ${cam.optString("camera_id")}",
                type = CameraType.TRAFFIC,
                lat = location.optDouble("latitude"),
                lon = location.optDouble("longitude"),
                kind = FeedKind.IMAGE,
                url = url,
                source = "data.gov.sg"
            )
        }
    }

    /** Windy Webcams API v3 (needs the user's own free key). */
    fun parseWindy(raw: String): List<CameraFeed> {
        val cameras = JSONObject(raw).optJSONArray("webcams") ?: return emptyList()
        return (0 until cameras.length()).mapNotNull { i ->
            val cam = cameras.optJSONObject(i) ?: return@mapNotNull null
            val location = cam.optJSONObject("location") ?: return@mapNotNull null
            val player = cam.optJSONObject("player")
            val url = listOf("live", "day").map { player?.optString(it).orEmpty() }
                .firstOrNull { it.startsWith("https://") }
                ?: cam.optJSONObject("urls")?.optString("detail").orEmpty()
            CameraFeed(
                id = "windy-${cam.optString("webcamId")}",
                name = cam.optString("title").ifBlank { "Windy webcam" },
                type = CameraType.PUBLIC,
                lat = location.optDouble("latitude"),
                lon = location.optDouble("longitude"),
                kind = if (url.startsWith("https://")) FeedKind.WEB else FeedKind.NONE,
                url = url,
                source = "Windy Webcams"
            )
        }
    }

    fun encodePrivate(cameras: List<CameraFeed>): String = JSONArray().apply {
        cameras.forEach { cam ->
            put(
                JSONObject()
                    .put("id", cam.id).put("name", cam.name)
                    .put("lat", cam.lat).put("lon", cam.lon)
                    .put("url", cam.url).put("username", cam.username).put("password", cam.password)
            )
        }
    }.toString()

    fun decodePrivate(raw: String): List<CameraFeed> = runCatching {
        val list = JSONArray(raw)
        (0 until list.length()).mapNotNull { i ->
            val item = list.optJSONObject(i) ?: return@mapNotNull null
            val url = item.optString("url")
            CameraFeed(
                id = item.optString("id"),
                name = item.optString("name"),
                type = CameraType.PRIVATE,
                lat = item.optDouble("lat"),
                lon = item.optDouble("lon"),
                kind = kindForUrl(url),
                url = url,
                source = "Mera camera",
                username = item.optString("username"),
                password = item.optString("password")
            )
        }
    }.getOrDefault(emptyList())
}
