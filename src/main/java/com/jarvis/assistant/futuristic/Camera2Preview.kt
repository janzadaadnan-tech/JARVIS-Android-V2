package com.jarvis.assistant.futuristic

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Controller exposing frame snapshot capture from a live Camera2 TextureView.
 */
class Camera2PreviewController {
    internal var textureView: TextureView? = null

    fun captureBitmap(maxDim: Int = 720): Bitmap? {
        val tv = textureView ?: return null
        if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return null
        return runCatching {
            val raw = tv.bitmap ?: return null
            val scale = maxDim.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1)
            if (scale < 1f) {
                Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
            } else {
                raw
            }
        }.getOrNull()
    }
}

/**
 * Lightweight, zero-dependency Camera2 preview compatible with minSdk 23 and Android 14+.
 * Optionally streams downsampled Y-plane luminance frames for real-time motion/gesture analysis.
 */
@SuppressLint("MissingPermission")
@Composable
fun Camera2Preview(
    hasCameraPermission: Boolean,
    useFrontCamera: Boolean = false,
    controller: Camera2PreviewController? = null,
    onLumaFrame: ((ByteArray, Int, Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var cameraError by remember { mutableStateOf<String?>(null) }

    if (!hasCameraPermission) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .background(Color(0xFF06101E))
                .padding(16.dp)
        ) {
            Text(
                text = "Camera permission is required for live optical feed.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val holder = remember(useFrontCamera) { Camera2SessionHolder(context, useFrontCamera, onLumaFrame) { err -> cameraError = err } }

    DisposableEffect(holder) {
        onDispose { holder.close() }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    controller?.textureView = tv
                    holder.attach(tv)
                }
            },
            update = { tv ->
                controller?.textureView = tv
            },
            modifier = Modifier.fillMaxSize()
        )
        if (!cameraError.isNullOrBlank()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC06101E))
                    .padding(16.dp)
            ) {
                Text(
                    text = cameraError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private class Camera2SessionHolder(
    private val context: Context,
    private val useFront: Boolean,
    private val onLumaFrame: ((ByteArray, Int, Int) -> Unit)?,
    private val onError: (String?) -> Unit
) {
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var lastFrameMs: Long = 0L

    fun attach(tv: TextureView) {
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                openCamera(surface, width, height)
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                close()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        if (tv.isAvailable) {
            tv.surfaceTexture?.let { openCamera(it, tv.width, tv.height) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera(texture: SurfaceTexture, width: Int, height: Int) {
        close()
        runCatching {
            val t = HandlerThread("JarvisCamera2").also { it.start() }
            thread = t
            val h = Handler(t.looper)
            handler = h

            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: throw IllegalStateException("CameraManager unavailable")
            val desiredFacing = if (useFront) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
            } ?: cm.cameraIdList.firstOrNull()
                ?: throw IllegalStateException("No camera hardware found on this device.")

            texture.setDefaultBufferSize(width.coerceAtLeast(320), height.coerceAtLeast(240))
            val previewSurface = Surface(texture)

            val targets = mutableListOf(previewSurface)
            if (onLumaFrame != null) {
                val reader = ImageReader.newInstance(160, 120, ImageFormat.YUV_420_888, 2)
                reader.setOnImageAvailableListener({ r ->
                    val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val now = System.currentTimeMillis()
                        if (now - lastFrameMs >= 75L) {
                            lastFrameMs = now
                            val plane = img.planes.firstOrNull()
                            if (plane != null) {
                                val buf = plane.buffer
                                val bytes = ByteArray(buf.remaining())
                                buf.get(bytes)
                                onLumaFrame.invoke(bytes, img.width, img.height)
                            }
                        }
                    } finally {
                        img.close()
                    }
                }, h)
                imageReader = reader
                targets.add(reader.surface)
            }

            cm.openCamera(camId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    onError(null)
                    createSession(camera, targets, h)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                    onError("Camera disconnected.")
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    onError("Camera unavailable (code $error).")
                }
            }, h)
        }.onFailure { err ->
            onError(err.message ?: "Unable to open camera preview.")
        }
    }

    private fun createSession(camera: CameraDevice, targets: List<Surface>, h: Handler) {
        runCatching {
            val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                targets.forEach { addTarget(it) }
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
            @Suppress("DEPRECATION")
            camera.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    runCatching { session.setRepeatingRequest(req.build(), null, h) }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    onError("Camera preview session configuration failed.")
                }
            }, h)
        }.onFailure {
            onError("Failed to start camera capture session.")
        }
    }

    fun close() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
        thread?.quitSafely()
        thread = null
        handler = null
    }
}
