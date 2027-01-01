package com.jarvis.assistant.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Visual state of the home-screen face, derived from the existing app flags. */
enum class AvatarState { IDLE, LISTENING, THINKING, SPEAKING }

/** Pure animation timing for the holographic face (unit-testable, no Android types). */
object AvatarMotion {
    const val BLINK_PERIOD = 4.2f
    const val BLINK_DURATION = 0.22f

    fun state(listening: Boolean, thinking: Boolean, speaking: Boolean): AvatarState = when {
        speaking -> AvatarState.SPEAKING
        listening -> AvatarState.LISTENING
        thinking -> AvatarState.THINKING
        else -> AvatarState.IDLE
    }

    /** 1 = eyes fully open, 0 = closed. One short blink at the end of every period. */
    fun eyeOpenness(seconds: Float): Float {
        val intoBlink = seconds % BLINK_PERIOD - (BLINK_PERIOD - BLINK_DURATION)
        if (intoBlink <= 0f) return 1f
        return (abs(intoBlink / BLINK_DURATION - 0.5f) * 2f).coerceIn(0f, 1f)
    }

    /**
     * Mouth opening, 0..1. TTS exposes no playback amplitude, so this is a
     * syllable-like rhythm that runs only while speech is playing.
     */
    fun mouthOpen(seconds: Float, state: AvatarState, audioLevel: Float = 0f): Float {
        if (state != AvatarState.SPEAKING) return 0f
        val syllable = abs(sin(seconds * PI.toFloat() * 4.3f))
        val phrase = 0.65f + 0.35f * sin(seconds * 3.1f)
        val speechRhythm = 0.12f + 0.88f * syllable * phrase
        // Use the existing playback level when available, while retaining a natural
        // syllable rhythm for TTS engines that do not expose output amplitude.
        val level = audioLevel.coerceIn(0f, 1f)
        return (speechRhythm * 0.68f + level * 0.32f).coerceIn(0f, 1f)
    }

    /** HUD ring speed in degrees per second. */
    fun ringSpeed(state: AvatarState): Float = when (state) {
        AvatarState.IDLE -> 14f
        AvatarState.LISTENING -> 30f
        AvatarState.THINKING -> 95f
        AvatarState.SPEAKING -> 40f
    }
}
