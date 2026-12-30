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
import kotlinx.coroutines.delay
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
        val label = (node.text?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty() + " " + node.viewIdResourceName.orEmpty()).lowercase(Locale.ROOT)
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
    private fun longPressLabel(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return longPressMatching(root, query.trim().lowercase(Locale.ROOT))
    }

    private fun longPressMatching(node: AccessibilityNodeInfo, query: String): Boolean {
        val label = (node.text?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty()).lowercase(Locale.ROOT)
        if (query.isNotBlank() && label.contains(query) && node.isEnabled &&
            node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (longPressMatching(child, query)) return true
        }
        return false
    }

    private fun dragPercent(fromX: Int, fromY: Int, toX: Int, toY: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        if (listOf(fromX, fromY, toX, toY).any { it !in 0..100 }) return false
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels * fromX / 100f, metrics.heightPixels * fromY / 100f)
            lineTo(metrics.widthPixels * toX / 100f, metrics.heightPixels * toY / 100f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 650L)).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun enterText(value: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val edit = findEditable(root) ?: return false
        edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        edit.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        return edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
    /** Types into the active search field and submits it using the IME Search/Enter action. */
    private fun submitSearchText(value: String): Boolean {
        if (!enterText(value)) return false
        val root = rootInActiveWindow ?: return false
        val edit = findEditable(root)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && edit != null) {
            if (edit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) return true
        }
        return clickLabel("search") || clickLabel("go") || clickLabel("enter") || clickLabel("done")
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
        node.viewIdResourceName?.trim()?.takeIf { it.isNotEmpty() }?.let(output::add)
        for (i in 0 until node.childCount) node.getChild(i)?.let { visibleText(it, output) }
    }

    /** Visible text plus the foreground package, used to check whether an action changed the screen. */
    private fun snapshot(): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val texts = mutableListOf<String>().also { visibleText(root, it) }.distinct()
        return listOf("pkg:" + (activePackage.orEmpty())) + texts
    }

    private fun editableText(): String? {
        val root = rootInActiveWindow ?: return null
        return findEditable(root)?.text?.toString()
    }

    companion object {
        private const val NOT_ENABLED = "Accessibility is not enabled for JARVIS. Turn it on in Accessibility settings, then try again."

        @Volatile private var instance: JarvisControlService? = null
        @Volatile private var activePackage: String? = null
        val isEnabled: Boolean get() = instance != null
        val currentPackage: String? get() = activePackage
        fun perform(action: NavigationAction): Boolean = instance?.run(action) == true
        fun clickText(label: String): Boolean = instance?.clickLabel(label) == true
        fun typeText(text: String): Boolean = instance?.enterText(text) == true
        fun searchCurrentApp(query: String): Boolean = instance?.submitSearchText(query) == true

        /** Clicks a visible control, then checks whether the screen changed. */
        suspend fun verifiedClick(label: String): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            val before = service.snapshot()
            val performed = service.clickLabel(label)
            return verifyScreenChange(
                service, performed, before,
                verified = "Tapped \"$label\". The screen changed.",
                unverified = "Tapped \"$label\", but the screen did not visibly change, so I can't confirm it worked.",
                notPerformed = "I couldn't find an accessible tappable control named \"$label\" on the current screen."
            )
        }

        suspend fun verifiedLongPress(label: String): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            val before = service.snapshot()
            val performed = service.longPressLabel(label)
            return verifyScreenChange(service, performed, before,
                "Long-pressed \"$label\"; the screen changed.",
                "Long-pressed \"$label\", but no visible change confirmed the result.",
                "I couldn't find an accessible item named \"$label\" that supports long press.")
        }

        suspend fun verifiedDrag(fromX: Int, fromY: Int, toX: Int, toY: Int): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            val before = service.snapshot()
            val performed = service.dragPercent(fromX, fromY, toX, toY)
            return verifyScreenChange(service, performed, before,
                "Drag gesture sent; the screen changed.",
                "Drag gesture was sent, but the screen did not visibly change. Result is unverified.",
                "Android could not dispatch the drag gesture. Check Accessibility permission.")
        }

        /** Types into the focused or first editable field, then reads the field back to confirm. */
        suspend fun verifiedType(text: String): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            if (!service.enterText(text)) {
                return ActionOutcome.Failed("I couldn't find an accessible text field on the current screen.")
            }
            delay(ActionVerification.READBACK_DELAY_MS)
            return if (ActionVerification.typedMatches(text, service.editableText())) {
                ActionOutcome.Verified("Entered the text and read it back from the field.")
            } else {
                ActionOutcome.Unverified("I entered the text, but could not read it back from the field to confirm.")
            }
        }

        /** Navigation (back, home, recents) or scroll, each checked against the visible screen. */
        suspend fun verifiedNavigate(action: NavigationAction): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            val before = service.snapshot()
            val performed = service.run(action)
            val label = when (action) {
                NavigationAction.BACK -> "Went back"
                NavigationAction.HOME -> "Went to the home screen"
                NavigationAction.RECENTS -> "Opened recent apps"
                NavigationAction.SCROLL_DOWN -> "Scrolled down"
                NavigationAction.SCROLL_UP -> "Scrolled up"
            }
            return verifyScreenChange(
                service, performed, before,
                verified = "$label. The screen changed.",
                unverified = "$label was requested, but the screen did not visibly change, so I can't confirm it.",
                notPerformed = if (action == NavigationAction.SCROLL_DOWN || action == NavigationAction.SCROLL_UP) {
                    "I couldn't scroll here. No scrollable area or gesture was available."
                } else {
                    "Android did not accept the $label request."
                }
            )
        }

        private suspend fun verifyScreenChange(
            service: JarvisControlService,
            performed: Boolean,
            before: List<String>,
            verified: String,
            unverified: String,
            notPerformed: String
        ): ActionOutcome {
            if (!performed) return ActionOutcome.Failed(notPerformed)
            val after = ActionVerification.awaitChange(before) { service.snapshot() }
            return ActionVerification.decide(true, before, after, verified, unverified, notPerformed)
        }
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
