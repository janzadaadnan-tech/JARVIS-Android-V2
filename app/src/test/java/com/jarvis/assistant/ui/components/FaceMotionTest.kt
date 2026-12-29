package com.jarvis.assistant.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceMotionTest {

    @Test fun mouthStaysClosedWhenNotSpeaking() {
        assertEquals(0f, FaceMotion.mouthOpen(1.5f, speaking = false, measuredLevel = 0.9f), 0f)
    }

    @Test fun simulatedMouthIsAlwaysInRange() {
        var t = 0f
        while (t < 20f) {
            val open = FaceMotion.simulatedMouthOpen(t)
            assertTrue("open=$open at t=$t", open in 0f..1f)
            t += 0.013f
        }
    }

    @Test fun simulatedMouthActuallyMoves() {
        val samples = (0 until 200).map { FaceMotion.simulatedMouthOpen(it * 0.02f) }
        assertTrue("mouth should move, min=${samples.min()} max=${samples.max()}", samples.max() - samples.min() > 0.3f)
    }

    @Test fun realLevelIsUsedWhenClearlyAboveSilence() {
        assertEquals(0.6f, FaceMotion.mouthOpen(3f, speaking = true, measuredLevel = 0.6f), 1e-6f)
    }

    @Test fun tinyMeasuredLevelFallsBackToSimulation() {
        val simulated = FaceMotion.simulatedMouthOpen(3f)
        assertEquals(simulated, FaceMotion.mouthOpen(3f, speaking = true, measuredLevel = 0.01f), 1e-6f)
    }
}
