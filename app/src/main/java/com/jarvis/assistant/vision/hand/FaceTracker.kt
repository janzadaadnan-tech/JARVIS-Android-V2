package com.jarvis.assistant.vision.hand

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import java.util.concurrent.atomic.AtomicBoolean

/** Bundled by CI from the MediaPipe model storage. It is not committed to the repository. */
const val FACE_MODEL_ASSET = "face_landmarker.task"

/**
 * MediaPipe FaceLandmarker in LIVE_STREAM mode, one face. It is created lazily, the first time
 * X-ray mode asks for it, and closed when X-ray mode ends. A missing model is reported once
 * through [onError] and never throws into the rest of the app.
 */
class FaceTracker(
    private val context: Context,
    private val onFaces: (faces: List<List<HandPoint>>, timestampMs: Long) -> Unit,
    private val onError: (String) -> Unit
) {
    @Volatile private var landmarker: FaceLandmarker? = null
    @Volatile private var failed = false
    private val inFlight = AtomicBoolean(false)
    private var lastTimestamp = 0L

    val isActive: Boolean get() = landmarker != null

    /** True while a frame is still being processed. The camera buffer must not be reused until then. */
    fun isBusy(): Boolean = inFlight.get()

    /** Loads the model on first use. Returns false when the model is missing or broken. */
    fun ensureStarted(): Boolean {
        if (landmarker != null) return true
        if (failed) return false
        return try {
            val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(FACE_MODEL_ASSET).build())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumFaces(1)
                .setResultListener { result, _ ->
                    inFlight.set(false)
                    onFaces(toFaces(result), result.timestampMs())
                }
                .setErrorListener { error ->
                    inFlight.set(false)
                    onError("Face tracking error: ${error.message ?: "unknown"}")
                }
                .build()
            landmarker = FaceLandmarker.createFromOptions(context, options)
            true
        } catch (t: Throwable) {
            failed = true
            onError("Face model load nahi hua ($FACE_MODEL_ASSET): ${t.message ?: t.javaClass.simpleName}")
            false
        }
    }

    /** Sends one frame. Returns false when skipped (tracker busy or not started). */
    fun detect(bitmap: Bitmap, nowMs: Long): Boolean {
        val current = landmarker ?: return false
        if (!inFlight.compareAndSet(false, true)) return false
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
        inFlight.set(false)
        runCatching { current?.close() }
    }

    private fun toFaces(result: FaceLandmarkerResult): List<List<HandPoint>> =
        result.faceLandmarks().map { face -> face.map { HandPoint(it.x(), it.y()) } }
}
