package com.jarvis.assistant.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

class CinematicFaceImageTest {

    @Test
    fun phonePortraitFaceIsAboutSeventyPercentOfHeightAndFitsTheWidth() {
        val h = cinematicFaceHeightDp(maxWidthDp = 360f, maxHeightDp = 800f)
        assertEquals(535.4f, h, 1f)
        assertTrue(h <= 800f * 0.72f + 0.01f)
        assertTrue(h * CINEMATIC_FACE_ASPECT <= 360f * 0.94f + 0.01f)
    }

    @Test
    fun tabletUsesTheHeightLimitWhenThereIsRoomForIt() {
        val h = cinematicFaceHeightDp(maxWidthDp = 600f, maxHeightDp = 960f)
        assertEquals(691.2f, h, 0.5f)
    }

    @Test
    fun landscapeLeavesRoomForStatusAndButtons() {
        val h = cinematicFaceHeightDp(maxWidthDp = 800f, maxHeightDp = 360f)
        assertEquals(210f, h, 0.01f)
        assertTrue(h <= 360f - 150f + 0.01f)
    }

    @Test
    fun tinyScreenKeepsAtLeastTheMinimumFaceHeight() {
        assertEquals(120f, cinematicFaceHeightDp(maxWidthDp = 200f, maxHeightDp = 200f), 0.01f)
    }

    @Test
    fun glowAlphaStaysInZeroToOneForEveryState() {
        for (state in FaceVisualState.values()) {
            for (audio in listOf(-1f, 0f, 0.5f, 1f, 3f)) {
                for (pulse in listOf(0f, 0.5f, 1f)) {
                    val a = faceGlowAlpha(state, audio, pulse)
                    assertTrue("state=$state audio=$audio pulse=$pulse alpha=$a", a in 0f..1f)
                }
            }
        }
    }

    @Test
    fun listeningGlowFollowsTheMicrophoneLevel() {
        assertTrue(faceGlowAlpha(FaceVisualState.LISTENING, 1f, 0f) > faceGlowAlpha(FaceVisualState.LISTENING, 0f, 0f))
    }

    @Test
    fun idleGlowDoesNotReactToTheMicrophone() {
        assertEquals(
            faceGlowAlpha(FaceVisualState.IDLE, 0f, 0.3f),
            faceGlowAlpha(FaceVisualState.IDLE, 1f, 0.3f),
            0f
        )
    }

    /**
     * The face must be the approved image, byte for byte. If the asset is replaced on purpose,
     * update EXPECTED_SHA256 in the same commit.
     */
    @Test
    fun approvedFaceAssetIsTheExactSuppliedImage() {
        val file = File("src/main/res/drawable-nodpi/jarvis_cinematic_face.png")
        assertTrue("asset missing: ${file.absolutePath}", file.isFile)
        val bytes = file.readBytes()

        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(EXPECTED_SHA256, sha256)

        // PNG signature, then IHDR width and height (big-endian, at byte offsets 16 and 20)
        assertEquals(0x89, bytes[0].toInt() and 0xFF)
        assertEquals("PNG", String(bytes, 1, 3, Charsets.US_ASCII))
        val header = ByteBuffer.wrap(bytes)
        assertEquals(830, header.getInt(16))
        assertEquals(1060, header.getInt(20))
    }

    private companion object {
        const val EXPECTED_SHA256 = "b481595f53619fac33eb927f3f0a70f07c07a2b1743007874a1a527b896913b9"
    }
}
