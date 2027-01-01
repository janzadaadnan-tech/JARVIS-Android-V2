package com.jarvis.assistant.automation

import com.jarvis.assistant.control.ActionOutcome
import kotlinx.coroutines.delay

/** What the executor needs from the phone. */
interface AutomationDevice {
    /** True when Accessibility is on. */
    val canControlScreen: Boolean
    fun foregroundPackage(): String?
    /** Launches the app and returns its package, or null when it could not be resolved. */
    fun launch(appName: String): LaunchResult
    suspend fun perform(step: AutomationStep): ActionOutcome
}

data class LaunchResult(val packageName: String?, val message: String)

data class ExecutionReport(
    val lines: List<String>,
    val completed: Int,
    val total: Int,
    /** Steps waiting for a spoken "confirm" because they delete something. */
    val pending: AutomationPlan? = null,
    /** True when a step could not be done, so the screen agent may try. */
    val stuck: Boolean = false
) {
    val success: Boolean get() = completed == total
    
    val spoken: String
        get() = if (success) "Done. All $total steps finished."
        else "I finished $completed of $total steps. ${lines.lastOrNull().orEmpty()}"
    val text: String get() = lines.joinToString("\n")
}

/** Runs steps in order. Stops at the first failure and never reports an unconfirmed step as done. */
class AutomationExecutor(
    private val device: AutomationDevice,
    private val appWaitMs: Long = 6_000L,
    private val settleMs: Long = 1_200L,
    /** The user has just confirmed the first step aloud. */
    private val confirmedFirst: Boolean = false
) {
    /** Money is always left to the user's own finger. */
    private val financial = Regex(
        """\b(pay|payment|buy|purchase|order|checkout|transfer|withdraw|send money|kharido)\b""",
        RegexOption.IGNORE_CASE
    )
    private val destructive = Regex(
        """\b(delete|remove|uninstall|factory reset|reset|wipe|format|hatao|mitao)\b""",
        RegexOption.IGNORE_CASE
    )

    suspend fun run(plan: AutomationPlan): ExecutionReport {
        val lines = mutableListOf<String>()
        var completed = 0
        var expectedPackage: String? = null

        fun report(stuck: Boolean = false, pending: AutomationPlan? = null) =
            ExecutionReport(lines.toList(), completed, plan.steps.size, pending, stuck)

        for ((index, step) in plan.steps.withIndex()) {
            val name = step.describe()
            if (step.action != StepAction.TIMER && !device.canControlScreen &&
                !(plan.steps.size == 1 && step.action == StepAction.OPEN_APP)
            ) {
                lines += "❌ $name: turn on JARVIS in Accessibility settings first."
                return report()
            }
            val taps = step.action == StepAction.CLICK || step.action == StepAction.LONG_PRESS
            if (taps && financial.containsMatchIn(step.target)) {
                lines += "❌ $name: this involves money, so please tap it yourself."
                return report()
            }
            if (taps && destructive.containsMatchIn(step.target) && !(confirmedFirst && index == 0)) {
                lines += "⏸ $name: say \"Jarvis confirm\" to do this."
                return report(pending = AutomationPlan(plan.steps.drop(index)))
            }
            if (step.action == StepAction.OPEN_APP) {
                val result = device.launch(step.target)
                val pkg = result.packageName
                if (pkg == null) {
                    lines += "❌ $name: ${result.message}"
                    return report()
                }
                if (!waitForPackage(pkg)) {
                    lines += "❌ $name: the app did not come to the front."
                    return report()
                }
                expectedPackage = pkg
                delay(settleMs)
                lines += "✅ $name"
                completed++
                continue
            }
            // Back and Home are meant to leave the current screen.
            val expected = expectedPackage
            if (expected != null && step.action !in leavesApp &&
                !waitForPackage(expected)
            ) {
                lines += "❌ $name: a different app is in front, so I stopped."
                return report()
            }
            var outcome = device.perform(step)
            var attempt = 1
            // Only a step that did nothing is retried, so no tap is ever sent twice.
            while (outcome is ActionOutcome.Failed && attempt < MAX_ATTEMPTS) {
                delay(settleMs)
                outcome = device.perform(step)
                attempt++
            }
            if (step.action == StepAction.BUTTON && step.target == ButtonIntent.SHARE.name) expectedPackage = null
            when (outcome) {
                is ActionOutcome.Verified -> { lines += "✅ $name"; completed++ }
                is ActionOutcome.Unverified -> lines += "⚠️ $name: ${outcome.message}"
                is ActionOutcome.Failed -> {
                    lines += "❌ $name: ${outcome.message}"
                    return report(stuck = true)
                }
            }
            // These may legitimately move to another app or panel.
            if (step.action in leavesApp) expectedPackage = null
            delay(settleMs)
        }
        return report()
    }

    private suspend fun waitForPackage(expected: String): Boolean {
        var waited = 0L
        while (device.foregroundPackage() != expected) {
            if (waited >= appWaitMs) return false
            delay(POLL_MS)
            waited += POLL_MS
        }
        return true
    }

    private val leavesApp = setOf(StepAction.BACK, StepAction.HOME, StepAction.TOGGLE, StepAction.DEVICE)

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val POLL_MS = 250L
    }
}
