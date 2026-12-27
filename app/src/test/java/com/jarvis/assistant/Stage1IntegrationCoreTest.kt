package com.jarvis.assistant

import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.friday.FridayExecutor
import com.jarvis.assistant.friday.FridayPlan
import com.jarvis.assistant.friday.FridayPlanFactory
import com.jarvis.assistant.friday.PlanStep
import com.jarvis.assistant.friday.SensitiveAction
import com.jarvis.assistant.friday.StepOutcome
import com.jarvis.assistant.friday.StepStatus
import com.jarvis.assistant.futuristic.geo.LiveTrafficStatus
import com.jarvis.assistant.futuristic.geo.OsrmRouteClient
import com.jarvis.assistant.futuristic.geo.RouteResult
import com.jarvis.assistant.futuristic.geo.SavedLocation
import com.jarvis.assistant.futuristic.geo.SavedLocationStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage1IntegrationCoreTest {

    private fun steps(vararg ids: Int, sensitive: SensitiveAction? = null) = ids.map {
        PlanStep(id = it, title = "step $it", sensitiveAction = sensitive)
    }

    @Test
    fun executorStopsAfterFailedStep() = runBlocking {
        val executor = FridayExecutor { step ->
            if (step.id == 2) StepOutcome.Failure("app not installed") else StepOutcome.Success
        }
        executor.start(FridayPlan("three steps", steps(1, 2, 3)))
        executor.runUntilBlocked()

        val plan = executor.plan.value!!
        assertEquals(StepStatus.DONE, plan.steps[0].status)
        assertEquals(StepStatus.FAILED, plan.steps[1].status)
        assertEquals("app not installed", plan.steps[1].error)
        assertEquals(StepStatus.PENDING, plan.steps[2].status)
        assertTrue(plan.hasFailed)
    }

    @Test
    fun executorTurnsExceptionIntoFailure() = runBlocking {
        val executor = FridayExecutor { throw IllegalStateException("boom") }
        executor.start(FridayPlan("one", steps(1)))
        executor.runUntilBlocked()
        assertEquals(StepStatus.FAILED, executor.plan.value!!.steps[0].status)
        assertEquals("boom", executor.plan.value!!.steps[0].error)
    }

    @Test
    fun sensitiveStepWaitsForConfirmation() = runBlocked {
        var calls = 0
        val executor = FridayExecutor {
            calls++
            StepOutcome.Success
        }
        executor.start(FridayPlan("send", steps(1, sensitive = SensitiveAction.SEND_MESSAGE)))

        executor.runUntilBlocked()
        assertEquals(0, calls)
        assertEquals(StepStatus.PENDING, executor.plan.value!!.steps[0].status)

        executor.confirmSensitive()
        executor.runUntilBlocked()
        assertEquals(1, calls)
        assertEquals(StepStatus.DONE, executor.plan.value!!.steps[0].status)
    }

    @Test
    fun cancelClearsPlan() = runBlocking {
        val executor = FridayExecutor { StepOutcome.Success }
        executor.start(FridayPlan("x", steps(1)))
        executor.cancel()
        assertNull(executor.plan.value)
        executor.runUntilBlocked()
        assertNull(executor.plan.value)
    }

    @Test
    fun sensitiveMappingCoversOnlyRealSideEffects() {
        assertEquals(
            SensitiveAction.SEND_MESSAGE,
            FridayPlanFactory.sensitiveFor(ParsedCommand.SendWhatsApp("Ali", "hi"))
        )
        assertEquals(SensitiveAction.PLACE_CALL, FridayPlanFactory.sensitiveFor(ParsedCommand.CallContact("Ali")))
        assertNull(FridayPlanFactory.sensitiveFor(ParsedCommand.OpenCamera))
        assertTrue(FridayPlanFactory.isUnsupported(ParsedCommand.None))
    }

    @Test
    fun osrmUrlUsesLonLatOrder() {
        val url = OsrmRouteClient("https://router.project-osrm.org/").buildUrl(31.5204, 74.3587, 33.6844, 73.0479)
        assertEquals(
            "https://router.project-osrm.org/route/v1/driving/74.3587,31.5204;73.0479,33.6844?overview=false",
            url
        )
    }

    @Test
    fun osrmParsesSuccessfulRoute() {
        val result = OsrmRouteClient.parse(
            """{"code":"Ok","routes":[{"distance":1234.5,"duration":321.0}]}"""
        )
        assertTrue(result is RouteResult.Success)
        val summary = (result as RouteResult.Success).summary
        assertEquals(1234.5, summary.distanceMeters, 1e-9)
        assertEquals(321.0, summary.durationSeconds, 1e-9)
    }

    @Test
    fun osrmReportsNoRouteAndMalformedResponses() {
        assertTrue(OsrmRouteClient.parse("""{"code":"NoRoute","routes":[]}""") is RouteResult.Failure)
        assertTrue(OsrmRouteClient.parse("not json") is RouteResult.Failure)
    }

    @Test
    fun trafficLabelIsExplicitlyUnavailable() {
        assertEquals("LIVE TRAFFIC UNAVAILABLE", LiveTrafficStatus.UNAVAILABLE_LABEL)
    }

    @Test
    fun savedLocationsRoundTripAndSkipInvalidEntries() {
        val home = SavedLocation("home", "Home", 31.5, 74.3, 150.0)
        val office = SavedLocation("office", "Office", 31.52, 74.35, 80.0)
        val raw = SavedLocationStore.serialize(listOf(home, office))
        assertEquals(listOf(home, office), SavedLocationStore.deserialize(raw))

        val withBadEntry = """[{"id":"bad","name":"Bad","lat":200,"lon":0,"radiusM":10},
            {"id":"home","name":"Home","lat":31.5,"lon":74.3,"radiusM":150}]"""
        assertEquals(listOf(home), SavedLocationStore.deserialize(withBadEntry))
        assertTrue(SavedLocationStore.deserialize(null).isEmpty())
    }

    private fun runBlocked(block: suspend () -> Unit) = runBlocking { block() }
}
