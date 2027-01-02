package com.jarvis.assistant.voice

import com.jarvis.assistant.data.model.VoiceLanguage
import java.util.Locale

/**
 * Zero-latency, deterministic multilingual detector for English, Urdu script, Hindi Devanagari,
 * Roman Urdu, and mixed code-switched utterances.
 *
 * Used for:
 * 1) Auto-detecting the spoken/typed language when AUTO mode is active.
 * 2) Sending the right language hint to Worker POST /chat so replies stay in-language.
 * 3) Picking an Android TTS Locale that matches the ACTUAL script of the reply text, preventing
 *    garbled or silent playback on Urdu/Hindi/Roman Urdu responses.
 */
object LanguageDetector {

    private val arabicUrduRegex = Regex("""[\u0600-\u06FF\u0750-\u077F\uFB50-\uFDFF\uFE70-\uFEFF]""")
    private val devanagariRegex = Regex("""[\u0900-\u097F]""")
    private val wordTokenRegex = Regex("""[a-zA-Z']+""")

    // High-signal Roman Urdu / Roman Hindi conversational tokens (lowercased).
    private val romanUrduTokens = setOf(
        "aap", "ap", "tum", "main", "mein", "mera", "meri", "mere", "tumhara", "hamara",
        "kya", "kyun", "kyu", "kaise", "kaisa", "kaisi", "kab", "kahan", "kaun", "kitna", "kitni",
        "hai", "hain", "tha", "thi", "the", "hoga", "hogi", "hoon", "hun", "ho",
        "karo", "karen", "karna", "kardo", "batao", "bata", "bataye", "kholo", "khol", "band",
        "chalo", "sunao", "suno", "dekho", "likho", "bhejo", "bhej", "lagao", "laga",
        "nahi", "nahin", "nai", "haan", "han", "ji", "shukriya", "meharbani", "theek", "thik",
        "accha", "acha", "bahut", "bohat", "zyada", "thoda", "abhi", "kal", "aaj", "parso",
        "subah", "shaam", "raat", "waqt", "mausam", "barish", "khabar", "khabrein", "paani",
        "mujhe", "mujhko", "tumhe", "usko", "isko", "unhe", "hamein", "hum", "woh", "yeh",
        "assalam", "alaikum", "salam", "khuda", "hafiz", "bhai", "dost", "madad", "kaam",
        "chahiye", "milega", "hogaya", "hua", "hui", "raha", "rahi", "rahe", "sakht", "zaroor",
        "please", "sir"
    )

    // Strong markers that indicate Roman Urdu even in very short utterances (single word match suffices
    // when paired with Latin text).
    private val strongRomanUrduMarkers = setOf(
        "aap", "kaise", "kya", "kyun", "mein", "mera", "meri", "nahi", "nahin", "batao",
        "kholo", "karo", "kardo", "shukriya", "assalam", "alaikum", "mausam", "khabar",
        "mujhe", "chahiye", "accha", "theek", "bahut", "bohat", "hoon", "hain", "abhi"
    )

    /**
     * Detects the dominant language of [text]. Returns null when the input is blank or has
     * no usable letters (e.g., digits/punctuation only).
     */
    fun detect(text: String): VoiceLanguage? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null

        val urduChars = arabicUrduRegex.findAll(cleaned).count()
        val hindiChars = devanagariRegex.findAll(cleaned).count()
        val latinWords = wordTokenRegex.findAll(cleaned).map { it.value.lowercase(Locale.ROOT) }.toList()

        // Script takes absolute priority for Urdu & Hindi (handles mixed Urdu-English / Hindi-English too).
        if (hindiChars >= 2 && hindiChars >= urduChars) {
            return VoiceLanguage.HI_IN
        }
        if (urduChars >= 2 && urduChars > hindiChars) {
            return VoiceLanguage.UR_PK
        }
        if (hindiChars == 1 && latinWords.isEmpty()) return VoiceLanguage.HI_IN
        if (urduChars == 1 && latinWords.isEmpty()) return VoiceLanguage.UR_PK

        if (latinWords.isEmpty()) return null

        // Exclude polite English-only fillers from triggering Roman Urdu falsely.
        val matched = latinWords.filter { it in romanUrduTokens && it !in setOf("please", "sir", "the", "ho") }
        val hasStrong = latinWords.any { it in strongRomanUrduMarkers }
        val ratio = matched.size.toFloat() / latinWords.size.coerceAtLeast(1).toFloat()

        return if (matched.size >= 2 || (hasStrong && (latinWords.size <= 4 || ratio >= 0.2f))) {
            VoiceLanguage.ROMAN_URDU
        } else {
            VoiceLanguage.EN_US
        }
    }

    /**
     * Resolves the effective conversation language given the user's selector and previous turn's detection.
     */
    fun resolveConversationLanguage(
        selected: VoiceLanguage,
        inputText: String,
        previousDetected: VoiceLanguage? = null
    ): VoiceLanguage {
        // Product rule: only ENGLISH and ROMAN ENGLISH (enum ROMAN_URDU) are active modes.
        val mode = VoiceLanguage.coerceToSelectable(selected)
        val detected = detect(inputText)
        return when (mode) {
            VoiceLanguage.EN_US -> VoiceLanguage.EN_US
            VoiceLanguage.ROMAN_URDU -> {
                // Keep ROMAN ENGLISH mode even on short English follow-ups.
                // Never emit Urdu/Hindi script modes from this resolver.
                when (detected) {
                    VoiceLanguage.EN_US -> previousDetected?.let { VoiceLanguage.coerceToSelectable(it) }
                        ?: VoiceLanguage.ROMAN_URDU
                    else -> VoiceLanguage.ROMAN_URDU
                }
            }
            else -> VoiceLanguage.ROMAN_URDU
        }
    }

    /**
     * BCP-47 language tag passed to Android SpeechRecognizer.
     * Never returns "auto" or "ur-Latn" because Android ASR rejects those codes.
     */
    fun speechRecognizerTag(
        selected: VoiceLanguage,
        lastDetected: VoiceLanguage? = null,
        deviceLocale: Locale = Locale.getDefault()
    ): String = when (selected) {
        VoiceLanguage.EN_US -> "en-US"
        VoiceLanguage.UR_PK -> "ur-PK"
        VoiceLanguage.HI_IN -> "hi-IN"
        VoiceLanguage.ROMAN_URDU -> "ur-PK"
        VoiceLanguage.AUTO -> when (lastDetected) {
            VoiceLanguage.UR_PK, VoiceLanguage.ROMAN_URDU -> "ur-PK"
            VoiceLanguage.HI_IN -> "hi-IN"
            VoiceLanguage.EN_US -> "en-US"
            else -> when (deviceLocale.language.lowercase(Locale.ROOT)) {
                "ur" -> "ur-PK"
                "hi" -> "hi-IN"
                else -> "en-US"
            }
        }
    }

    /**
     * Fallback BCP-47 tags to retry SpeechRecognizer if the primary tag triggers
     * ERROR_LANGUAGE_NOT_SUPPORTED (12) or ERROR_LANGUAGE_UNAVAILABLE (13).
     */
    fun speechRecognizerFallbackTags(primaryTag: String): List<String> {
        val normalized = primaryTag.lowercase(Locale.ROOT)
        return when {
            normalized.startsWith("ur") -> listOf("en-IN", "en-US")
            normalized.startsWith("hi") -> listOf("en-IN", "en-US")
            normalized == "en-in" -> listOf("en-US")
            else -> emptyList()
        }
    }

    /**
     * Ordered list of Android TTS Locales best suited to speak [text] aloud.
     * ALWAYS prioritizes the actual script of [text] so Urdu/Hindi/Roman Urdu are never
     * fed into the wrong speech synthesizer voice.
     */
    fun resolveTtsLocaleChain(text: String, selected: VoiceLanguage): List<Locale> {
        val hasDevanagari = devanagariRegex.containsMatchIn(text)
        val hasUrduScript = arabicUrduRegex.containsMatchIn(text)
        val detected = detect(text)

        return when {
            hasDevanagari -> listOf(
                Locale.forLanguageTag("hi-IN"),
                Locale.forLanguageTag("hi"),
                Locale.forLanguageTag("en-IN"),
                Locale.US
            )
            hasUrduScript -> listOf(
                Locale.forLanguageTag("ur-PK"),
                Locale.forLanguageTag("ur"),
                Locale.forLanguageTag("hi-IN"),
                Locale.forLanguageTag("en-IN"),
                Locale.US
            )
            detected == VoiceLanguage.ROMAN_URDU || selected == VoiceLanguage.ROMAN_URDU -> listOf(
                Locale.forLanguageTag("en-IN"),
                Locale.US
            )
            selected == VoiceLanguage.HI_IN -> listOf(
                Locale.forLanguageTag("en-IN"),
                Locale.forLanguageTag("hi-IN"),
                Locale.US
            )
            selected == VoiceLanguage.UR_PK -> listOf(
                Locale.forLanguageTag("en-IN"),
                Locale.forLanguageTag("ur-PK"),
                Locale.US
            )
            else -> listOf(Locale.US, Locale.forLanguageTag("en-GB"))
        }
    }

    /**
     * Language code sent to Cloudflare Worker POST /chat.
     */
    fun apiLanguageHint(selected: VoiceLanguage, resolved: VoiceLanguage): String = when {
        selected == VoiceLanguage.AUTO -> "auto"
        resolved == VoiceLanguage.ROMAN_URDU -> "roman-ur"
        resolved == VoiceLanguage.UR_PK -> "ur"
        resolved == VoiceLanguage.HI_IN -> "hi"
        else -> "en"
    }

    /**
     * Short language code sent to Worker POST /tts.
     */
    fun ttsLanguageCode(text: String, selected: VoiceLanguage): String {
        val detected = detect(text) ?: selected
        return when (detected) {
            VoiceLanguage.UR_PK, VoiceLanguage.ROMAN_URDU -> "ur"
            VoiceLanguage.HI_IN -> "hi"
            else -> "en"
        }
    }
}
