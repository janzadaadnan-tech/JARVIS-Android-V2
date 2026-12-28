package com.jarvis.assistant.world

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.futuristic.GlobalGeocodingClient
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.network.JarvisApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Load state for one world panel. Every panel shows Loading, Ready, Failed or nothing yet. */
sealed class Load<out T> {
    object Idle : Load<Nothing>()
    object Loading : Load<Nothing>()
    data class Ready<T>(val value: T, val fetchedAtMillis: Long) : Load<T>()
    data class Failed(val message: String) : Load<Nothing>()
}

/**
 * Holds the Earth Watch, Global Pulse and Voyager state. Nothing loads until the user asks,
 * so there is no background polling and no request is repeated without a tap.
 */
class WorldIntelViewModel : ViewModel() {
    private val api = JarvisApiClient()
    private val geocoder = GlobalGeocodingClient()

    // Earth Watch
    private val _quakes = MutableStateFlow<Load<QuakeFeed>>(Load.Idle)
    val quakes: StateFlow<Load<QuakeFeed>> = _quakes.asStateFlow()
    private val _quakeWindow = MutableStateFlow(QuakeWindow.DAY)
    val quakeWindow: StateFlow<QuakeWindow> = _quakeWindow.asStateFlow()
    private val _minMagnitude = MutableStateFlow(2.5)
    val minMagnitude: StateFlow<Double> = _minMagnitude.asStateFlow()
    private val _quakeRegion = MutableStateFlow(QuakeRegion.WORLD)
    val quakeRegion: StateFlow<QuakeRegion> = _quakeRegion.asStateFlow()

    private val _forecast = MutableStateFlow<Load<WeatherForecast>>(Load.Idle)
    val forecast: StateFlow<Load<WeatherForecast>> = _forecast.asStateFlow()
    private val _forecastPlace = MutableStateFlow<String?>(null)
    val forecastPlace: StateFlow<String?> = _forecastPlace.asStateFlow()

    // Global Pulse
    private val _rates = MutableStateFlow<Load<RateSnapshot>>(Load.Idle)
    val rates: StateFlow<Load<RateSnapshot>> = _rates.asStateFlow()
    private val _news = MutableStateFlow<Load<List<NewsItem>>>(Load.Idle)
    val news: StateFlow<Load<List<NewsItem>>> = _news.asStateFlow()
    private val _newsNote = MutableStateFlow<String?>(null)
    val newsNote: StateFlow<String?> = _newsNote.asStateFlow()
    private val _economyOnly = MutableStateFlow(true)
    val economyOnly: StateFlow<Boolean> = _economyOnly.asStateFlow()
    private val _analysis = MutableStateFlow<Load<String>>(Load.Idle)
    val analysis: StateFlow<Load<String>> = _analysis.asStateFlow()

    // Voyager
    private val _itinerary = MutableStateFlow<Load<String>>(Load.Idle)
    val itinerary: StateFlow<Load<String>> = _itinerary.asStateFlow()
    private val _tripError = MutableStateFlow<String?>(null)
    val tripError: StateFlow<String?> = _tripError.asStateFlow()

    fun setQuakeWindow(window: QuakeWindow) {
        _quakeWindow.value = window
        loadQuakes()
    }

    fun setMinMagnitude(value: Double) { _minMagnitude.value = value }
    fun setQuakeRegion(region: QuakeRegion) { _quakeRegion.value = region }
    fun setEconomyOnly(value: Boolean) { _economyOnly.value = value }

    fun loadQuakes() {
        val window = _quakeWindow.value
        _quakes.value = Load.Loading
        viewModelScope.launch {
            _quakes.value = try {
                val body = WorldDataClient.get(WorldDataClient.Sources.usgsFeedUrl(window), cacheMillis = 60_000L)
                val feed = withContext(Dispatchers.Default) { UsgsEarthquakeParser.parse(body) }
                Load.Ready(feed, System.currentTimeMillis())
            } catch (e: WorldFetchException) {
                Load.Failed(e.message ?: "Earthquake data could not be loaded.")
            } catch (e: Exception) {
                Load.Failed("The earthquake source sent data in an unexpected format.")
            }
        }
    }

    fun loadForecastFor(place: String) {
        val name = place.trim()
        if (name.isEmpty()) {
            _forecast.value = Load.Failed("Enter a city or place name first.")
            return
        }
        _forecast.value = Load.Loading
        _forecastPlace.value = name
        viewModelScope.launch {
            _forecast.value = try {
                val (places, err) = geocoder.searchPlaces(name, 1)
                val first = places.firstOrNull()
                if (first == null) {
                    Load.Failed(err ?: "No place found for \"$name\". Try a larger nearby city.")
                } else {
                    _forecastPlace.value = first.displayName
                    val body = WorldDataClient.get(
                        WorldDataClient.Sources.forecastUrl(first.lat, first.lon),
                        cacheMillis = 10 * 60_000L
                    )
                    val fc = withContext(Dispatchers.Default) { OpenMeteoParser.parseForecast(body) }
                    Load.Ready(fc, System.currentTimeMillis())
                }
            } catch (e: WorldFetchException) {
                Load.Failed(e.message ?: "Forecast could not be loaded.")
            } catch (e: Exception) {
                Load.Failed("The forecast source sent data in an unexpected format.")
            }
        }
    }

    fun loadRates() {
        _rates.value = Load.Loading
        viewModelScope.launch {
            _rates.value = try {
                val body = WorldDataClient.get(WorldDataClient.Sources.EXCHANGE_RATE_LATEST_USD, cacheMillis = 60 * 60_000L)
                val snap = withContext(Dispatchers.Default) { RateParser.parse(body) }
                if (snap == null) Load.Failed("The rate source returned no usable rates.")
                else Load.Ready(snap, System.currentTimeMillis())
            } catch (e: WorldFetchException) {
                Load.Failed(e.message ?: "Rates could not be loaded.")
            } catch (e: Exception) {
                Load.Failed("The rate source sent data in an unexpected format.")
            }
        }
    }

    fun loadNews() {
        _news.value = Load.Loading
        _newsNote.value = null
        viewModelScope.launch {
            val items = ArrayList<NewsItem>()
            val failed = ArrayList<String>()
            for ((name, url) in WorldDataClient.Sources.BBC_NEWS_FEEDS) {
                try {
                    val xml = WorldDataClient.get(url, cacheMillis = 10 * 60_000L)
                    items += withContext(Dispatchers.Default) { RssParser.parse(xml, name) }
                } catch (e: Exception) {
                    failed += name
                }
            }
            val sorted = items.distinctBy { it.link }.sortedByDescending { it.publishedMillis ?: 0L }
            _news.value = when {
                sorted.isEmpty() && failed.isNotEmpty() -> Load.Failed("No news could be loaded from: ${failed.joinToString()}.")
                sorted.isEmpty() -> Load.Failed("The news feeds returned no items.")
                else -> Load.Ready(sorted, System.currentTimeMillis())
            }
            if (failed.isNotEmpty() && sorted.isNotEmpty()) {
                _newsNote.value = "Some feeds did not load: ${failed.joinToString()}."
            }
        }
    }

    /** Asks the existing Gemini backend to summarise the loaded data. Labelled as AI analysis in the UI. */
    fun analyzeNews(workerBaseUrl: String) {
        val rates = (_rates.value as? Load.Ready)?.value
        val headlines = ((_news.value as? Load.Ready)?.value ?: emptyList())
            .filter { !_economyOnly.value || NewsFilter.isEconomyOrGeopolitics(it.title) }
        _analysis.value = Load.Loading
        val prompt = WorldPrompts.newsAnalysisPrompt(
            rates = rates,
            headlines = headlines,
            nowText = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", java.util.Locale.ENGLISH)
                .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                .format(java.util.Date())
        )
        viewModelScope.launch {
            _analysis.value = when (val res = api.sendChat(workerBaseUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)))) {
                is ApiResult.Success -> Load.Ready(res.reply, System.currentTimeMillis())
                is ApiResult.Error -> Load.Failed(res.message)
            }
        }
    }

    fun buildItinerary(
        workerBaseUrl: String,
        origin: String,
        destination: String,
        startDate: String,
        daysText: String,
        preferences: String
    ) {
        when (val check = TripInputValidator.validate(origin, destination, startDate, daysText)) {
            is TripInputResult.Invalid -> {
                _tripError.value = check.message
                return
            }
            is TripInputResult.Valid -> {
                _tripError.value = null
                _itinerary.value = Load.Loading
                val prompt = WorldPrompts.itineraryPrompt(origin.trim(), destination.trim(), check.startDate, check.days, preferences)
                viewModelScope.launch {
                    _itinerary.value = when (val res = api.sendChat(workerBaseUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)))) {
                        is ApiResult.Success -> Load.Ready(res.reply, System.currentTimeMillis())
                        is ApiResult.Error -> Load.Failed(res.message)
                    }
                }
            }
        }
    }
}
