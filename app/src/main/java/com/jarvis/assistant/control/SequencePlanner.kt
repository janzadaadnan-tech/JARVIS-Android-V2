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
        """\s+(?:aur|اور|phir|پھر|uske\s+baad|then|and|karke|کر کے)\s+|\s*[,،;؛]\s*""",
        RegexOption.IGNORE_CASE
    )
    private val openWords = Regex("""\b(kholo|khol|kholna|open|chalao|launch)\b|کھولو|چلاؤ""", RegexOption.IGNORE_CASE)
    // Urdu script has no \b word boundary in Java regex, so Urdu words are matched as plain alternatives.
    private val searchWords = Regex("""\b(search|dhoondo|dhundo|talash|find)\b|سرچ|تلاش|ڈھونڈو""", RegexOption.IGNORE_CASE)
    private val typeWords = Regex("""\b(likho|likh|likhna|type)\b|لکھو|لکھ""", RegexOption.IGNORE_CASE)
    private val alarmWords = Regex("""\balarm\b|الارم|अलार्म""", RegexOption.IGNORE_CASE)
    private val timerWords = Regex("""\btimer\b|ٹائمر|टाइमर""", RegexOption.IGNORE_CASE)
    private val clockTime = Regex(
        """(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje|bje|بجے)?""",
        RegexOption.IGNORE_CASE
    )
    private val durationPart = Regex(
        """(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|ghante|ghanta|ghnte|سیکنڈ|منٹ|گھنٹے|گھنٹہ)""",
        RegexOption.IGNORE_CASE
    )
    private val morningWords = Regex("""subah|صبح|सुबह""", RegexOption.IGNORE_CASE)
    private val eveningWords = Regex("""shaam|raat|dopahar|شام|رات|دوپہر|शाम|रात""", RegexOption.IGNORE_CASE)
    private val clickWords = Regex("""\b(click|dabao|tap)\b""", RegexOption.IGNORE_CASE)
    private val firstWords = Regex("""\b(pehli|pehla|pehle|first|latest)\b""", RegexOption.IGNORE_CASE)
    private val resultWords = Regex("""\b(video|reel|post|result|song|gaana|profile|item)\b""", RegexOption.IGNORE_CASE)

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

    /**
     * Local fallback. Returns null unless every part of the sentence is understood.
     * The sentence is normalized first (misheard search words, YouTube spellings), so Urdu script works too.
     */
    fun segment(raw: String): List<ActionStep>? {
        val parts = UrduNormalizer.normalize(raw).split(splitter).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val steps = mutableListOf<ActionStep>()
        for (part in parts) {
            val partSteps = stepsFor(part) ?: return null
            // A bare "search karo" after a query already submitted would press Enter twice; skip it.
            if (partSteps == listOf(ActionStep.SubmitSearch) && steps.contains(ActionStep.SubmitSearch)) continue
            steps += partSteps
        }
        // Consecutive submits (for example "search kar do" after a typed query) collapse into one.
        val deduped = steps.filterIndexed { index, step ->
            !(step == ActionStep.SubmitSearch && index > 0 && steps[index - 1] == ActionStep.SubmitSearch)
        }
        return deduped.takeIf { it.size >= 2 }
    }

    /** Returns the clean semantic value of a query or typed text. Command words and fillers are removed. */
    fun cleanQuery(part: String): String = UrduNormalizer.cleanSlot(part)

    /** Alarm or timer sentence in Roman Urdu, Urdu or English. Returns null when the sentence is not one. */
    private fun timeStepFor(part: String): ActionStep? {
        if (alarmWords.containsMatchIn(part)) {
            val match = clockTime.find(part) ?: return null
            var hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val marker = match.groupValues[3].lowercase()
            // "am" / "pm" are explicit. Otherwise "subah" means morning and "shaam" / "raat" mean evening.
            val pm = marker == "pm" || (marker != "am" && eveningWords.containsMatchIn(part))
            val am = marker == "am" || (marker != "pm" && morningWords.containsMatchIn(part))
            if (hour > 23 || minute > 59) return null
            if (pm && hour < 12) hour += 12
            if (am && hour == 12) hour = 0
            return ActionStep.SetAlarm(hour, minute)
        }
        if (timerWords.containsMatchIn(part)) {
            val match = durationPart.find(part) ?: return null
            val amount = match.groupValues[1].toIntOrNull() ?: return null
            val unit = match.groupValues[2].lowercase()
            val seconds = when {
                unit.startsWith("sec") || unit.startsWith("سیکنڈ") -> amount
                unit.startsWith("min") || unit.startsWith("منٹ") -> amount * 60
                else -> amount * 3600
            }
            return ActionStep.SetTimer(seconds.coerceIn(1, 86_400))
        }
        return null
    }

    private fun stepsFor(part: String): List<ActionStep>? {
        timeStepFor(part)?.let { return listOf(it) }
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
open_app(app); wait_ui(target: search_bar|results|profile|comment_box|any, timeout_ms); tap_search; type_text(text); submit_search; click_first_result(result_type: video|reel|post|song|profile|item); click_by_text(text); click_button(target: like|unlike|follow|unfollow|subscribe|share|save|comment|post|send|back|home|recents|notifications); comment(text); scroll(direction: up|down|left|right, amount: small|full|continuous); stop; camera(op: open|capture|show_last_photo); media_control(op: play|pause|next|prev|volume_up|volume_down|mute); system_control(target: wifi|bluetooth|dnd|torch|brightness, value: on|off|number); set_alarm(hour 0-23, minute, label); set_timer(seconds|minutes|hours, label); set_reminder(text).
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

    /**
     * Full planner answer: intent ("actions" or "chat"), mood, clarification flag, steps, and the
     * reply JARVIS should say. [replyText] is empty for silent actions; [speakReply] says whether to speak it.
     */
    data class ParsedPlan(
        val intent: String,
        val mood: String,
        val needsClarification: Boolean,
        val steps: List<ActionStep>,
        val replyText: String = "",
        val speakReply: Boolean = false
    )

    /**
     * Parses the Worker planner JSON. Accepts the new schema (intent_type, tasks, reply_text, speak_reply)
     * and the older one (intent, steps). Null when the JSON is broken or any step is invalid.
     */
    fun parsePlan(json: String): ParsedPlan? {
        val start = json.indexOf('{')
        val end = json.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            val root = JSONObject(json.substring(start, end + 1))
            val intentType = root.optString("intent_type", "").trim().lowercase()
            val legacyIntent = root.optString("intent", "").trim().lowercase()
            val clarify = root.optBoolean("needs_clarification", false) || intentType == "clarification"
            val intent = when {
                intentType == "chat_only" -> "chat"
                intentType.isNotEmpty() -> "actions"
                legacyIntent == "chat" -> "chat"
                else -> "actions"
            }
            val mood = root.optString("mood", "neutral").take(40)
            val array = root.optJSONArray("tasks") ?: root.optJSONArray("steps") ?: JSONArray()
            val steps: List<ActionStep> = if (array.length() == 0) {
                emptyList()
            } else {
                parseSteps(array) ?: return@runCatching null
            }
            val replyText = root.optString("reply_text", "").trim().take(400)
            val speakReply = root.optBoolean("speak_reply", replyText.isNotEmpty())
            ParsedPlan(intent, mood, clarify, steps, replyText, speakReply)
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

    /** Alarm from the planner: "hour"/"minute" in 24-hour form, or "time" like "10:00" with "period" AM or PM. */
    private fun alarmFrom(obj: JSONObject): ActionStep? {
        val label = obj.optString("label", "").trim().ifEmpty { "JARVIS alarm" }.take(60)
        var hour: Int
        var minute = obj.optInt("minute", 0)
        val time = obj.optString("time", "").trim()
        if (time.isNotEmpty()) {
            val match = clockTime.find(time) ?: return null
            hour = match.groupValues[1].toIntOrNull() ?: return null
            minute = match.groupValues[2].toIntOrNull() ?: 0
        } else {
            if (!obj.has("hour")) return null
            hour = obj.optInt("hour", -1)
        }
        val period = obj.optString("period", "").trim().uppercase()
        if (period == "PM" && hour in 1..11) hour += 12
        if (period == "AM" && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) return null
        return ActionStep.SetAlarm(hour, minute, label)
    }

    /** Timer from the planner: "seconds", or "minutes" / "hours" as numbers. */
    private fun timerFrom(obj: JSONObject): ActionStep? {
        val seconds = when {
            obj.has("seconds") -> obj.optInt("seconds", 0)
            obj.has("minutes") -> obj.optInt("minutes", 0) * 60
            obj.has("hours") -> obj.optInt("hours", 0) * 3600
            else -> 0
        }
        if (seconds !in 1..86_400) return null
        val label = obj.optString("label", "").trim().ifEmpty { "JARVIS timer" }.take(60)
        return ActionStep.SetTimer(seconds, label)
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
            "seek_media" -> {
                val seconds = obj.optInt("seconds", 0)
                val direction = str("direction").lowercase()
                if (seconds !in 1..3600 || direction !in setOf("forward", "back", "backward")) null
                else ActionStep.SeekMedia(seconds, direction == "forward")
            }
            "system_control" -> ActionStep.SystemControl(str("target"), str("value"))
            "set_alarm" -> alarmFrom(obj)
            "set_timer" -> timerFrom(obj)
            "set_reminder" -> cleanQuery(str("text")).takeIf { it.isNotEmpty() }?.let { ActionStep.SetReminder(it) }
            else -> null
        }
    }
}
