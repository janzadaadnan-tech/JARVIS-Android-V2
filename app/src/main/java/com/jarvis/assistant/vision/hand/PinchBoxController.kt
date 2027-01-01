package com.jarvis.assistant.vision.hand

import kotlin.math.hypot

/** One point in the analysis frame, normalized to 0..1 on both axes. */
data class HandPoint(val x: Float, val y: Float)

/** One detected hand: MediaPipe's 21 landmarks in normalized, unmirrored frame coordinates. */
class HandSample(val points: List<HandPoint>) {
    val wrist: HandPoint get() = points[WRIST]
    val thumbTip: HandPoint get() = points[THUMB_TIP]
    val indexTip: HandPoint get() = points[INDEX_TIP]

    /** Thumb-to-index distance divided by hand size, so it stays about the same at any distance. */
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

enum class Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/** A pinch box in normalized frame coordinates. Corners may come in any order; use the edge properties. */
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

    /** The corner closest to p, if it is within radius. */
    fun cornerNear(p: HandPoint, radius: Float): Corner? {
        val candidates = listOf(
            Corner.TOP_LEFT to HandPoint(left, top),
            Corner.TOP_RIGHT to HandPoint(right, top),
            Corner.BOTTOM_LEFT to HandPoint(left, bottom),
            Corner.BOTTOM_RIGHT to HandPoint(right, bottom)
        )
        val best = candidates.minByOrNull { distance(it.second, p) } ?: return null
        return if (distance(best.second, p) <= radius) best.first else null
    }
}

/**
 * Pinch-to-box state machine, fed one pinch point per frame (or null when nobody is pinching).
 *  - A pinch on empty space draws a new box while it is held.
 *  - A pinch on a corner of a kept box resizes that box from that corner.
 *  - A pinch inside a kept box drags it.
 *  - Releasing keeps the box. Tiny accidental boxes are dropped.
 */
class PinchBoxController(private val maxBoxes: Int = 12, private val cornerRadius: Float = 0.045f) {
    private val boxes = mutableListOf<PinchBox>()
    private var nextId = 1
    private var drawingIndex: Int? = null
    private var dragIndex: Int? = null
    private var dragDx = 0f
    private var dragDy = 0f
    private var resizeIndex: Int? = null
    private var resizeCorner: Corner? = null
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
        resizeIndex = null
        resizeCorner = null
        wasPinched = false
    }

    private fun onPinchStart(p: HandPoint) {
        for (i in boxes.indices.reversed()) {
            val box = boxes[i]
            if (!box.kept) continue
            val corner = box.cornerNear(p, cornerRadius)
            if (corner != null) {
                resizeIndex = i
                resizeCorner = corner
                return
            }
        }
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
        resizeIndex?.let { i ->
            val box = boxes[i]
            val corner = resizeCorner ?: return@let
            val x = p.x.coerceIn(0f, 1f)
            val y = p.y.coerceIn(0f, 1f)
            val moveLeft = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT
            val moveTop = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
            var newLeft = if (moveLeft) x else box.left
            var newRight = if (moveLeft) box.right else x
            var newTop = if (moveTop) y else box.top
            var newBottom = if (moveTop) box.bottom else y
            if (newRight - newLeft < MIN_SIZE) {
                if (moveLeft) newLeft = newRight - MIN_SIZE else newRight = newLeft + MIN_SIZE
            }
            if (newBottom - newTop < MIN_SIZE) {
                if (moveTop) newTop = newBottom - MIN_SIZE else newBottom = newTop + MIN_SIZE
            }
            boxes[i] = box.copy(x1 = newLeft, y1 = newTop, x2 = newRight, y2 = newBottom)
        }
    }

    private fun onPinchEnd() {
        drawingIndex?.let { i ->
            val box = boxes[i]
            if (box.width < MIN_SIZE || box.height < MIN_SIZE) boxes.removeAt(i)
            else boxes[i] = box.copy(kept = true)
        }
        drawingIndex = null
        dragIndex = null
        resizeIndex = null
        resizeCorner = null
    }

    private companion object {
        const val MIN_SIZE = 0.015f
    }
}
