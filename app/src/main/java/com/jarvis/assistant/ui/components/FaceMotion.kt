package com.jarvis.assistant.ui.components

import kotlin.math.sin

/**
 * Mouth movement for the face while JARVIS speaks.
 *
 * The app does not expose the amplitude of its own speech playback (ElevenLabs MP3 or Android TTS),
 * so during speech the mouth uses a smooth simulated pattern. If a real level is ever measured and is
 * clearly above silence, that measured level is used instead. This is documented as simulated lip movement.
 */
object FaceMotion {

    /** Mouth openness from 0 (closed) to 1 (wide). [timeSec] is a running clock in seconds. */
    fun mouthOpen(timeSec: Float, speaking: Boolean, measuredLevel: Float): Float {
        if (!speaking) return 0f
        if (measuredLevel > MEASURED_THRESHOLD) return measuredLevel.coerceIn(0f, 1f)
        return simulatedMouthOpen(timeSec)
    }

    /** Smooth, non-repeating-looking mouth motion built from three sine waves. Always in 0..1. */
    fun simulatedMouthOpen(timeSec: Float): Float {
        val t = timeSec.toDouble()
        val wave = 0.5 * sin(t * 2 * Math.PI * 4.1) +
            0.3 * sin(t * 2 * Math.PI * 6.7 + 1.3) +
            0.2 * sin(t * 2 * Math.PI * 9.3 + 0.4)
        // wave is in about -1..1; map to a comfortable 0.12..0.85 opening.
        val open = ((wave + 1.0) / 2.0) * 0.73 + 0.12
        return open.toFloat().coerceIn(0f, 1f)
    }

    private const val MEASURED_THRESHOLD = 0.05f
}
