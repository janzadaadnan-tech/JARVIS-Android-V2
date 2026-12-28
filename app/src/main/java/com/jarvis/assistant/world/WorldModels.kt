package com.jarvis.assistant.world

import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONArray
import org.json.JSONObject

/*
 * Pure models and parsers for Earth Watch, Global Pulse and Voyager.
 * No Android types here, so the parsing and filtering are covered by plain JVM unit tests.
 * Parsers read the documented field names of each public source and skip anything malformed.
 */

// ---------------------------------------------------------------- Earth Watch: earthquakes (USGS)

data class Quake(
    val id: String,
    val magnitude: Double,
    val place: String,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val depthKm: Double,
    val url: String?,
    val tsunami: Boolean
)

data class QuakeFeed(
    val quakes: List<Quake>,
    /** When USGS generated this feed (its last-update time), or null when the feed did not say. */
    val generatedMillis: Long?
)

/** Time windows that map to USGS's published feed files. */
enum class QuakeWindow(val label: String, val feedFile: String, val millis: Long) {
    HOUR("Past hour", "all_hour.geojson", 60L * 60_000L),
    DAY("Past day", "all_day.geojson", 24L * 60L * 60_000L),
    WEEK("Past 7 days", "all_week.geojson", 7L * 24L * 60L * 60_000L),
    MONTH("Past 30 days", "all_month.geojson", 30L * 24L * 60L * 60_000L)
}

/** Approximate boxes for regional filtering. They are rough rectangles, not political borders. */
enum class QuakeRegion(val label: String, val minLat: Double, val maxLat: Double, val minLon: Double, val maxLon: Double) {
    WORLD("Whole world", -90.0, 90.0, -180.0, 180.0),
    SOUTH_ASIA("South Asia (approx.)", 5.0, 40.0, 60.0, 98.0),
    MIDDLE_EAST("Middle East (approx.)", 12.0, 42.0, 25.0, 65.0),
    EUROPE("Europe (approx.)", 35.0, 72.0, -25.0, 45.0),
    AMERICAS("Americas (approx.)", -56.0, 72.0, -170.0, -30.0),
    EAST_ASIA_PACIFIC("East Asia & Pacific (approx.)", -50.0, 55.0, 95.0, 180.0);

    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon
}

object UsgsEarthquakeParser {

    fun parse(json: String): QuakeFeed {
        val root = JSONObject(json)
        val generated = root.optJSONObject("metadata")?.optLong("generated", 0L) ?: 0L
        val features = root.optJSONArray("features") ?: JSONArray()
        val quakes = ArrayList<Quake>()
        for (i in 0 until features.length()) {
            parseFeature(features.optJSONObject(i))?.let { quakes += it }
        }
        return QuakeFeed(quakes, generated.takeIf { it > 0L })
    }

    private fun parseFeature(feature: JSONObject?): Quake? {
        if (feature == null) return null
        val props = feature.optJSONObject("properties") ?: return null
        val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return null
        if (coords.length() < 2 || props.isNull("mag")) return null
        val magnitude = props.optDouble("mag", Double.NaN)
        val time = props.optLong("time", 0L)
        val lon = coords.optDouble(0, Double.NaN)
        val lat = coords.optDouble(1, Double.NaN)
        val depth = if (coords.length() >= 3) coords.optDouble(2, 0.0) else 0.0
        if (magnitude.isNaN() || time <= 0L || lat.isNaN() || lon.isNaN()) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return Quake(
            id = feature.optString("id", "$time-$lat-$lon"),
            magnitude = magnitude,
            place = props.optString("place", "Unknown location").ifBlank { "Unknown location" },
            timeMillis = time,
            latitude = lat,
            longitude = lon,
            depthKm = if (depth.isNaN()) 0.0 else depth,
            url = props.optString("url", "").takeIf { it.startsWith("https://") },
            tsunami = props.optInt("tsunami", 0) == 1
        )
    }
}

object QuakeFilter {
    fun apply(
        quakes: List<Quake>,
        minMagnitude: Double,
        window: QuakeWindow,
        region: QuakeRegion,
        nowMillis: Long
    ): List<Quake> = quakes
        .filter { it.magnitude >= minMagnitude }
        .filter { it.timeMillis >= nowMillis - window.millis }
        .filter { region.contains(it.latitude, it.longitude) }
        .sortedByDescending { it.timeMillis }
}

// ---------------------------------------------------------------- Earth Watch: weather (Open-Meteo)

data class CurrentWeather(
    val time: String,
    val temperatureC: Double?,
    val windKmh: Double?,
    val code: Int
)

data class DayForecast(
    val date: String,
    val maxC: Double?,
    val minC: Double?,
    val precipChancePct: Int?,
    val code: Int
)

data class WeatherForecast(
    val current: CurrentWeather?,
    val daily: List<DayForecast>,
    val timezone: String?
)

object OpenMeteoParser {

    fun parseForecast(json: String): WeatherForecast {
        val root = JSONObject(json)
        val current = root.optJSONObject("current")?.let { c ->
            val code = c.optInt("weather_code", -1)
            if (code < 0) null else CurrentWeather(
                time = c.optString("time", ""),
                temperatureC = c.optDoubleOrNull("temperature_2m"),
                windKmh = c.optDoubleOrNull("wind_speed_10m"),
                code = code
            )
        }
        val daily = root.optJSONObject("daily")
        val days = ArrayList<DayForecast>()
        if (daily != null) {
            val dates = daily.optJSONArray("time") ?: JSONArray()
            for (i in 0 until dates.length()) {
                val date = dates.optString(i, "")
                if (date.isEmpty()) continue
                days += DayForecast(
                    date = date,
                    maxC = daily.optJSONArray("temperature_2m_max")?.optDoubleOrNull(i),
                    minC = daily.optJSONArray("temperature_2m_min")?.optDoubleOrNull(i),
                    precipChancePct = daily.optJSONArray("precipitation_probability_max")?.optDoubleOrNull(i)?.toInt(),
                    code = daily.optJSONArray("weather_code")?.optInt(i, -1) ?: -1
                )
            }
        }
        return WeatherForecast(current, days, root.optString("timezone", "").ifBlank { null })
    }

    private fun JSONArray.optDoubleOrNull(i: Int): Double? {
        if (i < 0 || i >= length() || isNull(i)) return null
        val v = optDouble(i, Double.NaN)
        return if (v.isNaN()) null else v
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isNaN()) null else v
    }
}

object WeatherCodes {
    /** Short label for a WMO weather interpretation code used by Open-Meteo. */
    fun label(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2, 3 -> "Mainly clear to overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75 -> "Snow"
        77 -> "Snow grains"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Unknown code $code"
    }

    /**
     * True when the forecast weather type is a heavy or severe kind (thunderstorm, hail, heavy rain or snow, freezing rain).
     * This describes the forecast only. It is NOT an official emergency warning.
     */
    fun isSevereForecast(code: Int): Boolean = code in setOf(65, 66, 67, 75, 82, 86, 95, 96, 99)
}

// ---------------------------------------------------------------- Global Pulse: currency (daily reference rates)

data class RateSnapshot(
    val base: String,
    val rates: Map<String, Double>,
    val updatedUtc: String?,
    val provider: String?
)

object RateParser {
    /** Parses an ExchangeRate-API style "latest" response. Returns null when the result is not success. */
    fun parse(json: String): RateSnapshot? {
        val root = JSONObject(json)
        if (root.optString("result", "") != "success") return null
        val base = root.optString("base_code", "")
        val ratesJson = root.optJSONObject("rates") ?: return null
        if (base.isBlank()) return null
        val rates = LinkedHashMap<String, Double>()
        for (key in ratesJson.keys()) {
            val v = ratesJson.optDouble(key, Double.NaN)
            if (!v.isNaN() && v > 0.0) rates[key] = v
        }
        if (rates.isEmpty()) return null
        return RateSnapshot(
            base = base,
            rates = rates,
            updatedUtc = root.optString("time_last_update_utc", "").ifBlank { null },
            provider = root.optString("provider", "").ifBlank { null }
        )
    }
}

/** Currencies shown on the Global Pulse panel. */
val PULSE_CURRENCIES: List<String> = listOf("USD", "PKR", "EUR", "GBP", "SAR")

// ---------------------------------------------------------------- Global Pulse: news (RSS)

data class NewsItem(
    val title: String,
    val link: String,
    val publishedMillis: Long?,
    val source: String
)

object RssParser {

    fun parse(xml: String, source: String): List<NewsItem> {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val items = doc.getElementsByTagName("item")
        val out = ArrayList<NewsItem>()
        for (i in 0 until items.length) {
            val node = items.item(i) as? org.w3c.dom.Element ?: continue
            val title = node.childText("title")?.trim().orEmpty()
            val link = node.childText("link")?.trim().orEmpty()
            if (title.isEmpty() || !link.startsWith("https://")) continue
            out += NewsItem(title, link, parseDate(node.childText("pubDate")), source)
        }
        return out
    }

    private fun org.w3c.dom.Element.childText(tag: String): String? {
        val list = getElementsByTagName(tag)
        if (list.length == 0) return null
        return list.item(0).textContent
    }

    private val formats = listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm:ss Z")

    fun parseDate(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        for (pattern in formats) {
            try {
                val f = SimpleDateFormat(pattern, Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }
                return f.parse(text)?.time
            } catch (e: Exception) {
                // try the next format
            }
        }
        return null
    }
}

object NewsFilter {
    private val topicWords = listOf(
        "econom", "oil", "energy", "opec", "gas", "trade", "tariff", "sanction", "inflation",
        "currency", "dollar", "rupee", "bank", "imf", "growth", "recession", "diplomacy", "summit",
        "geopolitic", "export", "import", "shipping", "pipeline", "market"
    )

    fun isEconomyOrGeopolitics(title: String): Boolean {
        val t = title.lowercase()
        return topicWords.any { t.contains(it) }
    }
}

/** Human-readable age of a news item. Items older than [STALE_AFTER_MILLIS] are labelled as older news, not breaking news. */
object Freshness {
    const val STALE_AFTER_MILLIS = 48L * 60L * 60_000L

    fun label(publishedMillis: Long?, nowMillis: Long): String {
        if (publishedMillis == null) return "Publication time not given by the feed"
        val age = (nowMillis - publishedMillis).coerceAtLeast(0L)
        val minutes = age / 60_000L
        val relative = when {
            minutes < 60 -> "$minutes min ago"
            minutes < 60 * 48 -> "${minutes / 60} h ago"
            else -> "${minutes / (60 * 24)} days ago"
        }
        return if (age > STALE_AFTER_MILLIS) "Older news, $relative (not breaking)" else "Published $relative"
    }

    fun isStale(publishedMillis: Long?, nowMillis: Long): Boolean =
        publishedMillis != null && nowMillis - publishedMillis > STALE_AFTER_MILLIS
}

// ---------------------------------------------------------------- Voyager: directions

object DirectionsLink {
    /** Google Maps directions URL. It does not calculate live traffic; Google Maps shows traffic in its own app. */
    fun build(origin: String, destination: String): String {
        fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")
        return "https://www.google.com/maps/dir/?api=1&origin=${enc(origin)}&destination=${enc(destination)}&travelmode=driving"
    }
}
