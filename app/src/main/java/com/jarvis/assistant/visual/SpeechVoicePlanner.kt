package com.jarvis.assistant.visual

/** One voice (or language probe result) the installed text-to-speech engine reports. Pure data, no Android types. */
data class SpeechVoiceOption(
    val id: String,
    val language: String,
    val offline: Boolean,
    val installed: Boolean,
    val quality: Int
)

/** Which language family the chosen voice belongs to. */
enum class SpeechVoiceTier { URDU, HINDI, ENGLISH }

sealed class SpeechVoiceChoice {
    data class Chosen(
        val option: SpeechVoiceOption,
        val tier: SpeechVoiceTier,
        val warning: String?
    ) : SpeechVoiceChoice()

    /** An Urdu/Hindi/English voice exists but its data is not installed, and no usable voice is left. */
    data class MissingData(val message: String) : SpeechVoiceChoice()

    object None : SpeechVoiceChoice()
}

/**
 * Picks the free on-device voice for Roman Urdu narration.
 * Order: Urdu voice, then Hindi (close enough for most Roman Urdu words), then English.
 * Within a language, installed and offline voices win, then higher quality.
 */
object SpeechVoicePlanner {

    const val URDU_MISSING =
        "Urdu voice data is not installed on this phone. Open your text-to-speech settings, " +
            "download the Urdu voice data for your engine, then press Play scene again."

    fun choose(options: List<SpeechVoiceOption>): SpeechVoiceChoice {
        val tiers = listOf(
            SpeechVoiceTier.URDU to "ur",
            SpeechVoiceTier.HINDI to "hi",
            SpeechVoiceTier.ENGLISH to "en"
        )
        var urduMissing = false
        for ((tier, code) in tiers) {
            val inLanguage = options.filter { it.language.equals(code, ignoreCase = true) }
            if (inLanguage.isEmpty()) continue
            val best = inLanguage
                .filter { it.installed }
                .sortedWith(compareBy<SpeechVoiceOption> { !it.offline }.thenByDescending { it.quality })
                .firstOrNull()
            if (best == null) {
                if (tier == SpeechVoiceTier.URDU) urduMissing = true
                continue
            }
            val warning = when (tier) {
                SpeechVoiceTier.URDU -> null
                SpeechVoiceTier.HINDI ->
                    "No Urdu voice is installed, so the Hindi voice reads the Roman Urdu. Pronunciation may be less natural."
                SpeechVoiceTier.ENGLISH ->
                    "No Urdu or Hindi voice is installed, so the English voice reads the Roman Urdu. " +
                        "Pronunciation of Urdu words will be poor."
            }
            return SpeechVoiceChoice.Chosen(best, tier, warning)
        }
        return when {
            urduMissing -> SpeechVoiceChoice.MissingData(URDU_MISSING)
            options.any { !it.installed } -> SpeechVoiceChoice.MissingData(
                "The voice data for this language is not installed. Install it in your text-to-speech settings, then try again."
            )
            else -> SpeechVoiceChoice.None
        }
    }
}

/** Splits narration into sentence-sized pieces so pause and resume can work with an engine that has no pause. */
object NarrationText {
    const val MAX_PIECE_LENGTH = 300

    fun sentences(text: String): List<String> {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return emptyList()
        val raw = normalized.split(Regex("(?<=[.!?۔])\\s+"))
        val pieces = mutableListOf<String>()
        for (sentence in raw.map { it.trim() }.filter { it.isNotEmpty() }) {
            if (sentence.length <= MAX_PIECE_LENGTH) {
                pieces += sentence
            } else {
                // Break long sentences at spaces so no single utterance is too long for the engine.
                var current = StringBuilder()
                for (word in sentence.split(' ')) {
                    if (current.isNotEmpty() && current.length + 1 + word.length > MAX_PIECE_LENGTH) {
                        pieces += current.toString()
                        current = StringBuilder()
                    }
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(word)
                }
                if (current.isNotEmpty()) pieces += current.toString()
            }
        }
        return pieces
    }
}
