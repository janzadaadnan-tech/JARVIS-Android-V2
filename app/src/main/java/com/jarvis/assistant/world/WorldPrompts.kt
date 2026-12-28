package com.jarvis.assistant.world

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Prompts sent to the existing Gemini backend, plus the checks that run before a trip is planned. */
object WorldPrompts {

    const val AI_LABEL = "AI analysis. It may be incomplete or wrong, and it is not confirmed fact."
    const val ITINERARY_LABEL = "AI itinerary. Prices are estimates, not confirmed. Verify visas, flights, hotels and prices with official sources."

    fun newsAnalysisPrompt(rates: RateSnapshot?, headlines: List<NewsItem>, nowText: String): String = buildString {
        appendLine("You are summarising public news and published daily exchange rates for a personal app. Current time: $nowText.")
        appendLine("Rules: label uncertainty clearly. Never present speculation as confirmed fact. Say when information may be outdated.")
        appendLine("Give: (1) a short summary of the main economy, energy, oil, trade and diplomacy points, (2) possible consequences, (3) one or two alternative scenarios, marked as scenarios.")
        appendLine("Reply in plain English, under 250 words.")
        appendLine()
        if (rates != null) {
            appendLine("Daily reference rates with base ${rates.base} (units per 1 ${rates.base}), not live trading prices:")
            for (code in PULSE_CURRENCIES) {
                val v = rates.rates[code]
                if (v != null) appendLine("- $code: $v")
            }
            appendLine()
        }
        appendLine("Headlines (titles only, with publication info):")
        if (headlines.isEmpty()) {
            appendLine("- none available")
        } else {
            headlines.take(12).forEach { appendLine("- ${it.title} (${it.source})") }
        }
    }

    fun itineraryPrompt(origin: String, destination: String, startDate: String, days: Int, preferences: String): String = buildString {
        appendLine("Create a practical day-by-day travel itinerary for $days day(s), from $origin to $destination, starting $startDate.")
        appendLine("Traveller preferences: ${preferences.ifBlank { "none given" }}.")
        appendLine("Rules: do not invent flight schedules, hotel availability, or confirmed prices. Any budget figure must be marked ESTIMATE.")
        appendLine("Do not guarantee visa approval or entry. Say that visa rules must be confirmed with the relevant embassy or government site.")
        appendLine("Do not suggest booking or paying. Keep each day to a few lines. Reply in plain English.")
    }
}

/** Result of checking the Voyager form before anything is sent. */
sealed class TripInputResult {
    data class Valid(val days: Int, val startDate: String) : TripInputResult()
    data class Invalid(val message: String) : TripInputResult()
}

object TripInputValidator {
    const val MAX_DAYS = 14

    fun validate(origin: String, destination: String, startDate: String, daysText: String): TripInputResult {
        if (origin.isBlank()) return TripInputResult.Invalid("Enter where you are starting from.")
        if (destination.isBlank()) return TripInputResult.Invalid("Enter a destination.")
        val date = parseDate(startDate.trim()) ?: return TripInputResult.Invalid("Start date must look like 2027-01-15.")
        val days = daysText.trim().toIntOrNull()
            ?: return TripInputResult.Invalid("Number of days must be a whole number.")
        if (days !in 1..MAX_DAYS) return TripInputResult.Invalid("Choose between 1 and $MAX_DAYS days.")
        return TripInputResult.Valid(days, date)
    }

    private fun parseDate(text: String): String? {
        if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(text)) return null
        return try {
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            f.parse(text)
            text
        } catch (e: Exception) {
            null
        }
    }
}
