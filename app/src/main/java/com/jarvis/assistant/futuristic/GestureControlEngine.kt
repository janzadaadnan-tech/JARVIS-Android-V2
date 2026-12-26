package com.jarvis.assistant.futuristic

import android.content.Context
import kotlin.math.abs

enum class DetectedGesture(val label: String) {
    SWIPE_LEFT("Swipe Left"),
    SWIPE_RIGHT("Swipe Right"),
    SWIPE_UP("Swipe Up"),
    SWIPE_DOWN("Swipe Down"),
    HOLD("Palm / Hold")
}

/**
 * Optical-flow centroid motion analyzer for Camera2 Y-plane luminance frames.
 * Honestly scoped: uses frame-differencing centroid displacement (not 21-landmark MediaPipe hand skeleton).
 */
class GestureControlEngine(
    private val cooldownMs: Long = 900L
) {
    private var prevGrid: FloatArray? = null
    private var prevCentroidX: Float = 0.5f
    private var prevCentroidY: Float = 0.5f
    private var lastTriggerMs: Long = 0L
    private var steadyFrames: Int = 0

    fun reset() {
        prevGrid = null
        steadyFrames = 0
        lastTriggerMs = 0L
    }

    /**
     * Analyzes a grayscale luma buffer and returns a DetectedGesture when motion exceeds sensitivity threshold.
     */
    fun analyzeFrame(
        luma: ByteArray,
        width: Int,
        height: Int,
        sensitivity: Float,
        mirrorX: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): DetectedGesture? {
        if (width < 8 || height < 8 || luma.size < width * height) return null
        val cols = 16
        val rows = 12
        val grid = FloatArray(cols * rows)
        val cellW = width / cols
        val cellH = height / rows

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                var sum = 0
                var count = 0
                val yStart = r * cellH
                val xStart = c * cellW
                for (y in yStart until (yStart + cellH).coerceAtMost(height) step 2) {
                    val rowOff = y * width
                    for (x in xStart until (xStart + cellW).coerceAtMost(width) step 2) {
                        sum += (luma[rowOff + x].toInt() and 0xFF)
                        count++
                    }
                }
                grid[r * cols + c] = if (count > 0) sum.toFloat() / count else 0f
            }
        }

        val previous = prevGrid
        prevGrid = grid
        if (previous == null) return null

        val diffThreshold = 34f - (sensitivity.coerceIn(0f, 1f) * 20f)
        var motionSum = 0f
        var wx = 0f
        var wy = 0f
        var activeCells = 0

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val d = abs(grid[r * cols + c] - previous[r * cols + c])
                if (d >= diffThreshold) {
                    val nx = if (mirrorX) 1f - ((c + 0.5f) / cols) else (c + 0.5f) / cols
                    val ny = (r + 0.5f) / rows
                    wx += nx * d
                    wy += ny * d
                    motionSum += d
                    activeCells++
                }
            }
        }

        if (activeCells < 6 || motionSum <= 0f) {
            steadyFrames = 0
            return null
        }

        val cx = wx / motionSum
        val cy = wy / motionSum
        val dx = cx - prevCentroidX
        val dy = cy - prevCentroidY
        prevCentroidX = cx
        prevCentroidY = cy

        if (nowMs - lastTriggerMs < cooldownMs) return null

        val minDisplacement = 0.22f - (sensitivity.coerceIn(0f, 1f) * 0.10f)
        val detected = when {
            abs(dx) > minDisplacement && abs(dx) > abs(dy) * 1.25f -> {
                steadyFrames = 0
                if (dx < 0f) DetectedGesture.SWIPE_LEFT else DetectedGesture.SWIPE_RIGHT
            }
            abs(dy) > minDisplacement && abs(dy) > abs(dx) * 1.25f -> {
                steadyFrames = 0
                if (dy < 0f) DetectedGesture.SWIPE_UP else DetectedGesture.SWIPE_DOWN
            }
            activeCells >= 18 && abs(dx) < 0.08f && abs(dy) < 0.08f -> {
                steadyFrames++
                if (steadyFrames >= 4) {
                    steadyFrames = 0
                    DetectedGesture.HOLD
                } else null
            }
            else -> {
                steadyFrames = 0
                null
            }
        }

        if (detected != null) {
            lastTriggerMs = nowMs
        }
        return detected
    }

    companion object {
        private const val PREFS = "jarvis_gesture_prefs"

        fun loadConfig(context: Context): GestureConfig {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return GestureConfig(
                enabled = p.getBoolean("enabled", false),
                useFrontCamera = p.getBoolean("front", true),
                sensitivity = p.getFloat("sensitivity", 0.6f).coerceIn(0.1f, 1f),
                requireConfirmForSensitive = p.getBoolean("confirm", false),
                swipeLeftAction = parseAction(p.getString("left", null), GestureActionType.NEXT_MODULE),
                swipeRightAction = parseAction(p.getString("right", null), GestureActionType.PREV_MODULE),
                swipeUpAction = parseAction(p.getString("up", null), GestureActionType.VOLUME_UP),
                swipeDownAction = parseAction(p.getString("down", null), GestureActionType.VOLUME_DOWN),
                holdAction = parseAction(p.getString("hold", null), GestureActionType.MEDIA_PLAY_PAUSE)
            )
        }

        fun saveConfig(context: Context, config: GestureConfig) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("enabled", config.enabled)
                .putBoolean("front", config.useFrontCamera)
                .putFloat("sensitivity", config.sensitivity)
                .putBoolean("confirm", config.requireConfirmForSensitive)
                .putString("left", config.swipeLeftAction.name)
                .putString("right", config.swipeRightAction.name)
                .putString("up", config.swipeUpAction.name)
                .putString("down", config.swipeDownAction.name)
                .putString("hold", config.holdAction.name)
                .apply()
        }

        private fun parseAction(raw: String?, fallback: GestureActionType): GestureActionType =
            GestureActionType.entries.firstOrNull { it.name == raw } ?: fallback
    }
}
