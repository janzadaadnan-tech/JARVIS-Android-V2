package com.jarvis.assistant.world

import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A readable failure for the world screens. The message is shown to the user as-is. */
class WorldFetchException(message: String) : Exception(message)

/**
 * Fetches free public data sources directly from the phone. No API key is used or stored.
 * Responses are cached briefly so screens do not repeat requests. Nothing polls in the background.
 */
object WorldDataClient {
    private const val TIMEOUT_MS = 15_000
    private const val MAX_BYTES = 2_000_000
    private const val USER_AGENT = "JARVIS-Android/2.1 (personal public-data viewer)"

    private val cache = HashMap<String, Pair<Long, String>>()

    suspend fun get(url: String, cacheMillis: Long = 5L * 60_000L): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        synchronized(cache) {
            val hit = cache[url]
            if (hit != null && now - hit.first < cacheMillis) return@withContext hit.second
        }
        val conn = (URL(url).openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json, application/rss+xml, application/xml, text/xml, */*")
            val code = conn.responseCode
            if (code !in 200..299) {
                throw WorldFetchException("The data source answered HTTP $code. Try again later.")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8192)
                val sb = StringBuilder()
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    sb.append(buffer, 0, read)
                    if (sb.length > MAX_BYTES) throw WorldFetchException("The data source sent more data than the app accepts.")
                }
                sb.toString()
            }
            synchronized(cache) { cache[url] = now to body }
            body
        } catch (e: WorldFetchException) {
            throw e
        } catch (e: UnknownHostException) {
            throw WorldFetchException("No internet connection, or the data source cannot be reached right now.")
        } catch (e: SocketTimeoutException) {
            throw WorldFetchException("The data source took too long to answer. Check the connection and retry.")
        } catch (e: Exception) {
            throw WorldFetchException("Could not load the data: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
        }
    }

    /** Sources used by the world screens. Each URL is documented by its provider; none needs a key. */
    object Sources {
        const val USGS_FEED_BASE = "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/"
        const val OPEN_METEO_FORECAST = "https://api.open-meteo.com/v1/forecast"
        const val EXCHANGE_RATE_LATEST_USD = "https://open.er-api.com/v6/latest/USD"
        val BBC_NEWS_FEEDS: List<Pair<String, String>> = listOf(
            "BBC News - Business" to "https://feeds.bbci.co.uk/news/business/rss.xml",
            "BBC News - World" to "https://feeds.bbci.co.uk/news/world/rss.xml"
        )

        fun usgsFeedUrl(window: QuakeWindow): String = USGS_FEED_BASE + window.feedFile

        fun forecastUrl(lat: Double, lon: Double): String =
            "$OPEN_METEO_FORECAST?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,wind_speed_10m" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=5"
    }
}
