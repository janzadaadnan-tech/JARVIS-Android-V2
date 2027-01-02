package com.jarvis.assistant

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.voice.LanguageDetector
import com.jarvis.assistant.voice.VoiceAssistantManager
import com.jarvis.assistant.voice.VoiceToneEngine
import com.jarvis.assistant.voice.VoiceStyle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceSpeedAndMultilingualTest {

    @Test
    fun `detects English Urdu Hindi Roman Urdu and mixed code-switched text`() {
        assertEquals(VoiceLanguage.EN_US, LanguageDetector.detect("Tell me a short story about space."))
        assertEquals(VoiceLanguage.UR_PK, LanguageDetector.detect("آپ کیسے ہیں؟ مجھے موسم بتائیں"))
        assertEquals(VoiceLanguage.HI_IN, LanguageDetector.detect("आप कैसे हैं? आज का मौसम बताइए"))
        assertEquals(VoiceLanguage.ROMAN_URDU, LanguageDetector.detect("Aap kaise hain? Mujhe Lahore ka mausam batao"))
        assertEquals(VoiceLanguage.UR_PK, LanguageDetector.detect("میرا WiFi setting کھولو please"))
        assertEquals(VoiceLanguage.HI_IN, LanguageDetector.detect("मेरा battery status बताओ please"))
        assertNull(LanguageDetector.detect("12345 !?!"))
    }

    @Test
    fun `auto mode detects and preserves conversation language on follow ups`() {
        val turn1 = LanguageDetector.resolveConversationLanguage(
            selected = VoiceLanguage.AUTO,
            inputText = "آج لاہور کا موسم کیسا ہے؟",
            previousDetected = null
        )
        assertEquals(VoiceLanguage.UR_PK, turn1)

        // Neutral/short numeric follow-up preserves Urdu instead of flipping back to English
        val turn2 = LanguageDetector.resolveConversationLanguage(
            selected = VoiceLanguage.AUTO,
            inputText = "123",
            previousDetected = turn1
        )
        assertEquals(VoiceLanguage.UR_PK, turn2)

        // Explicit English remains English
        val explicitEn = LanguageDetector.resolveConversationLanguage(
            selected = VoiceLanguage.EN_US,
            inputText = "Tell me the time",
            previousDetected = VoiceLanguage.UR_PK
        )
        assertEquals(VoiceLanguage.EN_US, explicitEn)
    }

    @Test
    fun `speech recognizer tags never pass raw auto or ur-Latn and provide fallbacks`() {
        assertEquals("en-US", LanguageDetector.speechRecognizerTag(VoiceLanguage.EN_US))
        assertEquals("ur-PK", LanguageDetector.speechRecognizerTag(VoiceLanguage.UR_PK))
        assertEquals("ur-PK", LanguageDetector.speechRecognizerTag(VoiceLanguage.ROMAN_URDU))
        assertEquals("hi-IN", LanguageDetector.speechRecognizerTag(VoiceLanguage.HI_IN))
        assertEquals("ur-PK", LanguageDetector.speechRecognizerTag(VoiceLanguage.AUTO, VoiceLanguage.UR_PK))
        assertEquals("hi-IN", LanguageDetector.speechRecognizerTag(VoiceLanguage.AUTO, VoiceLanguage.HI_IN))
        assertEquals("en-US", LanguageDetector.speechRecognizerTag(VoiceLanguage.AUTO, null, Locale.US))
        assertEquals("ur-PK", LanguageDetector.speechRecognizerTag(VoiceLanguage.AUTO, null, Locale.forLanguageTag("ur-PK")))
        assertEquals("hi-IN", LanguageDetector.speechRecognizerTag(VoiceLanguage.AUTO, null, Locale.forLanguageTag("hi-IN")))

        assertEquals(listOf("en-IN", "en-US"), LanguageDetector.speechRecognizerFallbackTags("ur-PK"))
        assertEquals(listOf("en-IN", "en-US"), LanguageDetector.speechRecognizerFallbackTags("hi-IN"))
    }

    @Test
    fun `TTS locale chain prioritizes actual script of reply text`() {
        val urduChain = LanguageDetector.resolveTtsLocaleChain("السلام علیکم۔ جاروس تیار ہے۔", VoiceLanguage.EN_US)
        assertEquals("ur", urduChain.first().language)

        val hindiChain = LanguageDetector.resolveTtsLocaleChain("नमस्ते। जार्विस तैयार है।", VoiceLanguage.EN_US)
        assertEquals("hi", hindiChain.first().language)

        val romanChain = LanguageDetector.resolveTtsLocaleChain("Assalam-o-Alaikum. JARVIS tayyar hai.", VoiceLanguage.UR_PK)
        assertEquals("en", romanChain.first().language)
        assertEquals("IN", romanChain.first().country)

        val enChain = LanguageDetector.resolveTtsLocaleChain("All systems are operational.", VoiceLanguage.EN_US)
        assertEquals(Locale.US, enChain.first())
    }

    @Test
    fun `chat payload includes language stream and fastVoice flags`() {
        val payload = JarvisApiClient.buildRequestPayload(
            history = listOf(ChatMessage(role = ChatRole.USER, content = "Hello Jarvis")),
            memoryContext = "User prefers concise answers",
            language = "ur",
            stream = true,
            fastVoice = true
        )
        assertNotNull(payload)
        val json = JSONObject(payload!!)
        assertEquals("ur", json.getString("language"))
        assertTrue(json.getBoolean("stream"))
        assertTrue(json.getBoolean("fastVoice"))

        val invalidLangPayload = JarvisApiClient.buildRequestPayload(
            history = listOf(ChatMessage(role = ChatRole.USER, content = "Hello")),
            memoryContext = null,
            language = "invalid-code"
        )
        assertFalse(JSONObject(invalidLangPayload!!).has("language"))
    }

    @Test
    fun `SSE line parser handles delta done error and sentinel cleanly`() {
        val delta = JarvisApiClient.parseSseDataLine("""data: {"delta":"Hello, "}""")
        assertEquals("Hello, ", delta?.delta)
        assertFalse(delta?.done == true)

        val done = JarvisApiClient.parseSseDataLine("""data: {"done":true,"reply":"Hello, Sir."}""")
        assertTrue(done?.done == true)
        assertEquals("Hello, Sir.", done?.reply)

        val err = JarvisApiClient.parseSseDataLine("""data: {"error":"Rate limit reached","done":true}""")
        assertEquals("Rate limit reached", err?.error)

        val sentinel = JarvisApiClient.parseSseDataLine("data: [DONE]")
        assertTrue(sentinel?.done == true)
        assertNull(JarvisApiClient.parseSseDataLine("data: {malformed"))
    }

    @Test
    fun `parseTtsError flags upstream HTTP 402 as notConfigured so client stops stalling`() {
        val body = """{"error":"Voice synthesis request failed.","status":402}"""
        val err = JarvisApiClient.parseTtsError(502, body)
        assertTrue("Expected notConfigured=true for upstream 402", err.notConfigured)
        assertTrue(err.message.contains("402"))
    }

    @Test
    fun `VoiceAssistantManager handles all 5 language modes and cooldown safely`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = VoiceAssistantManager(
            context = app,
            onRecognizedText = {},
            onVoiceError = {}
        )
        VoiceLanguage.entries.forEach { lang ->
            manager.configureVoice(lang, rate = 1.0f, pitch = 1.0f, useCustomVoice = true)
            manager.setLastDetectedLanguage(lang)
        }
        assertFalse(manager.isDynamicTtsCoolingDown())
        manager.resetDynamicTtsCooldown()
        assertFalse(manager.isDynamicTtsCoolingDown())
        manager.destroy()
    }
    @Test
    fun `ordinary conversation defaults to friendly voice tone while urgent and calm cues remain distinct`() {
        assertEquals(VoiceStyle.FRIENDLY, VoiceToneEngine.detectStyleForText("I wanted to tell you something"))
        assertEquals(VoiceStyle.SERIOUS, VoiceToneEngine.detectStyleForText("There is an emergency"))
        assertEquals(VoiceStyle.CALM, VoiceToneEngine.detectStyleForText("Please help me relax"))
    }

}
