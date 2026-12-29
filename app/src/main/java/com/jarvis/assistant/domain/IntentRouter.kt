package com.jarvis.assistant.domain

import org.json.JSONObject

/**
 * Understands a spoken or typed request in any mix of Urdu, Roman Urdu, Hindi and English.
 * The AI backend returns one JSON intent; this file checks it and maps it to an existing command.
 * No Android types here, so it is covered by plain JVM tests.
 */
object IntentRouter {

    const val LOG_TAG = "JarvisRouter"

    val ACTIONS = setOf(
        "open_app", "youtube_play", "youtube_search", "back", "home", "screen_action", "chat"
    )

    /**
     * Only strong phone-control words send a message to the AI router. Ordinary words such as
     * "app", "screen", "search", "next" or "stop" are left out so normal questions cost no extra AI call.
     */
    private val CANDIDATE_WORDS = Regex(
        "\\b(youtube|play|chalao|chalado|gaana|gana|gane|song|video|kholo|open|back|wapas|home|" +
            "scroll|tap|click|whatsapp|chrome|flashlight|dusra|agla|pehla)\\b|گانا|چلاؤ|کھولو|واپس|بیک",
        RegexOption.IGNORE_CASE
    )

    fun isCandidate(text: String): Boolean = CANDIDATE_WORDS.containsMatchIn(text)

    /** Log line without any user text, screen text or query: only the action and the chosen route. */
    fun logLine(intent: Intent?, routed: Routed): String {
        val route = when (routed) {
            is Routed.Command -> "command"
            Routed.ScreenAgent -> "screen_agent"
            Routed.Chat -> "chat"
        }
        return "action=${intent?.action ?: "none"} route=$route"
    }

    data class Intent(
        val action: String,
        val app: String? = null,
        val query: String? = null
    )

    /** What the ViewModel should do with a parsed intent. */
    sealed class Routed {
        data class Command(val command: ParsedCommand) : Routed()
        /** Needs the screen agent: tap, scroll or pick something visible on screen. */
        object ScreenAgent : Routed()
        /** Ordinary conversation, or the intent is unclear. The normal chat path handles it. */
        object Chat : Routed()
    }

    fun prompt(userText: String, visibleScreen: List<String>, lastYouTubeQuery: String?): String = buildString {
        appendLine("You route one user request for a phone assistant called JARVIS.")
        appendLine("The user may speak Urdu, Roman Urdu, Hindi or English, and may make small mistakes. Understand what they mean.")
        appendLine("Reply with ONLY one JSON object, no other text, in this shape:")
        appendLine("{\"action\": \"...\", \"app\": \"...\", \"query\": \"...\"}")
        appendLine("action must be one of: open_app, youtube_play, youtube_search, back, home, screen_action, chat.")
        appendLine("- open_app: open an app. Put the app name in app.")
        appendLine("- youtube_play: play a specific song or video on YouTube. Put the song or video name in query. Leave query empty if the user means the video already on screen.")
        appendLine("- youtube_search: search YouTube without playing. Put the search text in query.")
        appendLine("- back: go back. home: go to home screen.")
        appendLine("- screen_action: tap, scroll or choose something that is visible on screen (for example 'dusra gana play karo' or 'second video'), or close an app.")
        appendLine("- chat: normal conversation or a question, not a phone action.")
        appendLine("Examples:")
        appendLine("'YouTube kholo' -> {\"action\":\"open_app\",\"app\":\"YouTube\",\"query\":\"\"}")
        appendLine("'ye gana play karo' -> {\"action\":\"youtube_play\",\"app\":\"\",\"query\":\"\"}")
        appendLine("'Arijit Singh ka Tum Hi Ho play karo' -> {\"action\":\"youtube_play\",\"app\":\"\",\"query\":\"Arijit Singh Tum Hi Ho\"}")
        appendLine("'dusra gana chalao' -> {\"action\":\"screen_action\",\"app\":\"\",\"query\":\"play the second video on screen\"}")
        appendLine("'wapas jao' -> {\"action\":\"back\",\"app\":\"\",\"query\":\"\"}")
        appendLine("'ye apps band karo' -> {\"action\":\"screen_action\",\"app\":\"\",\"query\":\"close the current app\"}")
        appendLine("'mosam kaisa hai' -> {\"action\":\"chat\",\"app\":\"\",\"query\":\"\"}")
        appendLine()
        appendLine("Last YouTube query used: ${lastYouTubeQuery?.takeIf { it.isNotBlank() } ?: "none"}")
        appendLine("Visible text on screen (first items): ${visibleScreen.take(40).joinToString(" | ").ifBlank { "none" }}")
        appendLine("User request: $userText")
    }

    /** Reads the first JSON object in the reply. Returns null when the reply is not a valid intent. */
    fun parse(reply: String): Intent? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = try {
            JSONObject(reply.substring(start, end + 1))
        } catch (e: Exception) {
            return null
        }
        val action = json.optString("action", "").trim().lowercase()
        if (action !in ACTIONS) return null
        return Intent(
            action = action,
            app = json.optString("app", "").trim().ifBlank { null },
            query = json.optString("query", "").trim().ifBlank { null }
        )
    }

    fun route(intent: Intent?): Routed {
        if (intent == null) return Routed.Chat
        return when (intent.action) {
            "open_app" -> intent.app?.let { Routed.Command(ParsedCommand.OpenApp(it)) } ?: Routed.ScreenAgent
            "youtube_play" -> Routed.Command(
                ParsedCommand.PlayOnYouTube(
                    query = intent.query.orEmpty(),
                    mode = YouTubeActionMode.PLAY_VIDEO
                )
            )
            "youtube_search" -> intent.query?.let {
                Routed.Command(ParsedCommand.PlayOnYouTube(query = it, mode = YouTubeActionMode.SEARCH))
            } ?: Routed.ScreenAgent
            "back" -> Routed.Command(ParsedCommand.Navigate(NavigationAction.BACK))
            "home" -> Routed.Command(ParsedCommand.Navigate(NavigationAction.HOME))
            "screen_action" -> Routed.ScreenAgent
            else -> Routed.Chat
        }
    }
}
