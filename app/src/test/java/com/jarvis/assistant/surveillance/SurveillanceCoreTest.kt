package com.jarvis.assistant.surveillance

import com.jarvis.assistant.security.surveillance.CameraConfig
import com.jarvis.assistant.security.surveillance.CameraCredentials
import com.jarvis.assistant.security.surveillance.CameraSource
import com.jarvis.assistant.security.surveillance.MotionDetector
import com.jarvis.assistant.security.surveillance.RtspUrlResult
import com.jarvis.assistant.security.surveillance.RtspUrlValidator
import com.jarvis.assistant.security.surveillance.SecurityEvent
import com.jarvis.assistant.security.surveillance.SecurityEventLog
import com.jarvis.assistant.security.surveillance.SecurityEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class SurveillanceCoreTest {

    private fun frame(width: Int, height: Int, value: Int): ByteArray =
        ByteArray(width * height) { value.toByte() }

    @Test
    fun firstFrameOnlySetsBaselineWithoutMotion() {
        val detector = MotionDetector()
        val result = detector.process(frame(16, 16, 100), 16, 16)
        assertFalse(result.baselineReady)
        assertFalse(result.motionDetected)
    }

    @Test
    fun identicalFramesProduceNoMotion() {
        val detector = MotionDetector()
        detector.process(frame(16, 16, 100), 16, 16)
        val result = detector.process(frame(16, 16, 100), 16, 16)
        assertTrue(result.baselineReady)
        assertFalse(result.motionDetected)
        assertEquals(0.0, result.changedRatio, 0.0)
    }

    @Test
    fun changedRegionAboveThresholdIsMotion() {
        val detector = MotionDetector(pixelDelta = 25, changedRatioThreshold = 0.02)
        val width = 20
        val height = 20
        detector.process(frame(width, height, 50), width, height)
        val moved = frame(width, height, 50).also { bytes ->
            // 40 of 400 pixels (10%) change strongly
            for (i in 0 until 40) bytes[i] = 200.toByte()
        }
        val result = detector.process(moved, width, height)
        assertTrue(result.motionDetected)
        assertEquals(0.1, result.changedRatio, 1e-9)
    }

    @Test
    fun smallNoiseBelowPixelDeltaIsIgnored() {
        val detector = MotionDetector(pixelDelta = 25)
        detector.process(frame(10, 10, 100), 10, 10)
        val result = detector.process(frame(10, 10, 110), 10, 10)
        assertFalse(result.motionDetected)
        assertEquals(0.0, result.changedRatio, 0.0)
    }

    @Test
    fun sizeChangeResetsBaseline() {
        val detector = MotionDetector()
        detector.process(frame(10, 10, 0), 10, 10)
        val result = detector.process(frame(8, 8, 255), 8, 8)
        assertFalse(result.baselineReady)
        assertFalse(result.motionDetected)
    }

    @Test
    fun shortLumaBufferIsRejected() {
        val detector = MotionDetector()
        assertThrows(IllegalArgumentException::class.java) {
            detector.process(ByteArray(10), 10, 10)
        }
    }

    @Test
    fun eventLogKeepsNewestFirstAndBounds() {
        val log = SecurityEventLog(maxEvents = 2)
        log.record(SecurityEvent("cam1", SecurityEventType.MOTION, 1L, "a"))
        log.record(SecurityEvent("cam1", SecurityEventType.MOTION, 2L, "b"))
        log.record(SecurityEvent("cam1", SecurityEventType.MOTION, 3L, "c"))
        val events = log.snapshot()
        assertEquals(listOf(3L, 2L), events.map { it.timestampMs })
    }

    @Test
    fun eventLogRoundTripsThroughSerialization() {
        val log = SecurityEventLog()
        log.record(SecurityEvent("cam1", SecurityEventType.CAMERA_CONNECTED, 10L, "connected"))
        log.record(SecurityEvent("cam1", SecurityEventType.MOTION, 20L, "motion"))
        val restored = SecurityEventLog.deserialize(log.serialize())
        assertEquals(log.snapshot(), restored.snapshot())
    }

    @Test
    fun corruptStoredEventsAreSkipped() {
        val restored = SecurityEventLog.deserialize("not json")
        assertTrue(restored.snapshot().isEmpty())
    }

    @Test
    fun rtspValidatorAcceptsRtspUrl() {
        val result = RtspUrlValidator.validate("  rtsp://192.168.1.20:554/stream1 ")
        assertTrue(result is RtspUrlResult.Valid)
        assertEquals("rtsp://192.168.1.20:554/stream1", (result as RtspUrlResult.Valid).normalized)
    }

    @Test
    fun rtspValidatorRejectsWrongScheme() {
        assertTrue(RtspUrlValidator.validate("http://192.168.1.20/video") is RtspUrlResult.Invalid)
    }

    @Test
    fun rtspValidatorRejectsEmbeddedCredentials() {
        assertTrue(RtspUrlValidator.validate("rtsp://admin:pass@192.168.1.20/stream") is RtspUrlResult.Invalid)
    }

    @Test
    fun rtspCameraRequiresUrl() {
        assertThrows(IllegalArgumentException::class.java) {
            CameraConfig(id = "c1", name = "Gate", source = CameraSource.RTSP, rtspUrl = null)
        }
    }

    @Test
    fun phoneCameraNeedsNoUrl() {
        val config = CameraConfig(id = "phone", name = "Phone", source = CameraSource.PHONE_CAMERA)
        assertNull(config.rtspUrl)
    }

    @Test
    fun credentialsRoundTripAndKeyIsPerCamera() {
        val creds = CameraCredentials("admin", "s3cret")
        assertEquals(creds, CameraCredentials.deserialize(creds.serialize()))
        assertEquals(
            "surveillance_camera_credentials_gate",
            CameraCredentials.storageKey("gate")
        )
        assertNull(CameraCredentials.deserialize("{broken"))
    }
}
