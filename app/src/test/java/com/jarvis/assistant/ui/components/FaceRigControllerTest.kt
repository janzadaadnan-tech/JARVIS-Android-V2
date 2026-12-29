package com.jarvis.assistant.ui.components

import com.jarvis.assistant.voice.LipSyncSource
import com.jarvis.assistant.voice.SpeechLipFrame
import com.jarvis.assistant.voice.Viseme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceRigControllerTest {

    @Test
    fun blinkAmountStaysBoundedAndReachesClosedStateWithinCycle() {
        var sawClosed = false
        var sawOpen = false
        var t = 0f
        while (t <= 10f) {
            val b = FaceRigController.computeBlinkAmount(t, FaceVisualState.IDLE)
            assertTrue("blink out of bounds: $b at t=$t", b in 0f..1f)
            if (b > 0.9f) sawClosed = true
            if (b < 0.05f) sawOpen = true
            t += 0.02f
        }
        assertTrue("expected eyes to blink closed at least once", sawClosed)
        assertTrue("expected eyes to remain open most of the time", sawOpen)
    }

    @Test
    fun wakePulsePeaksAndDecaysBackToZero() {
        val triggeredAt = 10_000L
        assertEquals(0f, FaceRigController.computeWakePulse(9_999L, triggeredAt), 0f)
        assertTrue(FaceRigController.computeWakePulse(triggeredAt + 140L, triggeredAt) > 0.85f)
        assertEquals(0f, FaceRigController.computeWakePulse(triggeredAt + FaceRigController.WAKE_PULSE_DURATION_MS + 10L, triggeredAt), 0f)
    }

    @Test
    fun idleStateKeepsMouthClosedEvenIfStaleLipFramePassed() {
        val staleLip = SpeechLipFrame(active = true, jawOpen = 0.8f, energy = 0.8f, viseme = Viseme.AA, source = LipSyncSource.AUDIO_ENVELOPE)
        var pose = FaceRigPose(jawOpen = 0.7f)
        repeat(25) {
            pose = FaceRigController.updatePose(
                prev = pose,
                faceState = FaceVisualState.IDLE,
                lipFrame = staleLip,
                micAudioLevel = 0.9f,
                timeSec = it * 0.02f,
                dtSec = 0.02f,
                wakePulse = 0f,
                animated = true
            )
        }
        assertEquals(0f, pose.jawOpen, 0.02f)
        assertEquals(0f, pose.speechEnergy, 0f)
    }

    @Test
    fun speakingStateDrivesJawAndEyesFromLiveLipFrame() {
        val activeLip = SpeechLipFrame(
            active = true,
            jawOpen = 0.72f,
            lipWidth = 0.15f,
            teethVisible = 0.4f,
            energy = 0.82f,
            browAccent = 0.3f,
            viseme = Viseme.AA,
            source = LipSyncSource.AUDIO_ENVELOPE
        )
        val pose = FaceRigController.updatePose(
            prev = FaceRigPose(),
            faceState = FaceVisualState.SPEAKING,
            lipFrame = activeLip,
            micAudioLevel = 0f,
            timeSec = 1.2f,
            dtSec = 0.016f,
            wakePulse = 0f,
            animated = true
        )
        assertEquals(0.72f, pose.jawOpen, 0.001f)
        assertEquals(0.82f, pose.speechEnergy, 0.001f)
        assertTrue(pose.browLeftRaise > 0f)
        assertTrue(pose.eyeGlow > 0.25f)
    }

    @Test
    fun reducedMotionModePreservesLipSyncWhileDisablingIdleBlink() {
        val activeLip = SpeechLipFrame(active = true, jawOpen = 0.65f, energy = 0.7f, viseme = Viseme.OO, source = LipSyncSource.TTS_RANGE)
        val pose = FaceRigController.updatePose(
            prev = FaceRigPose(),
            faceState = FaceVisualState.SPEAKING,
            lipFrame = activeLip,
            micAudioLevel = 0f,
            timeSec = 1.5f,
            dtSec = 0.016f,
            wakePulse = 0f,
            animated = false
        )
        assertEquals(0f, pose.blinkAmount, 0f)
        assertEquals(0.65f, pose.jawOpen, 0.001f)
    }

    @Test
    fun listeningAndThinkingProduceDistinctAttentiveAndContemplativeExpressions() {
        val listening = FaceRigController.updatePose(
            prev = FaceRigPose(),
            faceState = FaceVisualState.LISTENING,
            lipFrame = SpeechLipFrame.SILENT,
            micAudioLevel = 0.8f,
            timeSec = 1.0f,
            dtSec = 0.05f,
            wakePulse = 0f,
            animated = true
        )
        val thinking = FaceRigController.updatePose(
            prev = FaceRigPose(),
            faceState = FaceVisualState.THINKING,
            lipFrame = SpeechLipFrame.SILENT,
            micAudioLevel = 0f,
            timeSec = 1.0f,
            dtSec = 0.05f,
            wakePulse = 0f,
            animated = true
        )
        assertTrue(listening.eyeGlow > thinking.eyeGlow)
        assertTrue(thinking.browFurrow > listening.browFurrow)
        assertTrue(thinking.gazeY < listening.gazeY)
    }
}
