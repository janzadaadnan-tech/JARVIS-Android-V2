package com.jarvis.assistant.vision.hand

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameMapperTest {
    // Portrait 480x640 frame shown in a 400x800 view with FILL_CENTER: scale 1.25, display 600x800, offset x -100.
    private val mirrored = FrameMapper(400f, 800f, 480f, 640f, mirrored = true)
    private val straight = FrameMapper(400f, 800f, 480f, 640f, mirrored = false)

    @Test
    fun centerStaysCenterWhenMirrored() {
        val (x, y) = mirrored.toView(0.5f, 0.5f)
        assertEquals(200f, x, 1e-3f)
        assertEquals(400f, y, 1e-3f)
    }

    @Test
    fun leftEdgeOfFrameIsRightSideWhenMirrored() {
        val (x, _) = mirrored.toView(0f, 0f)
        assertEquals(500f, x, 1e-3f)
    }

    @Test
    fun unmirroredLeftEdgeIsCroppedOffscreen() {
        val (x, y) = straight.toView(0f, 0f)
        assertEquals(-100f, x, 1e-3f)
        assertEquals(0f, y, 1e-3f)
    }

    @Test
    fun fillCenterScalesByTheLargerRatio() {
        assertEquals(600f, straight.widthPx(1f), 1e-3f)
        assertEquals(800f, straight.heightPx(1f), 1e-3f)
    }
}
