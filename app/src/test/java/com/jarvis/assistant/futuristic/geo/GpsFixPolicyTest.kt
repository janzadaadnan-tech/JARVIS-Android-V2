package com.jarvis.assistant.futuristic.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class GpsFixPolicyTest {

    private fun reading(time: Long, accuracy: Float?, provider: String = GpsFixPolicy.PROVIDER_GPS) =
        GpsCandidate(lat = 31.5, lon = 74.3, accuracyM = accuracy, timeMs = time, provider = provider)

    @Test
    fun firstReadingIsAlwaysTaken() {
        val first = reading(1_000L, 20f)
        assertEquals(first, GpsFixPolicy.better(null, first))
    }

    @Test
    fun newerReadingWithEqualOrBetterAccuracyReplacesCurrent() {
        val current = reading(1_000L, 20f)
        val newer = reading(5_000L, 15f)
        assertEquals(newer, GpsFixPolicy.better(current, newer))
    }

    @Test
    fun newerButWorseReadingDoesNotOverwriteAFreshGoodFix() {
        val current = reading(1_000L, 10f)
        val newerNoisy = reading(20_000L, 300f, GpsFixPolicy.PROVIDER_NETWORK)
        assertEquals(current, GpsFixPolicy.better(current, newerNoisy))
    }

    @Test
    fun moreAccurateReadingWinsEvenIfOlder() {
        val current = reading(10_000L, 300f, GpsFixPolicy.PROVIDER_NETWORK)
        val olderPrecise = reading(5_000L, 8f)
        assertEquals(olderPrecise, GpsFixPolicy.better(current, olderPrecise))
    }

    @Test
    fun staleCurrentFixIsReplacedByAnyNewerReading() {
        val current = reading(0L, 5f)
        val later = reading(GpsFixPolicy.STALE_FIX_MS + 1_000L, 400f, GpsFixPolicy.PROVIDER_NETWORK)
        assertEquals(later, GpsFixPolicy.better(current, later))
    }

    @Test
    fun statusReportsPermissionAndProviderProblems() {
        assertEquals(GpsState.NO_PERMISSION, GpsFixPolicy.evaluate(false, true, null, 0L).state)
        assertEquals(GpsState.LOCATION_OFF, GpsFixPolicy.evaluate(true, false, null, 0L).state)
    }

    @Test
    fun statusIsSearchingBeforeTimeoutAndTimesOutAfterwards() {
        assertEquals(GpsState.SEARCHING, GpsFixPolicy.evaluate(true, true, null, 5_000L).state)
        assertEquals(
            GpsState.NO_FIX_TIMEOUT,
            GpsFixPolicy.evaluate(true, true, null, GpsFixPolicy.NO_FIX_TIMEOUT_MS).state
        )
    }

    @Test
    fun fixStatusNamesTheSource() {
        val gps = GpsFixPolicy.evaluate(true, true, reading(1L, 5f), 0L)
        assertEquals(GpsState.FIX, gps.state)
        assertEquals("Live fix from GPS.", gps.message)

        val network = GpsFixPolicy.evaluate(true, true, reading(1L, 90f, GpsFixPolicy.PROVIDER_NETWORK), 0L)
        assertEquals("Live fix from network (approximate).", network.message)
    }
}
