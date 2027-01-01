package com.jarvis.assistant.vision.hand

import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.cos

enum class VisionMode(val label: String) {
    BOXES("Boxes"),
    XRAY("X-ray"),
    SMOKE("Smoke"),
    AIR_GUITAR("Harp / Guitar"),
    HOLOGRAM("Hologram"),
    GLOBE("Earth")
}

data class SmokeParticle(var x: Float, var y: Float, val velocityX: Float, val velocityY: Float, var ageMs: Float, val lifetimeMs: Float, val radius: Float)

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
    private val smoke = ArrayList<SmokeParticle>(240)
    private val smokeEmitAt = LongArray(2)
    private var smokeLastFrameMs = 0L
    fun smokeParticles(): List<SmokeParticle> = smoke.toList()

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
    var lastNote = ""
    var hologramYaw = 0f
        private set
    var hologramPitch = 0f
        private set
    var hologramScale = 1f
        private set
    var hologramGrabbed = false
        private set
    private var previousTwoHandGap = 0f
    private var previousCenter: HandPoint? = null

    var globeYaw = 0f
        private set
    var globePitch = 0f
        private set
    var globeZoom = 1f
        private set
    var globeGesture = "AUTO ROTATE"
        private set
    private var previousGlobePinch: HandPoint? = null
    private var previousGlobeGap = 0f
    private var globeYawVelocity = 0f
    private var globePitchVelocity = 0f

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
            VisionMode.SMOKE -> updateSmoke(detected, timeMs)
            VisionMode.AIR_GUITAR -> updateGuitar(detected, timeMs, playSound = true)
            VisionMode.HOLOGRAM -> updateHologram(detected)
            VisionMode.GLOBE -> updateGlobe(detected)
        }
    }

    private fun updateHologram(detected: List<HandSample>) {
        val pinched = detected.filter { it.pinchGap() < HandSample.PINCH_GAP }
        if (pinched.size >= 2) {
            val a = pinched[0].pinchPoint(); val b = pinched[1].pinchPoint()
            val center = HandPoint((a.x + b.x) / 2f, (a.y + b.y) / 2f)
            val gap = distance(a, b).coerceAtLeast(0.01f)
            if (!hologramGrabbed) { previousTwoHandGap = gap; previousCenter = center }
            else {
                hologramScale = (hologramScale * (gap / previousTwoHandGap.coerceAtLeast(0.01f))).coerceIn(0.55f, 2.2f)
                previousCenter?.let { old -> hologramYaw += (center.x - old.x) * 360f; hologramPitch = (hologramPitch + (center.y - old.y) * 240f).coerceIn(-80f, 80f) }
                previousTwoHandGap = gap; previousCenter = center
            }
            hologramGrabbed = true
        } else if (pinched.size == 1) {
            val p = pinched.first().pinchPoint()
            previousCenter?.let { old -> hologramYaw += (p.x - old.x) * 240f; hologramPitch = (hologramPitch + (p.y - old.y) * 180f).coerceIn(-80f, 80f) }
            previousCenter = p; hologramGrabbed = true
        } else {
            hologramGrabbed = false; previousCenter = null; previousTwoHandGap = 0f
        }
    }

    /** Earth controls: one pinch rotates, two pinches zoom, fist resets, open palm releases. */
    private fun updateGlobe(detected: List<HandSample>) {
        if (detected.any { isClosedFist(it) }) {
            globeYaw = 0f
            globePitch = 0f
            globeZoom = 1f
            globeYawVelocity = 0f
            globePitchVelocity = 0f
            globeGesture = "FIST / RESET"
            previousGlobePinch = null
            previousGlobeGap = 0f
            return
        }

        val pinched = detected.filter { it.pinchGap() < HandSample.PINCH_GAP }
        when {
            pinched.size >= 2 -> {
                val a = pinched[0].pinchPoint()
                val b = pinched[1].pinchPoint()
                val gap = distance(a, b).coerceAtLeast(0.025f)
                if (previousGlobeGap > 0f) {
                    val target = (globeZoom * gap / previousGlobeGap).coerceIn(0.65f, 2.6f)
                    globeZoom += (target - globeZoom) * 0.32f
                }
                previousGlobeGap = gap
                previousGlobePinch = HandPoint((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                globeGesture = "TWO-HAND PINCH / ZOOM"
            }
            pinched.size == 1 -> {
                val point = pinched.first().pinchPoint()
                previousGlobePinch?.let { old ->
                    val yawDelta = ((point.x - old.x) * 250f).coerceIn(-18f, 18f)
                    val pitchDelta = ((point.y - old.y) * 190f).coerceIn(-14f, 14f)
                    globeYawVelocity = globeYawVelocity * 0.52f + yawDelta * 0.48f
                    globePitchVelocity = globePitchVelocity * 0.52f + pitchDelta * 0.48f
                    globeYaw = (globeYaw + globeYawVelocity) % 360f
                    globePitch = (globePitch + globePitchVelocity).coerceIn(-82f, 82f)
                }
                previousGlobePinch = point
                previousGlobeGap = 0f
                globeGesture = "PINCH / GRAB & ROTATE"
            }
            else -> {
                previousGlobePinch = null
                previousGlobeGap = 0f
                if (detected.any { isOpenPalm(it) }) {
                    globeGesture = "OPEN PALM / RELEASE"
                } else {
                    globeGesture = if (detected.isEmpty()) "NO HAND / AUTO ROTATE" else "RELEASE / AUTO ROTATE"
                }
                globeYawVelocity *= 0.90f
                globePitchVelocity *= 0.88f
                globeYaw = (globeYaw + 0.10f + globeYawVelocity) % 360f
                globePitch = (globePitch + globePitchVelocity).coerceIn(-82f, 82f)
            }
        }
    }

    private fun isClosedFist(hand: HandSample): Boolean {
        val tips = intArrayOf(8, 12, 16, 20)
        return tips.all { distance(hand.points[it], hand.wrist) < 0.30f }
    }

    private fun isOpenPalm(hand: HandSample): Boolean {
        val tips = intArrayOf(8, 12, 16, 20)
        return tips.all { distance(hand.points[it], hand.wrist) > 0.38f }
    }

    fun clear() {
        pinch.clear()
        guitar.forEach {
            it.trail.clear()
            it.wasPinched = false
        }
        smoke.clear()
        smokeEmitAt.fill(0L)
        smokeLastFrameMs = 0L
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

    /** Five fingertip streams emit at 10 Hz per hand, then integrate velocity and lifetime. */
    private fun updateSmoke(detected: List<HandSample>, timeMs: Long) {
        val dt = if (smokeLastFrameMs == 0L) 0f else ((timeMs - smokeLastFrameMs).coerceIn(1L, 80L) / 1000f)
        smokeLastFrameMs = timeMs
        smoke.forEach { p -> p.x += p.velocityX * dt; p.y += p.velocityY * dt; p.ageMs += dt * 1000f }
        smoke.removeAll { it.ageMs >= it.lifetimeMs }
        for (slot in 0..1) {
            val hand = detected.getOrNull(slot) ?: continue
            if (timeMs - smokeEmitAt[slot] < 100L) continue
            intArrayOf(4, 8, 12, 16, 20).forEachIndexed { index, landmark ->
                val point = hand.points[landmark]
                val seed = (timeMs / 100L + slot * 7L + index * 3L).toFloat()
                smoke.add(SmokeParticle(point.x, point.y, sin(seed * 0.73f) * 0.055f, -0.10f - (cos(seed * 0.41f) + 1f) * 0.045f, 0f, 850f + (index % 3) * 180f, 0.018f + (index % 2) * 0.006f))
            }
            smokeEmitAt[slot] = timeMs
        }
        while (smoke.size > 240) smoke.removeAt(0)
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

            // Harp/Guitar leaves a trail only while pinching or flicking fast.
            val leaveTrail = pinched || state.speed > FLICK_SPEED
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
