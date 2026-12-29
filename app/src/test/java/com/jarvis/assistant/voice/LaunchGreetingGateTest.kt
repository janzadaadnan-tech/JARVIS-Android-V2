package com.jarvis.assistant.voice

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LaunchGreetingGateTest {

    @Before fun reset() = LaunchGreetingGate.resetForTests()
    @After fun cleanup() = LaunchGreetingGate.resetForTests()

    @Test fun greetingClaimedOnlyOncePerProcess() {
        assertTrue(LaunchGreetingGate.tryClaim())
        // Returning to the home screen or recreating the activity must not play it again.
        assertFalse(LaunchGreetingGate.tryClaim())
        assertFalse(LaunchGreetingGate.tryClaim())
    }

    @Test fun greetingTextIsTheRequestedWording() {
        assertEquals("Welcome back, Boss.", LaunchGreetingGate.GREETING_TEXT)
    }
}
