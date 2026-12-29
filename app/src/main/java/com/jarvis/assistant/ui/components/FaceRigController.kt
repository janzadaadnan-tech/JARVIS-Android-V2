package com.jarvis.assistant.ui.components

import com.jarvis.assistant.voice.SpeechLipFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Full per-frame organic facial pose consumed by the 2D mesh-rigged JARVIS face renderer.
 * All fields are normalized and strictly bounded so movements stay lifelike and refined.
 */
data class FaceRigPose(
    /** 0 = eyes wide open, 1 = eyelids fully closed. */
    val blinkAmount: Float = 0f,
    /** Normalized horizontal eye gaze offset (-1..1). */
    val gazeX: Float = 0f,
    /** Normalized vertical eye gaze offset (-1..1). */
    val gazeY: Float = 0f,
    /** Eye iris luminance boost (0..1) — brightens on wake-up, listening, and speaking. */
    val eyeGlow: Float = 0.25f,
    /** Left/right eyebrow lift (-1..1). Positive lifts eyebrows attentively. */
    val browLeftRaise: Float = 0f,
    val browRightRaise: Float = 0f,
    /** Subtle brow knit for focused thinking (0..1). */
    val browFurrow: Float = 0f,
    /** Jaw opening (0..1) driven directly by active speech audio/visemes. Zero when silent. */
    val jawOpen: Float = 0f,
    /** Mouth horizontal stretch (-1 = pinched/rounded OO, +1 = spread EE). */
    val lipWidth: Float = 0f,
    /** Lip rounding amount (0..1) for O/U/W sounds. */
    val lipRound: Float = 0f,
    /** Lip press/closure (0..1) for M/B/P bilabials and closed rest. */
    val lipClose: Float = 0f,
    /** Inner teeth visibility hint (0..1). */
    val teethVisible: Float = 0f,
    /** Speech energy (0..1) used for prosody head nod & holographic voice arc. */
    val speechEnergy: Float = 0f,
    /** Subtle head roll in degrees (-2.5..2.5). */
    val headTiltDeg: Float = 0f,
    /** Subtle horizontal head drift (-1..1). */
    val headShiftX: Float = 0f,
    /** Subtle vertical head drift / breathing / nod (-1..1). */
    val headShiftY: Float = 0f,
    /** Subtle breathing scale factor (~0.995..1.015). */
    val breathScale: Float = 1f,
    /** 0..1 cinematic wake-up ripple intensity triggered by wake word detection. */
    val wakePulse: Float = 0f,
    /** Holographic HUD accent intensity (0..1). */
    val hudIntensity: Float = 0.35f
)

/**
 * Pure Kotlin organic facial animation & expression controller.
 * Produces natural blinking (with occasional double-blinks), micro eye saccades,
 * subtle breathing/head posture, state-driven expressions, wake-up activation response,
 * and strict pass-through of real-time speech lip-sync.
 */
object FaceRigController {

    private const val TAU = (2.0 * PI).toFloat()
    const val WAKE_PULSE_DURATION_MS = 1_600L

    /**
     * Computes irregular natural blink closure (0 = open, 1 = closed) from a running clock in seconds.
     * Uses a deterministic pseudo-periodic cycle (~4.4s base with slight organic drift and an
     * occasional double-blink every third cycle) so blinking never looks robotic or repetitive.
     */
    fun computeBlinkAmount(timeSec: Float, faceState: FaceVisualState): Float {
        if (timeSec < 0f) return 0f
        // Slightly less frequent blinking when intently listening.
        val cycleSec = when (faceState) {
            FaceVisualState.LISTENING -> 5.1f
            FaceVisualState.SPEAKING -> 3.9f
            FaceVisualState.THINKING -> 4.6f
            else -> 4.4f
        }
        val cycleIndex = (timeSec / cycleSec).toInt()
        val phase = timeSec - cycleIndex * cycleSec

        // Organic blink offset inside each cycle (0.8..3.1s)
        val jitter = abs(sin(cycleIndex * 2.17f + 0.6f)) * 1.4f
        val blinkStart = 0.85f + jitter
        val single = blinkPulse(phase - blinkStart)

        // Occasional natural double-blink
        val double = if (cycleIndex % 4 == 2) {
            blinkPulse(phase - (blinkStart + 0.28f)) * 0.92f
        } else 0f

        return maxOf(single, double).coerceIn(0f, 1f)
    }

    /** Fast asymmetric eyelid pulse: ~70ms close, ~30ms hold, ~110ms smooth reopen. */
    private fun blinkPulse(localSec: Float): Float {
        return when {
            localSec < 0f || localSec > 0.21f -> 0f
            localSec < 0.07f -> (localSec / 0.07f)
            localSec < 0.10f -> 1f
            else -> (1f - ((localSec - 0.10f) / 0.11f)).coerceIn(0f, 1f)
        }
    }

    /**
     * Decaying wake-up pulse (0..1) after the user says "JARVIS".
     * Rises crisply over 140ms, then fades smoothly across [WAKE_PULSE_DURATION_MS].
     */
    fun computeWakePulse(nowMillis: Long, wakePulseAtMillis: Long): Float {
        if (wakePulseAtMillis <= 0L || nowMillis < wakePulseAtMillis) return 0f
        val elapsed = nowMillis - wakePulseAtMillis
        if (elapsed >= WAKE_PULSE_DURATION_MS) return 0f
        val t = elapsed.toFloat() / WAKE_PULSE_DURATION_MS.toFloat()
        return if (t < 0.09f) {
            (t / 0.09f).coerceIn(0f, 1f)
        } else {
            val decay = (1f - (t - 0.09f) / 0.91f).coerceIn(0f, 1f)
            decay * decay
        }
    }

    /**
     * Produces the next smoothed [FaceRigPose] combining idle life, facial expression,
     * wake-up pulse, microphone listening response, and real-time audio lip-sync.
     */
    fun updatePose(
        prev: FaceRigPose,
        faceState: FaceVisualState,
        lipFrame: SpeechLipFrame,
        micAudioLevel: Float,
        timeSec: Float,
        dtSec: Float,
        wakePulse: Float,
        animated: Boolean
    ): FaceRigPose {
        val isActuallySpeaking = faceState == FaceVisualState.SPEAKING && lipFrame.active
        val speechEnergy = if (isActuallySpeaking) lipFrame.energy.coerceIn(0f, 1f) else 0f
        val mic = if (faceState == FaceVisualState.LISTENING) micAudioLevel.coerceIn(0f, 1f) else 0f

        if (!animated) {
            // Battery-saver / reduced-motion mode: keep exact lip-sync when speaking, stay calm otherwise.
            return FaceRigPose(
                blinkAmount = 0f,
                eyeGlow = if (faceState == FaceVisualState.LISTENING || wakePulse > 0.1f) 0.65f else 0.28f,
                jawOpen = if (isActuallySpeaking) lipFrame.jawOpen else 0f,
                lipWidth = if (isActuallySpeaking) lipFrame.lipWidth else 0f,
                lipRound = if (isActuallySpeaking) lipFrame.lipRound else 0f,
                lipClose = if (isActuallySpeaking) lipFrame.lipClose else 0.15f,
                teethVisible = if (isActuallySpeaking) lipFrame.teethVisible else 0f,
                speechEnergy = speechEnergy,
                wakePulse = wakePulse.coerceIn(0f, 1f),
                hudIntensity = 0.35f
            )
        }

        val dt = dtSec.coerceIn(0.001f, 0.08f)
        val blink = computeBlinkAmount(timeSec, faceState)

        // Subtle organic gaze targets per state (never jittery or crossed-eyed)
        val targetGazeX: Float
        val targetGazeY: Float
        val targetBrowL: Float
        val targetBrowR: Float
        val targetFurrow: Float
        val targetEyeGlow: Float
        val targetTilt: Float
        val targetShiftX: Float
        val targetShiftY: Float
        val targetHud: Float

        val breathWave = sin(timeSec * TAU * 0.24f) // ~4.1s natural breathing cycle
        val swayWave = sin(timeSec * TAU * 0.14f + 0.8f)

        when (faceState) {
            FaceVisualState.LISTENING -> {
                targetGazeX = sin(timeSec * 0.9f) * 0.08f
                targetGazeY = -0.04f + sin(timeSec * 1.1f) * 0.04f
                targetBrowL = 0.24f + mic * 0.18f
                targetBrowR = 0.24f + mic * 0.18f
                targetFurrow = 0f
                targetEyeGlow = 0.65f + mic * 0.30f
                targetTilt = 0.95f + swayWave * 0.35f
                targetShiftX = swayWave * 0.12f
                targetShiftY = -0.18f + breathWave * 0.18f - mic * 0.10f
                targetHud = 0.62f + mic * 0.30f
            }
            FaceVisualState.THINKING -> {
                targetGazeX = 0.42f * sin(timeSec * 0.55f + 0.4f)
                targetGazeY = -0.26f + 0.08f * sin(timeSec * 0.8f)
                targetBrowL = -0.08f
                targetBrowR = 0.22f
                targetFurrow = 0.38f
                targetEyeGlow = 0.52f + 0.18f * abs(sin(timeSec * 2.2f))
                targetTilt = -1.15f + swayWave * 0.45f
                targetShiftX = swayWave * 0.18f
                targetShiftY = breathWave * 0.18f
                targetHud = 0.58f + 0.15f * abs(sin(timeSec * 1.9f))
            }
            FaceVisualState.SPEAKING -> {
                val prosodyBounce = lipFrame.browAccent
                targetGazeX = sin(timeSec * 1.15f) * 0.14f
                targetGazeY = sin(timeSec * 0.72f) * 0.06f
                targetBrowL = 0.10f + prosodyBounce * 0.62f
                targetBrowR = 0.10f + prosodyBounce * 0.58f
                targetFurrow = 0f
                targetEyeGlow = 0.58f + speechEnergy * 0.36f
                // Subtle natural speaking cadence nod tied to real speech energy
                targetTilt = sin(timeSec * 1.35f) * 0.85f + (speechEnergy - 0.2f) * 0.45f
                targetShiftX = sin(timeSec * 0.85f) * 0.16f
                targetShiftY = breathWave * 0.20f + speechEnergy * 0.26f
                targetHud = 0.60f + speechEnergy * 0.34f
            }
            FaceVisualState.ERROR -> {
                targetGazeX = 0f
                targetGazeY = 0.10f
                targetBrowL = -0.18f
                targetBrowR = -0.18f
                targetFurrow = 0.28f
                targetEyeGlow = 0.22f + 0.10f * abs(sin(timeSec * 1.4f))
                targetTilt = -0.6f
                targetShiftX = 0f
                targetShiftY = 0.15f + breathWave * 0.12f
                targetHud = 0.30f
            }
            FaceVisualState.IDLE -> {
                // Gentle occasional micro-saccade drift
                targetGazeX = sin(timeSec * 0.42f) * 0.22f + sin(timeSec * 1.07f) * 0.06f
                targetGazeY = sin(timeSec * 0.31f + 0.5f) * 0.10f
                targetBrowL = 0.02f + breathWave * 0.03f
                targetBrowR = 0.02f + breathWave * 0.03f
                targetFurrow = 0f
                targetEyeGlow = 0.28f + 0.08f * (breathWave * 0.5f + 0.5f)
                targetTilt = swayWave * 0.65f
                targetShiftX = swayWave * 0.18f
                targetShiftY = breathWave * 0.32f
                targetHud = 0.34f + 0.08f * (breathWave * 0.5f + 0.5f)
            }
        }

        // Layer wake-up attentiveness on top of any state when "JARVIS" is heard.
        val wp = wakePulse.coerceIn(0f, 1f)
        val eyeGlowWithWake = (targetEyeGlow + wp * 0.55f).coerceIn(0f, 1f)
        val browLWithWake = (targetBrowL + wp * 0.22f).coerceIn(-1f, 1f)
        val browRWithWake = (targetBrowR + wp * 0.22f).coerceIn(-1f, 1f)
        val shiftYWithWake = (targetShiftY - wp * 0.35f).coerceIn(-1f, 1f)
        val hudWithWake = (targetHud + wp * 0.40f).coerceIn(0f, 1f)

        fun smooth(curr: Float, desired: Float, rate: Float): Float {
            val alpha = (1f - exp(-rate * dt)).coerceIn(0f, 1f)
            return curr + (desired - curr) * alpha
        }

        return FaceRigPose(
            blinkAmount = blink,
            gazeX = smooth(prev.gazeX, targetGazeX, 4.5f).coerceIn(-1f, 1f),
            gazeY = smooth(prev.gazeY, targetGazeY, 4.5f).coerceIn(-1f, 1f),
            eyeGlow = smooth(prev.eyeGlow, eyeGlowWithWake, 8f).coerceIn(0f, 1f),
            browLeftRaise = smooth(prev.browLeftRaise, browLWithWake, 7f).coerceIn(-1f, 1f),
            browRightRaise = smooth(prev.browRightRaise, browRWithWake, 7f).coerceIn(-1f, 1f),
            browFurrow = smooth(prev.browFurrow, targetFurrow, 5f).coerceIn(0f, 1f),
            // Pass real-time lip-sync directly (already spring-damped in SpeechVisemeEngine)
            // and hard-clamp to 0 when not speaking so mouth NEVER keeps moving after silence.
            jawOpen = if (isActuallySpeaking) lipFrame.jawOpen.coerceIn(0f, 1f) else smooth(prev.jawOpen, 0f, 22f),
            lipWidth = if (isActuallySpeaking) lipFrame.lipWidth.coerceIn(-1f, 1f) else smooth(prev.lipWidth, 0f, 18f),
            lipRound = if (isActuallySpeaking) lipFrame.lipRound.coerceIn(0f, 1f) else smooth(prev.lipRound, 0f, 18f),
            lipClose = if (isActuallySpeaking) lipFrame.lipClose.coerceIn(0f, 1f) else smooth(prev.lipClose, 0.12f, 14f),
            teethVisible = if (isActuallySpeaking) lipFrame.teethVisible.coerceIn(0f, 1f) else smooth(prev.teethVisible, 0f, 24f),
            speechEnergy = speechEnergy,
            headTiltDeg = smooth(prev.headTiltDeg, targetTilt, 3.2f).coerceIn(-2.5f, 2.5f),
            headShiftX = smooth(prev.headShiftX, targetShiftX, 2.8f).coerceIn(-1f, 1f),
            headShiftY = smooth(prev.headShiftY, shiftYWithWake, 3.5f).coerceIn(-1f, 1f),
            breathScale = 1f + 0.0085f * (breathWave * 0.5f + 0.5f) + speechEnergy * 0.004f + wp * 0.012f,
            wakePulse = wp,
            hudIntensity = smooth(prev.hudIntensity, hudWithWake, 6f).coerceIn(0f, 1f)
        )
    }
}
