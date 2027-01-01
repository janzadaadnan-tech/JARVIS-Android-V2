package com.jarvis.assistant.friday

import com.jarvis.assistant.domain.CommandPlanner
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.PlannedStep

/**
 * Builds a [FridayPlan] from the existing [CommandPlanner], so multi-step requests reuse the
 * same parser the app already uses. Returns null for single commands, which keep the old path.
 */
object FridayPlanFactory {

    fun fromInput(rawInput: String, nowMillis: Long = System.currentTimeMillis()): FridayPlan? {
        val planned = CommandPlanner.plan(rawInput, nowMillis) ?: return null
        if (planned.isEmpty()) return null
        return FridayPlan(
            goal = rawInput.trim(),
            steps = planned.mapIndexed { index, step -> toPlanStep(index + 1, step) }
        )
    }

    internal fun toPlanStep(id: Int, step: PlannedStep): PlanStep = PlanStep(
        id = id,
        title = step.text,
        sensitiveAction = sensitiveFor(step.command)
    )

    /** Actions with real side effects on messages, calls or settings must be confirmed first. */
    internal fun sensitiveFor(command: ParsedCommand): SensitiveAction? = when (command) {
        is ParsedCommand.SendWhatsApp, is ParsedCommand.SendSms -> SensitiveAction.SEND_MESSAGE
        is ParsedCommand.CallContact -> SensitiveAction.PLACE_CALL
        is ParsedCommand.SetRingerMode -> SensitiveAction.CHANGE_SETTINGS
        else -> null
    }

    /** Commands the app cannot run as a plan step are reported as honest failures, never simulated. */
    internal fun isUnsupported(command: ParsedCommand): Boolean = command is ParsedCommand.None
}
