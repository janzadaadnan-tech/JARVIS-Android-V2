package com.jarvis.assistant.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.jarvis.assistant.domain.NavigationAction

/**
 * Presses Back / Home / Recents and swipes when the user asks by voice. It does not read the
 * screen or react to events. Works only after the user enables it under Accessibility.
 */
class JarvisControlService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    private fun run(action: NavigationAction): Boolean = when (action) {
        NavigationAction.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
        NavigationAction.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
        NavigationAction.RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        NavigationAction.SCROLL_DOWN -> swipe(fromY = 0.75f, toY = 0.30f)
        NavigationAction.SCROLL_UP -> swipe(fromY = 0.30f, toY = 0.75f)
    }

    private fun swipe(fromY: Float, toY: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val path = Path().apply {
            moveTo(x, metrics.heightPixels * fromY)
            lineTo(x, metrics.heightPixels * toY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        @Volatile
        private var instance: JarvisControlService? = null

        val isEnabled: Boolean get() = instance != null

        /** False when the service is off or Android refused the action. */
        fun perform(action: NavigationAction): Boolean = instance?.run(action) == true

        fun openSettings(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
