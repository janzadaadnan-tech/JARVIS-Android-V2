package com.jarvis.assistant.vision

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.diagnostics.DiagnosticsLog

/**
 * Ephemeral Android 14+ foreground service (`mediaProjection`) that captures exactly ONE screen
 * frame after explicit user consent via the system MediaProjection dialog, passes it to
 * [ScreenCaptureBus], and immediately tears down projection and stops itself.
 */
object ScreenCaptureBus {
    @Volatile
    var onFrameCaptured: ((Bitmap) -> Unit)? = null

    @Volatile
    var onCaptureError: ((String) -> Unit)? = null

    fun deliverFrame(bitmap: Bitmap) {
        val listener = onFrameCaptured
        onFrameCaptured = null
        onCaptureError = null
        listener?.invoke(bitmap)
    }

    fun deliverError(message: String) {
        val listener = onCaptureError
        onFrameCaptured = null
        onCaptureError = null
        listener?.invoke(message)
    }
}

class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var captured = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    JarvisConfig.SCREEN_CAPTURE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(JarvisConfig.SCREEN_CAPTURE_NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            DiagnosticsLog.record("ScreenCapture", "startForeground failed: ${e.localizedMessage}")
            ScreenCaptureBus.deliverError("Screen capture could not start on this Android version.")
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || dataIntent == null) {
            ScreenCaptureBus.deliverError("Screen capture permission was cancelled.")
            cleanupAndStop()
            return START_NOT_STICKY
        }

        beginSingleFrameCapture(resultCode, dataIntent)
        return START_NOT_STICKY
    }

    private fun beginSingleFrameCapture(resultCode: Int, dataIntent: Intent) {
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, dataIntent)
            if (projection == null) {
                ScreenCaptureBus.deliverError("Android denied MediaProjection session.")
                cleanupAndStop()
                return
            }
            mediaProjection = projection
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!captured) {
                        ScreenCaptureBus.deliverError("Screen capture session stopped before a frame was read.")
                    }
                    cleanupAndStop()
                }
            }, handler)

            val (width, height, density) = readDisplayMetrics()
            val targetW = width.coerceAtLeast(1)
            val targetH = height.coerceAtLeast(1)

            val reader = ImageReader.newInstance(targetW, targetH, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ imgReader ->
                if (captured) return@setOnImageAvailableListener
                val image = try {
                    imgReader.acquireLatestImage()
                } catch (_: Exception) {
                    null
                } ?: return@setOnImageAvailableListener

                try {
                    captured = true
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * image.width
                    val paddedWidth = image.width + rowPadding / pixelStride
                    val rawBitmap = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
                    rawBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = if (paddedWidth != image.width) {
                        Bitmap.createBitmap(rawBitmap, 0, 0, image.width, image.height).also {
                            rawBitmap.recycle()
                        }
                    } else {
                        rawBitmap
                    }
                    ScreenCaptureBus.deliverFrame(cropped)
                } catch (e: Exception) {
                    DiagnosticsLog.record("ScreenCapture", "Frame decode failed: ${e.localizedMessage}")
                    ScreenCaptureBus.deliverError("Could not decode screen frame.")
                } finally {
                    image.close()
                    cleanupAndStop()
                }
            }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "JarvisSingleFrameCapture",
                targetW,
                targetH,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )

            // Safety timeout so service never lingers if the system produces no frame.
            handler.postDelayed({
                if (!captured) {
                    captured = true
                    DiagnosticsLog.record("ScreenCapture", "Timed out waiting for single frame")
                    ScreenCaptureBus.deliverError("Timed out waiting for a screen frame.")
                    cleanupAndStop()
                }
            }, 4_000L)
        } catch (e: Exception) {
            DiagnosticsLog.record("ScreenCapture", e.localizedMessage ?: "Projection error")
            ScreenCaptureBus.deliverError("Screen capture error: ${e.localizedMessage ?: "Unknown error"}")
            cleanupAndStop()
        }
    }

    private fun readDisplayMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            val density = resources.configuration.densityDpi.coerceAtLeast(160)
            Triple(bounds.width(), bounds.height(), density)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(JarvisConfig.CHANNEL_SCREEN_CAPTURE_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    JarvisConfig.CHANNEL_SCREEN_CAPTURE_ID,
                    "Screen Understanding",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shown briefly when you ask JARVIS to inspect a single screen frame."
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, JarvisConfig.CHANNEL_SCREEN_CAPTURE_ID)
            .setSmallIcon(R.drawable.ic_tile_jarvis)
            .setContentTitle("JARVIS Screen Understanding")
            .setContentText("Capturing a single frame for your request…")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun cleanupAndStop() {
        handler.removeCallbacksAndMessages(null)
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        } finally {
            virtualDisplay = null
        }
        try {
            imageReader?.close()
        } catch (_: Exception) {
        } finally {
            imageReader = null
        }
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        } finally {
            mediaProjection = null
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        fun createIntent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, ScreenCaptureService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
    }
}
