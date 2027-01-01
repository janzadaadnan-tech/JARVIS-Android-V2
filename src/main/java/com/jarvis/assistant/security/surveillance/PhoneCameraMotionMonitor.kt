package com.jarvis.assistant.security.surveillance

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.Image
import android.media.ImageReader
import android.graphics.ImageFormat
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class PhoneCameraState {
    data object Idle : PhoneCameraState()
    data object Starting : PhoneCameraState()
    data object Running : PhoneCameraState()
    data class Error(val reason: String) : PhoneCameraState()
}

/**
 * Real phone-camera motion monitor: back camera frames (YUV_420_888) go through [MotionDetector].
 * Events are recorded only for real detections or real camera state changes.
 */
class PhoneCameraMotionMonitor(
    private val context: Context,
    private val log: SecurityEventLog,
    private val minEventIntervalMs: Long = DEFAULT_MIN_EVENT_INTERVAL_MS,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _state = MutableStateFlow<PhoneCameraState>(PhoneCameraState.Idle)
    val state: StateFlow<PhoneCameraState> = _state.asStateFlow()

    private val detector = MotionDetector()
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var reader: ImageReader? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var lastEventAt = 0L

    @SuppressLint("MissingPermission")
    @Synchronized
    fun start() {
        if (device != null || workerThread != null) return
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            _state.value = PhoneCameraState.Error("Camera permission not granted")
            return
        }
        _state.value = PhoneCameraState.Starting
        val thread = HandlerThread("phone-camera-motion").also { it.start() }
        val handler = Handler(thread.looper)
        workerThread = thread
        workerHandler = handler
        try {
            val manager = context.getSystemService(CameraManager::class.java)
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: throw IllegalStateException("No back camera found")

            val imageReader = ImageReader.newInstance(WIDTH, HEIGHT, ImageFormat.YUV_420_888, 2)
            imageReader.setOnImageAvailableListener({ onFrame(it) }, handler)
            reader = imageReader

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    startSession(camera, imageReader.surface)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    device = null
                    fail("Camera disconnected", SecurityEventType.CAMERA_DISCONNECTED)
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    device = null
                    fail("Camera error code $error", SecurityEventType.CAMERA_ERROR)
                }
            }, handler)
        } catch (error: Exception) {
            fail(error.message ?: "Camera could not be opened", SecurityEventType.CAMERA_ERROR)
        }
    }

    @Synchronized
    fun stop() {
        runCatching { session?.close() }
        runCatching { device?.close() }
        runCatching { reader?.close() }
        workerThread?.quitSafely()
        session = null
        device = null
        reader = null
        workerThread = null
        workerHandler = null
        detector.reset()
        _state.value = PhoneCameraState.Idle
    }

    private fun startSession(camera: CameraDevice, surface: Surface) {
        val handler = workerHandler ?: return
        try {
            camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configured: CameraCaptureSession) {
                    try {
                        session = configured
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                            .apply { addTarget(surface) }
                            .build()
                        configured.setRepeatingRequest(request, null, handler)
                        _state.value = PhoneCameraState.Running
                        log.record(SecurityEvent(PHONE_CAMERA_ID, SecurityEventType.CAMERA_CONNECTED, clock(), "Phone camera started"))
                    } catch (error: Exception) {
                        fail(error.message ?: "Camera capture request failed", SecurityEventType.CAMERA_ERROR)
                    }
                }

                override fun onConfigureFailed(configured: CameraCaptureSession) {
                    fail("Camera session could not be configured", SecurityEventType.CAMERA_ERROR)
                }
            }, handler)
        } catch (error: Exception) {
            fail(error.message ?: "Camera session failed", SecurityEventType.CAMERA_ERROR)
        }
    }

    private fun onFrame(imageReader: ImageReader) {
        val image = imageReader.acquireLatestImage() ?: return
        image.use { frame ->
            val result = detector.process(extractLuma(frame), frame.width, frame.height)
            if (!result.motionDetected) return
            val now = clock()
            if (now - lastEventAt < minEventIntervalMs) return
            lastEventAt = now
            val percent = (result.changedRatio * 100).toInt()
            log.record(SecurityEvent(PHONE_CAMERA_ID, SecurityEventType.MOTION, now, "Motion: $percent% of frame changed"))
        }
    }

    private fun fail(reason: String, type: SecurityEventType) {
        _state.value = PhoneCameraState.Error(reason)
        log.record(SecurityEvent(PHONE_CAMERA_ID, type, clock(), reason))
        stop()
        _state.value = PhoneCameraState.Error(reason)
    }

    companion object {
        const val PHONE_CAMERA_ID = "phone"
        const val WIDTH = 640
        const val HEIGHT = 480
        const val DEFAULT_MIN_EVENT_INTERVAL_MS = 5_000L

        /** Copies the Y plane into a packed buffer, honouring row and pixel strides. */
        internal fun extractLuma(image: Image): ByteArray {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val width = image.width
            val height = image.height
            val out = ByteArray(width * height)
            for (row in 0 until height) {
                for (col in 0 until width) {
                    out[row * width + col] = buffer.get(row * rowStride + col * pixelStride)
                }
            }
            return out
        }
    }
}
