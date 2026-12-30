package com.jarvis.assistant.ui.components

import com.jarvis.assistant.voice.MouthTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class FaceAnimatorTest {
    private val dt = 1f / 30f

    private fun simulate(
        animator: FaceAnimator,
        seconds: Float,
        state: FaceVisualState,
        mouth: MouthTarget = MouthTarget.CLOSED,
        mic: Float = 0f,
        each: (FacePose) -> Unit = {}
    ): FacePose {
        var pose = animator.pose
        repeat((seconds / dt).toInt()) {
            pose = animator.update(dt, state, mouth, mic)
            each(pose)
        }
        return pose
    }

    private fun countBlinks(state: FaceVisualState, seconds: Float, seed: Int): Int {
        val a = FaceAnimator(Random(seed))
        var blinks = 0
        var wasOpen = true
        simulate(a, seconds, state) { p ->
            val open = p.blink == 0f
            if (wasOpen && !open) blinks++
            wasOpen = open
        }
        return blinks
    }

    @Test
    fun blinksHappenOnAScheduleStayInRangeAndReopen() {
        val a = FaceAnimator(Random(1))
        var maxBlink = 0f
        var blinks = 0
        var wasOpen = true
        var openFrames = 0
        var frames = 0
        simulate(a, 20f, FaceVisualState.IDLE) { p ->
            maxBlink = maxOf(maxBlink, p.blink)
            val open = p.blink == 0f
            if (wasOpen && !open) blinks++
            wasOpen = open
            if (open) openFrames++
            frames++
        }
        assertTrue("blinks=$blinks", blinks >= 3)
        assertTrue(maxBlink <= FaceRig.MAX_BLINK + 1e-4f)
        assertTrue("maxBlink=$maxBlink", maxBlink > 0.8f)
        assertTrue("eyes should be open most of the time", openFrames.toFloat() / frames > 0.8f)
    }

    @Test
    fun listeningBlinksLessOftenThanThinking() {
        assertTrue(countBlinks(FaceVisualState.LISTENING, 120f, 7) < countBlinks(FaceVisualState.THINKING, 120f, 7))
    }

    @Test
    fun mouthStaysClosedWhileSpeakingStateIsActiveButNoAudioPlays() {
        val a = FaceAnimator(Random(2))
        var maxJaw = 0f
        simulate(a, 5f, FaceVisualState.SPEAKING, MouthTarget.CLOSED) { maxJaw = maxOf(maxJaw, it.jaw) }
        assertEquals(0f, maxJaw, 0f)
    }

    @Test
    fun mouthOpensWithTheAudioTargetThenClosesWhenAudioStops() {
        val a = FaceAnimator(Random(3))
        val open = simulate(a, 0.3f, FaceVisualState.SPEAKING, MouthTarget(0.9f, 0f))
        assertTrue("jaw=${open.jaw}", open.jaw > 0.8f)
        val closed = simulate(a, 0.6f, FaceVisualState.SPEAKING, MouthTarget.CLOSED)
        assertTrue("jaw=${closed.jaw}", closed.jaw <= 0.01f)
    }

    @Test
    fun mouthOpensFasterThanItCloses() {
        val up = FaceAnimator(Random(4))
        val afterOneFrameUp = up.update(dt, FaceVisualState.SPEAKING, MouthTarget(1f, 0f), 0f).jaw
        val down = FaceAnimator(Random(4))
        simulate(down, 0.5f, FaceVisualState.SPEAKING, MouthTarget(1f, 0f))
        val before = down.pose.jaw
        val afterOneFrameDown = down.update(dt, FaceVisualState.SPEAKING, MouthTarget.CLOSED, 0f).jaw
        assertTrue(afterOneFrameUp > 0.35f) // attack covers more than a third in one frame
        assertTrue((before - afterOneFrameDown) < afterOneFrameUp)
    }

    @Test
    fun mouthWidthFollowsTheShapeRequest() {
        val a = FaceAnimator(Random(5))
        val p = simulate(a, 0.5f, FaceVisualState.SPEAKING, MouthTarget(0.5f, -0.8f))
        assertEquals(-0.8f, p.width, 0.05f)
    }

    @Test
    fun smileDependsOnTheState() {
        fun liftIn(state: FaceVisualState) = simulate(FaceAnimator(Random(6)), 3f, state).lift
        assertTrue(liftIn(FaceVisualState.LISTENING) > liftIn(FaceVisualState.IDLE))
        assertTrue(liftIn(FaceVisualState.IDLE) > liftIn(FaceVisualState.THINKING))
        assertTrue(liftIn(FaceVisualState.THINKING) > liftIn(FaceVisualState.ERROR))
    }

    @Test
    fun listeningSmileGrowsWithTheMicrophoneLevel() {
        val quiet = simulate(FaceAnimator(Random(8)), 3f, FaceVisualState.LISTENING, mic = 0f).lift
        val loud = simulate(FaceAnimator(Random(8)), 3f, FaceVisualState.LISTENING, mic = 1f).lift
        assertTrue(loud > quiet)
    }

    @Test
    fun gazeStaysWithinTheRigLimitsInEveryState() {
        for (state in FaceVisualState.values()) {
            val a = FaceAnimator(Random(9))
            simulate(a, 30f, state) { p ->
                assertTrue("x=${p.gazeX} in $state", abs(p.gazeX) <= 4.01f)
                assertTrue("y=${p.gazeY} in $state", abs(p.gazeY) <= 2.01f)
            }
        }
    }

    @Test
    fun thinkingMovesTheEyesMoreThanListening() {
        fun travel(state: FaceVisualState): Float {
            val a = FaceAnimator(Random(10))
            var last = 0f
            var sum = 0f
            simulate(a, 30f, state) { p ->
                sum += abs(p.gazeX - last)
                last = p.gazeX
            }
            return sum
        }
        assertTrue(travel(FaceVisualState.THINKING) > travel(FaceVisualState.LISTENING))
    }

    @Test
    fun resetReturnsToAStillNeutralFace() {
        val a = FaceAnimator(Random(11))
        simulate(a, 3f, FaceVisualState.SPEAKING, MouthTarget(1f, 0.5f))
        a.reset()
        assertEquals(FacePose(lift = FaceAnimator.LIFT_IDLE), a.pose)
        // after a reset the mouth is closed again without any audio target
        assertEquals(0f, simulate(a, 0.1f, FaceVisualState.IDLE).jaw, 0f)
    }

    @Test
    fun hugeFrameGapsDoNotProduceOutOfRangeValues() {
        val a = FaceAnimator(Random(12))
        val p = a.update(10f, FaceVisualState.SPEAKING, MouthTarget(1f, 1f), 5f)
        assertTrue(p.jaw in 0f..1f)
        assertTrue(p.blink in 0f..FaceRig.MAX_BLINK)
        assertTrue(p.lift in 0f..1f)
    }
}
