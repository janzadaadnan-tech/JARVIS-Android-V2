package com.jarvis.assistant

import com.jarvis.assistant.agent.MissionControlEngine
import com.jarvis.assistant.agent.MissionStepStatus
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.diagnostics.DiagnosticCheck
import com.jarvis.assistant.diagnostics.DiagnosticSeverity
import com.jarvis.assistant.diagnostics.DiagnosticsLog
import com.jarvis.assistant.diagnostics.SystemDiagnosticsEngine
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.PlannedStep
import com.jarvis.assistant.emergency.EmergencyLocation
import com.jarvis.assistant.emergency.EmergencyManager
import com.jarvis.assistant.intelligence.DailyIntelligenceEngine
import com.jarvis.assistant.intelligence.DailyIntelligenceReport
import com.jarvis.assistant.network.IntelResult
import com.jarvis.assistant.network.JarvisApiClient
import com.jarvis.assistant.network.VisionResult
import com.jarvis.assistant.security.OwnerSecurityManager
import com.jarvis.assistant.security.SmartSecurityScanner
import com.jarvis.assistant.smarthome.HomeAssistantClient
import com.jarvis.assistant.voice.VoiceStyle
import com.jarvis.assistant.voice.VoiceToneEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IronManEvolutionTest {

    @Test
    fun voiceToneEngine_detectsMultilingualStylesAndClamps() {
        assertEquals(VoiceStyle.SERIOUS, VoiceToneEngine.detectStyleForText("Critical security alert detected!"))
        assertEquals(VoiceStyle.SERIOUS, VoiceToneEngine.detectStyleForText("Ye emergency khatra hai"))
        assertEquals(VoiceStyle.CALM, VoiceToneEngine.detectStyleForText("Good night, aaram se so jao"))
        assertEquals(VoiceStyle.FRIENDLY, VoiceToneEngine.detectStyleForText("Shukriya, great job!"))
        assertEquals(VoiceStyle.PROFESSIONAL, VoiceToneEngine.detectStyleForText("Battery is at 68 percent."))

        assertTrue(VoiceToneEngine.effectiveRate(2.5f, VoiceStyle.FRIENDLY) <= 1.6f)
        assertTrue(VoiceToneEngine.effectivePitch(0.3f, VoiceStyle.SERIOUS) >= 0.7f)
    }

    @Test
    fun diagnostics_scoreAndRingBufferCap() {
        val checks = listOf(
            DiagnosticCheck("a", "Net", "OK", DiagnosticSeverity.OK, "fine"),
            DiagnosticCheck("b", "Voice", "WARN", DiagnosticSeverity.WARNING, "fallback"),
            DiagnosticCheck("c", "Worker", "ERR", DiagnosticSeverity.ERROR, "down")
        )
        assertEquals(65, SystemDiagnosticsEngine.computeHealthScore(checks))
        assertEquals(0, SystemDiagnosticsEngine.computeHealthScore(emptyList()))

        DiagnosticsLog.clear()
        for (i in 1..30) {
            DiagnosticsLog.record("Test", "Error #$i")
        }
        val snap = DiagnosticsLog.snapshot()
        assertEquals(25, snap.size)
        assertTrue(snap.first().contains("Error #30"))
        DiagnosticsLog.clear()
    }

    @Test
    fun securityScanner_evaluatesRiskCombos() {
        val overlayAccess = setOf(
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.BIND_ACCESSIBILITY_SERVICE"
        )
        assertTrue(SmartSecurityScanner.evaluatePermissionRisk(overlayAccess).isNotEmpty())

        val smsNet = setOf(
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.INTERNET"
        )
        assertTrue(SmartSecurityScanner.evaluatePermissionRisk(smsNet).any { it.contains("SMS") })

        assertTrue(SmartSecurityScanner.evaluatePermissionRisk(setOf("android.permission.INTERNET")).isEmpty())
    }

    @Test
    fun ownerSecurity_sha256AndConstantTimeEquals() {
        val h1 = OwnerSecurityManager.sha256Hex("salt1:secret")
        val h2 = OwnerSecurityManager.sha256Hex("salt1:secret")
        val h3 = OwnerSecurityManager.sha256Hex("salt2:secret")
        assertEquals(64, h1.length)
        assertTrue(OwnerSecurityManager.constantTimeEquals(h1, h2))
        assertFalse(OwnerSecurityManager.constantTimeEquals(h1, h3))
        assertFalse(OwnerSecurityManager.constantTimeEquals("abc", "abcd"))
    }

    @Test
    fun emergencyLocation_mapsLinkAndSosMessage() {
        val loc = EmergencyLocation(33.6844, 73.0479, 12f)
        assertEquals("https://maps.google.com/?q=33.6844,73.0479", loc.mapsLink())
        val msg = EmergencyManager.let {
            "EMERGENCY ALERT: I need help right now. Call me\nMy last known location: ${loc.mapsLink()}"
        }
        assertTrue(msg.contains("33.6844,73.0479"))
    }

    @Test
    fun smartHome_parsesStatesAndFlagsSensitiveDomains() {
        val json = """
            [
              {"entity_id":"light.living_room","state":"on","attributes":{"friendly_name":"Living Room Light"}},
              {"entity_id":"lock.front_door","state":"locked","attributes":{"friendly_name":"Front Door Lock"}},
              {"entity_id":"sensor.temp","state":"22","attributes":{"friendly_name":"Temp Sensor"}}
            ]
        """.trimIndent()
        val devices = HomeAssistantClient.parseStatesJson(json)
        assertEquals(2, devices.size)
        val light = devices.first { it.entityId == "light.living_room" }
        val lock = devices.first { it.entityId == "lock.front_door" }
        assertTrue(light.isOn)
        assertFalse(light.requiresConfirmation)
        assertTrue(lock.requiresConfirmation)
        assertEquals("lock" to "unlock", HomeAssistantClient.resolveService("lock", true))
        assertEquals("light" to "turn_off", HomeAssistantClient.resolveService("light", false))
        assertNull(HomeAssistantClient.resolveService("sensor", true))
    }

    @Test
    fun apiClient_parsesModernHealthVisionAndIntelResponses() {
        val healthJson = """
            {"status":"ok","configured":true,"ttsConfigured":true,"visionConfigured":true,"weatherConfigured":true,"searchConfigured":true,"provider":"gemini","version":"2.2"}
        """.trimIndent()
        val h = JarvisApiClient.parseHealthResponse(200, healthJson)
        assertTrue(h.reachable)
        assertTrue(h.visionConfigured)
        assertTrue(h.weatherConfigured)
        assertTrue(h.searchConfigured)
        assertEquals("2.2", h.workerVersion)

        val visionOk = JarvisApiClient.parseVisionResponse(200, """{"reply":"A laptop on a desk","model":"gemini-2.5-flash"}""")
        assertTrue(visionOk is VisionResult.Success)
        assertEquals("A laptop on a desk", (visionOk as VisionResult.Success).analysis)
        assertTrue((JarvisApiClient.parseVisionResponse(404, "") as VisionResult.Error).endpointMissing)

        val weatherRes = JarvisApiClient.parseIntelResponse(
            "weather",
            200,
            """{"reply":"Islamabad is 24°C","weather":{"location":"Islamabad, PK","temperatureC":24,"feelsLikeC":23,"humidityPercent":45,"windKph":10,"highC":27,"lowC":16,"rainChancePercent":10,"condition":"Clear sky","sourceUrl":"https://open-meteo.com/"},"sources":[{"title":"Open-Meteo","url":"https://open-meteo.com/"}]}"""
        )
        assertTrue(weatherRes is IntelResult.Weather)
        assertEquals("Islamabad, PK", (weatherRes as IntelResult.Weather).weather.locationLabel)

        val searchRes = JarvisApiClient.parseIntelResponse(
            "search",
            200,
            """{"reply":"Answer here","sources":[{"title":"Safe","url":"https://example.com"},{"title":"Unsafe","url":"http://insecure.example"}]}"""
        )
        assertTrue(searchRes is IntelResult.Search)
        assertEquals(1, (searchRes as IntelResult.Search).sources.size)

        val ttsPayload = JarvisApiClient.buildTtsPayload("Hello", "en-US", "calm")
        assertNotNull(ttsPayload)
        assertTrue(ttsPayload!!.contains("\"voiceStyle\":\"calm\""))
    }

    @Test
    fun missionControl_tracksProgressAndFinishes() {
        val steps = listOf(
            PlannedStep("torch on karo", ParsedCommand.ToggleFlashlight(true)),
            PlannedStep("battery batao", ParsedCommand.CheckBattery)
        )
        var mission = MissionControlEngine.createMission("torch on karo aur battery batao", steps)
        assertEquals(0f, mission.progressFraction, 0.001f)
        assertFalse(mission.isFinished)

        mission = MissionControlEngine.updateStep(mission, 0, MissionStepStatus.COMPLETED, "Torch ON")
        assertEquals(0.5f, mission.progressFraction, 0.001f)

        mission = MissionControlEngine.updateStep(mission, 1, MissionStepStatus.FAILED, "Unavailable")
        assertTrue(mission.isFinished)
        assertEquals(1f, mission.progressFraction, 0.001f)
        assertNotNull(mission.completedAtMillis)
        val summary = MissionControlEngine.formatSummary(mission)
        assertTrue(summary.contains("1/2 done"))
        assertTrue(summary.contains("1 failed"))
    }

    @Test
    fun dailyIntelligence_formatsHonestlyWithoutWeather() {
        val report = DailyIntelligenceReport(
            generatedAtMillis = 1_700_000_000_000L,
            weather = null,
            headlines = null,
            sources = emptyList(),
            activeReminders = emptyList(),
            upcomingCalendarEvents = emptyList(),
            calendarPermissionGranted = false,
            memoryCount = 4,
            deviceInfo = DeviceInfo(
                batteryPercent = 72,
                isCharging = false,
                chargingSource = "Battery",
                manufacturer = "Test",
                model = "Phone",
                androidVersion = "14",
                sdkInt = 34,
                totalStorageGb = 128.0,
                freeStorageGb = 64.5,
                networkStatus = "Wi-Fi",
                isOnline = true
            )
        )
        val text = DailyIntelligenceEngine.formatReport(report)
        assertTrue(text.contains("72% battery"))
        assertTrue(text.contains("Not fetched"))
        assertTrue(text.contains("Calendar permission not granted"))
    }
}
