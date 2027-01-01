package com.jarvis.assistant.control

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.jarvis.assistant.automation.ScreenHeuristics
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.NavigationAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs an [ActionStep] list one step at a time inside one cancellable job.
 *  - Never blind-fires: before typing or tapping a target, it waits until the accessibility tree shows it.
 *  - Stops at the first failed step and reports which one failed.
 *  - [cancel] (barge-in: "stop", "ruko", "bas") cancels the job immediately.
 *  - Typing and comment steps are refused while screen sharing or recording is active.
 */
class SequentialActionExecutor(
    private val engine: PhoneControlEngine,
    private val context: Context
) {
    private var job: Job? = null

    val isRunning: Boolean get() = job?.isActive == true

    private data class StepResult(val ok: Boolean, val message: String)

    /** Cancels the running sequence, if any. Safe to call when nothing runs. */
    fun cancel() {
        job?.cancel()
        job = null
    }

    fun run(requested: List<ActionStep>, scope: CoroutineScope, onDone: (summary: String, ok: Boolean) -> Unit) {
        cancel()
        // Alarms, timers, media and phone toggles finish first, then the screen steps run in their own order.
        // A Stop step pins the order, so "ruko" in the middle of a sentence keeps its place.
        val steps = if (requested.any { it == ActionStep.Stop }) {
            requested
        } else {
            requested.filter { it.isNonUi() } + requested.filterNot { it.isNonUi() }
        }
        job = scope.launch {
            var failure: String? = null
            var stopped = false
            try {
                for ((index, step) in steps.withIndex()) {
                    if (step == ActionStep.Stop) {
                        stopped = true
                        break
                    }
                    ActionLog.setSequence(index + 1, steps.size)
                    val result = try {
                        execute(step)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        StepResult(false, "error: ${t.message ?: t.javaClass.simpleName}")
                    }
                    ActionLog.record("Step ${index + 1}/${steps.size}: ${step.describe()} - ${result.message}", "sequence", result.ok)
                    if (!result.ok) {
                        failure = "Step ${index + 1} (${step.describe()}) fail hua: ${result.message}"
                        break
                    }
                }
            } catch (e: CancellationException) {
                onDone("Ruk gaya. Baaqi steps cancel kar diye.", false)
                throw e
            }
            when {
                stopped -> onDone("Ruk gaya (stop bola gaya).", true)
                failure != null -> onDone(failure, false)
                else -> onDone("Sab ${steps.size} steps ho gaye.", true)
            }
        }
    }

    private suspend fun execute(step: ActionStep): StepResult {
        if (ScreenPrivacy.sharing.value && step.isSensitiveEntry()) {
            return StepResult(false, "screen share ya recording active hai, typing/comment band hai")
        }
        return when (step) {
            is ActionStep.OpenApp -> openApp(step.app)
            is ActionStep.WaitUi -> waitFor(step.target, step.timeoutMs)
            ActionStep.TapSearch -> JarvisControlService.verifiedClick("Search").toStep()
            is ActionStep.TypeText -> JarvisControlService.verifiedType(step.text).toStep()
            ActionStep.SubmitSearch -> submitSearch()
            is ActionStep.ClickFirstResult -> JarvisControlService.clickResult(1) { _ -> null }.toStep()
            is ActionStep.ClickByText -> JarvisControlService.verifiedClick(step.text).toStep()
            is ActionStep.ClickButton -> clickButton(step.target)
            is ActionStep.Comment -> comment(step.text)
            is ActionStep.Scroll -> scroll(step.direction, step.amount)
            ActionStep.Stop -> StepResult(true, "stop")
            is ActionStep.Camera -> camera(step.op)
            is ActionStep.MediaControl -> media(step.op)
            is ActionStep.SeekMedia -> seek(step)
            is ActionStep.SystemControl -> system(step.target, step.value)
            is ActionStep.SetAlarm -> setAlarm(step)
            is ActionStep.SetTimer -> setTimer(step)
            is ActionStep.SetReminder -> StepResult(false, "reminder is phone par abhi support nahi; alarm ya timer try karein")
        }
    }

    /** Sets the alarm through the clock app, without opening its UI. */
    private fun setAlarm(step: ActionStep.SetAlarm): StepResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, step.hour)
            putExtra(AlarmClock.EXTRA_MINUTES, step.minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, step.label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            StepResult(true, "alarm %02d:%02d set ho gaya".format(step.hour, step.minute))
        } catch (_: ActivityNotFoundException) {
            StepResult(false, "is phone par clock app nahi mili")
        }
    }

    /** Starts a countdown timer through the clock app, without opening its UI. */
    private fun setTimer(step: ActionStep.SetTimer): StepResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, step.seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, step.label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            StepResult(true, "timer ${step.seconds} second ka set ho gaya")
        } catch (_: ActivityNotFoundException) {
            StepResult(false, "is phone par clock app nahi mili")
        }
    }

    private suspend fun openApp(spokenName: String): StepResult {
        // "یوٹیوب" and "YouTube app" resolve to the same app, so normalize the name before matching.
        val app = UrduNormalizer.canonicalApp(spokenName).ifEmpty { spokenName }
        val wanted = engine.resolveInstalledApp(app)
        if (wanted != null && wanted.packageName == JarvisControlService.currentPackage) {
            return StepResult(true, "${wanted.label} pehle se khuli hai, usi mein kaam hoga")
        }
        val launched = engine.launchAppByQuery(app)
        if (launched is PhoneActionResult.Success) return launched.toStep()
        // Fallback: launch through Shizuku with the package name, when Shizuku is connected.
        val pkg = SequencePlanner.packageFor(app) ?: wanted?.packageName
        if (pkg != null && PACKAGE_NAME.matches(pkg)) {
            val sent = ShizukuBridge.execute("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
            if (sent.isSuccess) return StepResult(true, "$app Shizuku se khola")
        }
        return launched.toStep()
    }

    /** Polls the accessibility tree until the expected element is visible, or the timeout passes. */
    private suspend fun waitFor(target: String, timeoutMs: Long): StepResult {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            if (isReady(target)) return StepResult(true, "$target mil gaya")
            if (System.currentTimeMillis() >= deadline) return StepResult(false, "$target screen par nahi mila")
            delay(350L)
        }
    }

    private fun isReady(target: String): Boolean {
        val nodes = JarvisControlService.observe()
        if (nodes.isEmpty()) return false
        val metrics = context.resources.displayMetrics
        return when (target) {
            "search_bar" -> nodes.any {
                it.editable || (it.text + " " + it.description + " " + it.hint).contains("search", ignoreCase = true)
            }
            "comment_box" -> nodes.any { it.editable }
            "results" -> ScreenHeuristics.results(nodes, metrics.widthPixels, metrics.heightPixels).isNotEmpty()
            "profile" -> nodes.any { (it.text + " " + it.description).contains("profile", ignoreCase = true) }
            else -> true
        }
    }

    private suspend fun submitSearch(): StepResult {
        val sent = ShizukuBridge.execute("input keyevent 66")
        return if (sent.isSuccess) StepResult(true, "Enter bheja (Shizuku)")
        else StepResult(false, "Enter ke liye Shizuku chahiye")
    }

    private suspend fun clickButton(target: String): StepResult {
        val navigation = when (target) {
            "back" -> NavigationAction.BACK
            "home" -> NavigationAction.HOME
            "recents" -> NavigationAction.RECENTS
            "notifications" -> NavigationAction.NOTIFICATIONS
            else -> null
        }
        if (navigation != null) return JarvisControlService.verifiedNavigate(navigation).toStep()
        return JarvisControlService.verifiedClick(SequencePlanner.buttonLabel(target)).toStep()
    }

    private suspend fun comment(text: String): StepResult {
        val opened = JarvisControlService.verifiedClick("Comment").toStep()
        if (!opened.ok) return opened
        val box = waitFor("comment_box", 4_000L)
        if (!box.ok) return box
        val typed = JarvisControlService.verifiedType(text).toStep()
        if (!typed.ok) return typed
        val posted = JarvisControlService.verifiedClick("Post").toStep()
        return if (posted.ok) posted else JarvisControlService.verifiedClick("Send").toStep()
    }

    private suspend fun scroll(direction: String, amount: String): StepResult {
        if (direction == "left" || direction == "right") {
            return JarvisControlService.swipe(left = direction == "left").toStep()
        }
        val down = direction != "up"
        val navigation = when {
            amount == "small" && down -> NavigationAction.SCROLL_DOWN_SMALL
            amount == "small" -> NavigationAction.SCROLL_UP_SMALL
            down -> NavigationAction.SCROLL_DOWN
            else -> NavigationAction.SCROLL_UP
        }
        if (amount != "continuous") return JarvisControlService.verifiedNavigate(navigation).toStep()

        var done = 0
        for (i in 0 until CONTINUOUS_SCROLL_STEPS) {
            val outcome = JarvisControlService.verifiedNavigate(navigation)
            if (outcome is ActionOutcome.Failed) {
                return StepResult(done > 0, "$done scroll steps, phir screen ruk gaya")
            }
            done++
            delay(SCROLL_GAP_MS)
        }
        return StepResult(true, "$done scroll steps")
    }

    private suspend fun camera(op: String): StepResult = when (op) {
        "open" -> engine.openCamera().toStep()
        "show_last_photo" -> engine.openGallery().toStep()
        "capture" -> capture()
        else -> StepResult(false, "camera op '$op' samajh nahi aaya")
    }

    private suspend fun capture(): StepResult {
        for (label in listOf("Shutter", "Take photo", "Take picture", "Capture")) {
            val outcome = JarvisControlService.verifiedClick(label)
            if (outcome !is ActionOutcome.Failed) return outcome.toStep()
        }
        return StepResult(false, "Shutter button nahi mila")
    }

    private suspend fun seek(step: ActionStep.SeekMedia): StepResult {
        // A just-opened YouTube video may need a moment to create its media session.
        var last = MediaTransport(context).seekRelative(step.seconds, step.forward)
        repeat(4) {
            if (last.succeeded || last.fallbackToKeys) return@repeat
            if (!last.message.contains("No active media session", ignoreCase = true)) return@repeat
            delay(450L)
            last = MediaTransport(context).seekRelative(step.seconds, step.forward)
        }
        if (last.succeeded) return StepResult(true, last.message)
        if (last.fallbackToKeys) return engine.seekMedia(step.seconds, step.forward).toStep()
        return StepResult(false, last.message)
    }

    private fun media(op: String): StepResult = when (op) {
        "play", "pause", "play_pause" -> engine.dispatchMediaAction(MediaAction.PLAY_PAUSE).toStep()
        "next" -> engine.dispatchMediaAction(MediaAction.NEXT).toStep()
        "prev", "previous" -> engine.dispatchMediaAction(MediaAction.PREVIOUS).toStep()
        "volume_up" -> engine.adjustMediaVolumeBy(1).toStep()
        "volume_down" -> engine.adjustMediaVolumeBy(-1).toStep()
        "mute" -> engine.setMediaVolumePercent(0).toStep()
        else -> StepResult(false, "media op '$op' samajh nahi aaya")
    }

    private suspend fun system(target: String, value: String): StepResult {
        val on = value.lowercase() in listOf("on", "true", "1", "enable", "haan")
        return when (target) {
            "torch" -> engine.setFlashlight(on).toStep()
            "brightness" -> value.filter { it.isDigit() }.toIntOrNull()
                ?.let { engine.setScreenBrightness(it).toStep() }
                ?: StepResult(false, "brightness ki value nahi mili")
            // Wi-Fi, Bluetooth and Do Not Disturb need the Shizuku shell, the same as the other phone toggles.
            "wifi" -> shizukuToggle("svc wifi ${if (on) "enable" else "disable"}", "wifi", on)
            "bluetooth" -> shizukuToggle("cmd bluetooth_manager ${if (on) "enable" else "disable"}", "bluetooth", on)
            // zen_mode: 0 off, 1 priority only. The full silence mode is not used here.
            "dnd" -> shizukuToggle("settings put global zen_mode ${if (on) "1" else "0"}", "Do Not Disturb", on)
            else -> StepResult(false, "$target sequence mein abhi support nahi")
        }
    }

    private suspend fun shizukuToggle(command: String, label: String, on: Boolean): StepResult {
        val sent = ShizukuBridge.execute(command)
        return if (sent.isSuccess) StepResult(true, "$label ${if (on) "on" else "off"} (Shizuku)")
        else StepResult(false, "$label ke liye Shizuku chahiye")
    }

    private fun ActionOutcome.toStep(): StepResult = when (this) {
        is ActionOutcome.Verified -> StepResult(true, message)
        is ActionOutcome.Unverified -> StepResult(true, "(unverified) $message")
        is ActionOutcome.Failed -> StepResult(false, message)
    }

    private fun PhoneActionResult.toStep(): StepResult = when (this) {
        is PhoneActionResult.Success -> StepResult(true, message)
        is PhoneActionResult.Failed -> StepResult(false, message)
        is PhoneActionResult.NeedsPermission -> StepResult(false, message)
        is PhoneActionResult.RequiresConfirmation -> StepResult(false, "confirmation chahiye, sequence rok diya")
    }

    private companion object {
        const val CONTINUOUS_SCROLL_STEPS = 40
        val PACKAGE_NAME = Regex("[A-Za-z0-9_.]+")
        const val SCROLL_GAP_MS = 450L
    }
}
