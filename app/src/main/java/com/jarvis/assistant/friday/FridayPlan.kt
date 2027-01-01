package com.jarvis.assistant.friday

enum class StepStatus { PENDING, RUNNING, DONE, FAILED }

/** Actions that must be confirmed by the user before FRIDAY runs them. */
enum class SensitiveAction { SEND_MESSAGE, PLACE_CALL, DELETE_DATA, CHANGE_SETTINGS, PAYMENT, CAMERA_CONFIG }

data class PlanStep(
    val id: Int,
    val title: String,
    val sensitiveAction: SensitiveAction? = null,
    val status: StepStatus = StepStatus.PENDING,
    val error: String? = null
) {
    val sensitive: Boolean get() = sensitiveAction != null
}

/**
 * Ordered multi-step plan. Steps run strictly in sequence; a FAILED step halts the plan
 * so later steps never run on top of a broken earlier step.
 */
data class FridayPlan(
    val goal: String,
    val steps: List<PlanStep>,
    val confirmedSensitive: Boolean = false
) {
    init {
        require(goal.isNotBlank()) { "plan goal is required" }
        require(steps.isNotEmpty()) { "plan needs at least one step" }
        require(steps.map { it.id }.distinct().size == steps.size) { "step ids must be unique" }
    }

    /** True when the plan contains sensitive steps the user has not yet confirmed. */
    val requiresConfirmation: Boolean
        get() = !confirmedSensitive && steps.any { it.sensitive && it.status == StepStatus.PENDING }

    val hasFailed: Boolean get() = steps.any { it.status == StepStatus.FAILED }

    val isComplete: Boolean get() = steps.all { it.status == StepStatus.DONE }

    /** Next step to run, or null if the plan is blocked by a failure, finished, or awaiting confirmation. */
    val nextStep: PlanStep?
        get() {
            if (hasFailed || requiresConfirmation) return null
            return steps.firstOrNull { it.status == StepStatus.PENDING }
        }

    val completedCount: Int get() = steps.count { it.status == StepStatus.DONE }

    fun confirmSensitive(): FridayPlan = copy(confirmedSensitive = true)

    fun updateStep(stepId: Int, status: StepStatus, error: String? = null): FridayPlan {
        require(steps.any { it.id == stepId }) { "unknown step $stepId" }
        return copy(steps = steps.map { if (it.id == stepId) it.copy(status = status, error = error) else it })
    }
}
