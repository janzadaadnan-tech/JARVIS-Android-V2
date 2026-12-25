package com.jarvis.assistant

import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.security.CyberOpsTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.log2

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FemaleAvatarAndCyberOpsTest {

    @Test
    fun cyberOpsTabsAreConfiguredCorrectly() {
        assertEquals(4, CyberOpsTab.entries.size)
        assertTrue(CyberOpsTab.entries.contains(CyberOpsTab.DEVICE_SCAN))
        assertTrue(CyberOpsTab.entries.contains(CyberOpsTab.NETWORK_SCAN))
        assertTrue(CyberOpsTab.entries.contains(CyberOpsTab.PASSWORD_LAB))
        assertTrue(CyberOpsTab.entries.contains(CyberOpsTab.CTF_ACADEMY))
    }

    @Test
    fun deviceInfoGracefullyHandlesTelemetry() {
        val info = DeviceInfo(
            batteryPercent = 85,
            isCharging = true,
            chargingSource = "AC",
            manufacturer = "Stark Industries",
            model = "Mark 85",
            androidVersion = "15",
            sdkInt = 35,
            totalStorageGb = 256.0,
            freeStorageGb = 184.5,
            networkStatus = "Wi-Fi (QuantumMesh)",
            isOnline = true
        )
        assertEquals(85, info.batteryPercent)
        assertTrue(info.isCharging)
        assertTrue(info.isOnline)
        assertEquals(184.5, info.freeStorageGb, 0.01)
    }

    @Test
    fun passwordEntropyMathCalculatesProperBits() {
        val simplePass = "123456"
        val pool1 = 10
        val entropy1 = (simplePass.length * log2(pool1.toDouble())).toInt()
        assertTrue(entropy1 < 25)

        val complexPass = "J4rvis!St4rk#2026"
        // Lower + Upper + Digit + Special
        val pool2 = 26 + 26 + 10 + 32
        val entropy2 = (complexPass.length * log2(pool2.toDouble())).toInt()
        assertTrue(entropy2 > 90)
    }

    @Test
    fun ctfRot13AndBase64KeysValidate() {
        val rot13Cipher = "WNEIVF_NV_HFRE"
        // Check decrypt
        val decrypted = rot13Cipher.map { char ->
            when (char) {
                in 'A'..'Z' -> ((char - 'A' + 13) % 26 + 'A'.code).toChar()
                else -> char
            }
        }.joinToString("")
        assertEquals("JARVIS_AI_USER", decrypted)

        // Base64 check
        val decoded = String(android.util.Base64.decode("SklSQ09SRV9TQ0FO", android.util.Base64.DEFAULT))
        assertEquals("JIRCORE_SCAN", decoded)
    }

    @Test
    fun assistantStatusHasValidLabels() {
        assertEquals("SYSTEM ONLINE", AssistantStatus.ONLINE.label)
        assertEquals("LISTENING", AssistantStatus.LISTENING.label)
        assertEquals("PROCESSING", AssistantStatus.PROCESSING.label)
        assertEquals("SPEAKING", AssistantStatus.SPEAKING.label)
        assertEquals("OFFLINE", AssistantStatus.OFFLINE.label)
    }
}
