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

    private fun allNodes(node: AccessibilityNodeInfo, output: MutableList<AccessibilityNodeInfo> = mutableListOf()): List<AccessibilityNodeInfo> {
        output.add(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { allNodes(it, output) }
        return output
    }

    private fun screenNodes(): List<AccessibilityNodeInfo> = rootInActiveWindow?.let { allNodes(it) }.orEmpty()

    private fun describe(node: AccessibilityNodeInfo): String {
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString().orEmpty() else ""
        return listOf(node.text?.toString().orEmpty(), node.contentDescription?.toString().orEmpty(), hint,
            node.viewIdResourceName.orEmpty()).joinToString(" ").lowercase(Locale.ROOT)
    }

    private fun isSearchNode(node: AccessibilityNodeInfo): Boolean {
        val label = describe(node)
        return listOf("search", "url_bar", "تلاش").any { label.contains(it) }
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var target: AccessibilityNodeInfo? = node
        while (target != null) {
            if (target.isEnabled && target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            target = target.parent
        }
        return false
    }

    private suspend fun <T : Any> poll(timeoutMs: Long, probe: () -> T?): T? {
        var waited = 0L
        while (true) {
            probe()?.let { return it }
            if (waited >= timeoutMs) return null
            delay(300L)
            waited += 300L
        }
    }

    /**
     * Opens the app's search box, types, and submits. Text only goes into a field that is a search
     * or address box, so a chat message box is never filled or sent by this.
     */
    private suspend fun search(query: String): ActionOutcome {
        fun searchField() = screenNodes().firstOrNull { it.isEditable && it.isEnabled && isSearchNode(it) }
        var opened = false
        if (searchField() == null) {
            opened = poll(4_000L) { screenNodes().firstOrNull { !it.isEditable && isSearchNode(it) && click(it) } } != null
        }
        val field = poll(3_000L) {
            searchField() ?: if (opened) screenNodes().firstOrNull { it.isEditable && it.isFocused } else null
        } ?: return ActionOutcome.Failed("I couldn't find a search box in this app.")
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return ActionOutcome.Failed("The search box did not accept the text.")
        }
        delay(700L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
            delay(1_500L)
            return ActionOutcome.Unverified("Searched for \"$query\".")
        }
        val suggestion = screenNodes().firstOrNull {
            !it.isEditable && it.text?.toString().equals(query, ignoreCase = true)
        }
        return if (suggestion != null && click(suggestion)) {
            delay(1_500L)
            ActionOutcome.Unverified("Searched for \"$query\".")
        } else {
            ActionOutcome.Failed("I typed \"$query\" but could not press search. Press the keyboard's search key.")
        }
    }

    /** Video results announce themselves as "... play video" or include a view count. */
    private fun resultNodes(): List<AccessibilityNodeInfo> = screenNodes().filter { node ->
        val label = node.contentDescription?.toString().orEmpty().lowercase(Locale.ROOT)
        ActionVerification.isVideoResult(label)
    }

    private fun tapAt(x: Float, y: Float, taps: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
        repeat(taps) { gesture.addStroke(GestureDescription.StrokeDescription(path, it * 120L, 40L)) }
        return dispatchGesture(gesture.build(), null, null)
    }

    private fun seekByDoubleTap(forward: Boolean): Boolean {
        val player = screenNodes().firstOrNull {
            val id = it.viewIdResourceName.orEmpty()
            id.endsWith("/watch_player") || id.endsWith("/player_view")
        } ?: return false
        val bounds = android.graphics.Rect().also { player.getBoundsInScreen(it) }
        if (bounds.isEmpty) return false
        return tapAt(bounds.left + bounds.width() * if (forward) 0.82f else 0.18f, bounds.exactCenterY(), 2)
    }

    companion object {
        fun foregroundPackage(): String? = instance?.rootInActiveWindow?.packageName?.toString()

        suspend fun searchInApp(query: String): ActionOutcome =
            instance?.search(query) ?: ActionOutcome.Failed(NOT_ENABLED)

        /** Taps the [position]th (1-based) video result that is on screen. */
        suspend fun tapResult(position: Int): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            val node = service.poll(6_000L) { service.resultNodes().getOrNull(position - 1) }
                ?: return ActionOutcome.Failed("I couldn't find video result number $position on this screen.")
            val title = node.contentDescription?.toString().orEmpty().take(60)
            return if (service.click(node)) {
                delay(1_500L)
                ActionOutcome.Unverified("Tapped: $title")
            } else {
                ActionOutcome.Failed("That result could not be tapped.")
            }
        }

        fun doubleTapSeek(seconds: Int, forward: Boolean): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            if (seconds != 10 || !service.seekByDoubleTap(forward)) {
                return ActionOutcome.Failed("I couldn't seek $seconds seconds here. Allow notification access for exact seeking.")
            }
            val direction = if (forward) "forward" else "back"
            return ActionOutcome.Unverified("Double-tapped the player to skip 10 seconds $direction.")
        }

        private const val NOT_ENABLED = "Accessibility is not enabled for JARVIS. Turn it on in Accessibility settings, then try again."

        @Volatile private var instance: JarvisControlService? = null
        @Volatile private var activePackage: String? = null
        val isEnabled: Boolean get() = instance != null
        val currentPackage: String? get() = activePackage
        fun perform(action: NavigationAction): Boolean = instance?.run(action) == true
        fun clickText(label: String): Boolean = instance?.clickLabel(label) == true
        fun typeText(text: String): Boolean = instance?.enterText(text) == true
        fun searchCurrentApp(query: String): Boolean = instance?.enterText(query) == true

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
