package com.jarvis.assistant.automation

import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand

/**
 * Turns a spoken sentence (English, Roman Urdu, Urdu, Hindi) into ordered on-screen steps.
 * Returns null when any part is not understood, so the existing parsers and the AI keep handling
 * everything that is not an in-app automation.
 */
object MultiStepPlanner {

    private val ignoreCase = RegexOption.IGNORE_CASE

    private val wake = Regex("""^\s*(?:(?:hey|hi|ok|okay|hello|suno)\s+)*(?:jarvis|jarves|jarvish|جاروس|जार्विस)[\s,:!\-،]*""", ignoreCase)

    private val messageWords = Regex("""\b(?:message|msg|sms)\b|میسج|پیغام|मैसेज|संदेश""", ignoreCase)

    private val connectors = Regex(
        """\s*(?:[,;،؛।]|(?<=\s|^)(?:and then|aur phir|uske baad|us ke baad|then|phir|and|aur|اور|پھر|और|फिर)(?=\s|$))\s*""",
        ignoreCase
    )

    /** A verb that ends a Roman Urdu / Urdu / Hindi clause even without "aur". */
    private val verbEnd = Regex(
        """(?<=(?:^|\s)(?:karo|karein|kardo|kar do|karke|kar ke|jao|kholo|dabao|chalao|کرو|کر کے|جاؤ|کھولو|करो|करके|जाओ|खोलो))\s+""",
        ignoreCase
    )

    private val endsWithVerb = Regex(
        """(?:^|\s)(?:karo|karein|kardo|kar do|batao|kholo|chalao|lagao|jao|کرو|بتاؤ|کھولو|چلاؤ|करो|बताओ|खोलो|चलाओ)$""",
        RegexOption.IGNORE_CASE
    )

    private const val VERB_SUFFIX = """(?:\s+(?:karo|karein|kardo|kar\s+do|karke|kar\s+ke|کرو|کر\s+کے|करो|करके))"""

    private val scroll = Regex("""\b(?:scroll|skroll|skrol)\b|سکرول|स्क्रॉल""", ignoreCase)
    private val upWords = Regex("""\b(?:up|upar|oopar)\b|اوپر|ऊपर""", ignoreCase)

    private val back = Regex(
        """^(?:go\s+)?back(?:\s+(?:jao|karo|kar\s+do|aa\s+jao))?$|^(?:wapas|peeche|pichay)\s+(?:jao|aao|chalo)$|^(?:واپس|پیچھے|بیک)(?:\s+(?:جاؤ|کرو))?$|^(?:वापस|पीछे|बैक)(?:\s+(?:जाओ|करो))?$""",
        ignoreCase
    )
    private val home = Regex("""^(?:go\s+)?(?:to\s+)?home(?:\s+screen)?(?:\s+(?:par|pe))?(?:\s+(?:jao|karo))?$|^ہوم(?:\s+(?:جاؤ|کرو))?$""", ignoreCase)

    private val numberWords = mapOf("five" to 5, "paanch" to 5, "ten" to 10, "das" to 10, "دس" to 10, "दस" to 10, "bees" to 20, "twenty" to 20, "tees" to 30, "thirty" to 30)
    private val number = """(\d{1,3}|${numberWords.keys.joinToString("|")})"""

    private val seconds = Regex("""(?<!\S)$number\s*(?:seconds?|secs?|sec|سیکنڈ|सेकंड)(?!\S)""", ignoreCase)
    private val forwardWords = Regex("""\b(?:forward|ahead|aage|aagay|agay|skip)\b|آگے|आगे""", ignoreCase)
    private val backwardWords = Regex("""\b(?:back|backward|rewind|peeche|peechay|piche)\b|پیچھے|पीछे""", ignoreCase)

    private val timer = Regex("""(?<!\S)$number\s*(seconds?|secs?|minutes?|mins?|minat|hours?|ghante?|ghanta)(?:\s+(?:ka|ke\s+liye))?\s+timer|timer\s+(?:for\s+)?$number\s*(seconds?|secs?|minutes?|mins?|minat|hours?|ghante?|ghanta)""", ignoreCase)

    private val ordinals = listOf(
        1 to """first|1st|pehli|pehle|pehla|pahli|pahla|پہلی|پہلا|पहली|पहला""",
        2 to """second|2nd|doosri|dusri|doosra|dusra|دوسری|دوسرا|दूसरी|दूसरा""",
        3 to """third|3rd|teesri|tisri|teesra|تیسری|तीसरी"""
    )
    private val resultNoun = """video|result|song|gana|gaana|link|ویڈیو|वीडियो"""
    private val resultVerb = Regex("""\b(?:click|tap|play|open|chalao|chala\s+do|kholo|lagao|dabao)\b|چلاؤ|کلک|کھولو|चलाओ|क्लिक|खोलो""", ignoreCase)

    private val openPrefix = Regex("""^(?:open|launch|start)\s+(.+?)(?:\s+app)?$""", ignoreCase)
    private val openSuffix = Regex("""^(.+?)(?:\s+app)?\s+(?:open\s+karo|open\s+kar\s+do|open\s+karke|kholo|khol\s+do|khol\s+kar|khol\s+ke|open|launch\s+karo|start\s+karo|کھولو|اوپن\s+کرو|खोलो|ओपन\s+करो)$""", ignoreCase)

    private val searchPrefix = Regex("""^(?:search(?:\s+for)?|find)\s+(.+)$""", ignoreCase)
    private val searchSuffix = Regex("""^(.*?)\s*(?<!\S)(?:search|dhundo|dhoondo|تلاش|سرچ|सर्च|खोजो)$VERB_SUFFIX?$""", ignoreCase)
    /** "search karo X": verb first, query after. */
    private val searchVerbFirst = Regex("""^(.*?)(?<!\S)(?:search|سرچ|सर्च)$VERB_SUFFIX(?:\s+(.+))?$""", ignoreCase)

    private val appHint = Regex("""^(youtube|you tube|google|chrome|play store|whatsapp|instagram|facebook|spotify|tiktok|یوٹیوب|यूट्यूब)\s+(?:par|pe|per|mein|me|پر|میں|पर|में)(?:\s+|$)""", ignoreCase)

    private val typeSuffix = Regex("""^(.+?)\s+(?:type$VERB_SUFFIX|likho|لکھو|लिखो)$""", ignoreCase)
    private val typePrefix = Regex("""^type\s+(.+)$""", ignoreCase)
    private val clickSuffix = Regex("""^(.+?)(?:\s+(?:par|pe|ko|button))*\s+(?:click$VERB_SUFFIX?|tap$VERB_SUFFIX?|dabao|کلک\s+کرو|दबाओ)$""", ignoreCase)
    private val clickPrefix = Regex("""^(?:click|tap|press)\s+(?:on\s+)?(.+)$""", ignoreCase)
    private val playPause = Regex("""^(?:(?:video|song)\s+)?(?:pause|play|resume|roko|rok\s+do|chalao)(?:\s+(?:karo|kar\s+do))?(?:\s+video)?$""", ignoreCase)

    private val notAnApp = Regex("""setting|torch|flashlight|wifi|wi-fi|bluetooth|volume|brightness|video|result|gallery se""", ignoreCase)

    fun plan(input: String): AutomationPlan? {
        val text = input.trim().replace(wake, "").trim().trimEnd('.', '?', '!', '۔', '।').trim()
        if (text.isEmpty() || messageWords.containsMatchIn(text)) return null

        val clauses = text.split(connectors)
            .flatMap { it.split(verbEnd) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val steps = mutableListOf<AutomationStep>()
        var carried = ""          // words such as "Tom" that belong to the next clause
        var awaitingQuery = false // saw "search karo", the query comes next
        var lastSearchWasVerbFirst = false
        for (clause in clauses) {
            if (awaitingQuery) {
                steps += AutomationStep(StepAction.SEARCH, clause)
                awaitingQuery = false
                lastSearchWasVerbFirst = true
                continue
            }
            val candidate = if (carried.isEmpty()) clause else "$carried aur $clause"
            val verbFirst = searchVerbFirst.matchEntire(candidate)
            if (verbFirst != null) {
                val before = verbFirst.groupValues[1].trim()
                val after = verbFirst.groupValues[2].trim()
                val app = appHint.matchEntire(before)?.groupValues?.get(1)
                if (app != null || before.isEmpty()) {
                    if (app != null) addOpen(steps, app)
                    if (after.isEmpty()) awaitingQuery = true else steps += AutomationStep(StepAction.SEARCH, after)
                    lastSearchWasVerbFirst = true
                    carried = ""
                    continue
                }
            }
            val parsed = classify(candidate)
            if (parsed != null) {
                parsed.forEach { if (it.action == StepAction.OPEN_APP) addOpen(steps, it.target) else steps += it }
                lastSearchWasVerbFirst = searchPrefix.matches(candidate)
                carried = ""
            } else if (lastSearchWasVerbFirst && steps.lastOrNull()?.action == StepAction.SEARCH) {
                val last = steps.removeAt(steps.lastIndex)
                steps += last.copy(target = "${last.target} and $clause")
            } else if (endsWithVerb.containsMatchIn(candidate)) {
                return null // a complete instruction we do not know: never fold it into a search
            } else {
                carried = candidate
            }
        }
        if (carried.isNotEmpty() || awaitingQuery || steps.isEmpty()) return null
        // One spoken clause the existing parser understands stays with the existing parser.
        if (clauses.size == 1 && steps.first().action != StepAction.TIMER &&
            steps.first().action != StepAction.CLICK_RESULT &&
            NaturalCommandParser.parse(text) !is ParsedCommand.None
        ) return null
        if (!needsAutomation(steps, text)) return null
        return AutomationPlan(steps)
    }

    /** Single commands the existing parser already handles stay where they are. */
    private fun needsAutomation(steps: List<AutomationStep>, text: String): Boolean {
        val inApp = setOf(StepAction.SEARCH, StepAction.TYPE, StepAction.CLICK, StepAction.CLICK_RESULT)
        if (steps.size == 1) {
            return when (steps.single().action) {
                StepAction.TIMER -> true
                StepAction.CLICK_RESULT -> true
                StepAction.SEARCH -> true
                else -> false
            }
        }
        return steps.any { it.action in inApp || it.action == StepAction.SEEK_FORWARD || it.action == StepAction.SEEK_BACKWARD } ||
            steps.first().action == StepAction.OPEN_APP
    }

    private fun addOpen(steps: MutableList<AutomationStep>, app: String) {
        val last = steps.lastOrNull { it.action == StepAction.OPEN_APP }
        if (last?.target?.equals(app, ignoreCase = true) != true) steps += AutomationStep(StepAction.OPEN_APP, app.trim())
    }

    private fun toNumber(value: String): Int = value.toIntOrNull() ?: numberWords[value.lowercase()] ?: 0

    private fun classify(clause: String): List<AutomationStep>? {
        fun one(action: StepAction, target: String = "", amount: Int = 0) = listOf(AutomationStep(action, target, amount))

        timer.find(clause)?.let { m ->
            val value = toNumber(m.groupValues[1].ifEmpty { m.groupValues[3] })
            val unit = m.groupValues[2].ifEmpty { m.groupValues[4] }.lowercase()
            val factor = when {
                unit.startsWith("h") || unit.startsWith("g") -> 3600
                unit.startsWith("m") -> 60
                else -> 1
            }
            return one(StepAction.TIMER, amount = value * factor)
        }
        seconds.find(clause)?.let { m ->
            val value = toNumber(m.groupValues[1]).coerceIn(1, 600)
            if (forwardWords.containsMatchIn(clause)) return one(StepAction.SEEK_FORWARD, amount = value)
            if (backwardWords.containsMatchIn(clause)) return one(StepAction.SEEK_BACKWARD, amount = value)
        }
        if (back.matches(clause)) return one(StepAction.BACK)
        if (home.matches(clause)) return one(StepAction.HOME)
        if (scroll.containsMatchIn(clause)) {
            return one(if (upWords.containsMatchIn(clause)) StepAction.SCROLL_UP else StepAction.SCROLL_DOWN)
        }
        if (resultVerb.containsMatchIn(clause) && Regex("(?<!\\S)(?:$resultNoun)(?!\\S)", ignoreCase).containsMatchIn(clause)) {
            ordinals.firstOrNull { Regex("(?<!\\S)(?:${it.second})(?!\\S)", ignoreCase).containsMatchIn(clause) }
                ?.let { return one(StepAction.CLICK_RESULT, amount = it.first) }
        }
        if (playPause.matches(clause)) return one(StepAction.PLAY_PAUSE)

        (searchSuffix.matchEntire(clause) ?: searchPrefix.matchEntire(clause))?.let { m ->
            var query = m.groupValues[1].trim()
            val app = appHint.find(query)?.groupValues?.get(1)
            if (app != null) query = query.replace(appHint, "").trim()
            if (query.isEmpty()) return null
            val search = AutomationStep(StepAction.SEARCH, query)
            return if (app != null) listOf(AutomationStep(StepAction.OPEN_APP, app), search) else listOf(search)
        }
        (openSuffix.matchEntire(clause) ?: openPrefix.matchEntire(clause))?.let { m ->
            val app = m.groupValues[1].trim()
            if (!notAnApp.containsMatchIn(app) && app.split(Regex("\\s+")).size <= 4) return one(StepAction.OPEN_APP, app)
        }
        (typeSuffix.matchEntire(clause) ?: typePrefix.matchEntire(clause))?.let { return one(StepAction.TYPE, it.groupValues[1].trim()) }
        (clickSuffix.matchEntire(clause) ?: clickPrefix.matchEntire(clause))?.let { return one(StepAction.CLICK, it.groupValues[1].trim()) }
        return null
    }
}
