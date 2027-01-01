package com.jarvis.assistant.vision

import android.graphics.Bitmap
import android.util.Base64
import com.jarvis.assistant.config.JarvisConfig
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Downscales and JPEG-compresses single camera or screen frames in memory so nothing is persisted
 * to disk and payloads stay safely under the Cloudflare Worker vision size limit.
 */
object VisionCaptureHelper {
    const val DEFAULT_MAX_DIMENSION = 1024
    const val DEFAULT_JPEG_QUALITY = 80

    fun encodeBitmapToJpegBase64(
        bitmap: Bitmap,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        jpegQuality: Int = DEFAULT_JPEG_QUALITY
    ): String? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        val scaled = scaleDownIfNeeded(bitmap, maxDimension)
        return try {
            val out = ByteArrayOutputStream()
            val quality = jpegQuality.coerceIn(45, 92)
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            encoded.takeIf { it.isNotBlank() && it.length <= JarvisConfig.MAX_VISION_BASE64_CHARS }
        } catch (_: Exception) {
            null
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDimension || maxDimension <= 0) return bitmap
        val ratio = maxDimension.toFloat() / largest.toFloat()
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
