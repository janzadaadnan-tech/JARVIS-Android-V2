package com.jarvis.assistant.voice

/**
 * Lightweight on-device wake-word detector for "Jarvis".
 * Matches common English, Roman Urdu, Urdu script, and Hindi speech-recognizer transcriptions,
 * enforces a cooldown to prevent accidental double triggers, and extracts any inline command
 * spoken right after the wake word (e.g., "Jarvis flashlight on").
 */
object WakeWordDetector {

    const val DEFAULT_COOLDOWN_MS: Long = 2_500L

    private val boundaryStart = """(?:^|[\s,.:;!?'"\-،।])"""
    private val boundaryEnd = """(?:$|[\s,.:;!?'"\-،।]+)(.*)"""

    private val wakePatterns = listOf(
        Regex(
            """^\s*(?:(?:hey|hi|ok|okay|hello|suno|yo)[\s,،]+)?(jarvis|jarves|jarvish|jarviz|jarv|جاروس|जार्विस)$boundaryEnd""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """$boundaryStart(jarvis|jarves|jarvish|jarviz|جاروس|जार्विस)$boundaryEnd""",
            RegexOption.IGNORE_CASE
        )
    )

    data class DetectionResult(
        val detected: Boolean,
        val trailingCommand: String = ""
    )

    fun detect(transcript: String): DetectionResult {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return DetectionResult(detected = false)

        for (pattern in wakePatterns) {
            val match = pattern.find(cleaned)
            if (match != null) {
                val trailing = match.groupValues.getOrNull(2)?.trim().orEmpty()
                return DetectionResult(detected = true, trailingCommand = trailing)
            }
        }
        return DetectionResult(detected = false)
    }

    fun shouldTrigger(
        nowMillis: Long,
        lastTriggerMillis: Long,
        cooldownMs: Long = DEFAULT_COOLDOWN_MS
    ): Boolean = (nowMillis - lastTriggerMillis) >= cooldownMs
}
