package com.jarvis.assistant.visual

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrationSupportTest {

    @Test fun everydayRomanUrduNarrationIsDetected() {
        assertTrue(NarrationSupport.isRomanUrdu("Ab hum dekhte hain ke dinosaurs kis tarah zameen par rehte thay."))
        assertTrue(NarrationSupport.isRomanUrdu("Yeh river ka paani bohat thanda hai aur sauropods wahan aate hain."))
    }

    @Test fun englishNarrationIsNotRomanUrdu() {
        assertFalse(NarrationSupport.isRomanUrdu("Now let us see how dinosaurs lived on the land."))
        assertFalse(NarrationSupport.isRomanUrdu("The herd moves toward the water and the sun rises over the valley."))
    }

    @Test fun veryShortOrEmptyTextIsNotRomanUrdu() {
        assertFalse(NarrationSupport.isRomanUrdu(""))
        assertFalse(NarrationSupport.isRomanUrdu("Ab hum chalein"))
    }

    @Test fun scriptPromptAsksForRomanUrduNarration() {
        val prompt = SceneScriptParser.buildPrompt("dinosaurs")
        assertTrue(prompt.contains("NARRATION:"))
        assertTrue(prompt.contains("Roman Urdu"))
    }
}
