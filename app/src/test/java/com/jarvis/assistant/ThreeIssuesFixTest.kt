package com.jarvis.assistant

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.intelligence.LiveIntelDetector
import com.jarvis.assistant.network.IntelResult
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.voice.ContinuousListeningService
import com.jarvis.assistant.voice.HandsFreeStateMachine
import com.jarvis.assistant.voice.ListeningState
import com.jarvis.assistant.voice.WakeWordDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThreeIssuesFixTest {

    // ---- Issue 1: Wake Word ----

    @Test
    fun `wake word extracts inline Phone Settings command and handles variants`() {
        val hey = WakeWordDetector.detect("Hey Jarvis")
        assertTrue(hey.detected)
        assertEquals("", hey.trailingCommand)

        val inline = WakeWordDetector.detect("Jarvis phone settings")
        assertTrue(inline.detected)
        assertEquals("phone settings", inline.trailingCommand)

        val roman = WakeWordDetector.detect("Oye jarves phone settings kholo")
        assertTrue(roman.detected)
        assertEquals("phone settings kholo", roman.trailingCommand)

        val unrelated = WakeWordDetector.detect("Please set a reminder for tomorrow")
        assertFalse(unrelated.detected)
    }

    @Test
    fun `hands free state machine handles inline wake TTS pause and cooldown safely`() {
        var now = 5_000L
        val sm = HandsFreeStateMachine(wakeCooldownMs = 2_500L, clock = { now })

        assertTrue(sm.onWakeWordDetected(hasInlineCommand = true))
        assertEquals(ListeningState.PROCESSING, sm.state)

        // Duplicate trigger rejected during cooldown
        now += 1_000L
        assertFalse(sm.onWakeWordDetected(hasInlineCommand = false))

        sm.onTtsStarted()
        assertEquals(ListeningState.RESPONDING, sm.state)
        assertFalse(sm.canStartBackgroundMic())

        sm.onTtsFinished()
        assertEquals(ListeningState.IDLE, sm.state)
        assertTrue(sm.canStartBackgroundMic())
    }

    @Test
    fun `continuous listening service resets engineMode to Inactive on destroy`() {
        val controller = Robolectric.buildService(ContinuousListeningService::class.java).create()
        val service = controller.get()
        service.onStartCommand(Intent(), 0, 1)
        assertEquals(ListeningState.PERMISSION_REQUIRED, ContinuousListeningService.listeningState.value)
        assertFalse(ContinuousListeningService.isRunning.value)
        controller.destroy()
        assertEquals("Inactive", ContinuousListeningService.engineMode.value)
        assertEquals(ListeningState.IDLE, ContinuousListeningService.listeningState.value)
    }

    // ---- Issue 2: Phone Settings ----

    @Test
    fun `phone settings voice commands route to GENERAL settings and never CallContact`() {
        val generalCommands = listOf(
            "Phone Settings",
            "JARVIS phone settings",
            "open phone settings",
            "phone settings kholo",
            "phone ki settings",
            "mobile settings",
            "device settings",
            "system settings",
            "general settings",
            "android settings",
            "go to settings",
            "فون سیٹنگز",
            "فون سیٹنگ",
            "फोन सेटिंग्स",
            "फोन सेटिंग"
        )

        for (cmd in generalCommands) {
            val parsed = NaturalCommandParser.parse(cmd)
            assertEquals(
                "Expected OpenSetting(GENERAL) for \"$cmd\" but got $parsed",
                ParsedCommand.OpenSetting(SystemSettingType.GENERAL),
                parsed
            )
        }
    }

    @Test
    fun `app settings and phone contact calls remain intact`() {
        assertEquals(
            ParsedCommand.OpenSetting(SystemSettingType.APP_INFO),
            NaturalCommandParser.parse("open jarvis settings")
        )
        assertEquals(
            ParsedCommand.OpenSetting(SystemSettingType.GENERAL),
            NaturalCommandParser.parse("Jarvis, settings")
        )
        assertEquals(
            ParsedCommand.OpenSetting(SystemSettingType.APP_INFO),
            NaturalCommandParser.parse("app permissions")
        )
        val callParsed = NaturalCommandParser.parse("Phone Ali")
        assertTrue("Expected CallContact for 'Phone Ali' but got $callParsed", callParsed is ParsedCommand.CallContact)
        assertEquals("Ali", (callParsed as ParsedCommand.CallContact).target)
    }

    @Test
    fun `PhoneControlEngine opens Android Settings intent for GENERAL`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val engine = PhoneControlEngine(app)

        val result = engine.openSetting(SystemSettingType.GENERAL)
        assertTrue("Expected Success but got $result", result is PhoneActionResult.Success)

        val launched = shadowApp.nextStartedActivity
        assertEquals(Settings.ACTION_SETTINGS, launched?.action)
        assertTrue((launched?.flags ?: 0) and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    // ---- Issue 3: Live Internet Intelligence ----

    @Test
    fun `LiveIntelDetector classifies live queries across languages and skips timeless chat`() {
        val liveQueries = listOf(
            "What is the latest news today?",
            "Who is the current PM of Pakistan?",
            "aaj ki news kya hai",
            "bitcoin price today",
            "weather in Lahore",
            "آج کی خبریں",
            "आज का मौसम"
        )
        for (q in liveQueries) {
            assertTrue("Expected live intel query for \"$q\"", LiveIntelDetector.isLiveIntelQuery(q))
        }

        val chatQueries = listOf(
            "Explain quantum computing simply",
            "Write a poem about the ocean",
            "How do I boil an egg?"
        )
        for (q in chatQueries) {
            assertFalse("Expected normal chat query for \"$q\"", LiveIntelDetector.isLiveIntelQuery(q))
        }
    }

    @Test
    fun `LiveIntelDetector extracts weather city cleanly`() {
        assertEquals("Lahore", LiveIntelDetector.extractWeatherCity("weather in Lahore"))
        assertEquals("Lahore", LiveIntelDetector.extractWeatherCity("Lahore ka mausam"))
        assertEquals("Karachi", LiveIntelDetector.extractWeatherCity("what is the weather in Karachi today?"))
        assertNull(LiveIntelDetector.extractWeatherCity("weather today"))
    }

    @Test
    fun `JarvisApiClient parses live search RSS response with dates and https sources`() {
        val body = """
            {
              "mode": "search",
              "reply": "Live headlines from Google News RSS:\n• Tech update headline",
              "sources": [
                {
                  "title": "Tech update headline",
                  "url": "https://news.google.com/rss/articles/xyz",
                  "publishedAt": "Thu, 24 Dec 2026 17:00:00 GMT"
                },
                {
                  "title": "Insecure link ignored",
                  "url": "http://example.com/bad",
                  "publishedAt": "Thu, 24 Dec 2026 16:00:00 GMT"
                }
              ]
            }
        """.trimIndent()

        val result = JarvisApiClient.parseIntelResponse("search", 200, body)
        assertTrue("Expected IntelResult.Search but got $result", result is IntelResult.Search)
        val search = result as IntelResult.Search
        assertTrue(search.answer.contains("Tech update headline"))
        assertEquals(1, search.sources.size)
        assertEquals("Thu, 24 Dec 2026 17:00:00 GMT", search.sources[0].publishedAt)
    }
}
