package com.jarvis.assistant.domain

/** One on-phone step of a spoken command such as "open YouTube, search X, play the first video". */
sealed class DeviceStep {
    data class OpenApp(val name: String) : DeviceStep()
    data class Search(val query: String) : DeviceStep()
    data class TapResult(val position: Int) : DeviceStep()
    data class Tap(val label: String) : DeviceStep()
    data class Scroll(val down: Boolean) : DeviceStep()
    data class Seek(val seconds: Int, val forward: Boolean) : DeviceStep()
    data object PlayPause : DeviceStep()
    data object Back : DeviceStep()
}

/**
 * Deterministic English, Roman Urdu and Urdu parser for in-app missions. It returns null unless the
 * sentence starts by opening a known app and every later part is a step it fully understands, so all
 * other sentences keep going to [CommandPlanner] and [NaturalCommandParser].
 */
object DeviceMissionParser {

    private val APPS: List<Pair<String, String>> = listOf(
        "YouTube" to """you\s*tube|یو\s*ٹیوب|یوٹیوب""",
        "WhatsApp" to """whats\s*app|واٹس\s*ایپ""",
        "Chrome" to """(?:google\s+)?chrome|کروم""",
        "Instagram" to """instagram|insta|انسٹاگرام""",
        "Facebook" to """facebook|فیس\s*بک""",
        "Play Store" to """play\s*store|پلے\s*سٹور""",
        "Spotify" to """spotify""",
        "TikTok" to """tik\s*tok|ٹک\s*ٹاک""",
        "Telegram" to """telegram|ٹیلیگرام""",
        "Gmail" to """gmail""",
        "Maps" to """(?:google\s+)?maps"""
    )

    private val wake = Regex("""(?i)^(?:(?:hey|hi|ok|okay|suno)\s+)*(?:jarvis|جاروس)[\s,:!\-]*""")
    private val separator = Regex(
        """(?i)\s*(?:[,;،؛۔]|\b(?:and\s+then|aur\s+phir|uske\s+baad|and|aur|phir|then)\b|(?<=\s)(?:اور|پھر)(?=\s))\s*"""
    )
    private val commandWords = Regex(
        """(?i)(?<![\p{L}])(?:open|kholo|send|bhejo|bhej|call|message|msg|text|delete|play|chalao|bajao|tap|click|scroll|share|like|subscribe|karo|kar\s+do|کرو|کھولو|چلاؤ|بھیجو)(?![\p{L}])"""
    )

    fun parse(input: String): List<DeviceStep>? {
        val text = input.trim().replace(wake, "").trim().trimEnd('.', '?', '!', '۔')
        val (app, rest) = leadingOpen(text) ?: return null
        val steps = mutableListOf<DeviceStep>(DeviceStep.OpenApp(app))
        val joiners = separator.findAll(rest).map { it.value }.toList()
        rest.split(separator).forEachIndexed { index, raw ->
            val part = raw.trim()
            if (part.isEmpty()) return@forEachIndexed
            val step = parseStep(part)
            val previous = steps.last()
            when {
                step != null -> steps += step
                // "search Tom and Jerry": the split word belongs to the title.
                previous is DeviceStep.Search && !commandWords.containsMatchIn(part) -> {
                    val joiner = joiners.getOrNull(index - 1)?.trim().orEmpty()
                    val glue = if (joiner.firstOrNull()?.isLetter() == true) " $joiner " else " "
                    steps[steps.lastIndex] = DeviceStep.Search(previous.query + glue + part)
                }
                else -> return null
            }
        }
        return steps.takeIf { it.size >= 2 }
    }

    private fun leadingOpen(text: String): Pair<String, String>? {
        for ((name, pattern) in APPS) {
            val english = Regex("""^(?:open|launch|start)\s+(?:$pattern)(?![\p{L}])(.*)$""", RegexOption.IGNORE_CASE)
            val urdu = Regex(
                """^(?:$pattern)\s+(?:kholo|khol\s+do|khol\s+kar|khol\s+ke|open\s+karo|open\s+kar\s+ke|open\s+karke|کھولو|کھول\s+کر|کھول\s+کے|کھول\s+دو)(?![\p{L}])(.*)$""",
                RegexOption.IGNORE_CASE
            )
            val match = english.find(text) ?: urdu.find(text) ?: continue
            val rest = match.groupValues[1].trim().replaceFirst(Regex("""(?i)^(?:(?:and|aur|then|phir|اور|پھر)\s+|[,،]\s*)+"""), "")
            return name to rest
        }
        return null
    }

    private val seekAmount = Regex("""(\d{1,3})\s*(?:seconds?|secs?|sec|سیکنڈ)""", RegexOption.IGNORE_CASE)
    private val forwardWords = Regex("""(?i)forward|ahead|skip|aage|agay|آگے""")
    private val backwardWords = Regex("""(?i)back|rewind|peeche|peechay|پیچھے""")
    private val backCommand = Regex("""(?i)^(?:go\s+back|back|back\s+karo|back\s+jao|wapas(?:\s+(?:jao|aao|karo))?|واپس(?:\s+(?:جاؤ|آؤ|کرو))?)$""")
    private val pauseCommand = Regex("""(?i)^(?:pause|resume|play\s+pause|roko|rok\s+do|روکو)(?:\s+(?:the\s+)?(?:video|song|music))?(?:\s+karo)?$""")
    private val scrollCommand = Regex("""(?i)scroll|neeche\s+karo|upar\s+karo|نیچے\s+کرو|اوپر\s+کرو""")
    private val upWords = Regex("""(?i)\bup\b|upar|اوپر""")

    private val ordinals = listOf(
        1 to """first|1st|top|pehli|pehla|pehle|پہلی|پہلا""",
        2 to """second|2nd|doosri|doosra|dusri|dusra|دوسری|دوسرا""",
        3 to """third|3rd|teesri|teesra|tisri|تیسری|تیسرا"""
    )
    private val resultNoun = """(?:video|result|song|gana|gaana|one|ویڈیو|گانا)"""
    private val playItCommand = Regex("""(?i)^(?:play\s+(?:it|the\s+video|the\s+song)|usay\s+chalao|isay\s+chalao|video\s+chalao)$""")

    private val searchPatterns = listOf(
        Regex("""^(?:search\s+karo|search\s+for|search|find)\s+(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^(.+?)\s+(?:search\s+karo|search\s+kar\s+do|search\s+karein|search|dhundo|talash\s+karo|سرچ\s+کرو|تلاش\s+کرو)$""", RegexOption.IGNORE_CASE)
    )
    private val tapPatterns = listOf(
        Regex("""^(?:tap|click|press|select)(?:\s+on)?\s+(.+)$""", RegexOption.IGNORE_CASE),
        Regex("""^(.+?)\s+(?:par|pe|پر)\s+(?:click|tap|dabao|کلک)(?:\s+(?:karo|kar\s+do|کرو))?$""", RegexOption.IGNORE_CASE)
    )

    internal fun parseStep(part: String): DeviceStep? {
        val seconds = seekAmount.find(part)?.groupValues?.get(1)?.toIntOrNull()
        if (seconds != null) {
            return when {
                backwardWords.containsMatchIn(part) -> DeviceStep.Seek(seconds.coerceIn(1, 120), false)
                forwardWords.containsMatchIn(part) -> DeviceStep.Seek(seconds.coerceIn(1, 120), true)
                else -> null
            }
        }
        if (backCommand.matches(part)) return DeviceStep.Back
        if (pauseCommand.matches(part)) return DeviceStep.PlayPause
        for ((position, words) in ordinals) {
            val ordinal = Regex(
                """(?i)^(?:(?:tap|click|play|open|select)\s+(?:on\s+)?)?(?:the\s+)?(?:$words)\s+$resultNoun(?:\s+(?:par|pe|پر))?(?:\s+(?:chalao|kholo|play\s+karo|click\s+karo|chala\s+do|bajao|چلاؤ|کھولو))?$"""
            )
            if (ordinal.matches(part)) return DeviceStep.TapResult(position)
        }
        if (playItCommand.matches(part)) return DeviceStep.TapResult(1)
        if (scrollCommand.containsMatchIn(part)) return DeviceStep.Scroll(down = !upWords.containsMatchIn(part))
        for (pattern in searchPatterns) {
            pattern.find(part)?.let { return DeviceStep.Search(it.groupValues[1].trim()) }
        }
        for (pattern in tapPatterns) {
            pattern.find(part)?.let { return DeviceStep.Tap(it.groupValues[1].trim()) }
        }
        return null
    }
}
