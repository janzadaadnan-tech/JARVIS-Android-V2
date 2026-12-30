package com.jarvis.assistant.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Visual state of the home-screen face, derived from the existing app flags. */
enum class AvatarState { IDLE, LISTENING, THINKING, SPEAKING }

/** Landmarks measured on assets/jarvis_face.webp (1254x1254). Re-measure if the artwork changes. */
object FaceArt {
    const val SIZE = 1254f
    const val MOUTH_X = 640f
    const val LIP_LINE = 716.6f
    const val LIP_HALF_WIDTH = 92f
    const val MAX_JAW_DROP = 22f
    const val EYE_Y = 433f
    val EYES_X = listOf(424f to 568f, 706f to 850f)
}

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

    /** 1 = eyes fully open, 0 = closed. One blink per period, with a double blink every third one. */
    fun eyeOpenness(seconds: Float): Float {
        val intoPeriod = seconds % BLINK_PERIOD
        val last = blinkAt(intoPeriod - (BLINK_PERIOD - BLINK_DURATION))
        val isDouble = (seconds / BLINK_PERIOD).toInt() % 3 == 2
        if (!isDouble) return last
        return min(last, blinkAt(intoPeriod - (BLINK_PERIOD - BLINK_DURATION * 2.4f)))
    }

    private fun blinkAt(intoBlink: Float): Float {
        if (intoBlink <= 0f || intoBlink >= BLINK_DURATION) return 1f
        return (abs(intoBlink / BLINK_DURATION - 0.5f) * 2f).coerceIn(0f, 1f)
    }

    /**
     * How far (in artwork pixels) the point (x, y) of the face moves down when the mouth is [open].
     * Zero above the lip line and at the lip corners, so the warp has no visible seam.
     */
    fun jawDrop(x: Float, y: Float, open: Float): Float {
        if (y <= FaceArt.LIP_LINE || open <= 0f) return 0f
        val offset = x - FaceArt.MOUTH_X
        val half = offset / FaceArt.LIP_HALF_WIDTH
        val lips = (1f - half * half).coerceAtLeast(0f)
        val jaw = 1f - smooth((abs(offset) - 70f) / 130f)
        val blend = smooth((y - FaceArt.LIP_LINE) / 74f)
        val neckFade = 1f - smooth((y - 880f) / 110f)
        return open * FaceArt.MAX_JAW_DROP * (lips * (1f - blend) + jaw * blend) * neckFade
    }

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Mouth opening, 0..1. TTS exposes no playback amplitude, so this is a
     * syllable-like rhythm that runs only while speech is playing.
     */
    fun mouthOpen(seconds: Float, state: AvatarState): Float {
        if (state != AvatarState.SPEAKING) return 0f
        val syllable = abs(sin(seconds * PI.toFloat() * 4.3f))
        val phrase = 0.65f + 0.35f * sin(seconds * 3.1f)
        return (0.12f + 0.88f * syllable * phrase).coerceIn(0f, 1f)
    }

    /** HUD ring speed in degrees per second. */
    fun ringSpeed(state: AvatarState): Float = when (state) {
        AvatarState.IDLE -> 14f
        AvatarState.LISTENING -> 30f
        AvatarState.THINKING -> 95f
        AvatarState.SPEAKING -> 40f
    }
}
