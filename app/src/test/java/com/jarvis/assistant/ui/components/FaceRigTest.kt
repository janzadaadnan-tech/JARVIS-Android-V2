package com.jarvis.assistant.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FaceRigTest {

    private val poses = listOf(
        FacePose(),
        FacePose(jaw = 1f, width = 1f, lift = 1f),
        FacePose(jaw = 1f, width = -1f),
        FacePose(jaw = 0f, width = 1f, lift = 1f),
        FacePose(blink = FaceRig.MAX_BLINK, gazeX = 3f, gazeY = 2f),
        FacePose(blink = 0.5f, gazeX = -3f, gazeY = -2f),
        FacePose(blink = 0f, gazeX = 4f, gazeY = 2f, jaw = 0.5f)
    )

    private fun srcX(p: FaceRig.Patch, i: Int) = p.x0 + i * p.w / p.cols.toFloat()
    private fun srcY(p: FaceRig.Patch, j: Int) = p.y0 + j * p.h / p.rows.toFloat()

    private fun vertices(patch: FaceRig.Patch, pose: FacePose): FloatArray {
        val out = FloatArray(patch.vertexFloats)
        when (patch) {
            FaceRig.MOUTH -> FaceRig.fillMouth(pose, out)
            FaceRig.EYE_LEFT -> FaceRig.fillEye(true, pose, out)
            else -> FaceRig.fillEye(false, pose, out)
        }
        return out
    }

    private val patches = listOf(FaceRig.MOUTH, FaceRig.EYE_LEFT, FaceRig.EYE_RIGHT)

    @Test
    fun patchesLieInsideTheImageAndVertexCountsMatch() {
        for (p in patches) {
            assertTrue(p.x0 >= 0 && p.y0 >= 0)
            assertTrue(p.x0 + p.w <= FaceRig.SRC_W)
            assertTrue(p.y0 + p.h <= FaceRig.SRC_H)
            assertEquals((p.cols + 1) * (p.rows + 1) * 2, p.vertexFloats)
        }
    }

    @Test
    fun patchBordersNeverMoveSoThePatchesBlendIntoTheImage() {
        for (patch in patches) {
            for (pose in poses) {
                val v = vertices(patch, pose)
                for (j in 0..patch.rows) {
                    for (i in 0..patch.cols) {
                        val border = i == 0 || i == patch.cols || j == 0 || j == patch.rows
                        if (!border) continue
                        val k = (j * (patch.cols + 1) + i) * 2
                        assertEquals("x border i=$i j=$j $pose", srcX(patch, i), v[k], 0.05f)
                        assertEquals("y border i=$i j=$j $pose", srcY(patch, j), v[k + 1], 0.05f)
                    }
                }
            }
        }
    }

    @Test
    fun noRowFoldsOverAnotherInAnyColumn() {
        for (patch in patches) {
            for (pose in poses) {
                val v = vertices(patch, pose)
                for (i in 0..patch.cols) {
                    for (j in 0 until patch.rows) {
                        val a = v[(j * (patch.cols + 1) + i) * 2 + 1]
                        val b = v[((j + 1) * (patch.cols + 1) + i) * 2 + 1]
                        assertTrue("fold at col=$i row=$j $pose ($a -> $b)", b > a)
                    }
                }
            }
        }
    }

    @Test
    fun theOriginalJawValueReproducesTheSuppliedMouth() {
        val v = vertices(FaceRig.MOUTH, FacePose(jaw = FaceRig.ORIGINAL_JAW))
        for (j in 0..FaceRig.MOUTH.rows) {
            for (i in 0..FaceRig.MOUTH.cols) {
                val k = (j * (FaceRig.MOUTH.cols + 1) + i) * 2
                assertTrue(abs(v[k] - srcX(FaceRig.MOUTH, i)) < 0.01f)
                assertTrue(abs(v[k + 1] - srcY(FaceRig.MOUTH, j)) < 0.01f)
            }
        }
    }

    /** Destination y of the vertex at source row [sy] in the centre column of the mouth patch. */
    private fun mouthCentreY(pose: FacePose, sy: Int): Float {
        val p = FaceRig.MOUTH
        val i = 13 // x = 420, next to the mouth centre
        val j = (sy - p.y0) / 2
        val v = vertices(p, pose)
        return v[(j * (p.cols + 1) + i) * 2 + 1]
    }

    @Test
    fun closedMouthBringsTheLipsTogetherAndWideMouthSeparatesThem() {
        val original = 538f - 516f
        val closedGap = mouthCentreY(FacePose(jaw = 0f), 538) - mouthCentreY(FacePose(jaw = 0f), 516)
        val wideGap = mouthCentreY(FacePose(jaw = 1f), 538) - mouthCentreY(FacePose(jaw = 1f), 516)
        assertTrue("closed gap=$closedGap", closedGap < 8f)
        assertTrue("wide gap=$wideGap", wideGap > original + 8f)
    }

    @Test
    fun jawOpeningAlsoMovesTheChinDown() {
        val closed = mouthCentreY(FacePose(jaw = 0f), 580)
        val wide = mouthCentreY(FacePose(jaw = 1f), 580)
        assertTrue(wide - closed > 20f)
    }

    @Test
    fun blinkClosesTheEyeOpeningToAFractionOfItsHeight() {
        val p = FaceRig.EYE_LEFT
        val i = 6 // x = 342, inside the eye
        fun y(pose: FacePose, sy: Int): Float {
            val j = (sy - p.y0) / 2
            return vertices(p, pose)[(j * (p.cols + 1) + i) * 2 + 1]
        }
        val openHeight = y(FacePose(), 382) - y(FacePose(), 350)
        val shutHeight = y(FacePose(blink = FaceRig.MAX_BLINK), 382) - y(FacePose(blink = FaceRig.MAX_BLINK), 350)
        assertEquals(32f, openHeight, 0.01f)
        assertTrue("shut=$shutHeight", shutHeight < 8f)
    }

    @Test
    fun gazeShiftsTheEyeballButNotTheEyelids() {
        val p = FaceRig.EYE_LEFT
        val i = 6
        val rowInsideEye = (368 - p.y0) / 2
        val rowOnLid = (350 - p.y0) / 2
        val still = vertices(p, FacePose())
        val looking = vertices(p, FacePose(gazeX = 3f))
        val kEye = (rowInsideEye * (p.cols + 1) + i) * 2
        val kLid = (rowOnLid * (p.cols + 1) + i) * 2
        assertTrue(looking[kEye] - still[kEye] > 2f)
        assertEquals(0f, looking[kLid] - still[kLid], 0.001f)
    }
}
