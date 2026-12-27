package com.jarvis.assistant

import com.jarvis.assistant.friday.FridayPlan
import com.jarvis.assistant.friday.PlanStep
import com.jarvis.assistant.friday.SensitiveAction
import com.jarvis.assistant.friday.StepStatus
import com.jarvis.assistant.futuristic.geo.GeoMath
import com.jarvis.assistant.futuristic.geo.GeofenceTracker
import com.jarvis.assistant.futuristic.geo.GeofenceTransition
import com.jarvis.assistant.futuristic.geo.SavedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class GlobalMapAndFridayCoreTest {

    @Test
    fun haversineMatchesKnownDistance() {
        // Lahore (31.5204, 74.3587) to Islamabad (33.6844, 73.0479) is roughly 270 km in a straight line.
        val meters = GeoMath.distanceMeters(31.5204, 74.3587, 33.6844, 73.0479)
        assertTrue("distance was $meters", meters in 265_000.0..275_000.0)
    }

    @Test
    fun samePointIsZeroDistance() {
        assertEquals(0.0, GeoMath.distanceMeters(10.0, 20.0, 10.0, 20.0), 1e-6)
    }

    @Test
    fun invalidCoordinatesAreRejected() {
        assertFalse(GeoMath.isValidCoordinate(91.0, 0.0))
        assertFalse(GeoMath.isValidCoordinate(0.0, 181.0))
        assertFalse(GeoMath.isValidCoordinate(Double.NaN, 0.0))
    }

    @Test
    fun savedLocationRejectsNonPositiveRadius() {
        assertThrows(IllegalArgumentException::class.java) {
            SavedLocation("home", "Home", 31.5, 74.3, 0.0)
        }
    }

    @Test
    fun geofenceFiresOnlyOnBoundaryCrossing() {
        val home = SavedLocation("home", "Home", 31.5000, 74.3000, radiusM = 200.0)
        val tracker = GeofenceTracker(listOf(home))

        // First fix far away: baseline only, no event.
        assertTrue(tracker.onLocation(31.6000, 74.3000, 1L).isEmpty())
        // Move inside the fence: ENTER.
        val enter = tracker.onLocation(31.5000, 74.3000, 2L)
        assertEquals(listOf(GeofenceTransition.ENTER), enter.map { it.transition })
        // Still inside: nothing new.
        assertTrue(tracker.onLocation(31.5001, 74.3000, 3L).isEmpty())
        // Leave: EXIT.
        val exit = tracker.onLocation(31.6000, 74.3000, 4L)
        assertEquals(listOf(GeofenceTransition.EXIT), exit.map { it.transition })
        assertEquals("home", exit.first().locationId)
    }

    private fun step(id: Int, sensitive: SensitiveAction? = null) =
        PlanStep(id = id, title = "step $id", sensitiveAction = sensitive)

    @Test
    fun planRunsStepsInOrder() {
        var plan = FridayPlan("open notes", listOf(step(1), step(2)))
        assertEquals(1, plan.nextStep?.id)
        plan = plan.updateStep(1, StepStatus.DONE)
        assertEquals(2, plan.nextStep?.id)
        plan = plan.updateStep(2, StepStatus.DONE)
        assertTrue(plan.isComplete)
        assertNull(plan.nextStep)
    }

    @Test
    fun failedStepHaltsPlan() {
        var plan = FridayPlan("two steps", listOf(step(1), step(2)))
        plan = plan.updateStep(1, StepStatus.FAILED, error = "app not installed")
        assertTrue(plan.hasFailed)
        assertNull(plan.nextStep)
        assertEquals("app not installed", plan.steps[0].error)
    }

    @Test
    fun sensitiveStepBlocksUntilConfirmed() {
        val plan = FridayPlan("message mom", listOf(step(1, SensitiveAction.SEND_MESSAGE)))
        assertTrue(plan.requiresConfirmation)
        assertNull(plan.nextStep)

        val confirmed = plan.confirmSensitive()
        assertFalse(confirmed.requiresConfirmation)
        assertEquals(1, confirmed.nextStep?.id)
    }

    @Test
    fun nonSensitivePlanNeverRequiresConfirmation() {
        val plan = FridayPlan("open maps", listOf(step(1), step(2)))
        assertFalse(plan.requiresConfirmation)
    }

    @Test
    fun duplicateStepIdsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            FridayPlan("bad", listOf(step(1), step(1)))
        }
    }

    @Test
    fun progressCountsCompletedSteps() {
        var plan = FridayPlan("three", listOf(step(1), step(2), step(3)))
        plan = plan.updateStep(1, StepStatus.DONE)
        assertEquals(1, plan.completedCount)
    }
}
