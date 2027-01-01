package com.jarvis.assistant.control

import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.NavigationAction
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.network.JarvisApiClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns one sentence into ordered [ActionStep]s.
 *  - [segment] is the offline path: it splits on conjunctions and punctuation, then understands each part.
 *  - [planWithGroq] asks the Worker's Groq model for strict JSON steps when the local path cannot.
 * Both paths strip command words out of text and query fields, so "search mein Adnan likho" becomes "Adnan".
 */
object SequencePlanner {
    private val splitter = Regex(
        """\s+(?:aur|phir|uske\s+baad|then|and|karke)\s+|\s*[,،;؛]\s*""",
        RegexOption.IGNORE_CASE
    )
    private val openWords = Regex("""\b(kholo|khol|kholna|open|chalao|launch)\b""", RegexOption.IGNORE_CASE)
    private val searchWords = Regex("""\b(search|dhoondo|dhundo|talash|find)\b""", RegexOption.IGNORE_CASE)
    private val typeWords = Regex("""\b(likho|likh|likhna|type)\b""", RegexOption.IGNORE_CASE)
    private val clickWords = Regex("""\b(click|dabao|tap)\b""", RegexOption.IGNORE_CASE)
    private val firstWords = Regex("""\b(pehli|pehla|pehle|first|latest)\b""", RegexOption.IGNORE_CASE)
    private val resultWords = Regex("""\b(video|reel|post|result|song|gaana|profile|item)\b""", RegexOption.IGNORE_CASE)

    /** Words that are commands or fillers, never part of a search query or typed text. */
    private val fillers = setOf(
        "search", "dhoondo", "dhundo", "talash", "find", "mein", "me", "men", "likho", "likh", "likhna", "type",
        "karo", "kar", "do", "kro", "karke", "karna", "pe", "par", "ko", "ka", "ki", "ke", "open", "kholo", "khol",
        "click", "dabao", "tap", "bhi", "ek", "wala", "wali",
        "سرچ", "لکھو", "کرو", "کر", "دو", "میں", "کھولو", "کلک"
    )

    private val buttonLabels = mapOf(
        "like" to "Like",
        "unlike" to "Liked",
        "follow" to "Follow",
        "unfollow" to "Following",
        "subscribe" to "Subscribe",
        "share" to "Share",
        "save" to "Save",
        "comment" to "Comment",
        "post" to "Post",
        "send" to "Send"
    )

    private val knownPackages = mapOf(
        "youtube" to "com.google.android.youtube",
        "tiktok" to "com.zhiliaoapp.musically",
        "instagram" to "com.instagram.android",
        "facebook" to "com.facebook.katana",
        "whatsapp" to "com.whatsapp",
        "spotify" to "com.spotify.music",
        "chrome" to "com.android.chrome",
        "google" to "com.google.android.googlequicksearchbox",
        "play store" to "com.android.vending",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "settings" to "com.android.settings"
    )

    /** Known package for a spoken app name, matched by containment so "YouTube app" also works. */
    fun packageFor(app: String): String? {
        val key = app.lowercase().trim()
        return knownPackages.entries.firstOrNull { key.contains(it.key) }?.value
    }

    /** Visible label for a button target such as "like" or "subscribe". */
    fun buttonLabel(target: String): String =
        buttonLabels[target.lowercase()] ?: target.replaceFirstChar { it.uppercase() }

    /** Local fallback. Returns null unless every part of the sentence is understood. */
    fun segment(raw: String): List<ActionStep>? {
        val parts = raw.trim().split(splitter).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val steps = mutableListOf<ActionStep>()
        for (part in parts) {
            steps += stepsFor(part) ?: return null
        }
        // "search kar do" after a typed query would submit twice; keep one submit.
        val deduped = steps.filterIndexed { index, step ->
            !(step == ActionStep.SubmitSearch && index > 0 && steps[index - 1] == ActionStep.SubmitSearch)
        }
        return deduped.takeIf { it.size >= 2 }
    }

    /** Removes command words and fillers, keeping the entity in its original spelling. */
    fun cleanQuery(part: String): String = part
        .split(Regex("\\s+"))
        .map { it.trim(',', '.', '!', '?', '"', '\'', '،', '۔') }
        .filter { it.isNotEmpty() && it.lowercase() !in fillers }
        .joinToString(" ")

    private fun stepsFor(part: String): List<ActionStep>? {
        val hasSearch = searchWords.containsMatchIn(part)
        val hasType = typeWords.containsMatchIn(part)
        val hasOpen = openWords.containsMatchIn(part)

        // "pehli video pe click karo": open the first result of whatever screen is showing.
        val resultType = resultWords.find(part)?.value?.lowercase()
        if (firstWords.containsMatchIn(part) && resultType != null && clickWords.containsMatchIn(part) && !hasOpen) {
            return listOf(ActionStep.WaitUi("results"), ActionStep.ClickFirstResult(resultType))
        }

        if (hasSearch || hasType) {
            val query = cleanQuery(part)
            if (query.isEmpty()) return listOf(ActionStep.SubmitSearch)
            return listOf(
                ActionStep.WaitUi("search_bar"),
                ActionStep.TapSearch,
                ActionStep.TypeText(query),
                ActionStep.SubmitSearch,
                ActionStep.WaitUi("results")
            )
        }

        if (hasOpen) {
            val app = cleanQuery(part)
            return if (app.isEmpty()) null else listOf(ActionStep.OpenApp(app))
        }

        return when (val parsed = NaturalCommandParser.parse(part)) {
            is ParsedCommand.StopSpeaking -> listOf(ActionStep.Stop)
            is ParsedCommand.Navigate -> listOf(navigateStep(parsed.action, parsed.continuous))
            is ParsedCommand.TapOnScreen -> listOf(tapStep(parsed.label))
            is ParsedCommand.PostComment -> listOf(ActionStep.Comment(parsed.text.trim()))
            is ParsedCommand.TypeOnScreen -> listOf(ActionStep.TypeText(cleanQuery(parsed.text)))
            is ParsedCommand.CapturePhoto -> listOf(ActionStep.Camera("capture"))
            is ParsedCommand.OpenCamera -> listOf(ActionStep.Camera("open"))
            is ParsedCommand.OpenGallery -> listOf(ActionStep.Camera("show_last_photo"))
            is ParsedCommand.MediaControl -> listOf(ActionStep.MediaControl(mediaOp(parsed.action)))
            else -> null
        }
    }

    private fun navigateStep(action: NavigationAction, continuous: Boolean): ActionStep = when (action) {
        NavigationAction.SCROLL_DOWN -> ActionStep.Scroll("down", if (continuous) "continuous" else "full")
        NavigationAction.SCROLL_UP -> ActionStep.Scroll("up", if (continuous) "continuous" else "full")
        NavigationAction.SCROLL_DOWN_SMALL -> ActionStep.Scroll("down", "small")
        NavigationAction.SCROLL_UP_SMALL -> ActionStep.Scroll("up", "small")
        NavigationAction.BACK -> ActionStep.ClickButton("back")
        NavigationAction.HOME -> ActionStep.ClickButton("home")
        NavigationAction.RECENTS -> ActionStep.ClickButton("recents")
        NavigationAction.NOTIFICATIONS -> ActionStep.ClickButton("notifications")
    }

    private fun tapStep(label: String): ActionStep {
        val key = label.lowercase().trim()
        return if (key in buttonLabels) ActionStep.ClickButton(key) else ActionStep.ClickByText(label.trim())
    }

    private fun mediaOp(action: MediaAction): String = when (action) {
        MediaAction.PLAY_PAUSE -> "play"
        MediaAction.NEXT -> "next"
        MediaAction.PREVIOUS -> "prev"
    }

    /**
     * Asks the Worker (Groq) for a strict JSON plan. Returns null on any failure, so the caller
     * can fall back to the screen agent or normal chat.
     */
    suspend fun planWithGroq(
        client: JarvisApiClient,
        workerUrl: String,
        text: String,
        foregroundPackage: String?
    ): List<ActionStep>? {
        val prompt = buildPrompt(text, foregroundPackage)
        val result = client.sendChat(workerUrl, listOf(ChatMessage(role = ChatRole.USER, content = prompt)), "auto")
        val reply = (result as? ApiResult.Success)?.reply ?: return null
        return parseReply(reply)
    }

    private fun buildPrompt(text: String, foregroundPackage: String?): String = """
You are the action planner of JARVIS, an Android phone assistant. Convert the user's sentence (Urdu script, Roman Urdu, English or mixed) into ordered UI steps.
Output ONLY one JSON object. No markdown, no prose:
{"needs_clarification":false,"steps":[{"action":"open_app","app":"<app name>"}]}
Allowed actions and fields:
open_app(app); wait_ui(target: search_bar|results|profile|comment_box|any, timeout_ms); tap_search; type_text(text); submit_search; click_first_result(result_type: video|reel|post|song|profile|item); click_by_text(text); click_button(target: like|unlike|follow|unfollow|subscribe|share|save|comment|post|send|back|home|recents|notifications); comment(text); scroll(direction: up|down|left|right, amount: small|full|continuous); stop; camera(op: open|capture|show_last_photo); media_control(op: play|pause|next|prev|volume_up|volume_down|mute); system_control(target, value).
Rules:
- The text, query and comment values must contain ONLY the clean entity (the name, query or comment body).
- Never put command words such as open, search, likho, karo, karke, kar do, click, play, pehli video, kholo inside text values.
- Keep the order the user gave. Use only the actions listed above.
- If the request is unclear, return {"needs_clarification":true,"steps":[]}.
Foreground app package: ${foregroundPackage ?: "unknown"}
User sentence: $text
""".trimIndent()

    /** Parses the model reply. Returns null unless every step is valid. */
    fun parseReply(reply: String): List<ActionStep>? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            val root = JSONObject(reply.substring(start, end + 1))
            if (root.optBoolean("needs_clarification", false)) return@runCatching null
            val array = root.optJSONArray("steps") ?: return@runCatching null
            parseSteps(array)
        }.getOrNull()
    }

    /** Full planner answer: intent ("actions" or "chat"), mood, clarification flag and steps. */
    data class ParsedPlan(
        val intent: String,
        val mood: String,
        val needsClarification: Boolean,
        val steps: List<ActionStep>
    )

    /** Parses the Worker planner JSON. Null when the JSON is broken or any step is invalid. */
    fun parsePlan(json: String): ParsedPlan? {
        val start = json.indexOf('{')
        val end = json.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            val root = JSONObject(json.substring(start, end + 1))
            val intent = if (root.optString("intent", "actions").trim().lowercase() == "chat") "chat" else "actions"
            val mood = root.optString("mood", "neutral").take(40)
            val clarify = root.optBoolean("needs_clarification", false)
            val array = root.optJSONArray("steps") ?: JSONArray()
            val steps: List<ActionStep> = if (array.length() == 0) {
                emptyList()
            } else {
                parseSteps(array) ?: return@runCatching null
            }
            ParsedPlan(intent, mood, clarify, steps)
        }.getOrNull()
    }

    private fun parseSteps(array: JSONArray): List<ActionStep>? {
        val out = mutableListOf<ActionStep>()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: return null
            out += parseStep(obj) ?: return null
        }
        return out.takeIf { it.isNotEmpty() && it.size <= 30 }
    }

    private fun parseStep(obj: JSONObject): ActionStep? {
        fun str(key: String): String = obj.optString(key, "").trim()
        return when (str("action")) {
            "open_app" -> str("app").takeIf { it.isNotEmpty() }?.let { ActionStep.OpenApp(it) }
            "wait_ui" -> ActionStep.WaitUi(
                str("target").ifEmpty { "any" },
                obj.optLong("timeout_ms", 4_000L).coerceIn(500L, 15_000L)
            )
            "tap_search" -> ActionStep.TapSearch
            "type_text" -> cleanQuery(str("text")).takeIf { it.isNotEmpty() }?.let { ActionStep.TypeText(it) }
            "submit_search" -> ActionStep.SubmitSearch
            "click_first_result" -> ActionStep.ClickFirstResult(str("result_type").ifEmpty { "item" })
            "click_by_text" -> str("text").takeIf { it.isNotEmpty() }?.let { ActionStep.ClickByText(it) }
            "click_button" -> str("target").lowercase().takeIf { it.isNotEmpty() }?.let { ActionStep.ClickButton(it) }
            "comment" -> str("text").takeIf { it.isNotEmpty() }?.let { ActionStep.Comment(it) }
            "scroll" -> ActionStep.Scroll(str("direction").ifEmpty { "down" }, str("amount").ifEmpty { "small" })
            "stop" -> ActionStep.Stop
            "camera" -> ActionStep.Camera(str("op"))
            "media_control" -> ActionStep.MediaControl(str("op"))
            "system_control" -> ActionStep.SystemControl(str("target"), str("value"))
            else -> null
        }
    }
}
