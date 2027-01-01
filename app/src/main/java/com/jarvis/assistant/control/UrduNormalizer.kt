package com.jarvis.assistant.control

/**
 * Cleans speech-to-text output before planning.
 *  - [normalize] fixes words that Whisper mishears in a known context, for example "برج" in a search
 *    sentence becomes "سرچ", and YouTube spelling variants become "YouTube".
 *  - [cleanSlot] removes command phrases and fillers from a query, typed text or comment, so the
 *    field gets only the semantic value. "برج میں لکھو کہ آج کی تازہ بریکنگ نیوز اور" becomes
 *    "آج کی تازہ بریکنگ نیوز".
 * Nothing here is tied to one sentence. The rules are word-level and context-level.
 */
object UrduNormalizer {
    private val searchContext = Regex(
        """سرچ|لکھو|لکھ|تلاش|ڈھونڈو|likho|likh|search|dhoondo|dhundo|talash|type""",
        RegexOption.IGNORE_CASE
    )
    private val misheardSearch = Regex("""(?<!\S)برج(?!\S)""")
    private val youtubeVariants = Regex(
        """یوٹیوب|یو\s+ٹیوب|یوٹیوپ|یوٹیب|yootub|yutube|u\s+tube""",
        RegexOption.IGNORE_CASE
    )
    private val punctuation = Regex("""[,.!?؟،۔;؛"'()]""")
    private val spaces = Regex("""\s+""")

    /** Command phrases, longest first, removed as whole phrases. */
    private val commandPhrases = listOf(
        "سرچ میں", "میں لکھو کہ", "لکھو کہ", "میں لکھو", "سرچ کرو", "search mein", "search karo",
        "search kar do", "search kr do", "likho kar do", "likho karo", "likh do", "kar do", "kr do",
        "pehli video", "pehla video", "pehli reel", "click karo", "play karo", "search kar dena",
        "kholo", "chalao", "likho", "karo", "کر دو", "کردو", "کرو", "کھولو", "چلاؤ", "لکھو", "likhna",
        "scroll down a little", "scroll up a little", "scroll a little", "scroll down", "scroll up",
        "thora sa scroll karo", "thoda sa scroll karo", "zara scroll karo", "scroll kar do", "scroll karo",
        "थोड़ा सा स्क्रॉल कर दो", "थोड़ा स्क्रॉल कर दो", "जरा स्क्रॉल करो", "ज़रा स्क्रॉल करो",
        "नीचे स्क्रॉल करो", "ऊपर स्क्रॉल करो", "स्क्रॉल कर दो", "स्क्रॉल करो", "स्क्रॉल डाउन", "स्क्रॉल अप",
        "खोज में लिखो", "सर्च में लिखो", "लिखो कि", "सर्च करो", "खोजो", "ढूंढो", "ढूँढो",
        "खोलो", "चलाओ", "क्लिक करो", "कर दो", "करो", "लिखो", "स्क्रॉल"
    ).sortedByDescending { it.length }

    /** Single words that are commands or fillers and never belong to a query. */
    private val fillerWords = setOf(
        "search", "dhoondo", "dhundo", "talash", "find", "mein", "me", "men", "likho", "likh", "likhna", "type",
        "karo", "kar", "kro", "karke", "karna", "pe", "par", "open", "kholo", "khol", "click", "dabao", "tap",
        "bhi", "ek", "wala", "wali", "play", "chalao", "kholna",
        "سرچ", "لکھو", "کرو", "کر", "میں", "کھولو", "کلک", "تلاش", "ڈھونڈو", "پہلی", "پہلا", "ویڈیو", "کلک",
        "scroll", "swipe", "down", "up", "little", "bit", "zara", "thora", "thoda",
        "स्क्रॉल", "नीचे", "ऊपर", "थोड़ा", "जरा", "ज़रा", "करो", "कर", "दो", "क्लिक", "खोलो", "लिखो"
    )

    /** Drop a trailing action clause without damaging meaningful conjunctions inside names. */
    private val trailingActionClause = Regex(
        """\s+(?:aur|اور|and|then|phir|پھر|और|फिर)\s+(?=(?:zara|ज़रा|जरा|thora|thoda|scroll|swipe|click|tap|play|open|स्क्रॉल|नीचे|ऊपर|थोड़ा|जरा|تھوڑا|ذرا|اسکرول|نیچے|اوپر))[^\n]*$""",
        RegexOption.IGNORE_CASE
    )

    /** Conjunctions removed only at the start or end of a slot, so "Tom aur Jerry" keeps its middle word. */
    private val edgeConjunctions = setOf("اور", "aur", "کہ", "ke", "phir", "پھر", "and", "और", "फिर")

    /** Fixes mishearings in context and canonical spellings for known names. */
    fun normalize(raw: String): String {
        var text = spaces.replace(raw.trim(), " ")
        if (searchContext.containsMatchIn(text)) {
            text = misheardSearch.replace(text, "سرچ")
        }
        return youtubeVariants.replace(text, "YouTube")
    }

    /** Returns only the semantic value of a query, typed text or comment. Empty when nothing is left. */
    fun cleanSlot(raw: String): String {
        val withoutTrailingAction = trailingActionClause.replace(normalize(raw), "")
        var text = " " + spaces.replace(punctuation.replace(withoutTrailingAction, " "), " ").trim() + " "
        var previous: String
        do {
            previous = text
            for (phrase in commandPhrases) {
                text = text.replace(" $phrase ", " ", ignoreCase = true)
            }
        } while (text != previous)

        val tokens = text.trim().split(' ').filter { it.isNotEmpty() && it.lowercase() !in fillerWords }.toMutableList()
        while (tokens.isNotEmpty() && tokens.first().lowercase() in edgeConjunctions) tokens.removeAt(0)
        while (tokens.isNotEmpty() && tokens.last().lowercase() in edgeConjunctions) tokens.removeAt(tokens.lastIndex)
        return tokens.joinToString(" ")
    }

    /** App names as the user says them, with Urdu and spelling variants mapped to the app's name. */
    fun canonicalApp(raw: String): String = normalize(raw)
        .trim()
        .trimEnd('.', '?', '!', ',', '،', '۔')
        .trim()
}
