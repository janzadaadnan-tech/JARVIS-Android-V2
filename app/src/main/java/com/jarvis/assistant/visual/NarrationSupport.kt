package com.jarvis.assistant.visual

/**
 * Pure helpers for scene narration: Roman Urdu checks, readable error messages,
 * and the rule that only the ElevenLabs Adam voice may be played.
 */
object NarrationSupport {

    /** Value the Worker sends in X-Voice-Source when the ElevenLabs Adam voice produced the audio. */
    const val ADAM_VOICE_SOURCE = "elevenlabs-dynamic"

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
     * True when the text looks like everyday Roman Urdu (Latin-script Urdu) rather than English.
     * Needs at least four words, two Roman Urdu markers, and more of them than English markers.
     */
    fun isRomanUrdu(text: String): Boolean {
        val words = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotBlank() }
        if (words.size < 4) return false
        val urdu = words.count { it in romanUrduMarkers }
        val english = words.count { it in englishMarkers }
        return urdu >= 2 && urdu > english
    }

    /** Prompt that asks the Worker chat model to rewrite an English narration as spoken Roman Urdu. */
    fun romanUrduRewritePrompt(englishNarration: String): String = buildString {
        appendLine("Rewrite the narration below as natural, everyday Pakistani Roman Urdu (Latin script).")
        appendLine("Speak it the way a friendly presenter talks, not word for word from English.")
        appendLine("Keep every fact and key detail. Do not add new facts. Use 2 to 4 short sentences.")
        appendLine("Reply with only the narration text.")
        appendLine()
        append(englishNarration)
    }

    /** Stable cache key: a changed spoken text (for example a Roman Urdu rewrite) never reuses an old clip. */
    fun cacheKey(sceneId: String, spokenText: String): String {
        val hash = (spokenText.hashCode().toLong() and 0xffffffffL).toString(16)
        return "$sceneId-$hash"
    }

    /** Only the ElevenLabs Adam voice may be played. Any other source is blocked, never silently swapped. */
    fun isAdamVoice(voiceSource: String?): Boolean = voiceSource == ADAM_VOICE_SOURCE

    fun wrongVoiceMessage(voiceSource: String?): String =
        "Narration blocked: the Worker returned audio from '${voiceSource ?: "an unknown source"}' " +
            "instead of the ElevenLabs Adam voice. Nothing was played, so the voice did not change silently. " +
            "Check the ElevenLabs key and voice ID on the Worker."

    /** Turns a raw /tts error into a clear English message for the scene card. */
    fun describeTtsError(raw: String): String {
        val m = raw.lowercase()
        return when {
            "quota" in m ->
                "ElevenLabs character quota is used up for this account, so Adam narration cannot be made. " +
                    "The app cannot restore credits. Add credits or wait for the monthly reset, then press Play scene again."
            "401" in m || "403" in m || "unauthorized" in m || "forbidden" in m || "api key" in m ->
                "ElevenLabs rejected the Worker's credentials. Fix the ElevenLabs API key secret on the Worker, then try again."
            "429" in m || "rate limit" in m || "too many" in m ->
                "ElevenLabs is rate limiting requests right now. Wait a minute, then press Play scene again."
            "not deployed" in m || "notconfigured" in m || "not configured" in m || "endpoint" in m ->
                "The Worker is missing the ElevenLabs narration setup. Deploy the /tts route and its ElevenLabs settings, then try again."
            else -> "Narration could not be made: $raw"
        }
    }
}
