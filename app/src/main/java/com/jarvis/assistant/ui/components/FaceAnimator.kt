package com.jarvis.assistant.ui.components

import com.jarvis.assistant.voice.MouthTarget
import kotlin.math.exp
import kotlin.random.Random

/**
 * Turns the assistant state, the microphone level and the lip-sync target into a [FacePose].
 * Pure Kotlin with an injectable random source and no clock of its own: the caller passes the
 * elapsed time, so tests are deterministic.
 *
 * What is genuinely animated: eyelid blinks, eye gaze shifts, mouth opening and shape from the
 * lip-sync target, and a small smile that changes with the state. Not animated: eyebrows, head
 * turns, cheeks. Whole-face breathing and float come from CinematicFaceMotion.
 */
class FaceAnimator(private val random: Random = Random.Default) {

    private var blinkElapsed = -1f
    private var nextBlinkIn = firstBlinkDelay()
    private var pendingDoubleBlink = false

    private var gazeX = 0f
    private var gazeY = 0f
    private var targetGazeX = 0f
    private var targetGazeY = 0f
    private var nextGazeIn = 1.2f

    private var jaw = 0f
    private var width = 0f
    private var lift = 0f

    var pose: FacePose = FacePose()
        private set

    /** Back to a neutral, still face (used for reduced-animation mode and after lifecycle stops). */
    fun reset() {
        blinkElapsed = -1f
        nextBlinkIn = firstBlinkDelay()
        pendingDoubleBlink = false
        gazeX = 0f
        gazeY = 0f
        targetGazeX = 0f
        targetGazeY = 0f
        nextGazeIn = 1.2f
        jaw = 0f
        width = 0f
        lift = 0f
        pose = FacePose(lift = LIFT_IDLE)
    }

    fun update(dtSec: Float, state: FaceVisualState, mouth: MouthTarget, micLevel: Float): FacePose {
        val dt = dtSec.coerceIn(0f, 0.25f)
        updateBlink(dt, state)
        updateGaze(dt, state)
        updateMouth(dt, state, mouth, micLevel)
        pose = FacePose(
            blink = blinkValue(),
            gazeX = gazeX,
            gazeY = gazeY,
            jaw = jaw,
            width = width,
            lift = lift
        )
        return pose
    }

    private fun firstBlinkDelay() = 1.5f

    private fun blinkInterval(state: FaceVisualState): Float {
        val base = 2.2f + random.nextFloat() * 3.3f
        return when (state) {
            FaceVisualState.LISTENING -> base * 1.6f // attentive: fewer blinks
            FaceVisualState.THINKING -> base * 0.8f
            else -> base
        }
    }

    private fun updateBlink(dt: Float, state: FaceVisualState) {
        if (blinkElapsed >= 0f) {
            blinkElapsed += dt
            if (blinkElapsed >= BLINK_CLOSE_S + BLINK_OPEN_S) {
                blinkElapsed = -1f
                nextBlinkIn = if (pendingDoubleBlink) 0.12f else blinkInterval(state)
                pendingDoubleBlink = false
            }
        } else {
            nextBlinkIn -= dt
            if (nextBlinkIn <= 0f) {
                blinkElapsed = 0f
                pendingDoubleBlink = random.nextFloat() < 0.15f
            }
        }
    }

    private fun blinkValue(): Float {
        if (blinkElapsed < 0f) return 0f
        val phase = if (blinkElapsed < BLINK_CLOSE_S) {
            blinkElapsed / BLINK_CLOSE_S
        } else {
            1f - (blinkElapsed - BLINK_CLOSE_S) / BLINK_OPEN_S
        }
        val c = phase.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c) * FaceRig.MAX_BLINK
    }

    private fun updateGaze(dt: Float, state: FaceVisualState) {
        nextGazeIn -= dt
        if (nextGazeIn <= 0f) {
            when (state) {
                FaceVisualState.THINKING -> {
                    targetGazeX = (random.nextFloat() * 2f - 1f) * 4f
                    targetGazeY = -random.nextFloat() * 2f
                    nextGazeIn = 0.6f + random.nextFloat() * 1.0f
                }
                FaceVisualState.LISTENING -> {
                    targetGazeX = (random.nextFloat() * 2f - 1f) * 0.6f
                    targetGazeY = (random.nextFloat() * 2f - 1f) * 0.4f
                    nextGazeIn = 1.5f + random.nextFloat() * 1.5f
                }
                FaceVisualState.SPEAKING -> {
                    targetGazeX = (random.nextFloat() * 2f - 1f) * 1.5f
                    targetGazeY = (random.nextFloat() * 2f - 1f) * 0.8f
                    nextGazeIn = 1.0f + random.nextFloat() * 1.5f
                }
                FaceVisualState.ERROR -> {
                    targetGazeX = 0f
                    targetGazeY = 0f
                    nextGazeIn = 2f
                }
                FaceVisualState.IDLE -> {
                    targetGazeX = (random.nextFloat() * 2f - 1f) * 3f
                    targetGazeY = (random.nextFloat() * 2f - 1f) * 1.5f
                    nextGazeIn = 1.2f + random.nextFloat() * 2.3f
                }
            }
        }
        val k = 1f - exp(-dt / 0.06f) // quick saccade
        gazeX += (targetGazeX - gazeX) * k
        gazeY += (targetGazeY - gazeY) * k
    }

    private fun updateMouth(dt: Float, state: FaceVisualState, mouth: MouthTarget, micLevel: Float) {
        // The jaw follows the lip-sync target only. When JARVIS is silent the target is CLOSED,
        // so the mouth closes by itself: there is no timer-driven fake talking here.
        val attack = 1f - exp(-dt / 0.035f)
        val release = 1f - exp(-dt / 0.07f)
        val kJaw = if (mouth.jaw > jaw) attack else release
        jaw += (mouth.jaw - jaw) * kJaw
        width += (mouth.width - width) * (1f - exp(-dt / 0.06f))
        if (jaw < 0.002f) jaw = 0f

        val targetLift = when (state) {
            FaceVisualState.LISTENING -> 0.5f + 0.3f * micLevel.coerceIn(0f, 1f)
            FaceVisualState.THINKING -> 0.05f
            FaceVisualState.SPEAKING -> 0.2f
            FaceVisualState.ERROR -> 0f
            FaceVisualState.IDLE -> LIFT_IDLE
        }
        lift += (targetLift - lift) * (1f - exp(-dt / 0.25f))
    }

    companion object {
        const val BLINK_CLOSE_S = 0.07f
        const val BLINK_OPEN_S = 0.11f
        const val LIFT_IDLE = 0.35f
    }
}
