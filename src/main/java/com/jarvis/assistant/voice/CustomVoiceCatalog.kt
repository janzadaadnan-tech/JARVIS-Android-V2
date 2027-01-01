package com.jarvis.assistant.voice

import androidx.annotation.RawRes
import com.jarvis.assistant.R

data class CustomVoiceClip(
    val key: String,
    @RawRes val rawResId: Int,
    val label: String,
    val transcript: String
)

/**
 * Registry of locally bundled custom voice clips placed in app/src/main/res/raw/.
 * Any AI response without a matching clip automatically falls back to Android Text-to-Speech.
 */
object CustomVoiceCatalog {

    const val WELCOME_CLIP_KEY = "jarvis_voice"

    const val WELCOME_TRANSCRIPT =
        "Hello, main JARVIS hoon, aapka personal AI assistant. Main hamesha aapki madad ke liye tayyar hoon. Aap mujhse Urdu, Hindi ya English mein baat kar sakte hain. Aapka har sawaal mere liye important hai. To bataiye, aaj main aapki kya madad kar sakta hoon?"

    val welcomeClip = CustomVoiceClip(
        key = WELCOME_CLIP_KEY,
        rawResId = R.raw.jarvis_voice,
        label = "JARVIS ElevenLabs Intro",
        transcript = WELCOME_TRANSCRIPT
    )

    val allClips: List<CustomVoiceClip> = listOf(welcomeClip)

    fun clipByKey(key: String?): CustomVoiceClip? {
        if (key.isNullOrBlank()) return null
        return allClips.firstOrNull { it.key == key }
    }

    fun findClipForText(text: String): CustomVoiceClip? {
        val normalized = normalize(text)
        if (normalized.isEmpty()) return null

        // Exact match against registered transcripts
        allClips.firstOrNull { normalize(it.transcript) == normalized }?.let { return it }

        // Support dedicated short greeting variants only (never match long dynamic AI replies)
        val isShortEnglishGreeting = normalized.length <= 120 &&
            normalized.startsWith("welcome back i am jarvis")
        val isShortIntroGreeting = normalized.length <= 260 &&
            (normalized.startsWith("hello main jarvis hoon aapka personal ai assistant") ||
                normalized.startsWith("main jarvis hoon aapka personal ai assistant"))
        if (isShortEnglishGreeting || isShortIntroGreeting) {
            return welcomeClip
        }

        return null
    }

    internal fun normalize(raw: String): String = raw
        .lowercase()
        .replace(Regex("[^a-z0-9\\s\\u0600-\\u06FF\\u0900-\\u097F]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}
