package com.jarvis.assistant.visual

/** Pure checks for scene narration text. No Android types, so it runs in plain unit tests. */
object NarrationSupport {

    private val romanUrduMarkers = setOf(
        "ab", "hum", "hain", "hai", "ke", "ka", "ki", "ko", "se", "mein", "main", "aur",
        "par", "thay", "thi", "tha", "kis", "tarah", "dekhte", "dekhein", "rehte",
        "yeh", "ye", "woh", "wo", "kya", "kar", "karte", "kiya", "gaya", "jo", "bhi", "nahi"
    )
    private val englishMarkers = setOf(
        "the", "and", "is", "are", "was", "were", "of", "with", "to", "in", "from",
        "that", "this", "they", "their", "it", "for", "on", "at", "by"
    )

    /**
     * True when the text looks like everyday Roman Urdu rather than English.
     * Needs at least four words, two Roman Urdu markers, and more of them than English markers.
     */
    fun isRomanUrdu(text: String): Boolean {
        val words = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotBlank() }
        if (words.size < 4) return false
        val urdu = words.count { it in romanUrduMarkers }
        val english = words.count { it in englishMarkers }
        return urdu >= 2 && urdu > english
    }

    /** Shown on the card when the script's narration is not Roman Urdu, so the user knows what is spoken. */
    const val NOT_ROMAN_URDU_NOTE =
        "This narration is written in English, so it will be spoken as English. The script asked for Roman Urdu."
}
