package com.jarvis.assistant.vision.hand

/**
 * Maps normalized analysis-frame coordinates (0..1) onto the on-screen preview. The preview is
 * FILL_CENTER (cropped to fill the view), and the front camera is shown mirrored, so the mapping
 * is: scale to fill, center, then flip horizontally when mirrored. Pure math, so it is unit-tested.
 */
class FrameMapper(
    private val viewWidth: Float,
    private val viewHeight: Float,
    frameWidth: Float,
    frameHeight: Float,
    private val mirrored: Boolean
) {
    private val scale = maxOf(viewWidth / frameWidth, viewHeight / frameHeight)
    private val displayWidth = frameWidth * scale
    private val displayHeight = frameHeight * scale
    private val offsetX = (viewWidth - displayWidth) / 2f
    private val offsetY = (viewHeight - displayHeight) / 2f

    /** Returns the on-screen (x, y) for a normalized frame point. */
    fun toView(x: Float, y: Float): Pair<Float, Float> = viewX(x) to viewY(y)

    /** Allocation-free mapping for the draw loop. */
    fun viewX(x: Float): Float {
        val raw = offsetX + x * displayWidth
        return if (mirrored) viewWidth - raw else raw
    }

    fun viewY(y: Float): Float = offsetY + y * displayHeight

    /** Length in view pixels of a horizontal distance given in normalized frame units. */
    fun widthPx(normalized: Float): Float = normalized * displayWidth

    /** Length in view pixels of a vertical distance given in normalized frame units. */
    fun heightPx(normalized: Float): Float = normalized * displayHeight
}
