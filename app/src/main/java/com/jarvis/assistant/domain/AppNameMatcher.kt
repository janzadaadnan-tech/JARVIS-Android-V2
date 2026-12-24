package com.jarvis.assistant.domain

/**
 * Matches an app name spoken in Hindi or Urdu script against an English launcher label
 * by comparing consonant sounds (स्नैपचैट -> "snpCt" <- "Snapchat").
 */
object AppNameMatcher {

    private val SCRIPT_SOUNDS: Map<Char, String> = buildMap {
        fun add(chars: String, sound: String) = chars.forEach { put(it, sound) }
        // Devanagari. Dotted letters such as j+nukta arrive as letter + dot; the dot is ignored.
        add("कख", "k"); add("गघ", "g"); add("चछ", "C"); add("जझ", "j")
        add("टठतथ", "t"); add("डढदध", "d"); add("नणंँङञ", "n"); add("प", "p")
        add("फ", "f"); add("बभ", "b"); add("म", "m"); add("र", "r")
        add("ल", "l"); add("शषस", "s")
        // Single code point forms of the dotted letters
        add("\u0958\u0959", "k"); add("\u095A", "g"); add("\u095B", "j"); add("\u095E", "f")
        // Urdu
        add("کقخ", "k"); add("گغ", "g"); add("چ", "C"); add("جزذضظ", "j")
        add("تٹط", "t"); add("دڈ", "d"); add("نں", "n"); add("پ", "p")
        add("ف", "f"); add("ب", "b"); add("م", "m"); add("رڑ", "r")
        add("ل", "l"); add("سشصث", "s")
    }

    internal fun skeleton(raw: String): String {
        val latin = raw.lowercase()
            .replace("ch", "C")
            .replace("ph", "f")
            .replace("ck", "k")
            .replace(Regex("c(?=[eiy])"), "s")
            .replace("c", "k")
            .replace("q", "k")
            .replace("x", "ks")
            .replace("z", "j")
        val out = StringBuilder()
        for (ch in latin) {
            val sound = SCRIPT_SOUNDS[ch]
                ?: if (ch == 'C' || ch in "bdfgjklmnprst") ch.toString() else continue
            if (!out.endsWith(sound)) out.append(sound)
        }
        return out.toString()
    }

    /** Index of the only label that sounds like [query], or null if none or several do. */
    fun indexOfSoundMatch(labels: List<String>, query: String): Int? {
        // Only for non-Latin speech; English names are handled by the normal matcher.
        if (query.none { it in SCRIPT_SOUNDS }) return null
        val wanted = skeleton(query)
        if (wanted.length < 3) return null
        return labels.indices.filter { skeleton(labels[it]) == wanted }.singleOrNull()
    }
}
