package com.jarvis.assistant.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import com.jarvis.assistant.domain.NavigationAction
import java.util.Locale

/** User-enabled UI operator. Screen content is inspected only after an explicit command. */
class JarvisControlService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.takeIf { it.isNotBlank() }?.let { activePackage = it }
    }
    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    private fun run(action: NavigationAction): Boolean = when (action) {
        NavigationAction.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
        NavigationAction.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
        NavigationAction.RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        NavigationAction.SCROLL_DOWN -> scroll(true)
        NavigationAction.SCROLL_UP -> scroll(false)
    }

    private fun scroll(down: Boolean): Boolean {
        val root = rootInActiveWindow
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (root != null && performScrollable(root, action)) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val path = Path().apply {
            moveTo(x, metrics.heightPixels * if (down) .75f else .30f)
            lineTo(x, metrics.heightPixels * if (down) .30f else .75f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 300L)).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun performScrollable(node: AccessibilityNodeInfo, action: Int): Boolean {
        if (node.isScrollable && node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (performScrollable(child, action)) return true
        }
        return false
    }

    private fun clickLabel(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return clickMatching(root, query.trim().lowercase(Locale.ROOT))
    }
    private fun clickMatching(node: AccessibilityNodeInfo, query: String): Boolean {
        val label = (node.text?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty()).lowercase(Locale.ROOT)
        if (query.isNotBlank() && label.contains(query)) {
            var target: AccessibilityNodeInfo? = node
            while (target != null) {
                if (target.isEnabled && target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                target = target.parent
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (clickMatching(child, query)) return true
        }
        return false
    }
    private fun enterText(value: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val edit = findEditable(root) ?: return false
        edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        edit.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        return edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isEnabled) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditable(child)?.let { return it }
        }
        return null
    }
    private fun visibleText(node: AccessibilityNodeInfo, output: MutableList<String>) {
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(output::add)
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(output::add)
        for (i in 0 until node.childCount) node.getChild(i)?.let { visibleText(it, output) }
    }

    companion object {
        @Volatile private var instance: JarvisControlService? = null
        @Volatile private var activePackage: String? = null
        val isEnabled: Boolean get() = instance != null
        val currentPackage: String? get() = activePackage
        fun perform(action: NavigationAction): Boolean = instance?.run(action) == true
        fun clickText(label: String): Boolean = instance?.clickLabel(label) == true
        fun typeText(text: String): Boolean = instance?.enterText(text) == true
        fun searchCurrentApp(query: String): Boolean = instance?.enterText(query) == true
        /** Explicitly invoked only by a user screen-reading command. */
        fun readVisibleScreen(): List<String> {
            val service = instance ?: return emptyList()
            val root = service.rootInActiveWindow ?: return emptyList()
            return mutableListOf<String>().also { service.visibleText(root, it) }.distinct().take(120)
        }
        fun openSettings(context: Context) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
