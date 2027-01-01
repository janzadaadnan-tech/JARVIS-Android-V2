package com.jarvis.assistant

import com.jarvis.assistant.domain.AgentPermissionChecklist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPermissionChecklistTest {
    @Test fun microphoneAloneEnablesListeningButNotCrossAppControl() {
        val status = AgentPermissionChecklist(
            microphone = true,
            overlay = false,
            accessibility = false,
            notificationAccess = false,
            batteryUnrestricted = false
        )
        assertTrue(status.handsFreeListeningReady)
        assertFalse(status.floatingOrbReady)
        assertFalse(status.crossAppControlReady)
        assertFalse(status.recommendedSetupComplete)
        assertEquals(
            listOf("Display over other apps", "Accessibility service", "Notification access", "Battery optimization exemption"),
            status.missingItems()
        )
    }

    @Test fun allGrantedMeansRecommendedSetupComplete() {
        val status = AgentPermissionChecklist(true, true, true, true, true)
        assertTrue(status.recommendedSetupComplete)
        assertTrue(status.missingItems().isEmpty())
    }
}
