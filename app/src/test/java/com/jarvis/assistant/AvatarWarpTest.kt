package com.jarvis.assistant

import com.jarvis.assistant.ui.components.AvatarWarp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarWarpTest {

    @Test fun closingTheEyeBringsTheUpperLidDownToTheLowerLid() {
        val eye = AvatarWarp.leftEye
        val x = (eye.x0 + eye.x1) / 2f
        val base = (eye.y0 + eye.y1) / 2f
        assertEquals(base - 28f, AvatarWarp.eyeY(eye, x, base - 28f, 0f), 0.01f)
        assertEquals(base + 11f, AvatarWarp.eyeY(eye, x, base - 28f, 1f), 0.01f)
        assertEquals(360f, AvatarWarp.eyeY(eye, x, 360f, 1f), 0.01f)
    }

    @Test fun mouthOpensOnlyBelowTheLipLine() {
        assertEquals(700f, AvatarWarp.mouthY(637f, 700f, 1f), 0.01f)
        assertEquals(740f + AvatarWarp.MAX_JAW_DROP, AvatarWarp.mouthY(637f, 740f, 1f), 0.01f)
        assertEquals(740f, AvatarWarp.mouthY(637f, 740f, 0f), 0.01f)
    }

    @Test fun patchEdgesStayPutSoNoSeamShows() {
        val mouth = AvatarWarp.mouth
        listOf(mouth.left.toFloat(), (mouth.left + mouth.width).toFloat()).forEach { x ->
            assertEquals(750f, AvatarWarp.mouthY(x, 750f, 1f), 0.01f)
        }
        val bottom = (mouth.top + mouth.height).toFloat()
        assertEquals(bottom, AvatarWarp.mouthY(637f, bottom, 1f), 0.01f)
        val eye = AvatarWarp.rightEye
        val vertices = FloatArray(AvatarWarp.vertexCount(eye.patch) * 2)
        AvatarWarp.mesh(eye.patch, vertices) { x, y -> AvatarWarp.eyeY(eye, x, y, 1f) }
        assertEquals(eye.patch.top.toFloat(), vertices[1], 0.01f)
        assertTrue(vertices.all { it.isFinite() })
    }
}
