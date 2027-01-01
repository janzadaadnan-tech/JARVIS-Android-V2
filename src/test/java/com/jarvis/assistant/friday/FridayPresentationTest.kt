package com.jarvis.assistant.friday

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FridayPresentationTest {

    private fun plan(vararg steps: PlanStep, confirmed: Boolean = false) =
        FridayPlan(goal = "goal", steps = steps.toList(), confirmedSensitive = confirmed)

    @Test
    fun confirmationListsPendingSensitiveSteps() {
        val p = plan(
            PlanStep(1, "message Ali", SensitiveAction.SEND_MESSAGE),
            PlanStep(2, "open maps")
        )
        assertEquals(
            "Confirm before FRIDAY runs these: message Ali (sends a message)",
            FridayPresentation.confirmationPrompt(p)
        )
    }

    @Test
    fun noConfirmationWhenNothingSensitiveOrAlreadyConfirmed() {
        assertNull(FridayPresentation.confirmationPrompt(plan(PlanStep(1, "open maps"))))
        val confirmed = plan(PlanStep(1, "call Ali", SensitiveAction.PLACE_CALL), confirmed = true)
        assertNull(FridayPresentation.confirmationPrompt(confirmed))
    }

    @Test
    fun progressSummaryReportsFailureHonestly() {
        val p = plan(PlanStep(1, "a"), PlanStep(2, "b", status = StepStatus.FAILED, error = "app missing"))
        assertEquals("Stopped at step 2 of 2: app missing", FridayPresentation.progressSummary(p))
    }

    @Test
    fun progressSummaryReportsCompletionAndProgress() {
        val done = plan(PlanStep(1, "a", status = StepStatus.DONE), PlanStep(2, "b", status = StepStatus.DONE))
        assertEquals("All 2 steps completed", FridayPresentation.progressSummary(done))

        val partial = plan(PlanStep(1, "a", status = StepStatus.DONE), PlanStep(2, "b"))
        assertEquals("1 of 2 steps done", FridayPresentation.progressSummary(partial))
    }

    @Test
    fun progressSummaryWaitsForConfirmation() {
        val p = plan(PlanStep(1, "call", SensitiveAction.PLACE_CALL))
        assertEquals(
            "Waiting for your confirmation (0 of 1 done)",
            FridayPresentation.progressSummary(p)
        )
    }

    @Test
    fun personaPrefaceNamesFridayAndForbidsFakeSuccess() {
        assertTrue(FridayPresentation.PERSONA_PREFACE.contains("FRIDAY"))
        assertTrue(FridayPresentation.PERSONA_PREFACE.contains("Never say an action ran"))
    }
}
