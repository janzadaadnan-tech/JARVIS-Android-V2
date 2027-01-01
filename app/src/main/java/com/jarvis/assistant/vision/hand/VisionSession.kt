package com.jarvis.assistant.vision.hand

import kotlin.math.pow

enum class VisionMode(val label: String) {
    BOXES("Boxes"),
    XRAY("X-ray"),
    SMOKE("Smoke"),
    AIR_GUITAR("Harp / Guitar")
}

/** Per-hand memory: pinch edges, smoothed flick speed, and the trail. */
private class GuitarHandState {
    var wasPinched = false
    var lastTip: HandPoint? = null
    var lastTimeMs = 0L
    var speed = 0f
    val trail = ArrayDeque<HandPoint>()
    var missingFrames = 0
}

/**
 * Everything the Vision tab keeps between frames: pinch boxes, trails, the last hands and HUD
 * numbers. Not Compose state; the screen only redraws the overlay when it is told a frame changed.
 */
class VisionSession(private val synth: GuitarSynth?) {
    val pinch = PinchBoxController()
    private val guitar = Array(2) { GuitarHandState() }

    var hands: List<HandSample> = emptyList()
        private set
    var mode = VisionMode.BOXES
    var pack = SoundPack.GUITAR
    var fps = 0
    var lastNote = ""

    val soundReady: Boolean get() = synth?.isReady == true

    fun trailOf(slot: Int): List<HandPoint> = guitar[slot].trail.toList()

    /** Feed one tracked frame. `timeMs` must be monotonic (SystemClock.uptimeMillis). */
    fun onFrame(detected: List<HandSample>, timeMs: Long) {
        hands = detected
        when (mode) {
            VisionMode.BOXES, VisionMode.XRAY -> {
                val closest = detected.minByOrNull { it.pinchGap() }
                val pinching = closest?.takeIf { it.pinchGap() < HandSample.PINCH_GAP }
                pinch.update(pinching?.pinchPoint())
            }
            VisionMode.SMOKE -> updateGuitar(detected, timeMs, playSound = false)
            VisionMode.AIR_GUITAR -> updateGuitar(detected, timeMs, playSound = true)
        }
    }

    fun clear() {
        pinch.clear()
        guitar.forEach { it.trail.clear() }
    }

    private fun updateGuitar(detected: List<HandSample>, timeMs: Long, playSound: Boolean) {
        for (slot in guitar.indices) {
            val state = guitar[slot]
            val hand = detected.getOrNull(slot)
            if (hand == null) {
                state.wasPinched = false
                state.lastTip = null
                state.missingFrames++
                if (state.trail.isNotEmpty()) state.trail.removeFirst()
                continue
            }
            state.missingFrames = 0
            val tip = hand.indexTip
            val dtSeconds = ((timeMs - state.lastTimeMs).coerceAtLeast(1L)) / 1000f
            val previous = state.lastTip
            val instantSpeed = if (previous != null) distance(previous, tip) / dtSeconds else 0f
            state.speed = state.speed * 0.6f + instantSpeed * 0.4f
            state.lastTip = tip
            state.lastTimeMs = timeMs

            val pinched = hand.pinchGap() < HandSample.PINCH_GAP
            if (pinched && !state.wasPinched && playSound) {
                val freq = pitchFor(tip.y)
                val amp = 0.35f + (state.speed / FULL_VOLUME_SPEED).coerceIn(0f, 1f) * 0.65f
                synth?.pluck(freq, amp, pack)
                lastNote = "%.0f Hz".format(freq)
            }
            state.wasPinched = pinched

            if (pinched || state.speed > FLICK_SPEED) {
                state.trail.addLast(tip)
                while (state.trail.size > MAX_TRAIL) state.trail.removeFirst()
            } else if (state.trail.isNotEmpty()) {
                state.trail.removeFirst()
            }
        }
    }

    /** Higher on screen means a higher note, on a two-octave pentatonic scale. */
    private fun pitchFor(y: Float): Double {
        val index = ((1f - y.coerceIn(0f, 0.999f)) * SCALE.size).toInt()
        return SCALE[index]
    }

    companion object {
        private const val FLICK_SPEED = 1.2f
        private const val FULL_VOLUME_SPEED = 3f
        private const val MAX_TRAIL = 40

        val SCALE: DoubleArray = buildList {
            for (octave in 0..1) {
                for (degree in intArrayOf(0, 2, 4, 7, 9)) {
                    add(220.0 * 2.0.pow((12 * octave + degree) / 12.0))
                }
            }
        }.toDoubleArray()
    }
}
