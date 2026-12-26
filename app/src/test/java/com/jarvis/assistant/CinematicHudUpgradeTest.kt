package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.audio.JarvisSoundEngine
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.model.HudColorTheme
import com.jarvis.assistant.data.model.HudRingStyle
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.diagnostics.ExtendedHardwareSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CinematicHudUpgradeTest {

    @Test
    fun hudThemesAndRingStylesPersistRoundTrip() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JarvisRepository(context)

        val custom = AppSettings(
            hudColorTheme = HudColorTheme.MARK_GOLD,
            hudRingStyle = HudRingStyle.DUAL_GYRO,
            animatedEffectsEnabled = false,
            lowPowerMode = true,
            bootSequenceEnabled = false,
            soundEffectsEnabled = false,
            soundEffectsVolume = 0.35f,
            preferReactorOnDashboard = false
        )
        repo.saveSettings(custom)
        val loaded = repo.loadSettings()

        assertEquals(HudColorTheme.MARK_GOLD, loaded.hudColorTheme)
        assertEquals(HudRingStyle.DUAL_GYRO, loaded.hudRingStyle)
        assertFalse(loaded.animatedEffectsEnabled)
        assertTrue(loaded.lowPowerMode)
        assertFalse(loaded.bootSequenceEnabled)
        assertFalse(loaded.soundEffectsEnabled)
        assertEquals(0.35f, loaded.soundEffectsVolume, 0.01f)
        assertFalse(loaded.preferReactorOnDashboard)
    }

    @Test
    fun allFourHudColorThemesHaveDistinctPrimaryColors() {
        val primaries = HudColorTheme.entries.map { it.primaryHex }.toSet()
        assertEquals(4, primaries.size)
        assertEquals(3, HudRingStyle.entries.size)
    }

    @Test
    fun soundEngineSynthesizesValidBoundedPcmSamples() {
        val tone = JarvisSoundEngine.synthesizeTone(
            durationMs = 50,
            freqHz = 880.0,
            fadeInMs = 5,
            fadeOutMs = 20,
            gain = 0.25f
        )
        val sweep = JarvisSoundEngine.synthesizeSweep(
            durationMs = 120,
            fStart = 180.0,
            fEnd = 640.0,
            secondaryMult = 1.5,
            fadeInMs = 10,
            fadeOutMs = 40,
            gain = 0.3f
        )
        val chord = JarvisSoundEngine.synthesizeChord(
            durationMs = 100,
            freqs = doubleArrayOf(523.25, 783.99),
            fadeInMs = 10,
            fadeOutMs = 50,
            gain = 0.2f
        )

        assertTrue(tone.isNotEmpty() && tone.any { it != 0.toShort() })
        assertTrue(sweep.isNotEmpty() && sweep.any { it != 0.toShort() })
        assertTrue(chord.isNotEmpty() && chord.any { it != 0.toShort() })
        assertTrue(tone.all { kotlin.math.abs(it.toInt()) < Short.MAX_VALUE / 2 })
    }

    @Test
    fun soundEngineConfigureClampsVolume() {
        JarvisSoundEngine.configure(enabled = true, volume = 1.8f)
        assertEquals(1f, JarvisSoundEngine.volume, 0.001f)
        JarvisSoundEngine.configure(enabled = false, volume = -0.5f)
        assertEquals(0f, JarvisSoundEngine.volume, 0.001f)
        assertFalse(JarvisSoundEngine.enabled)
        JarvisSoundEngine.configure(enabled = true, volume = 0.65f)
    }

    @Test
    fun extendedHardwareSnapshotComputesAccuratePercentages() {
        val snap = ExtendedHardwareSnapshot(
            batteryPercent = 78,
            isCharging = false,
            batteryHealthLabel = "Good",
            batteryTempCelsius = 31.5f,
            batteryVoltageMv = 4100,
            batteryTechnology = "Li-ion",
            ramTotalMb = 8000L,
            ramAvailableMb = 2000L,
            ramUsedMb = 6000L,
            isLowMemory = false,
            storageTotalGb = 128.0,
            storageUsedGb = 32.0,
            storageFreeGb = 96.0,
            networkLabel = "Wi-Fi",
            isOnline = true,
            isMetered = false,
            cpuCores = 8,
            cpuAbis = "arm64-v8a",
            cpuThermalStatus = "Restricted by Android OS",
            deviceManufacturer = "Test",
            deviceModel = "HUD",
            androidRelease = "15",
            sdkInt = 35,
            uptimeHours = 12.4,
            connectedAudioDevices = emptyList(),
            restrictedNotes = listOf("Restricted")
        )
        assertEquals(75, snap.ramUsedPercent)
        assertEquals(25, snap.storageUsedPercent)
    }

    @Test
    fun defaultAppSettingsKeepBackwardCompatibility() {
        val defaults = AppSettings()
        assertEquals(HudColorTheme.CYAN_BLUE, defaults.hudColorTheme)
        assertEquals(HudRingStyle.CLASSIC_ARC, defaults.hudRingStyle)
        assertTrue(defaults.animatedEffectsEnabled)
        assertFalse(defaults.lowPowerMode)
        assertTrue(defaults.bootSequenceEnabled)
        assertTrue(defaults.soundEffectsEnabled)
        assertTrue(defaults.preferReactorOnDashboard)
    }
}
