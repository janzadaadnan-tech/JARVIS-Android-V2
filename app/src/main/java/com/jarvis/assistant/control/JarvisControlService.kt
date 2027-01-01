package com.jarvis.assistant.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Base64
import android.view.Display
import com.jarvis.assistant.automation.ButtonIntent
import com.jarvis.assistant.automation.ScreenHeuristics
import com.jarvis.assistant.automation.ScreenNode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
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
    private var ghost: GhostCursor? = null

    override fun onServiceConnected() {
        instance = this
        ghost = GhostCursor(this)
    }

    private fun showCursor(node: AccessibilityNodeInfo) {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        runCatching { ghost?.showAt(rect.exactCenterX(), rect.exactCenterY()) }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.takeIf { it.isNotBlank() }?.let { activePackage = it }
    }
    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        ghost?.release()
        ghost = null
        return super.onUnbind(intent)
    }

    private fun run(action: NavigationAction): Boolean = when (action) {
        NavigationAction.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
        NavigationAction.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
        NavigationAction.RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        NavigationAction.NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        NavigationAction.SCROLL_DOWN -> scroll(true)
        NavigationAction.SCROLL_UP -> scroll(false)
        NavigationAction.SCROLL_DOWN_SMALL -> scroll(true, small = true)
        NavigationAction.SCROLL_UP_SMALL -> scroll(false, small = true)
    }

    private fun scroll(down: Boolean, small: Boolean = false): Boolean {
        val root = rootInActiveWindow
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        // A small scroll is always a gesture, so it never jumps a whole page.
        if (!small && root != null && performScrollable(root, action)) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        // Full page: 75% to 30% of the height. Small: a 30% swipe, from 65% to 35%.
        val fromFraction = if (small) (if (down) .65f else .35f) else (if (down) .75f else .30f)
        val toFraction = if (small) (if (down) .35f else .65f) else (if (down) .30f else .75f)
        val path = Path().apply {
            moveTo(x, metrics.heightPixels * fromFraction)
            lineTo(x, metrics.heightPixels * toFraction)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 300L)).build()
        runCatching { ghost?.showAt(x, metrics.heightPixels * toFraction) }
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
                if (target.isEnabled && target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    showCursor(target)
                    ActionLog.recordAutoTap()
                    return true
                }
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && edit != null) {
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
    // ---- Multi-step automation primitives ----

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<Pair<ScreenNode, AccessibilityNodeInfo>>) {
        if (out.size >= MAX_NODES) return
        val box = Rect().also { node.getBoundsInScreen(it) }
        if (node.isVisibleToUser) {
            out += ScreenNode(
                text = node.text?.toString().orEmpty(),
                description = node.contentDescription?.toString().orEmpty(),
                viewId = node.viewIdResourceName.orEmpty(),
                hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString().orEmpty() else "",
                editable = node.isEditable,
                clickable = node.isClickable,
                left = box.left, top = box.top, right = box.right, bottom = box.bottom,
                className = node.className?.toString().orEmpty(),
                scrollable = node.isScrollable,
                checkable = node.isCheckable,
                checked = node.isChecked,
                password = node.isPassword
            ) to node
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, out) }
    }

    private fun nodes(): List<Pair<ScreenNode, AccessibilityNodeInfo>> {
        val root = rootInActiveWindow ?: return emptyList()
        return mutableListOf<Pair<ScreenNode, AccessibilityNodeInfo>>().also { collect(root, it) }
    }

    private fun tapAt(x: Float, y: Float, times: Int = 1): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val gesture = GestureDescription.Builder()
        repeat(times) { index ->
            val path = Path().apply { moveTo(x, y) }
            gesture.addStroke(GestureDescription.StrokeDescription(path, index * 150L, 50L))
        }
        return dispatchGesture(gesture.build(), null, null)
    }

    private fun tapPercent(point: Pair<Int, Int>): Boolean {
        val metrics = resources.displayMetrics
        return tapAt(metrics.widthPixels * point.first / 100f, metrics.heightPixels * point.second / 100f)
    }

    private fun activate(node: AccessibilityNodeInfo, data: ScreenNode): Boolean {
        var target: AccessibilityNodeInfo? = node
        while (target != null) {
            if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            target = target.parent
        }
        return tapAt(data.centerX, data.centerY)
    }

    private fun editableNode(): AccessibilityNodeInfo? = rootInActiveWindow?.let { findEditable(it) }

    private suspend fun searchField(locate: suspend (String) -> Pair<Int, Int>?): AccessibilityNodeInfo? {
        editableNode()?.let { return it }
        val found = nodes()
        val icon = ScreenHeuristics.searchControl(found.map { it.first })
        val opened = if (icon != null) {
            activate(found.first { it.first === icon }.second, icon)
        } else {
            locate("the search icon or search box")?.let { tapPercent(it) } == true
        }
        if (!opened) return null
        repeat(8) {
            delay(400)
            editableNode()?.let { return it }
        }
        return null
    }

    private suspend fun runSearch(query: String, locate: suspend (String) -> Pair<Int, Int>?): ActionOutcome {
        val field = searchField(locate) ?: return ActionOutcome.Failed("I couldn't find a search box here.")
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return ActionOutcome.Failed("The search box did not accept text.")
        }
        delay(700)
        val before = snapshot()
        var submitted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        if (!submitted) {
            // Older Android: use the matching suggestion or a Search/Go button.
            val found = nodes().filter { !it.first.editable }
            val target = found.firstOrNull { it.first.label.trim().equals(query, ignoreCase = true) }
                ?: found.firstOrNull { it.first.label.trim().lowercase(Locale.ROOT) in setOf("search", "go") }
            submitted = target != null && activate(target.second, target.first)
        }
        if (!submitted) return ActionOutcome.Failed("I typed the text but could not press Search.")
        val after = ActionVerification.awaitChange(before) { snapshot() }
        delay(1_200)
        return ActionVerification.decide(true, before, after, "Searched.", "pressed Search, but the screen did not change.", "")
    }

    private suspend fun tapAndCheck(tap: suspend () -> Boolean, notFound: String): ActionOutcome {
        val before = snapshot()
        if (!tap()) return ActionOutcome.Failed(notFound)
        val after = ActionVerification.awaitChange(before) { snapshot() }
        return ActionVerification.decide(true, before, after, "Tapped.", "tapped, but the screen did not change.", notFound)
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
        private const val MAX_NODES = 600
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
                NavigationAction.NOTIFICATIONS -> "Opened notifications"
                NavigationAction.SCROLL_DOWN -> "Scrolled down"
                NavigationAction.SCROLL_UP -> "Scrolled up"
                NavigationAction.SCROLL_DOWN_SMALL -> "Scrolled down a little"
                NavigationAction.SCROLL_UP_SMALL -> "Scrolled up a little"
            }
            return verifyScreenChange(
                service, performed, before,
                verified = "$label. The screen changed.",
                unverified = "$label was requested, but the screen did not visibly change, so I can't confirm it.",
                notPerformed = if (action in setOf(
                        NavigationAction.SCROLL_DOWN, NavigationAction.SCROLL_UP,
                        NavigationAction.SCROLL_DOWN_SMALL, NavigationAction.SCROLL_UP_SMALL
                    )) {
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
        /** Package of the window in front right now. */
        fun foregroundPackage(): String? =
            instance?.rootInActiveWindow?.packageName?.toString() ?: activePackage

        fun launchPackage(packageName: String): Boolean {
            val service = instance ?: return false
            val intent = service.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            return runCatching { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }

        suspend fun search(query: String, locate: suspend (String) -> Pair<Int, Int>?): ActionOutcome =
            instance?.runSearch(query, locate) ?: ActionOutcome.Failed(NOT_ENABLED)

        suspend fun click(label: String, locate: suspend (String) -> Pair<Int, Int>?): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            return service.tapAndCheck({
                service.clickLabel(label) ||
                    locate("the button or item labelled \"$label\"")?.let { service.tapPercent(it) } == true
            }, "I couldn't find \"$label\" on this screen.")
        }

        suspend fun clickResult(position: Int, locate: suspend (String) -> Pair<Int, Int>?): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            return service.tapAndCheck({
                val found = service.nodes()
                val metrics = service.resources.displayMetrics
                val target = ScreenHeuristics.results(found.map { it.first }, metrics.widthPixels, metrics.heightPixels)
                    .getOrNull(position - 1)
                if (target != null) {
                    service.activate(found.first { it.first === target }.second, target)
                } else {
                    locate("the thumbnail of video or result number $position, ignoring adverts")
                        ?.let { service.tapPercent(it) } == true
                }
            }, "I couldn't find result $position on this screen.")
        }

        /** Uses the player's seek button, or a double tap on YouTube. Null when neither applies. */
        suspend fun seekOnScreen(seconds: Int, forward: Boolean): ActionOutcome? {
            val service = instance ?: return null
            val word = if (forward) "forward" else "rewind"
            val found = service.nodes()
            val button = found.firstOrNull { it.first.clickable && it.first.label.contains(word, ignoreCase = true) }
            if (button != null && service.activate(button.second, button.first)) {
                return ActionOutcome.Unverified("pressed the $word button; its jump length depends on the app.")
            }
            if (foregroundPackage() != "com.google.android.youtube") return null
            val metrics = service.resources.displayMetrics
            val player = found.firstOrNull { it.first.viewId.contains("player", ignoreCase = true) && it.first.height > 0 }?.first
            val x = metrics.widthPixels * if (forward) 0.8f else 0.2f
            val y = player?.centerY ?: (metrics.widthPixels * 9f / 32f + metrics.density * 30f)
            // Each double tap on YouTube moves 10 seconds.
            val jumps = ((seconds + 5) / 10).coerceAtLeast(1)
            repeat(jumps) {
                if (!service.tapAt(x, y, times = 2)) return null
                delay(500)
            }
            return ActionOutcome.Unverified("double-tapped to skip about ${jumps * 10} seconds.")
        }

        /** One downscaled JPEG of the screen (Android 11+), or null. Never taken on password screens. */
        suspend fun screenshotBase64(): String? {
            val service = instance ?: return null
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            if (service.nodes().any { it.second.isPassword }) return null
            return suspendCancellableCoroutine { continuation ->
                service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                        val encoded = runCatching {
                            val buffer = screenshot.hardwareBuffer
                            val hardware = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)!!
                            val soft = hardware.copy(Bitmap.Config.ARGB_8888, false)
                            buffer.close()
                            val small = Bitmap.createScaledBitmap(soft, 540, soft.height * 540 / soft.width, true)
                            val bytes = ByteArrayOutputStream()
                            small.compress(Bitmap.CompressFormat.JPEG, 70, bytes)
                            Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                        }.getOrNull()
                        if (continuation.isActive) continuation.resume(encoded)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                })
            }
        }

        /** What is on screen now, for the planner. */
        fun observe(): List<ScreenNode> = instance?.nodes()?.map { it.first }.orEmpty()

        /** Taps one element returned by [observe], matched again on the live screen. */
        suspend fun tapNode(wanted: ScreenNode): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            return service.tapAndCheck({
                val live = service.nodes().firstOrNull { it.first == wanted }
                if (live != null) service.activate(live.second, live.first)
                else service.tapAt(wanted.centerX, wanted.centerY)
            }, "That item is no longer on screen.")
        }

        suspend fun tapPercentChecked(x: Int, y: Int): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            return service.tapAndCheck({ service.tapPercent(x to y) }, "Android did not accept the tap.")
        }

        suspend fun button(intent: ButtonIntent, locate: suspend (String) -> Pair<Int, Int>?): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            val name = intent.name.lowercase(Locale.ROOT)
            return service.tapAndCheck({
                val found = service.nodes()
                val target = intent.find(found.map { it.first })
                if (target != null) service.activate(found.first { it.first === target }.second, target)
                else locate("the $name button or icon")?.let { service.tapPercent(it) } == true
            }, "I couldn't find a $name button on this screen.")
        }

        suspend fun swipe(left: Boolean): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            return service.tapAndCheck(
                { service.dragPercent(if (left) 85 else 15, 50, if (left) 15 else 85, 50) },
                "Android did not accept the swipe."
            )
        }

        /** Sets a settings-panel switch and reads it back; never claims a change it cannot see. */
        suspend fun setSwitch(on: Boolean): ActionOutcome {
            val service = instance ?: return ActionOutcome.Failed(NOT_ENABLED)
            fun first() = service.nodes().firstOrNull { it.first.checkable }
            val found = first() ?: return ActionOutcome.Failed("I opened the settings, but couldn't find the switch.")
            val state = if (on) "on" else "off"
            if (found.first.checked == on) return ActionOutcome.Verified("It was already $state.")
            if (!service.activate(found.second, found.first)) return ActionOutcome.Failed("The switch did not respond.")
            delay(1_200)
            return if (first()?.first?.checked == on) ActionOutcome.Verified("Turned $state.")
            else ActionOutcome.Unverified("tapped the switch, but I can't confirm it is $state.")
        }

        fun openSettings(context: Context) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
