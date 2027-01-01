package com.jarvis.assistant.vision.hand

import kotlin.math.pow

enum class VisionMode(val label: String) {
    BOXES("Boxes"),
    XRAY("X-ray"),
    SMOKE("Smoke"),
    AIR_GUITAR("Harp / Guitar"),\n    HOLOGRAM("Hologram")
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
 * Everything the Vision tab keeps between frames: pinch boxes, trails, the last hands, the last
 * face and HUD numbers. Not Compose state; the screen redraws the overlay when told a frame changed.
 */
class VisionSession(private val synth: GuitarSynth?) {
    val pinch = PinchBoxController()
    private val guitar = Array(2) { GuitarHandState() }

    // Pinch debounce: a box starts only after PINCH_ON_FRAMES frames of a real pinch, and ends
    // only after RELEASE_FRAMES frames without one. A single noisy frame never creates a box.
    private var pinchFrames = 0
    private var releaseFrames = 0
    private var held = false
    private var lastPinchPoint: HandPoint? = null

    var hands: List<HandSample> = emptyList()
        private set

    /** Face landmarks (X-ray mode only). Each face is a list of normalized points. */
    var faces: List<List<HandPoint>> = emptyList()
        private set

    var mode = VisionMode.BOXES
        private set
    var pack = SoundPack.GUITAR
    var fps = 0
    var lastNote = ""\n    var hologramYaw = 0f\n        private set\n    var hologramPitch = 0f\n        private set\n    var hologramScale = 1f\n        private set\n    var hologramGrabbed = false\n        private set\n    private var previousTwoHandGap = 0f\n    private var previousCenter: HandPoint? = null

    val soundReady: Boolean get() = synth?.isReady == true

    fun trailOf(slot: Int): List<HandPoint> = guitar[slot].trail.toList()

    /** Changes mode and drops everything the old mode drew, so no stale box or trail carries over. */
    fun switchMode(next: VisionMode) {
        if (next == mode) return
        clear()
        if (next != VisionMode.XRAY) faces = emptyList()
        mode = next
    }

    /** Hands currently pinched, as pinch points. Used for the harp strings. */
    fun activePinches(): List<HandPoint> =
        hands.filter { it.pinchGap() < HandSample.PINCH_GAP }.map { it.pinchPoint() }

    fun onFaces(detected: List<List<HandPoint>>) {
        faces = if (mode == VisionMode.XRAY) detected else emptyList()
    }

    /** Feed one tracked frame. `timeMs` must be monotonic (SystemClock.uptimeMillis). */
    fun onFrame(detected: List<HandSample>, timeMs: Long) {
        hands = detected
        when (mode) {
            VisionMode.BOXES, VisionMode.XRAY -> updatePinch(detected)
            VisionMode.SMOKE -> updateGuitar(detected, timeMs, playSound = false)
            VisionMode.AIR_GUITAR -> updateGuitar(detected, timeMs, playSound = true)\n            VisionMode.HOLOGRAM -> updateHologram(detected)
        }
    }

    private fun updateHologram(detected: List<HandSample>) {\n        val pinched = detected.filter { it.pinchGap() < HandSample.PINCH_GAP }\n        if (pinched.size >= 2) {\n            val a = pinched[0].pinchPoint(); val b = pinched[1].pinchPoint()\n            val center = HandPoint((a.x + b.x) / 2f, (a.y + b.y) / 2f)\n            val gap = distance(a, b).coerceAtLeast(0.01f)\n            if (!hologramGrabbed) { previousTwoHandGap = gap; previousCenter = center }\n            else {\n                hologramScale = (hologramScale * (gap / previousTwoHandGap.coerceAtLeast(0.01f))).coerceIn(0.55f, 2.2f)\n                previousCenter?.let { old -> hologramYaw += (center.x - old.x) * 360f; hologramPitch = (hologramPitch + (center.y - old.y) * 240f).coerceIn(-80f, 80f) }\n                previousTwoHandGap = gap; previousCenter = center\n            }\n            hologramGrabbed = true\n        } else if (pinched.size == 1) {\n            val p = pinched.first().pinchPoint()\n            previousCenter?.let { old -> hologramYaw += (p.x - old.x) * 240f; hologramPitch = (hologramPitch + (p.y - old.y) * 180f).coerceIn(-80f, 80f) }\n            previousCenter = p; hologramGrabbed = true\n        } else {\n            hologramGrabbed = false; previousCenter = null; previousTwoHandGap = 0f\n        }\n    }\n\n    fun clear() {
        pinch.clear()
        guitar.forEach {
            it.trail.clear()
            it.wasPinched = false
        }
        pinchFrames = 0
        releaseFrames = 0
        held = false
        lastPinchPoint = null
    }

    private fun updatePinch(detected: List<HandSample>) {
        val closest = detected.minByOrNull { it.pinchGap() }
        val pinching = closest?.takeIf { it.pinchGap() < HandSample.PINCH_GAP }
        if (pinching != null) {
            pinchFrames++
            releaseFrames = 0
        } else {
            releaseFrames++
            pinchFrames = 0
        }
        held = if (held) releaseFrames < RELEASE_FRAMES else pinchFrames >= PINCH_ON_FRAMES
        val point = pinching?.pinchPoint()
        if (point != null) lastPinchPoint = point
        if (!held) lastPinchPoint = null
        pinch.update(if (held) point ?: lastPinchPoint else null)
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

            // Smoke always leaves a puff at the fingertip while the hand is visible.
            // Harp/Guitar leaves a trail only while pinching or flicking fast.
            val leaveTrail = !playSound || pinched || state.speed > FLICK_SPEED
            if (leaveTrail) {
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
        private const val PINCH_ON_FRAMES = 3
        private const val RELEASE_FRAMES = 4

        val SCALE: DoubleArray = buildList {
            for (octave in 0..1) {
                for (degree in intArrayOf(0, 2, 4, 7, 9)) {
                    add(220.0 * 2.0.pow((12 * octave + degree) / 12.0))
                }
            }
        }.toDoubleArray()
    }
}
