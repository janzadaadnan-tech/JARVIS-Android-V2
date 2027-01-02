package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.diagnostics.ExtendedHardwareMonitor
import com.jarvis.assistant.diagnostics.ExtendedHardwareSnapshot
import com.jarvis.assistant.futuristic.AlertPreferences
import com.jarvis.assistant.futuristic.DetectedGesture
import com.jarvis.assistant.futuristic.FuturisticModule
import com.jarvis.assistant.futuristic.GestureActionType
import com.jarvis.assistant.futuristic.GestureConfig
import com.jarvis.assistant.futuristic.GestureControlEngine
import com.jarvis.assistant.futuristic.InventionRepository
import com.jarvis.assistant.futuristic.NeuralStage
import com.jarvis.assistant.futuristic.ScannerShape
import com.jarvis.assistant.futuristic.TacticalAlertCategory
import com.jarvis.assistant.futuristic.TacticalAlertManager
import com.jarvis.assistant.futuristic.TacticalAlertSeverity
import com.jarvis.assistant.futuristic.WorldCityCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IronManSuiteUpgradeTest {

    @Test
    fun allFifteenFuturisticModulesAndNeuralStagesAreDefined() {
        // 12 original modules, NAV and CCTV on the top bar, then FRIDAY, SURVEILLANCE, PLACES.
        assertEquals(17, FuturisticModule.entries.size)
        val nums = FuturisticModule.entries.map { it.featureNumber }.toSet()
        assertEquals((1..17).toSet(), nums)
        assertTrue(FuturisticModule.entries.contains(FuturisticModule.FRIDAY))
        assertTrue(FuturisticModule.entries.contains(FuturisticModule.SURVEILLANCE))
        assertTrue(FuturisticModule.entries.contains(FuturisticModule.PLACES))
        assertTrue(NeuralStage.entries.contains(NeuralStage.IDLE))
        assertTrue(NeuralStage.entries.contains(NeuralStage.VISION))
        assertTrue(NeuralStage.entries.contains(NeuralStage.ERROR))
    }

    @Test
    fun worldCityCatalogSearchFindsCitiesCountriesAndRegions() {
        assertEquals(30, WorldCityCatalog.locations.size)
        val pak = WorldCityCatalog.search("pakistan")
        assertTrue(pak.size >= 4)
        assertTrue(pak.any { it.city == "Islamabad" })

        val tokyo = WorldCityCatalog.search("Tokyo")
        assertEquals(1, tokyo.size)
        assertEquals("Japan", tokyo.first().country)

        assertEquals(WorldCityCatalog.locations.size, WorldCityCatalog.search("").size)
    }

    @Test
    fun scannerShapeMapsCommonObjectsAccurately() {
        assertEquals(ScannerShape.SPHERE, ScannerShape.fromObjectName("soccer ball"))
        assertEquals(ScannerShape.CYLINDER, ScannerShape.fromObjectName("water bottle"))
        assertEquals(ScannerShape.CONE, ScannerShape.fromObjectName("desk lamp"))
        assertEquals(ScannerShape.TORUS, ScannerShape.fromObjectName("smart watch"))
        assertEquals(ScannerShape.OCTAHEDRON, ScannerShape.fromObjectName("crystal drone sensor"))
        assertEquals(ScannerShape.CUBE, ScannerShape.fromObjectName("cardboard box"))
    }

    @Test
    fun gestureEngineDetectsHorizontalSwipeAndPersistsConfig() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cfg = GestureConfig(
            enabled = true,
            useFrontCamera = false,
            sensitivity = 0.9f,
            swipeLeftAction = GestureActionType.VOLUME_DOWN
        )
        GestureControlEngine.saveConfig(context, cfg)
        val loaded = GestureControlEngine.loadConfig(context)
        assertTrue(loaded.enabled)
        assertFalse(loaded.useFrontCamera)
        assertEquals(GestureActionType.VOLUME_DOWN, loaded.swipeLeftAction)

        val engine = GestureControlEngine(cooldownMs = 0L)
        val w = 160
        val h = 120
        val blank = ByteArray(w * h) { 0 }
        val rightPatch = ByteArray(w * h) { idx ->
            val x = idx % w
            if (x >= 110) 240.toByte() else 0
        }
        val leftPatch = ByteArray(w * h) { idx ->
            val x = idx % w
            if (x <= 50) 240.toByte() else 0
        }

        // Prime baseline, push motion to the right, then move motion to the far left
        engine.analyzeFrame(blank, w, h, sensitivity = 0.9f, mirrorX = false, nowMs = 100L)
        engine.analyzeFrame(rightPatch, w, h, sensitivity = 0.9f, mirrorX = false, nowMs = 200L)
        val swipe = engine.analyzeFrame(leftPatch, w, h, sensitivity = 0.9f, mirrorX = false, nowMs = 300L)
        assertEquals(DetectedGesture.SWIPE_LEFT, swipe)
    }

    @Test
    fun inventionRepositoryParsesJsonAndPersistsRoundTrip() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val aiReply = """
            Here is your design:
            ```json
            {
              "title": "Solar Air Purifier",
              "summary": "Compact solar-assisted HEPA unit.",
              "technical_description": "12V brushless fan regulated by solar MPPT controller.",
              "build_plan": "1. Mount fan\n2. Wire solar input\n3. Seal HEPA gasket",
              "safety_notes": "Fuse the battery rail.",
              "components": ["Solar Panel", "MPPT Board", "HEPA Filter", "Brushless Fan"],
              "blueprint_nodes": [
                {"id": "p", "label": "Solar Panel", "x": 0.2, "y": 0.3, "kind": "POWER"},
                {"id": "c", "label": "MPPT Core", "x": 0.5, "y": 0.5, "kind": "CORE"}
              ],
              "blueprint_edges": [
                {"from": "p", "to": "c", "label": "12V"}
              ]
            }
            ```
        """.trimIndent()

        val project = InventionRepository.parseFromAiResponse("solar air purifier", aiReply)
        assertEquals("Solar Air Purifier", project.title)
        assertEquals(4, project.components.size)
        assertEquals(2, project.nodes.size)
        assertEquals(1, project.edges.size)

        InventionRepository.saveAll(context, listOf(project))
        val loaded = InventionRepository.loadAll(context)
        assertEquals(1, loaded.size)
        assertEquals("Solar Air Purifier", loaded.first().title)

        val exported = InventionRepository.formatForExport(loaded.first())
        assertTrue(exported.contains("Solar Air Purifier"))
        assertTrue(exported.contains("Fuse the battery rail."))
    }

    @Test
    fun tacticalAlertManagerEvaluatesCriticalAndWarningConditions() {
        val snap = ExtendedHardwareSnapshot(
            batteryPercent = 9,
            isCharging = false,
            batteryHealthLabel = "Good",
            batteryTempCelsius = 44.0f,
            batteryVoltageMv = 3700,
            batteryTechnology = "Li-ion",
            ramTotalMb = 4096,
            ramAvailableMb = 300,
            ramUsedMb = 3796,
            isLowMemory = true,
            storageTotalGb = 64.0,
            storageUsedGb = 63.2,
            storageFreeGb = 0.8,
            networkLabel = "Offline",
            isOnline = false,
            isMetered = false,
            cpuCores = 8,
            cpuAbis = "arm64-v8a",
            cpuThermalStatus = "Restricted by Android OS",
            deviceManufacturer = "Test",
            deviceModel = "HUD Phone",
            androidRelease = "15",
            sdkInt = 35,
            uptimeHours = 2.5,
            connectedAudioDevices = listOf("Phone Speaker"),
            restrictedNotes = emptyList()
        )
        val alerts = TacticalAlertManager.evaluateSystemAlerts(
            snapshot = snap,
            backendReachable = false,
            activeReminderCount = 2,
            securityWarningCount = 3,
            prefs = AlertPreferences()
        )
        assertTrue(alerts.any { it.id == "alert_offline" && it.severity == TacticalAlertSeverity.CRITICAL })
        assertTrue(alerts.any { it.id == "alert_low_battery" && it.severity == TacticalAlertSeverity.CRITICAL })
        assertTrue(alerts.any { it.id == "alert_overheat" })
        assertTrue(alerts.any { it.id == "alert_low_ram" })
        assertTrue(alerts.any { it.id == "alert_low_storage" })
        assertTrue(alerts.any { it.id == "alert_security_findings" && it.severity == TacticalAlertSeverity.CRITICAL })
        assertTrue(alerts.any { it.id == "alert_active_reminders" && it.category == TacticalAlertCategory.REMINDERS })
    }

    @Test
    fun extendedHardwareMonitorCapturesValidSnapshotWithoutCrashing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val snap = ExtendedHardwareMonitor.capture(context)
        assertNotNull(snap)
        assertTrue(snap.cpuCores >= 1)
        assertTrue(snap.restrictedNotes.isNotEmpty())
        assertTrue(snap.cpuThermalStatus.isNotBlank())
    }
}
