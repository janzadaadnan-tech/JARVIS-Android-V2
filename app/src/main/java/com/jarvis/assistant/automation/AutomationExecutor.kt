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

data class ExecutionReport(val lines: List<String>, val completed: Int, val total: Int) {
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
    private val settleMs: Long = 1_200L
) {
    private val risky = Regex(
        """\b(pay|payment|buy|purchase|order|checkout|delete|remove|uninstall|transfer|withdraw|send money|factory reset|wipe)\b""",
        RegexOption.IGNORE_CASE
    )

    suspend fun run(plan: AutomationPlan): ExecutionReport {
        val lines = mutableListOf<String>()
        var completed = 0
        var expectedPackage: String? = null

        fun report() = ExecutionReport(lines.toList(), completed, plan.steps.size)

        for (step in plan.steps) {
            val name = step.describe()
            if (step.action != StepAction.TIMER && !device.canControlScreen &&
                !(plan.steps.size == 1 && step.action == StepAction.OPEN_APP)
            ) {
                lines += "❌ $name: turn on JARVIS in Accessibility settings first."
                return report()
            }
            if (step.action == StepAction.CLICK && risky.containsMatchIn(step.target)) {
                lines += "❌ $name: this is a risky action, so please tap it yourself."
                return report()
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
            if (expected != null && step.action != StepAction.BACK && step.action != StepAction.HOME &&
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
            when (outcome) {
                is ActionOutcome.Verified -> { lines += "✅ $name"; completed++ }
                is ActionOutcome.Unverified -> lines += "⚠️ $name: ${outcome.message}"
                is ActionOutcome.Failed -> {
                    lines += "❌ $name: ${outcome.message}"
                    return report()
                }
            }
            if (step.action == StepAction.BACK || step.action == StepAction.HOME) expectedPackage = null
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

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val POLL_MS = 250L
    }
}
