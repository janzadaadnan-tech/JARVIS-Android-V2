package com.jarvis.assistant.ui.components

import kotlin.math.max

/**
 * Pure geometry that moves the real pixels of the 1254x1254 portrait: eyelids close over the eyes
 * and the lower lip and chin drop. Nothing is painted on top of the eyes.
 */
object AvatarWarp {
    const val ART = 1254f
    const val MAX_JAW_DROP = 22f

    data class Patch(val left: Int, val top: Int, val width: Int, val height: Int, val columns: Int, val rows: Int)

    /** Eye corners in artwork pixels, left corner first. */
    data class Eye(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        val patch = Patch(x0.toInt() - 4, 376, (x1 - x0).toInt() + 8, 112, 32, 56)
    }

    val leftEye = Eye(433f, 432f, 557f, 446f)
    val rightEye = Eye(712f, 447f, 836f, 431f)
    val mouth = Patch(520, 660, 236, 240, 59, 120)

    private const val UPPER_LID = 28f
    private const val LOWER_LID = 11f
    private const val LIP_SEAM = 716f
    private const val LIP_BOTTOM = 775f
    private const val CHIN_END = 885f

    /** Where the source pixel (x, y) lands when the eye is closed by [closed] (0..1). */
    fun eyeY(eye: Eye, x: Float, y: Float, closed: Float): Float {
        val u = (x - eye.x0) / (eye.x1 - eye.x0)
        if (u <= 0f || u >= 1f) return y
        val base = eye.y0 + (eye.y1 - eye.y0) * u
        val curve = 1f - (2f * u - 1f) * (2f * u - 1f)
        val upper = base - UPPER_LID * curve
        val lower = base + LOWER_LID * curve
        val top = upper - 22f
        val bottom = lower + 20f
        if (y <= top || y >= bottom) return y
        val newUpper = upper + closed.coerceIn(0f, 1f) * (lower - upper)
        return when {
            y <= upper -> top + (y - top) / (upper - top) * (newUpper - top)
            y <= lower -> newUpper + (y - upper) / max(lower - upper, 0.001f) * (lower - newUpper)
            else -> y
        }
    }

    /** Where the source pixel (x, y) lands when the mouth is open by [open] (0..1). */
    fun mouthY(x: Float, y: Float, open: Float): Float {
        if (y <= LIP_SEAM) return y
        val side = (x - 637f) / 100f
        val across = max(0f, 1f - side * side)
        val ramp = ((y - LIP_SEAM) / 4f).coerceAtMost(1f)
        val fall = if (y <= LIP_BOTTOM) 1f else max(0f, (CHIN_END - y) / (CHIN_END - LIP_BOTTOM))
        return y + open.coerceIn(0f, 1f) * MAX_JAW_DROP * across * ramp * fall
    }

    /** Fills drawBitmapMesh vertices, in artwork coordinates. */
    fun mesh(patch: Patch, out: FloatArray, mapY: (Float, Float) -> Float) {
        var i = 0
        for (row in 0..patch.rows) {
            val y = patch.top + patch.height * row / patch.rows.toFloat()
            for (column in 0..patch.columns) {
                val x = patch.left + patch.width * column / patch.columns.toFloat()
                out[i++] = x
                out[i++] = mapY(x, y)
            }
        }
    }

    fun vertexCount(patch: Patch): Int = (patch.columns + 1) * (patch.rows + 1)
}
