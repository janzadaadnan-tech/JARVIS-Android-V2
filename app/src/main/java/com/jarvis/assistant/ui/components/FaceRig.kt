package com.jarvis.assistant.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Facial pose. All values are plain numbers so the animator and the rig stay unit-testable.
 * jaw: 0 closed .. 1 wide (FaceRig.ORIGINAL_JAW reproduces the photo as supplied).
 * width: -1 rounded/narrow .. +1 spread. lift: 0..1 mouth-corner smile. blink: 0 open .. 1 shut
 * (the animator never goes past FaceRig.MAX_BLINK). gazeX / gazeY: eye shift in image pixels.
 */
data class FacePose(
    val blink: Float = 0f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val jaw: Float = 0f,
    val width: Float = 0f,
    val lift: Float = 0f
)

/**
 * Mesh-warp rig for the approved face image (830x1060 source pixels). Three small patches
 * (mouth/jaw and the two eyes) are cut from the same picture and drawn through Canvas.drawBitmapMesh
 * with displaced vertices. No new face is drawn: every pixel comes from the approved PNG.
 * Patch borders never move, so the patches blend into the untouched image.
 *
 * The positions below were measured on the supplied image. They are NOT generic: a different face
 * image needs new numbers.
 */
object FaceRig {
    const val SRC_W = 830
    const val SRC_H = 1060

    class Patch(val x0: Int, val y0: Int, val w: Int, val h: Int, val cols: Int, val rows: Int) {
        val vertexFloats: Int get() = (cols + 1) * (rows + 1) * 2
    }

    val MOUTH = Patch(x0 = 290, y0 = 482, w = 270, h = 168, cols = 27, rows = 84)
    val EYE_LEFT = Patch(x0 = 294, y0 = 342, w = 104, h = 60, cols = 13, rows = 30)
    val EYE_RIGHT = Patch(x0 = 451, y0 = 338, w = 104, h = 64, cols = 13, rows = 32)

    // ---- mouth ----
    private const val CX = 424f
    private const val REST_D = -17f
    private const val MAX_D = 13f
    private const val A_UP = 500f
    private const val A_LIPTOP = 516f
    private const val A_TEETH = 528f
    private const val A_LOWLIP = 538f
    private const val A_CHIN = 580f
    private const val A_BOT = 650f

    /** The jaw value that leaves the mouth exactly as in the supplied photo. */
    const val ORIGINAL_JAW: Float = 17f / 30f

    // ---- eyes ----
    const val MAX_BLINK = 0.85f
    private const val E_LOW = 382f
    private const val E_BOT = 402f
    private const val BAND = 10f

    private class Eye(val cx: Float, val halfWidth: Float, val lid: Float, val top: Float)

    private val LEFT = Eye(cx = 347f, halfWidth = 40f, lid = 350f, top = 342f)
    private val RIGHT = Eye(cx = 503f, halfWidth = 44f, lid = 346f, top = 338f)

    private fun smooth(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Fills [out] (size >= MOUTH.vertexFloats) with destination vertex positions in source pixels. */
    fun fillMouth(pose: FacePose, out: FloatArray) {
        val p = MOUTH
        val jaw = pose.jaw.coerceIn(0f, 1f)
        val d = REST_D + jaw * (MAX_D - REST_D)
        val dNeg = min(d, 0f)
        val dPos = max(d, 0f)
        val width = pose.width.coerceIn(-1f, 1f)
        val lift = pose.lift.coerceIn(0f, 1f)
        var k = 0
        for (j in 0..p.rows) {
            val sy = p.y0 + j * p.h / p.rows.toFloat()
            // horizontal bump over the lips, zero outside 496..556 so the patch border stays put
            val hb = if (abs(sy - 526f) < 30f) 0.5f * (1f + cos(PI.toFloat() * (sy - 526f) / 30f)) else 0f
            val taper = 1f - smooth((sy - A_CHIN) / (A_BOT - A_CHIN))
            for (i in 0..p.cols) {
                val sx = p.x0 + i * p.w / p.cols.toFloat()
                val u = abs(sx - CX)
                val wx = 0.5f * (1f + cos(PI.toFloat() * min(u / 66f, 1f)))
                val dLipTop = -0.22f * dPos * wx
                val dTeeth = dNeg * 0.55f * wx
                val dLow = d * wx
                val dy: Float = when {
                    sy <= A_UP -> 0f
                    sy <= A_LIPTOP -> lerp(0f, dLipTop, (sy - A_UP) / (A_LIPTOP - A_UP))
                    sy <= A_TEETH -> lerp(dLipTop, dTeeth, (sy - A_LIPTOP) / (A_TEETH - A_LIPTOP))
                    sy <= A_LOWLIP -> lerp(dTeeth, dLow, (sy - A_TEETH) / (A_LOWLIP - A_TEETH))
                    sy <= A_CHIN -> dLow
                    else -> dLow * taper
                }
                val tx = if (u <= 60f) 1f else 0.5f * (1f + cos(PI.toFloat() * ((u - 60f) / 75f).coerceIn(0f, 1f)))
                val dx = width * 0.14f * hb * (sx - CX) * tx
                val uc = (u - 57f) / 20f
                val vc = (sy - 525f) / 14f
                val corner = exp(-(uc * uc) - (vc * vc))
                out[k++] = sx + dx
                out[k++] = sy + dy - lift * 4f * corner
            }
        }
    }

    /** Fills [out] (size >= patch.vertexFloats) for the left or right eye. */
    fun fillEye(left: Boolean, pose: FacePose, out: FloatArray) {
        val patch = if (left) EYE_LEFT else EYE_RIGHT
        val eye = if (left) LEFT else RIGHT
        val blink = pose.blink.coerceIn(0f, MAX_BLINK)
        val lashEnd = eye.lid + BAND
        val lid2 = eye.lid + blink * ((E_LOW - 3f) - eye.lid)
        val band2 = BAND * (1f - 0.7f * blink)
        val low2 = E_LOW - blink * 2f
        // source anchors -> destination anchors for rows inside the eye patch
        val s0 = eye.top; val s1 = eye.lid; val s2 = lashEnd; val s3 = E_LOW; val s4 = E_BOT
        val d0 = eye.top; val d1 = lid2; val d2 = lid2 + band2; val d3 = low2; val d4 = E_BOT
        var k = 0
        for (j in 0..patch.rows) {
            val sy = patch.y0 + j * patch.h / patch.rows.toFloat()
            val ny = when {
                sy <= s1 -> lerp(d0, d1, (sy - s0) / (s1 - s0))
                sy <= s2 -> lerp(d1, d2, (sy - s1) / (s2 - s1))
                sy <= s3 -> lerp(d2, d3, (sy - s2) / (s3 - s2))
                else -> lerp(d3, d4, (sy - s3) / (s4 - s3))
            }
            for (i in 0..patch.cols) {
                val sx = patch.x0 + i * patch.w / patch.cols.toFloat()
                val u = (sx - eye.cx) / (eye.halfWidth + 8f)
                val edge = if (abs(u) < 1f) min(1f, 1.6f * cos(PI.toFloat() * u / 2f).let { it * it }) else 0f
                // gaze: shift the eyeball inside the eye opening, zero at the lids and the eye corners
                val uu = (sx - eye.cx) / eye.halfWidth
                val bx = if (abs(uu) < 1f) cos(PI.toFloat() * uu / 2f).let { it * it } else 0f
                val by = if (sy > lashEnd && sy < E_LOW) sin(PI.toFloat() * (sy - lashEnd) / (E_LOW - lashEnd)) else 0f
                val open = 1f - blink
                out[k++] = sx + pose.gazeX * bx * by * open
                out[k++] = sy + (ny - sy) * edge + pose.gazeY * bx * by * open
            }
        }
    }
}
