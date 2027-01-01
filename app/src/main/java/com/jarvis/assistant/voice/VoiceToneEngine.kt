package com.jarvis.assistant.voice

/**
 * Selects and modulates JARVIS speaking style (prosody hints for TTS and Worker voiceStyle).
 * Note: This chooses conversational speaking style from explicit user selection or text cues —
 * it does NOT claim to detect a speaker's internal emotions.
 */
enum class VoiceStyle(
    val apiValue: String,
    val label: String,
    val rateMultiplier: Float,
    val pitchMultiplier: Float,
    val description: String
) {
    CALM(
        apiValue = "calm",
        label = "Calm",
        rateMultiplier = 0.90f,
        pitchMultiplier = 0.94f,
        description = "Measured, composed pace"
    ),
    FRIENDLY(
        apiValue = "friendly",
        label = "Friendly",
        rateMultiplier = 1.04f,
        pitchMultiplier = 1.05f,
        description = "Warm, conversational delivery"
    ),
    PROFESSIONAL(
        apiValue = "professional",
        label = "Professional",
        rateMultiplier = 1.00f,
        pitchMultiplier = 1.00f,
        description = "Crisp, clear assistant tone"
    ),
    SERIOUS(
        apiValue = "serious",
        label = "Serious",
        rateMultiplier = 0.93f,
        pitchMultiplier = 0.89f,
        description = "Direct, grounded alert tone"
    )
}

object VoiceToneEngine {

    private val seriousRegex = Regex(
        """(?i)\b(emergency|sos|warning|critical|danger|alert|security risk|failed|error|breach|urgent|khatra|zaroori|masla|galti)\b|خطر|ایمرجنسی|خرابی|चेतावनी|आपात"""
    )

    private val calmRegex = Regex(
        """(?i)\b(relax|breathe|good night|sleep|rest|calm|meditate|quiet|so jao|aaram|sukoon|shanti|raat)\b|آرام|سکون|شب بخیر|आराम|शांति|शुभ रात्रि"""
    )

    private val friendlyRegex = Regex(
        """(?i)\b(congrats|congratulations|awesome|great|happy|welcome|hello|hi|salam|assalam|shukriya|thanks|thank you|zabardast|shabash|badhai|dhanyavad)\b|مبارک|شکریہ|سلام|बधाई|धन्यवाद|नमस्ते"""
    )

    fun detectStyleForText(text: String, fallback: VoiceStyle = VoiceStyle.PROFESSIONAL): VoiceStyle {
        val sample = text.trim()
        if (sample.isEmpty()) return fallback
        return when {
            seriousRegex.containsMatchIn(sample) -> VoiceStyle.SERIOUS
            calmRegex.containsMatchIn(sample) -> VoiceStyle.CALM
            friendlyRegex.containsMatchIn(sample) -> VoiceStyle.FRIENDLY
            else -> fallback
        }
    }

    fun effectiveRate(baseRate: Float, style: VoiceStyle): Float =
        (baseRate * style.rateMultiplier).coerceIn(0.6f, 1.6f)

    fun effectivePitch(basePitch: Float, style: VoiceStyle): Float =
        (basePitch * style.pitchMultiplier).coerceIn(0.7f, 1.4f)
}
