package com.jarvis.assistant

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.network.TtsResult
import com.jarvis.assistant.voice.CustomVoiceCatalog
import com.jarvis.assistant.voice.DynamicTtsChunker
import com.jarvis.assistant.voice.VoiceAssistantManager
import com.jarvis.assistant.voice.VoiceSourcePlan
import com.jarvis.assistant.voice.VoiceSourceSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ElevenLabsDynamicTtsTest {

    @Test
    fun `tts read timeout covers worker timeout so long ElevenLabs replies do not abort early`() {
        assertTrue(
            "TTS_READ_TIMEOUT_MS (${JarvisConfig.TTS_READ_TIMEOUT_MS}) should be >= 20000ms",
            JarvisConfig.TTS_READ_TIMEOUT_MS >= 20_000
        )
    }

    @Test
    fun `distinct AI replies never match prerecorded jarvis_voice greeting clip`() {
        val replies = listOf(
            "Islamabad is the capital of Pakistan.",
            "Hello! Main JARVIS hoon aur aaj Lahore mein mausam 28 degree hai.",
            "Your battery level is 82 percent and Wi-Fi is connected.",
            "Quantum entanglement links particles across distance.",
            "Welcome back! I am JARVIS, and here is your detailed morning briefing: " +
                "stocks are steady, traffic on Ring Road is light, and rain is forecast tonight. ".repeat(3)
        )
        replies.forEach { reply ->
            assertNull("Dynamic AI reply must not match local MP3: $reply", CustomVoiceCatalog.findClipForText(reply))
            assertEquals(
                VoiceSourcePlan.DYNAMIC_ELEVENLABS,
                VoiceSourceSelector.select(
                    customVoiceEnabled = true,
                    hasMatchingLocalClip = false,
                    canAttemptDynamicTts = true
                )
            )
        }
    }

    @Test
    fun `dynamic chunker preserves full text for long replies without truncation`() {
        val sentence = "This is a complete dynamic sentence spoken by JARVIS via ElevenLabs. "
        val longReply = sentence.repeat(35).trim()
        assertTrue(longReply.length > JarvisConfig.MAX_TTS_TEXT_LENGTH)

        val chunks = DynamicTtsChunker.chunk(longReply, JarvisConfig.MAX_TTS_TEXT_LENGTH)
        assertTrue("Expected multiple chunks for ${longReply.length} chars", chunks.size >= 2)
        chunks.forEach { chunk ->
            assertTrue("Chunk exceeded max length: ${chunk.length}", chunk.length <= JarvisConfig.MAX_TTS_TEXT_LENGTH)
            assertTrue(chunk.isNotBlank())
        }
        assertEquals(
            longReply.replace(Regex("\\s+"), " "),
            chunks.joinToString(" ").replace(Regex("\\s+"), " ")
        )
    }

    @Test
    fun `multiple distinct AI responses each invoke dynamic ElevenLabs provider with unique text`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val requestedTexts = CopyOnWriteArrayList<String>()
        val latch = CountDownLatch(3)

        val manager = VoiceAssistantManager(
            context = app,
            onRecognizedText = {},
            onVoiceError = {},
            isDynamicTtsAvailable = { true },
            dynamicTtsStyledProvider = { text, _, _ ->
                requestedTexts.add(text)
                latch.countDown()
                TtsResult.Error("Simulated offline for isolated call verification")
            }
        )
        manager.configureVoice(VoiceLanguage.EN_US, rate = 1.0f, pitch = 1.0f, useCustomVoice = true)

        val aiReplies = listOf(
            "Hello, main JARVIS hoon, aapka personal AI assistant. Aaj weather clear hai.",
            "The distance to the Moon is approximately 384,400 kilometers.",
            "Aapka reminder set kar diya gaya hai shaam 6 baje ke liye."
        )

        aiReplies.forEachIndexed { idx, reply ->
            // allowLocalClipMatch=false guarantees even greeting-like live AI replies hit dynamic TTS
            manager.speak(
                text = reply,
                language = VoiceLanguage.AUTO,
                messageId = "msg_$idx",
                allowLocalClipMatch = false
            )
            Thread.sleep(60)
            shadowOf(Looper.getMainLooper()).idle()
        }

        assertTrue("Expected dynamic TTS provider to be called 3 times", latch.await(5, TimeUnit.SECONDS))
        assertEquals(aiReplies, requestedTexts)
        assertFalse("Transient errors must not trigger permanent cooldown", manager.isDynamicTtsCoolingDown())
        manager.destroy()
    }

    @Test
    fun `http 402 and 401 trigger cooldown and recover immediately on reset`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val calls = CopyOnWriteArrayList<String>()
        val firstFallbackLatch = CountDownLatch(1)
        val retryFallbackLatch = CountDownLatch(1)
        val thirdFallbackLatch = CountDownLatch(1)
        val fallbackEvents = CopyOnWriteArrayList<String>()

        val manager = VoiceAssistantManager(
            context = app,
            onRecognizedText = {},
            onVoiceError = { msg ->
                fallbackEvents.add(msg)
                when (fallbackEvents.size) {
                    1 -> firstFallbackLatch.countDown()
                    2 -> retryFallbackLatch.countDown()
                    else -> thirdFallbackLatch.countDown()
                }
            },
            isDynamicTtsAvailable = { true },
            dynamicTtsStyledProvider = { text, _, _ ->
                calls.add(text)
                when (calls.size) {
                    1 -> TtsResult.Error("ElevenLabs quota exhausted (HTTP 402)", notConfigured = true)
                    2 -> TtsResult.Error("ElevenLabs API key rejected (HTTP 401)", notConfigured = true)
                    else -> TtsResult.Error("Simulated transient error after reset")
                }
            }
        )
        manager.configureVoice(VoiceLanguage.EN_US, rate = 1.0f, pitch = 1.0f, useCustomVoice = true)

        // 1) HTTP 402 sets cooldown before fallback callback executes on Main looper.
        manager.speak("First dynamic reply", VoiceLanguage.EN_US, notifyFallback = true, allowLocalClipMatch = false)
        assertTrue(
            "Timed out waiting for HTTP 402 fallback callback",
            awaitWithMainLooper(firstFallbackLatch, 3_000)
        )
        assertTrue("Expected cooldown after HTTP 402", manager.isDynamicTtsCoolingDown())

        // While cooling down, second reply falls straight to Android TTS without stalling on /tts
        manager.speak("Second reply during cooldown", VoiceLanguage.EN_US, notifyFallback = true, allowLocalClipMatch = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, calls.size)

        // 2) Resetting cooldown re-enables dynamic ElevenLabs immediately; verify HTTP 401 also triggers cooldown.
        manager.resetDynamicTtsCooldown()
        assertFalse(manager.isDynamicTtsCoolingDown())
        manager.speak("Third reply triggers 401", VoiceLanguage.EN_US, notifyFallback = true, allowLocalClipMatch = false)
        assertTrue(
            "Timed out waiting for HTTP 401 fallback callback",
            awaitWithMainLooper(retryFallbackLatch, 3_000)
        )
        assertEquals(2, calls.size)
        assertTrue("Expected cooldown after HTTP 401", manager.isDynamicTtsCoolingDown())

        // 3) Reset again and confirm recovery invokes dynamic provider immediately.
        manager.resetDynamicTtsCooldown()
        assertFalse(manager.isDynamicTtsCoolingDown())
        manager.speak("Fourth reply after reset", VoiceLanguage.EN_US, notifyFallback = true, allowLocalClipMatch = false)
        assertTrue(
            "Timed out waiting for post-reset fallback callback",
            awaitWithMainLooper(thirdFallbackLatch, 3_000)
        )
        assertEquals(3, calls.size)
        assertFalse("Transient error must not re-enable cooldown", manager.isDynamicTtsCoolingDown())
        manager.destroy()
    }

    private fun awaitWithMainLooper(latch: CountDownLatch, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        val mainLooper = shadowOf(Looper.getMainLooper())
        while (System.currentTimeMillis() < deadline) {
            mainLooper.idle()
            if (latch.await(20, TimeUnit.MILLISECONDS)) {
                return true
            }
        }
        mainLooper.idle()
        return latch.count == 0L
    }

    @Test
    fun `disable ElevenLabs toggle always routes to Android TTS without calling provider`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var providerCalls = 0
        val manager = VoiceAssistantManager(
            context = app,
            onRecognizedText = {},
            onVoiceError = {},
            isDynamicTtsAvailable = { true },
            dynamicTtsStyledProvider = { _, _, _ ->
                providerCalls++
                TtsResult.Success(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 0, 0))
            }
        )
        manager.configureVoice(VoiceLanguage.EN_US, rate = 1.0f, pitch = 1.0f, useCustomVoice = false)
        manager.speak("Should use Android TTS only.", VoiceLanguage.EN_US, allowLocalClipMatch = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, providerCalls)
        manager.destroy()
    }

    @Test
    fun `parseTtsError classifies 401 402 403 404 429 503 and 504 accurately`() {
        assertTrue(JarvisApiClient.parseTtsError(502, """{"error":"Bad key","status":401}""").notConfigured)
        assertTrue(JarvisApiClient.parseTtsError(502, """{"error":"Forbidden","status":403}""").notConfigured)
        assertTrue(JarvisApiClient.parseTtsError(502, """{"error":"Quota","status":402}""").notConfigured)
        assertTrue(JarvisApiClient.parseTtsError(404, """{"error":"Missing"}""").notConfigured)
        assertTrue(JarvisApiClient.parseTtsError(503, """{"error":"Unconfigured"}""").notConfigured)
        assertFalse(JarvisApiClient.parseTtsError(429, """{"error":"Rate limit"}""").notConfigured)
        assertFalse(JarvisApiClient.parseTtsError(504, """{"error":"Timeout"}""").notConfigured)
    }

    @Test
    fun `TtsResult Success carries X-Voice-Source metadata with elevenlabs default`() {
        val defaultRes = TtsResult.Success(byteArrayOf(1, 2, 3))
        assertEquals("elevenlabs-dynamic", defaultRes.voiceSource)
        val azureRes = TtsResult.Success(byteArrayOf(1, 2, 3), voiceSource = "azure-speech")
        assertEquals("azure-speech", azureRes.voiceSource)
    }
}
