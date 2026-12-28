package com.jarvis.assistant.world

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Earth Watch, Global Pulse and Voyager, shown as one module in the existing hub. */
@Composable
fun WorldIntelScreen(
    workerBaseUrl: String,
    vm: WorldIntelViewModel = viewModel()
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("WORLD INTEL", style = MaterialTheme.typography.titleLarge)
        TabRow(selectedTabIndex = tab) {
            listOf("Earth Watch", "Global Pulse", "Voyager").forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        Spacer(Modifier.height(8.dp))
        when (tab) {
            0 -> EarthWatchPanel(vm)
            1 -> GlobalPulsePanel(vm, workerBaseUrl)
            else -> VoyagerPanel(vm, workerBaseUrl)
        }
    }
}

@Composable
private fun EarthWatchPanel(vm: WorldIntelViewModel) {
    val quakes by vm.quakes.collectAsStateWithLifecycle()
    val window by vm.quakeWindow.collectAsStateWithLifecycle()
    val minMag by vm.minMagnitude.collectAsStateWithLifecycle()
    val region by vm.quakeRegion.collectAsStateWithLifecycle()
    val forecast by vm.forecast.collectAsStateWithLifecycle()
    val forecastPlace by vm.forecastPlace.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var city by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (quakes is Load.Idle) vm.loadQuakes()
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Note("Earthquakes: USGS Earthquake Hazards Program feed. Refreshed only when you tap Refresh.") }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuakeWindow.entries.forEach { w ->
                    FilterChip(selected = window == w, onClick = { vm.setQuakeWindow(w) }, label = { Text(w.label) })
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(2.5, 4.5, 6.0).forEach { m ->
                    FilterChip(selected = minMag == m, onClick = { vm.setMinMagnitude(m) }, label = { Text("M $m+") })
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuakeRegion.entries.forEach { r ->
                    FilterChip(selected = region == r, onClick = { vm.setQuakeRegion(r) }, label = { Text(r.label) })
                }
            }
        }
        item { OutlinedButton(onClick = { vm.loadQuakes() }) { Text("Refresh earthquakes") } }

        when (val q = quakes) {
            Load.Idle, Load.Loading -> item { LoadingRow() }
            is Load.Failed -> item { ErrorCard(q.message) { vm.loadQuakes() } }
            is Load.Ready -> {
                val list = QuakeFilter.apply(q.value.quakes, minMag, window, region, System.currentTimeMillis())
                item {
                    Note(
                        "Feed last updated: ${q.value.generatedMillis?.let { formatUtc(it) } ?: "not given by the feed"}. " +
                            "Showing ${list.size} event(s)."
                    )
                }
                if (list.isEmpty()) {
                    item { Note("No earthquakes match these filters in this feed window. Try a longer window or a lower magnitude.") }
                }
                items(list, key = { it.id }) { quake ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text("M ${"%.1f".format(quake.magnitude)}  ${quake.place}", style = MaterialTheme.typography.titleSmall)
                            Text("Time: ${formatUtc(quake.timeMillis)}  Depth: ${"%.0f".format(quake.depthKm)} km")
                            Text("Location: ${"%.3f".format(quake.latitude)}, ${"%.3f".format(quake.longitude)}")
                            if (quake.tsunami) Text("USGS flags this event for tsunami messages. Check official tsunami warning centres.")
                            OutlinedButton(onClick = { openUrl(context, quake.url) }, enabled = quake.url != null) {
                                Text(if (quake.url != null) "Open USGS event" else "No event link")
                            }
                        }
                    }
                }
            }
        }

        item { HorizontalDivider() }
        item { SectionTitle("Weather forecast (Open-Meteo)") }
        item {
            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("City or place") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item { Button(onClick = { vm.loadForecastFor(city) }) { Text("Get forecast") } }
        when (val f = forecast) {
            Load.Idle -> item { Note("Enter a city to see its forecast.") }
            Load.Loading -> item { LoadingRow() }
            is Load.Failed -> item { ErrorCard(f.message) { vm.loadForecastFor(city) } }
            is Load.Ready -> forecastRows(f.value, forecastPlace)
        }

        item { HorizontalDivider() }
        item { SectionTitle("Not connected yet") }
        item {
            Note(
                "Flood monitoring: no flood source has been verified for this app, so no flood warnings are shown. " +
                    "Wildfire (NASA FIRMS): needs a MAP_KEY, which is not configured, so no fire detections are shown. " +
                    "Push notifications for monitored events: not implemented yet."
            )
        }
    }
}

@Composable
private fun GlobalPulsePanel(vm: WorldIntelViewModel, workerBaseUrl: String) {
    val rates by vm.rates.collectAsStateWithLifecycle()
    val news by vm.news.collectAsStateWithLifecycle()
    val newsNote by vm.newsNote.collectAsStateWithLifecycle()
    val economyOnly by vm.economyOnly.collectAsStateWithLifecycle()
    val analysis by vm.analysis.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        if (rates is Load.Idle) vm.loadRates()
        if (news is Load.Idle) vm.loadNews()
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SectionTitle("Currency (daily reference rates)") }
        when (val r = rates) {
            Load.Idle, Load.Loading -> item { LoadingRow() }
            is Load.Failed -> item { ErrorCard(r.message) { vm.loadRates() } }
            is Load.Ready -> {
                item {
                    Note(
                        "Daily reference rates, NOT live trading prices. Base ${r.value.base}. " +
                            "Last updated: ${r.value.updatedUtc ?: "not given"}. Source: ${r.value.provider ?: "open.er-api.com"}."
                    )
                }
                items(PULSE_CURRENCIES.filter { r.value.rates.containsKey(it) }) { code ->
                    Text("1 ${r.value.base} = ${"%.4f".format(r.value.rates[code])} $code")
                }
            }
        }
        item { OutlinedButton(onClick = { vm.loadRates() }) { Text("Refresh rates") } }

        item { HorizontalDivider() }
        item { SectionTitle("Global news (BBC RSS)") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = economyOnly, onClick = { vm.setEconomyOnly(true) }, label = { Text("Economy & geopolitics") })
                FilterChip(selected = !economyOnly, onClick = { vm.setEconomyOnly(false) }, label = { Text("All headlines") })
            }
        }
        item { OutlinedButton(onClick = { vm.loadNews() }) { Text("Refresh news") } }
        newsNote?.let { note -> item { Note(note) } }
        when (val n = news) {
            Load.Idle, Load.Loading -> item { LoadingRow() }
            is Load.Failed -> item { ErrorCard(n.message) { vm.loadNews() } }
            is Load.Ready -> {
                val now = System.currentTimeMillis()
                val shown = n.value.filter { !economyOnly || NewsFilter.isEconomyOrGeopolitics(it.title) }
                if (shown.isEmpty()) item { Note("No headlines match the topic filter right now. Switch to All headlines.") }
                items(shown.take(30), key = { it.link }) { headline ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text(headline.title, style = MaterialTheme.typography.titleSmall)
                            Text("${headline.source} · ${Freshness.label(headline.publishedMillis, now)}")
                            OutlinedButton(onClick = { openUrl(context, headline.link) }) { Text("Open article") }
                        }
                    }
                }
            }
        }

        item { HorizontalDivider() }
        item { SectionTitle("Oil and energy") }
        item {
            Note(
                "Oil prices: no verified real-time oil price source is connected, so no oil price is shown. " +
                    "Energy and oil headlines appear above as news and analysis only."
            )
        }

        item { HorizontalDivider() }
        item { SectionTitle("AI analysis") }
        item {
            Button(onClick = { vm.analyzeNews(workerBaseUrl) }) { Text("Analyze loaded data") }
        }
        when (val a = analysis) {
            Load.Idle -> item { Note("Loads the rates and headlines above, then asks the AI backend to summarise them.") }
            Load.Loading -> item { LoadingRow() }
            is Load.Failed -> item { ErrorCard(a.message) { vm.analyzeNews(workerBaseUrl) } }
            is Load.Ready -> {
                item { Note(WorldPrompts.AI_LABEL) }
                item { Text(a.value) }
            }
        }
    }
}

@Composable
private fun VoyagerPanel(vm: WorldIntelViewModel, workerBaseUrl: String) {
    val itinerary by vm.itinerary.collectAsStateWithLifecycle()
    val tripError by vm.tripError.collectAsStateWithLifecycle()
    val forecast by vm.forecast.collectAsStateWithLifecycle()
    val forecastPlace by vm.forecastPlace.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var origin by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf("") }
    var startDate by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf("3") }
    var preferences by rememberSaveable { mutableStateOf("") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SectionTitle("Travel planner") }
        item { OutlinedTextField(origin, { origin = it }, label = { Text("From") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(destination, { destination = it }, label = { Text("To") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(startDate, { startDate = it }, label = { Text("Start date (2027-01-15)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(days, { days = it }, label = { Text("Days (1–14)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(preferences, { preferences = it }, label = { Text("Preferences (food, budget, pace)") }, modifier = Modifier.fillMaxWidth()) }
        tripError?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.error) } }
        item {
            Button(onClick = { vm.buildItinerary(workerBaseUrl, origin, destination, startDate, days, preferences) }) {
                Text("Plan itinerary (AI)")
            }
        }
        when (val plan = itinerary) {
            Load.Idle -> item { Note("Enter the trip details above. The plan is written by the AI backend.") }
            Load.Loading -> item { LoadingRow() }
            is Load.Failed -> item { ErrorCard(plan.message) { vm.buildItinerary(workerBaseUrl, origin, destination, startDate, days, preferences) } }
            is Load.Ready -> {
                item { Note(WorldPrompts.ITINERARY_LABEL) }
                item { Text(plan.value) }
            }
        }

        item { HorizontalDivider() }
        item { SectionTitle("Directions") }
        item {
            OutlinedButton(
                onClick = {
                    if (origin.isBlank() || destination.isBlank()) {
                        Toast.makeText(context, "Enter both From and To first.", Toast.LENGTH_SHORT).show()
                    } else {
                        openUrl(context, DirectionsLink.build(origin, destination))
                    }
                }
            ) { Text("Open directions in Google Maps") }
        }
        item {
            Note("Opens Google Maps. JARVIS does not calculate live traffic.")
        }

        item { HorizontalDivider() }
        item { SectionTitle("Destination weather (Open-Meteo)") }
        item {
            OutlinedButton(onClick = { vm.loadForecastFor(destination) }) { Text("Get destination forecast") }
        }
        when (val f = forecast) {
            Load.Idle -> item { Note("Shows the forecast for the destination after you tap the button above.") }
            Load.Loading -> item { LoadingRow() }
            is Load.Failed -> item { ErrorCard(f.message) { vm.loadForecastFor(destination) } }
            is Load.Ready -> forecastRows(f.value, forecastPlace)
        }

        item { HorizontalDivider() }
        item { SectionTitle("Visas, flights and hotels") }
        item {
            Note(
                "Visa: no official visa source is connected. Confirm entry rules with the destination's embassy or government site. " +
                    "JARVIS does not guarantee visa approval or entry. " +
                    "Flights and hotels: no verified free provider is connected, so no prices or availability are shown. " +
                    "Use your airline's or hotel's official site. Nothing is booked or paid from this app."
            )
        }
    }
}

/** Forecast rows used by Voyager. Earth Watch shows the same block through forecastRows. */
private fun androidx.compose.foundation.lazy.LazyListScope.forecastRows(fc: WeatherForecast, place: String?) {
    item { SectionTitle("Forecast for ${place ?: "this place"}") }
    fc.current?.let { c ->
        item {
            Text(
                "Now: ${WeatherCodes.label(c.code)}, ${c.temperatureC?.let { "%.1f °C".format(it) } ?: "temperature n/a"}, " +
                    "wind ${c.windKmh?.let { "%.0f km/h".format(it) } ?: "n/a"}"
            )
            if (WeatherCodes.isSevereForecast(c.code)) {
                Text("Forecast weather type is heavy or severe. This is a forecast, not an official warning.", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    items(fc.daily, key = { it.date }) { d ->
        Text(
            "${d.date}: ${WeatherCodes.label(d.code)}, " +
                "high ${d.maxC?.let { "%.0f".format(it) } ?: "n/a"}°, low ${d.minC?.let { "%.0f".format(it) } ?: "n/a"}°, " +
                "rain chance ${d.precipChancePct?.let { "$it%" } ?: "n/a"}"
        )
    }
    item {
        Note(
            "Source: Open-Meteo forecast${fc.timezone?.let { " (timezone $it)" } ?: ""}. " +
                "This is a forecast, NOT an official emergency warning. Check your national weather agency for warnings."
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun LoadingRow() {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp))
        Text("Loading…")
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Text(message, color = MaterialTheme.colorScheme.error)
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}

private fun formatUtc(millis: Long): String =
    SimpleDateFormat("dd MMM yyyy HH:mm 'UTC'", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))

private fun openUrl(context: Context, url: String?) {
    if (url.isNullOrBlank()) return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this link.", Toast.LENGTH_SHORT).show()
    }
}
