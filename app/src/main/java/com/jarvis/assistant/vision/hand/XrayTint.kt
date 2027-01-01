package com.jarvis.assistant.vision.hand

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max

/**
 * Turns a radiograph overlay (RGBA, transparent background, built by CI) into a cyan glow bitmap
 * ONCE, before it is ever drawn. Each pixel keeps its own alpha from the bone signal and is
 * re-colored to cyan. Fully transparent pixels stay fully transparent, so no rectangle can appear.
 * A radial fade removes any hard edge at the border of the image.
 */
object XrayTint {
    private const val GLOW_R = 120
    private const val GLOW_G = 240
    private const val GLOW_B = 255

    fun tint(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val halfW = (w / 2f).coerceAtLeast(1f)
        val halfH = (h / 2f).coerceAtLeast(1f)
        for (y in 0 until h) {
            val ny = abs((y - halfH) / halfH)
            for (x in 0 until w) {
                val index = y * w + x
                val sourceAlpha = pixels[index] ushr 24
                if (sourceAlpha == 0) {
                    pixels[index] = 0
                    continue
                }
                val nx = abs((x - halfW) / halfW)
                val fade = 1f - smoothStep(0.80f, 1.0f, max(nx, ny))
                val alpha = (sourceAlpha * fade).toInt().coerceIn(0, 255)
                pixels[index] = (alpha shl 24) or (GLOW_R shl 16) or (GLOW_G shl 8) or GLOW_B
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
