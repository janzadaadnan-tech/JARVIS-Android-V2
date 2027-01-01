package com.jarvis.assistant.friday

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed class StepOutcome {
    data object Success : StepOutcome()
    data class Failure(val reason: String) : StepOutcome()
}

/** Runs one real step. Implementations must perform the action or return a Failure with the reason. */
fun interface FridayStepHandler {
    suspend fun execute(step: PlanStep): StepOutcome
}

/**
 * Runs a [FridayPlan] one step at a time and publishes progress for the UI.
 * Stops when the plan is complete, a step fails, or a sensitive step awaits confirmation.
 */
class FridayExecutor(private val handler: FridayStepHandler) {

    private val _plan = MutableStateFlow<FridayPlan?>(null)
    val plan: StateFlow<FridayPlan?> = _plan.asStateFlow()

    fun start(newPlan: FridayPlan) {
        _plan.value = newPlan
    }

    fun confirmSensitive() {
        _plan.update { it?.confirmSensitive() }
    }

    fun cancel() {
        _plan.value = null
    }

    suspend fun runUntilBlocked() {
        while (true) {
            val current = _plan.value ?: return
            val step = current.nextStep ?: return
            _plan.update { it?.updateStep(step.id, StepStatus.RUNNING) }

            val outcome = try {
                handler.execute(step)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                StepOutcome.Failure(error.message ?: error.javaClass.simpleName)
            }

            _plan.update { plan ->
                when (outcome) {
                    is StepOutcome.Success -> plan?.updateStep(step.id, StepStatus.DONE)
                    is StepOutcome.Failure -> plan?.updateStep(step.id, StepStatus.FAILED, outcome.reason)
                }
            }
        }
    }
}
