package com.jarvis.assistant.vision.hand

import kotlin.math.hypot

/** One point in the mirrored camera frame, normalized to 0..1 on both axes. */
data class HandPoint(val x: Float, val y: Float)

/** One detected hand: MediaPipe's 21 landmarks in normalized, mirrored-frame coordinates. */
class HandSample(val points: List<HandPoint>) {
    val wrist: HandPoint get() = points[WRIST]
    val thumbTip: HandPoint get() = points[THUMB_TIP]
    val indexTip: HandPoint get() = points[INDEX_TIP]

    /**
     * Thumb-to-index distance divided by hand size (wrist to middle knuckle), so the value
     * stays about the same whether the hand is near the camera or far from it.
     */
    fun pinchGap(): Float {
        val handSize = distance(wrist, points[MIDDLE_MCP]).coerceAtLeast(1e-4f)
        return distance(thumbTip, indexTip) / handSize
    }

    /** Midpoint of thumb and index tip: where the pinch happens. */
    fun pinchPoint(): HandPoint = HandPoint((thumbTip.x + indexTip.x) / 2f, (thumbTip.y + indexTip.y) / 2f)

    companion object {
        const val WRIST = 0
        const val THUMB_TIP = 4
        const val INDEX_TIP = 8
        const val MIDDLE_MCP = 9

        /** Below this normalized gap the thumb and index count as touching. */
        const val PINCH_GAP = 0.35f
    }
}

fun distance(a: HandPoint, b: HandPoint): Float = hypot(a.x - b.x, a.y - b.y)

/** A pinch box in normalized coordinates. Corners may come in any order; use the edge properties. */
data class PinchBox(
    val id: Int,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val kept: Boolean
) {
    val left: Float get() = minOf(x1, x2)
    val right: Float get() = maxOf(x1, x2)
    val top: Float get() = minOf(y1, y2)
    val bottom: Float get() = maxOf(y1, y2)
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun contains(p: HandPoint, margin: Float = 0.02f): Boolean =
        p.x in (left - margin)..(right + margin) && p.y in (top - margin)..(bottom + margin)
}

/**
 * Pinch-to-box state machine, fed one pinch point per frame (or null when nobody is pinching).
 *  - A pinch that starts on empty space draws a new box while the pinch is held.
 *  - A pinch that starts inside a kept box drags that box.
 *  - Releasing keeps the box. Tiny accidental boxes are dropped.
 */
class PinchBoxController(private val maxBoxes: Int = 12) {
    private val boxes = mutableListOf<PinchBox>()
    private var nextId = 1
    private var drawingIndex: Int? = null
    private var dragIndex: Int? = null
    private var dragDx = 0f
    private var dragDy = 0f
    private var wasPinched = false

    fun boxes(): List<PinchBox> = boxes.toList()

    fun update(pinch: HandPoint?) {
        when {
            pinch != null && !wasPinched -> onPinchStart(pinch)
            pinch != null -> onPinchHold(pinch)
            wasPinched -> onPinchEnd()
        }
        wasPinched = pinch != null
    }

    fun clear() {
        boxes.clear()
        drawingIndex = null
        dragIndex = null
        wasPinched = false
    }

    private fun onPinchStart(p: HandPoint) {
        val hit = boxes.indexOfLast { it.kept && it.contains(p) }
        if (hit >= 0) {
            val box = boxes[hit]
            dragIndex = hit
            dragDx = p.x - box.left
            dragDy = p.y - box.top
            return
        }
        if (boxes.size >= maxBoxes) boxes.removeAt(0)
        boxes.add(PinchBox(nextId++, p.x, p.y, p.x, p.y, kept = false))
        drawingIndex = boxes.lastIndex
    }

    private fun onPinchHold(p: HandPoint) {
        drawingIndex?.let { i ->
            val box = boxes[i]
            boxes[i] = box.copy(x2 = p.x.coerceIn(0f, 1f), y2 = p.y.coerceIn(0f, 1f))
        }
        dragIndex?.let { i ->
            val box = boxes[i]
            val w = box.width
            val h = box.height
            val newLeft = (p.x - dragDx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
            val newTop = (p.y - dragDy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
            boxes[i] = box.copy(x1 = newLeft, y1 = newTop, x2 = newLeft + w, y2 = newTop + h)
        }
    }

    private fun onPinchEnd() {
        drawingIndex?.let { i ->
            val box = boxes[i]
            if (box.width < 0.015f || box.height < 0.015f) boxes.removeAt(i)
            else boxes[i] = box.copy(kept = true)
        }
        drawingIndex = null
        dragIndex = null
    }
}
