package com.jarvis.assistant.friday

/**
 * Pure text helpers for FRIDAY: confirmation prompts and honest progress summaries.
 * Not wired into any screen yet (that needs the ViewModel stage, which waits for a verified build).
 */
object FridayPresentation {

    const val PERSONA_NAME = "FRIDAY"

    /**
     * Client-side persona preface. It is not sent with /chat yet, so no backend or Worker change is needed.
     */
    const val PERSONA_PREFACE =
        "You are FRIDAY, the planning assistant inside JARVIS. Reply in the user's language " +
            "(English, Urdu, Roman Urdu or Hindi). Keep replies short. Never say an action ran " +
            "unless the app reports that it succeeded."

    /** Returns a confirmation question for pending sensitive steps, or null if nothing needs confirming. */
    fun confirmationPrompt(plan: FridayPlan): String? {
        if (plan.confirmedSensitive) return null
        val pending = plan.steps.filter { it.sensitive && it.status == StepStatus.PENDING }
        if (pending.isEmpty()) return null
        val items = pending.joinToString("; ") { step ->
            "${step.title} (${describe(step.sensitiveAction)})"
        }
        return "Confirm before FRIDAY runs these: $items"
    }

    /** One honest line describing where the plan stands. */
    fun progressSummary(plan: FridayPlan): String {
        val total = plan.steps.size
        val failed = plan.steps.firstOrNull { it.status == StepStatus.FAILED }
        return when {
            failed != null -> "Stopped at step ${failed.id} of $total: ${failed.error ?: "step failed"}"
            plan.isComplete -> "All $total steps completed"
            plan.requiresConfirmation -> "Waiting for your confirmation (${plan.completedCount} of $total done)"
            else -> "${plan.completedCount} of $total steps done"
        }
    }

    internal fun describe(action: SensitiveAction?): String = when (action) {
        SensitiveAction.SEND_MESSAGE -> "sends a message"
        SensitiveAction.PLACE_CALL -> "places a call"
        SensitiveAction.DELETE_DATA -> "deletes data"
        SensitiveAction.CHANGE_SETTINGS -> "changes a setting"
        SensitiveAction.PAYMENT -> "makes a payment"
        SensitiveAction.CAMERA_CONFIG -> "changes camera setup"
        null -> "sensitive action"
    }
}
