package com.jarvis.assistant.security.surveillance

import kotlin.math.abs

/**
 * Result of comparing one camera frame with the previous one.
 * [baselineReady] is false for the first frame (or after a size change): nothing can be compared yet.
 */
data class MotionResult(
    val motionDetected: Boolean,
    val changedRatio: Double,
    val baselineReady: Boolean
)

/**
 * Real on-device motion detector: compares luma (Y) planes of consecutive camera frames.
 * It never produces motion on its own; callers must feed frames captured from a real camera.
 */
class MotionDetector(
    private val pixelDelta: Int = DEFAULT_PIXEL_DELTA,
    private val changedRatioThreshold: Double = DEFAULT_CHANGED_RATIO_THRESHOLD
) {
    private var previous: ByteArray? = null
    private var previousWidth = 0
    private var previousHeight = 0

    init {
        require(pixelDelta in 1..255) { "pixelDelta must be between 1 and 255" }
        require(changedRatioThreshold in 0.0..1.0) { "changedRatioThreshold must be between 0 and 1" }
    }

    fun reset() {
        previous = null
        previousWidth = 0
        previousHeight = 0
    }

    /**
     * @param luma luma plane bytes, row-major, at least width*height long
     */
    fun process(luma: ByteArray, width: Int, height: Int): MotionResult {
        require(width > 0 && height > 0) { "frame size must be positive" }
        val pixels = width * height
        require(luma.size >= pixels) { "luma buffer is smaller than ${width}x${height}" }

        val prev = previous
        val sameSize = prev != null && previousWidth == width && previousHeight == height
        previous = luma.copyOf(pixels)
        previousWidth = width
        previousHeight = height

        if (prev == null || !sameSize) {
            return MotionResult(motionDetected = false, changedRatio = 0.0, baselineReady = false)
        }

        var changed = 0
        for (i in 0 until pixels) {
            val now = luma[i].toInt() and 0xFF
            val before = prev[i].toInt() and 0xFF
            if (abs(now - before) >= pixelDelta) changed++
        }
        val ratio = changed.toDouble() / pixels
        return MotionResult(
            motionDetected = ratio >= changedRatioThreshold,
            changedRatio = ratio,
            baselineReady = true
        )
    }

    companion object {
        const val DEFAULT_PIXEL_DELTA = 25
        const val DEFAULT_CHANGED_RATIO_THRESHOLD = 0.02
    }
}
