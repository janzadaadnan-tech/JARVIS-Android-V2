package com.jarvis.assistant.vision.hand

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.atomic.AtomicBoolean

/** Bundled by CI from the MediaPipe model storage. It is not committed to the repository. */
const val HAND_MODEL_ASSET = "hand_landmarker.task"

/**
 * MediaPipe HandLandmarker in LIVE_STREAM mode, up to two hands. Created only while the
 * Vision tab is open, and closed when it is left. If the model file is missing, the
 * error is reported and the rest of the app keeps working.
 */
class HandTracker(
    private val context: Context,
    private val onHands: (hands: List<HandSample>, timestampMs: Long) -> Unit,
    private val onError: (String) -> Unit
) {
    @Volatile private var landmarker: HandLandmarker? = null
    private val inFlight = AtomicBoolean(false)
    private var lastTimestamp = 0L

    val isReady: Boolean get() = landmarker != null

    /** True while a frame is still being processed. The camera buffer must not be reused until then. */
    fun isBusy(): Boolean = inFlight.get()

    fun start(): Boolean {
        if (landmarker != null) return true
        return try {
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(HAND_MODEL_ASSET).build())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result, _ ->
                    inFlight.set(false)
                    onHands(toSamples(result), result.timestampMs())
                }
                .setErrorListener { error ->
                    inFlight.set(false)
                    onError("Hand tracking error: ${error.message ?: "unknown"}")
                }
                .build()
            landmarker = HandLandmarker.createFromOptions(context, options)
            true
        } catch (t: Throwable) {
            onError("Hand model load nahi hua ($HAND_MODEL_ASSET): ${t.message ?: t.javaClass.simpleName}")
            false
        }
    }

    /** Sends one upright, mirrored frame. Returns false when skipped (tracker busy or not started). */
    fun detect(bitmap: Bitmap, nowMs: Long): Boolean {
        val current = landmarker ?: return false
        if (!inFlight.compareAndSet(false, true)) return false
        // MediaPipe needs strictly increasing timestamps in LIVE_STREAM mode.
        val timestamp = if (nowMs <= lastTimestamp) lastTimestamp + 1 else nowMs
        lastTimestamp = timestamp
        return try {
            current.detectAsync(BitmapImageBuilder(bitmap).build(), timestamp)
            true
        } catch (t: Throwable) {
            inFlight.set(false)
            false
        }
    }

    fun close() {
        val current = landmarker
        landmarker = null
        runCatching { current?.close() }
    }

    private fun toSamples(result: HandLandmarkerResult): List<HandSample> =
        result.landmarks().map { hand -> HandSample(hand.map { HandPoint(it.x(), it.y()) }) }
}
