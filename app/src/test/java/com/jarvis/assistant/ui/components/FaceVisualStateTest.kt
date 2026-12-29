package com.jarvis.assistant.ui.components

import com.jarvis.assistant.data.model.AssistantStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class FaceVisualStateTest {

    @Test fun idleWhenNothingIsHappening() {
        assertEquals(FaceVisualState.IDLE, faceVisualStateFor(AssistantStatus.ONLINE, false, false, false))
        assertEquals(FaceVisualState.IDLE, faceVisualStateFor(AssistantStatus.STANDBY, false, false, false))
    }

    @Test fun listeningComesFromFlagOrStatus() {
        assertEquals(FaceVisualState.LISTENING, faceVisualStateFor(AssistantStatus.ONLINE, true, false, false))
        assertEquals(FaceVisualState.LISTENING, faceVisualStateFor(AssistantStatus.LISTENING, false, false, false))
    }

    @Test fun speakingAndThinkingMapCorrectly() {
        assertEquals(FaceVisualState.SPEAKING, faceVisualStateFor(AssistantStatus.ONLINE, false, false, true))
        assertEquals(FaceVisualState.THINKING, faceVisualStateFor(AssistantStatus.ONLINE, false, true, false))
        assertEquals(FaceVisualState.THINKING, faceVisualStateFor(AssistantStatus.PROCESSING, false, false, false))
    }

    @Test fun errorAndOfflineShowErrorState() {
        assertEquals(FaceVisualState.ERROR, faceVisualStateFor(AssistantStatus.ERROR, false, false, false))
        assertEquals(FaceVisualState.ERROR, faceVisualStateFor(AssistantStatus.OFFLINE, false, false, false))
    }

    @Test fun liveActivityWinsOverError() {
        // Listening or speaking should show even if the backend status is still an error.
        assertEquals(FaceVisualState.LISTENING, faceVisualStateFor(AssistantStatus.ERROR, true, false, false))
        assertEquals(FaceVisualState.SPEAKING, faceVisualStateFor(AssistantStatus.OFFLINE, false, false, true))
    }

    @Test fun labelsAreShortUppercase() {
        FaceVisualState.entries.forEach { state ->
            assertEquals(state.label.uppercase(), state.label)
        }
    }
}
