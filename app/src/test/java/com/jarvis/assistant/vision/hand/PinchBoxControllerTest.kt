package com.jarvis.assistant.vision.hand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchBoxControllerTest {
    private fun p(x: Float, y: Float) = HandPoint(x, y)

    @Test
    fun pinchHeldAndReleasedKeepsBox() {
        val controller = PinchBoxController()
        controller.update(p(0.2f, 0.2f))
        controller.update(p(0.5f, 0.6f))
        controller.update(null)
        val boxes = controller.boxes()
        assertEquals(1, boxes.size)
        assertTrue(boxes[0].kept)
        assertEquals(0.3f, boxes[0].width, 1e-4f)
        assertEquals(0.4f, boxes[0].height, 1e-4f)
    }

    @Test
    fun accidentalTinyPinchIsDropped() {
        val controller = PinchBoxController()
        controller.update(p(0.2f, 0.2f))
        controller.update(null)
        assertEquals(0, controller.boxes().size)
    }

    @Test
    fun pinchStartingInsideKeptBoxDragsIt() {
        val controller = PinchBoxController()
        controller.update(p(0.2f, 0.2f))
        controller.update(p(0.4f, 0.4f))
        controller.update(null)
        controller.update(p(0.3f, 0.3f))
        controller.update(p(0.5f, 0.5f))
        controller.update(null)
        val box = controller.boxes().single()
        assertEquals(0.4f, box.left, 1e-4f)
        assertEquals(0.4f, box.top, 1e-4f)
        assertEquals(0.2f, box.width, 1e-4f)
    }

    @Test
    fun clearRemovesEveryBox() {
        val controller = PinchBoxController()
        controller.update(p(0.1f, 0.1f))
        controller.update(p(0.3f, 0.3f))
        controller.update(null)
        controller.clear()
        assertEquals(0, controller.boxes().size)
    }

    @Test
    fun pinchGapIsScaleInvariant() {
        fun hand(thumbIndexGap: Float, handSize: Float): HandSample {
            val points = MutableList(21) { HandPoint(0.5f, 0.5f) }
            points[HandSample.WRIST] = HandPoint(0.5f, 0.5f + handSize)
            points[HandSample.MIDDLE_MCP] = HandPoint(0.5f, 0.5f)
            points[HandSample.THUMB_TIP] = HandPoint(0.5f, 0.5f)
            points[HandSample.INDEX_TIP] = HandPoint(0.5f + thumbIndexGap, 0.5f)
            return HandSample(points)
        }
        val near = hand(0.02f, 0.4f).pinchGap()
        val far = hand(0.01f, 0.2f).pinchGap()
        assertEquals(near, far, 1e-4f)
        assertTrue(near < HandSample.PINCH_GAP)
    }

    @Test
    fun pinchOnCornerResizesKeptBox() {
        val controller = PinchBoxController()
        controller.update(HandPoint(0.2f, 0.2f))
        controller.update(HandPoint(0.4f, 0.4f))
        controller.update(null)
        controller.update(HandPoint(0.4f, 0.4f))
        controller.update(HandPoint(0.6f, 0.6f))
        controller.update(null)
        val box = controller.boxes().single()
        assertEquals(0.2f, box.left, 1e-4f)
        assertEquals(0.6f, box.right, 1e-4f)
        assertEquals(0.6f, box.bottom, 1e-4f)
    }
}
