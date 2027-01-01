package com.jarvis.assistant

import android.content.Intent
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.intelligence.DailyIntelligenceEngine
import com.jarvis.assistant.intelligence.DailyIntelligenceReport
import com.jarvis.assistant.network.IntelResult
import com.jarvis.assistant.network.IntelSource
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.voice.ContinuousListeningService
import com.jarvis.assistant.voice.HandsFreeStateMachine
import com.jarvis.assistant.voice.ListeningState
import com.jarvis.assistant.voice.WakeWordDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HandsFreeAndIntelRepairTest {

    @Test
    fun `detects Jarvis wake word across English Roman Urdu Urdu and Hindi variants`() {
        val en = WakeWordDetector.detect("Jarvis turn on flashlight")
        assertTrue(en.detected)
        assertEquals("turn on flashlight", en.trailingCommand)
        assertTrue(en.matchedToken.equals("Jarvis", ignoreCase = true))

        val roman = WakeWordDetector.detect("Oye jarves battery batao")
        assertTrue(roman.detected)
        assertEquals("battery batao", roman.trailingCommand)

        val urduBare = WakeWordDetector.detect("جارویس")
        assertTrue(urduBare.detected)
        assertEquals("", urduBare.trailingCommand)

        val urduCmd = WakeWordDetector.detect("جاروس ٹارچ آن کرو")
        assertTrue(urduCmd.detected)
        assertEquals("ٹارچ آن کرو", urduCmd.trailingCommand)

        val hindi = WakeWordDetector.detect("जारविस मौसम बताओ")
        assertTrue(hindi.detected)
        assertEquals("मौसम बताओ", hindi.trailingCommand)

        val noise = WakeWordDetector.detect("I bought milk and bread yesterday")
        assertFalse(noise.detected)
    }

    @Test
    fun `state machine runs full hands-free transition cycle cleanly`() {
        var now = 10_000L
        val sm = HandsFreeStateMachine(wakeCooldownMs = 2_500L, clock = { now })

        assertEquals(ListeningState.IDLE, sm.state)
        assertTrue(sm.canStartBackgroundMic())
        assertTrue(sm.markMicSessionStarted())
        // Duplicate mic session blocked while active
        assertFalse(sm.markMicSessionStarted())

        sm.markMicSessionEnded()
        assertTrue(sm.onWakeWordDetected(hasInlineCommand = false))
        assertEquals(ListeningState.WAKE_WORD_DETECTED, sm.state)

        // Immediate duplicate wake trigger rejected
        now += 500L
        assertFalse(sm.onWakeWordDetected(hasInlineCommand = false))

        assertTrue(sm.enterCommandListening())
        assertEquals(ListeningState.LISTENING, sm.state)

        sm.enterProcessing()
        assertEquals(ListeningState.PROCESSING, sm.state)

        sm.onTtsStarted()
        assertEquals(ListeningState.RESPONDING, sm.state)
        assertFalse(sm.canStartBackgroundMic())

        sm.onTtsFinished()
        assertEquals(ListeningState.IDLE, sm.state)
        assertTrue(sm.canStartBackgroundMic())
    }

    @Test
    fun `state machine prevents duplicate wake triggers during cooldown and when disabled`() {
        var now = 1_000L
        val sm = HandsFreeStateMachine(wakeCooldownMs = 2_500L, clock = { now })

        assertTrue(sm.onWakeWordDetected(hasInlineCommand = false))
        sm.returnToIdle()

        now += 1_500L
        assertFalse(sm.onWakeWordDetected(hasInlineCommand = false))

        now += 2_000L
        sm.wakeWordEnabled = false
        assertFalse(sm.onWakeWordDetected(hasInlineCommand = false))

        sm.wakeWordEnabled = true
        assertTrue(sm.onWakeWordDetected(hasInlineCommand = true))
        assertEquals(ListeningState.PROCESSING, sm.state)
    }

    @Test
    fun `state machine blocks background mic during TTS and manual mic and recovers safely`() {
        val sm = HandsFreeStateMachine()

        sm.onTtsStarted()
        assertFalse(sm.canStartBackgroundMic())
        assertFalse(sm.markMicSessionStarted())
        assertFalse(sm.onWakeWordDetected())

        sm.onTtsFinished()
        assertEquals(ListeningState.IDLE, sm.state)
        assertTrue(sm.canStartBackgroundMic())

        sm.onManualMicChanged(true)
        assertEquals(ListeningState.LISTENING, sm.state)
        assertFalse(sm.canStartBackgroundMic())
        assertFalse(sm.onWakeWordDetected())

        sm.onManualMicChanged(false)
        assertEquals(ListeningState.IDLE, sm.state)
        assertTrue(sm.canStartBackgroundMic())
    }

    @Test
    fun `state machine handles missing mic permission and adaptive backoff`() {
        val sm = HandsFreeStateMachine()

        val permDelay = sm.recordError(isPermissionError = true)
        assertEquals(0L, permDelay)
        assertEquals(ListeningState.PERMISSION_REQUIRED, sm.state)
        assertFalse(sm.canStartBackgroundMic())
        assertFalse(sm.onWakeWordDetected())

        sm.onMicPermissionGranted()
        assertEquals(ListeningState.IDLE, sm.state)
        assertTrue(sm.canStartBackgroundMic())

        assertEquals(2_500L, sm.recordError(isPermissionError = false))
        assertEquals(4_000L, sm.recordError(isPermissionError = false))
        assertEquals(6_500L, sm.recordError(isPermissionError = false))
        assertEquals(10_000L, sm.recordError(isPermissionError = false))
        assertEquals(15_000L, sm.recordError(isPermissionError = false))
        sm.clearError()
        assertEquals(ListeningState.IDLE, sm.state)
    }

    @Test
    fun `parses Worker briefing news weather source and publishedAt accurately`() {
        val body = """
            {
              "mode": "briefing",
              "generatedAt": "2026-12-24T12:00:00Z",
              "weather": {
                "location": "Lahore, Pakistan",
                "condition": "Clear sky",
                "temperatureC": 19.5,
                "feelsLikeC": 18.0,
                "humidityPercent": 52,
                "windKph": 8.0,
                "source": "https://open-meteo.com/"
              },
              "news": "• Sample verified headline",
              "weatherError": null,
              "newsError": null,
              "sources": [
                {
                  "title": "Reuters Tech Update",
                  "url": "https://news.google.com/rss/articles/example",
                  "publishedAt": "Thu, 24 Dec 2026 11:00:00 GMT"
                },
                {
                  "title": "Insecure skipped",
                  "url": "http://insecure.example.com/item",
                  "publishedAt": "Thu, 24 Dec 2026 10:00:00 GMT"
                }
              ]
            }
        """.trimIndent()

        val result = JarvisApiClient.parseIntelResponse("briefing", 200, body)
        assertTrue(result is IntelResult.Briefing)
        val briefing = result as IntelResult.Briefing
        assertNotNull(briefing.weather)
        assertEquals("https://open-meteo.com/", briefing.weather?.sourceUrl)
        assertEquals("• Sample verified headline", briefing.headlines)
        assertEquals("2026-12-24T12:00:00Z", briefing.generatedAt)
        assertNull(briefing.weatherError)
        assertNull(briefing.newsError)
        assertEquals(1, briefing.sources.size)
        assertEquals("Thu, 24 Dec 2026 11:00:00 GMT", briefing.sources[0].publishedAt)
    }

    @Test
    fun `daily report includes source dates and honest error notes when intel fails`() {
        val report = DailyIntelligenceReport(
            generatedAtMillis = 1_766_580_000_000L,
            weather = null,
            headlines = null,
            sources = listOf(
                IntelSource(
                    title = "Verified RSS Item",
                    url = "https://news.google.com/rss/articles/abc",
                    publishedAt = "Thu, 24 Dec 2026 11:15:00 GMT"
                )
            ),
            activeReminders = emptyList(),
            upcomingCalendarEvents = emptyList(),
            calendarPermissionGranted = false,
            memoryCount = 3,
            deviceInfo = DeviceInfo(
                batteryPercent = 82,
                isCharging = false,
                chargingSource = "Unplugged",
                manufacturer = "Google",
                model = "Pixel",
                androidVersion = "Android 15",
                sdkInt = 35,
                totalStorageGb = 128.0,
                freeStorageGb = 24.5,
                networkStatus = "Wi-Fi",
                isOnline = true
            ),
            weatherNote = "Could not find location \"Nowhere\".",
            newsNote = "Live RSS news feed timed out."
        )

        val formatted = DailyIntelligenceEngine.formatReport(report)
        assertTrue(formatted.contains("Could not find location"))
        assertTrue(formatted.contains("Live RSS news feed timed out."))
        assertTrue(formatted.contains("Verified RSS Item (Thu, 24 Dec 2026 11:15:00 GMT)"))
        assertTrue(formatted.contains("https://news.google.com/rss/articles/abc"))
    }

    @Test
    fun `continuous listening service stops safely when RECORD_AUDIO permission is missing`() {
        val controller = Robolectric.buildService(ContinuousListeningService::class.java).create()
        val service = controller.get()
        service.onStartCommand(Intent(), 0, 1)
        assertEquals(ListeningState.PERMISSION_REQUIRED, ContinuousListeningService.listeningState.value)
        assertFalse(ContinuousListeningService.isRunning.value)
        controller.destroy()
    }
}
