package com.jarvis.assistant.futuristic.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoRoutingTest {

    private val home = SavedLocation("home", "Home", 31.5000, 74.3000, radiusM = 200.0)

    @Test
    fun enterAndExitUseHysteresisSoBoundaryJitterDoesNotFlap() {
        val tracker = GeofenceTracker(listOf(home))
        // Baseline inside: no event.
        assertTrue(tracker.onLocation(31.5000, 74.3000, 1L, accuracyM = 5f).isEmpty())
        // About 211 m away: outside the 200 m radius but inside radius + 20 m buffer. Still inside.
        assertTrue(tracker.onLocation(31.5019, 74.3000, 2L, accuracyM = 5f).isEmpty())
        // About 278 m away: clearly outside. EXIT.
        val exit = tracker.onLocation(31.5025, 74.3000, 3L, accuracyM = 5f)
        assertEquals(listOf(GeofenceTransition.EXIT), exit.map { it.transition })
    }

    @Test
    fun readingsWorseThanTwiceTheRadiusAreIgnored() {
        val tracker = GeofenceTracker(listOf(home))
        assertTrue(tracker.onLocation(31.5000, 74.3000, 1L, accuracyM = 5f).isEmpty())
        // Accuracy ±500 m is too coarse to judge a 200 m fence: no event.
        assertTrue(tracker.onLocation(31.6000, 74.3000, 2L, accuracyM = 500f).isEmpty())
        // A precise reading far away does produce EXIT.
        val exit = tracker.onLocation(31.6000, 74.3000, 3L, accuracyM = 5f)
        assertEquals(listOf(GeofenceTransition.EXIT), exit.map { it.transition })
    }

    @Test
    fun durationIsRoundedToMinutesAndNeverShowsZero() {
        assertEquals("under 1 min", OsrmRouteClient.formatDuration(20.0))
        assertEquals("2 min", OsrmRouteClient.formatDuration(90.0))
        assertEquals("1 h 5 min", OsrmRouteClient.formatDuration(3900.0))
    }

    @Test
    fun osrmParseReadsDistanceAndDuration() {
        val result = OsrmRouteClient.parse(
            """{"code":"Ok","routes":[{"distance":4321.5,"duration":610.0}]}"""
        )
        assertTrue(result is RouteResult.Success)
        val summary = (result as RouteResult.Success).summary
        assertEquals(4321.5, summary.distanceMeters, 0.001)
        assertEquals(610.0, summary.durationSeconds, 0.001)
    }

    @Test
    fun osrmParseReportsEmptyOrBrokenResponsesAsFailures() {
        assertTrue(OsrmRouteClient.parse("""{"code":"Ok","routes":[]}""") is RouteResult.Failure)
        assertTrue(OsrmRouteClient.parse("""{"code":"NoRoute","routes":[]}""") is RouteResult.Failure)
        assertTrue(OsrmRouteClient.parse("not json") is RouteResult.Failure)
    }
}
