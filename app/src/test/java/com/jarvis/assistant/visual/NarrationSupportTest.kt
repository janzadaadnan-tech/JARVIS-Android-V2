package com.jarvis.assistant.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test fun rewritePromptCarriesTheEnglishNarrationAndAsksForRomanUrdu() {
        val prompt = NarrationSupport.romanUrduRewritePrompt("The valley wakes at dawn.")
        assertTrue(prompt.contains("Roman Urdu"))
        assertTrue(prompt.contains("Keep every fact"))
        assertTrue(prompt.endsWith("The valley wakes at dawn."))
    }

    @Test fun scriptPromptAsksForRomanUrduNarration() {
        val prompt = SceneScriptParser.buildPrompt("dinosaurs")
        assertTrue(prompt.contains("NARRATION:"))
        assertTrue(prompt.contains("Roman Urdu"))
    }

    @Test fun cacheKeyChangesWhenSpokenTextChanges() {
        val english = NarrationSupport.cacheKey("scene-1", "The valley wakes at dawn.")
        val urdu = NarrationSupport.cacheKey("scene-1", "Valley subah jagti hai.")
        assertNotEquals(english, urdu)
        assertEquals(NarrationSupport.cacheKey("scene-1", "Same text"), NarrationSupport.cacheKey("scene-1", "Same text"))
    }

    @Test fun onlyTheAdamVoiceSourceIsAccepted() {
        assertTrue(NarrationSupport.isAdamVoice("elevenlabs-dynamic"))
        assertFalse(NarrationSupport.isAdamVoice("azure"))
        assertFalse(NarrationSupport.isAdamVoice("android-tts"))
        assertFalse(NarrationSupport.isAdamVoice(null))
    }

    @Test fun wrongVoiceMessageNamesTheSourceAndSaysNothingPlayed() {
        val message = NarrationSupport.wrongVoiceMessage("azure")
        assertTrue(message.contains("azure"))
        assertTrue(message.contains("Nothing was played"))
    }

    @Test fun quotaErrorIsExplainedWithoutClaimingTheCodeCanFixIt() {
        val message = NarrationSupport.describeTtsError("ElevenLabs character quota exceeded. Top up credits.")
        assertTrue(message.contains("quota"))
        assertTrue(message.contains("cannot restore credits"))
    }

    @Test fun credentialAndRateLimitErrorsGetClearMessages() {
        assertTrue(NarrationSupport.describeTtsError("ElevenLabs returned 401").contains("credentials"))
        assertTrue(NarrationSupport.describeTtsError("status 429 from upstream").contains("rate limiting"))
    }

    @Test fun unknownErrorKeepsTheRawReason() {
        assertEquals(
            "Narration could not be made: something odd happened",
            NarrationSupport.describeTtsError("something odd happened")
        )
    }
}
