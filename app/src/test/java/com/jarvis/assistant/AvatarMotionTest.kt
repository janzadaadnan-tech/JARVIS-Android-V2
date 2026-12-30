package com.jarvis.assistant

import com.jarvis.assistant.ui.components.AvatarMotion
import com.jarvis.assistant.ui.components.AvatarState
import com.jarvis.assistant.ui.components.JARVIS_FACE_ASSET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AvatarMotionTest {
    @Test
    fun stateFollowsAppFlags() {
        assertEquals(AvatarState.IDLE, AvatarMotion.state(false, false, false))
        assertEquals(AvatarState.LISTENING, AvatarMotion.state(true, false, false))
        assertEquals(AvatarState.THINKING, AvatarMotion.state(false, true, false))
        assertEquals(AvatarState.SPEAKING, AvatarMotion.state(true, true, true))
    }

    @Test
    fun eyesAreUsuallyOpenAndCloseOncePerPeriod() {
        assertEquals(1f, AvatarMotion.eyeOpenness(1f), 0.001f)
        val midBlink = AvatarMotion.BLINK_PERIOD - AvatarMotion.BLINK_DURATION / 2f
        assertEquals(0f, AvatarMotion.eyeOpenness(midBlink), 0.01f)
    }

    @Test
    fun mouthMovesOnlyWhileSpeaking() {
        assertEquals(0f, AvatarMotion.mouthOpen(1.3f, AvatarState.IDLE), 0f)
        val samples = (0..100).map { AvatarMotion.mouthOpen(it * 0.02f, AvatarState.SPEAKING) }
        assertTrue(samples.all { it in 0f..1f })
        assertTrue(samples.maxOrNull()!! - samples.minOrNull()!! > 0.5f)
        assertTrue(AvatarMotion.mouthOpen(0.5f, AvatarState.SPEAKING, 1f) >
            AvatarMotion.mouthOpen(0.5f, AvatarState.SPEAKING, 0f))
        assertEquals(0f, AvatarMotion.mouthOpen(0.5f, AvatarState.LISTENING, 1f), 0f)
    }

    @Test
    fun thinkingSpinsRingsFastest() {
        assertEquals(AvatarState.THINKING, AvatarState.entries.maxByOrNull { AvatarMotion.ringSpeed(it) })
    }

    @Test
    fun faceArtworkIsBundled() {
        assertTrue(File("src/main/assets/$JARVIS_FACE_ASSET").length() > 0L)
    }
}
