package com.jarvis.assistant.control

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * A small visible cursor drawn by the Accessibility service, so the user can see where JARVIS
 * is tapping or swiping. Uses TYPE_ACCESSIBILITY_OVERLAY, so no extra permission is needed.
 * Touch-through: it never takes input from the user. Main thread only.
 */
class GhostCursor(private val service: AccessibilityService) {
    private val handler = Handler(Looper.getMainLooper())
    private val windowManager = service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager
    private val density = service.resources.displayMetrics.density
    private val sizePx = (44 * density).toInt()
    private var attached = false
    private val hide = Runnable { detach() }

    private val view: View = View(service).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x5500E5FF)
            setStroke((2 * density).toInt(), 0xFF00E5FF.toInt())
        }
    }

    private val params = WindowManager.LayoutParams(
        sizePx,
        sizePx,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    /** Moves the cursor to (x, y) in screen pixels and shows it for a moment. */
    fun showAt(x: Float, y: Float) {
        handler.removeCallbacks(hide)
        params.x = (x - sizePx / 2f).toInt()
        params.y = (y - sizePx / 2f).toInt()
        try {
            if (!attached) {
                windowManager.addView(view, params)
                attached = true
            } else {
                windowManager.updateViewLayout(view, params)
            }
            handler.postDelayed(hide, DISPLAY_MS)
        } catch (_: Throwable) {
            attached = false
        }
    }

    fun release() {
        handler.removeCallbacks(hide)
        detach()
    }

    private fun detach() {
        if (!attached) return
        runCatching { windowManager.removeViewImmediate(view) }
        attached = false
    }

    private companion object {
        const val DISPLAY_MS = 900L
    }
}
