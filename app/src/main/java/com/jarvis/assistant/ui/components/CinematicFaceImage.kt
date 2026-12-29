package com.jarvis.assistant.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.voice.SpeechLipFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/*
 * Upgraded Real-Time Talking Cinematic AI Face, rigged directly on the approved
 * R.drawable.jarvis_cinematic_face asset (830x1060, center-cropped to 670x1060).
 *
 * Uses native Android Canvas.drawBitmapMesh (24x32 grid, zero per-frame allocations) so the
 * actual photorealistic face articulates smoothly at 60 fps:
 * - Real jaw & chin drop synchronized to decoded audio RMS/spectral bands + visemes
 * - Real lip opening, rounding (OO), spreading (EE), and bilabial closure (PP/BM)
 * - Recessed inner mouth cavity & subtle upper teeth glint inside opening lips
 * - Natural irregular eyelid blinking (with occasional double-blinks) + feathered lid crease
 * - Subtle iris gaze saccades & eye illumination (brightens on wake-up, listening, speaking)
 * - Eyebrow expression & prosody bounce
 * - Gentle breathing sway, speaking cadence nod, wake-up radial ripple, restrained HUD arcs
 * - Lifecycle-aware: stops the frame clock cleanly when backgrounded or in low-power mode
 * - Graceful fallback to static Image if bitmap decoding fails
 */

/**
 * Visible width / height of the approved asset after the centre crop. The crop removes the
 * decorative side text in the source image (830x1060), so it does not show as fake UI.
 */
const val CINEMATIC_FACE_ASPECT: Float = 670f / 1060f

/** Edge fades as fractions of the face box. They hide the hard image border and the bright base disc. */
private const val FADE_X = 0.14f
private const val FADE_TOP = 0.08f
private const val FADE_BOTTOM = 0.14f

private const val AMBIENT_PARTICLES = 28
private const val MESH_COLS = 24
private const val MESH_ROWS = 32
private const val TAU = (2.0 * PI).toFloat()

// Pixel-verified normalized landmarks inside the 670x1060 center-cropped face image.
internal object FaceLandmarks {
    // Left eye (viewer's left)
    const val L_EYE_X = 0.398f
    const val L_EYE_Y = 0.345f
    const val L_EYE_HW = 0.056f
    const val L_EYE_HH = 0.017f

    // Right eye (viewer's right)
    const val R_EYE_X = 0.618f
    const val R_EYE_Y = 0.342f
    const val R_EYE_HW = 0.058f
    const val R_EYE_HH = 0.017f

    // Eyebrows
    const val L_BROW_X = 0.395f
    const val L_BROW_Y = 0.308f
    const val R_BROW_X = 0.625f
    const val R_BROW_Y = 0.304f

    // Mouth / lips / jaw
    const val MOUTH_X = 0.514f
    const val MOUTH_Y = 0.494f
    const val MOUTH_HW = 0.084f
    const val UPPER_LIP_TOP_Y = 0.472f
    const val UPPER_LIP_INNER_Y = 0.489f
    const val LOWER_LIP_INNER_Y = 0.505f
    const val LOWER_LIP_BOT_Y = 0.530f
    const val CHIN_Y = 0.590f
}

private val GlowBlue = Color(0xFF2EA8FF)
private val GlowIce = Color(0xFFBDEBFF)

/**
 * Face height in dp. Aims for about 72% of the screen height, never wider than the screen, and always
 * leaves at least 150 dp for the status row and the Assistant / Menu buttons.
 */
fun cinematicFaceHeightDp(maxWidthDp: Float, maxHeightDp: Float): Float {
    val byHeight = maxHeightDp * 0.72f
    val byWidth = maxWidthDp * 0.94f / CINEMATIC_FACE_ASPECT
    val byControls = (maxHeightDp - 150f).coerceAtLeast(120f)
    return minOf(byHeight, byWidth, byControls)
}

/**
 * Glow strength behind the face, 0..1. While listening it follows the real microphone level.
 * While speaking it blends subtle breathing pulse with active voice energy when available.
 */
fun faceGlowAlpha(state: FaceVisualState, audioLevel: Float, pulse: Float): Float {
    val p = pulse.coerceIn(0f, 1f)
    val alpha = when (state) {
        FaceVisualState.LISTENING -> 0.30f + 0.35f * audioLevel.coerceIn(0f, 1f)
        FaceVisualState.SPEAKING -> 0.30f + 0.12f * p + 0.20f * audioLevel.coerceIn(0f, 1f)
        FaceVisualState.THINKING -> 0.28f + 0.12f * p
        FaceVisualState.ERROR -> 0.25f + 0.10f * p
        FaceVisualState.IDLE -> 0.22f + 0.10f * p
    }
    return alpha.coerceIn(0f, 1f)
}

private fun glowColorFor(state: FaceVisualState): Color = when (state) {
    FaceVisualState.LISTENING -> JarvisEmerald
    FaceVisualState.THINKING -> JarvisAmber
    FaceVisualState.ERROR -> JarvisRose
    FaceVisualState.SPEAKING -> GlowIce
    FaceVisualState.IDLE -> GlowBlue
}

/**
 * Shared motion values for the home screen. [pulse] is a slow breath (0..1), [drift] a gentle float
 * (-1..1), [scan] the scan-line position (0..1) and [clock] an ambient loop (0..1, 20 s).
 */
class CinematicFaceMotion internal constructor(
    val pulse: State<Float>,
    val drift: State<Float>,
    val scan: State<Float>,
    val clock: State<Float>
)

@Composable
fun rememberCinematicFaceMotion(animated: Boolean): CinematicFaceMotion {
    if (!animated) {
        return remember {
            CinematicFaceMotion(
                pulse = mutableFloatStateOf(0.5f),
                drift = mutableFloatStateOf(0f),
                scan = mutableFloatStateOf(0f),
                clock = mutableFloatStateOf(0f)
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "cinematic_face_motion")
    val pulse = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "cinematic_pulse"
    )
    val drift = transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "cinematic_drift"
    )
    val scan = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), RepeatMode.Restart),
        label = "cinematic_scan"
    )
    val clock = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(20_000, easing = LinearEasing), RepeatMode.Restart),
        label = "cinematic_clock"
    )
    return remember(pulse, drift, scan, clock) { CinematicFaceMotion(pulse, drift, scan, clock) }
}

/**
 * Loads and center-crops the approved portrait once (670x1060) so the mesh renderer draws cleanly
 * with zero cropping math per frame and safely recycles on disposal.
 */
@Composable
private fun rememberCroppedFaceBitmap(): Bitmap? {
    val context = LocalContext.current
    val cropped = remember(context) {
        runCatching {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val raw = BitmapFactory.decodeResource(context.resources, R.drawable.jarvis_cinematic_face, opts)
                ?: return@runCatching null
            val targetW = ((raw.height * CINEMATIC_FACE_ASPECT).toInt()).coerceIn(1, raw.width)
            val left = ((raw.width - targetW) / 2).coerceAtLeast(0)
            val result = Bitmap.createBitmap(raw, left, 0, targetW, raw.height)
            if (result !== raw) raw.recycle()
            result
        }.getOrNull()
    }
    DisposableEffect(cropped) {
        onDispose {
            if (cropped != null && !cropped.isRecycled) {
                cropped.recycle()
            }
        }
    }
    return cropped
}

/**
 * Computes deformed 2D mesh vertex coordinates inside [width] x [height] from the live [FaceRigPose].
 * Zero heap allocations: writes straight into pre-allocated [verts].
 */
private fun computeDeformedMesh(
    verts: FloatArray,
    width: Float,
    height: Float,
    pose: FaceRigPose
) {
    val jawOpen = pose.jawOpen.coerceIn(0f, 1f)
    val lipWidth = pose.lipWidth.coerceIn(-1f, 1f)
    val lipRound = pose.lipRound.coerceIn(0f, 1f)
    val lipClose = pose.lipClose.coerceIn(0f, 1f)
    val blink = pose.blinkAmount.coerceIn(0f, 1f)
    val browL = pose.browLeftRaise.coerceIn(-1f, 1f)
    val browR = pose.browRightRaise.coerceIn(-1f, 1f)
    val furrow = pose.browFurrow.coerceIn(0f, 1f)

    // Precompute scaled displacement magnitudes relative to face height so all screens match.
    val maxJawDropPx = height * 0.036f
    val maxUpperLipLiftPx = height * 0.0085f
    val maxLipSpreadPx = width * 0.022f
    val maxBrowLiftPx = height * 0.011f
    val maxEyelidDropPx = height * 0.016f

    var idx = 0
    for (r in 0..MESH_ROWS) {
        val v = r.toFloat() / MESH_ROWS.toFloat()
        val baseY = v * height

        for (c in 0..MESH_COLS) {
            val u = c.toFloat() / MESH_COLS.toFloat()
            val baseX = u * width

            var dx = 0f
            var dy = 0f

            // --- 1. Mouth, lips, jaw & chin articulation ---
            val mx = u - FaceLandmarks.MOUTH_X
            val absMx = abs(mx)
            val mouthHorizFalloff = gaussian(absMx / 0.145f)

            if (v >= FaceLandmarks.UPPER_LIP_TOP_Y - 0.035f && v <= FaceLandmarks.CHIN_Y + 0.075f) {
                val tightMouthX = gaussian(absMx / 0.095f)
                val cornerX = gaussian((absMx - FaceLandmarks.MOUTH_HW * 0.85f) / 0.055f)

                // Lower lip + chin + jawline drop smoothly together when jaw opens
                if (v >= FaceLandmarks.MOUTH_Y - 0.002f) {
                    val jawBand = when {
                        v <= FaceLandmarks.LOWER_LIP_BOT_Y ->
                            smoothStep(FaceLandmarks.MOUTH_Y - 0.002f, FaceLandmarks.LOWER_LIP_INNER_Y + 0.010f, v)
                        v <= FaceLandmarks.CHIN_Y + 0.015f -> 1f
                        else -> 1f - smoothStep(FaceLandmarks.CHIN_Y + 0.015f, FaceLandmarks.CHIN_Y + 0.075f, v)
                    }
                    val jawWidthFalloff = gaussian(absMx / 0.175f)
                    dy += jawOpen * maxJawDropPx * jawBand * jawWidthFalloff

                    // Bilabial compression (PP/BB/MM): pull lower lip gently UP toward midline
                    if (lipClose > 0.25f && v <= FaceLandmarks.LOWER_LIP_BOT_Y + 0.012f) {
                        val closeW = ((lipClose - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        val lowerLipBand = 1f - smoothStep(FaceLandmarks.LOWER_LIP_INNER_Y, FaceLandmarks.LOWER_LIP_BOT_Y + 0.012f, v)
                        dy -= closeW * height * 0.0085f * lowerLipBand * tightMouthX
                    }
                } else {
                    // Upper lip slight lift on open vowels/teeth, gentle press down on bilabials (PP)
                    val upperLipBand = smoothStep(FaceLandmarks.UPPER_LIP_TOP_Y - 0.025f, FaceLandmarks.UPPER_LIP_INNER_Y, v)
                    dy -= (jawOpen * 0.65f + pose.teethVisible * 0.35f) * maxUpperLipLiftPx * upperLipBand * tightMouthX
                    if (lipClose > 0.25f) {
                        val closeW = ((lipClose - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        dy += closeW * height * 0.007f * upperLipBand * tightMouthX
                    }
                }

                // Horizontal mouth corner shaping: spread on EE, pinch inward on OO/round
                val lipVerticalMask = gaussian((v - FaceLandmarks.MOUTH_Y) / 0.036f)
                val signX = if (mx >= 0f) 1f else -1f
                dx += signX * lipWidth * maxLipSpreadPx * cornerX * lipVerticalMask
                dx -= signX * lipRound * width * 0.014f * mouthHorizFalloff * lipVerticalMask
            }

            // --- 2. Natural eyelid contraction during blink ---
            if (blink > 0.01f) {
                val lEyeX = gaussian((u - FaceLandmarks.L_EYE_X) / (FaceLandmarks.L_EYE_HW * 1.15f))
                val rEyeX = gaussian((u - FaceLandmarks.R_EYE_X) / (FaceLandmarks.R_EYE_HW * 1.15f))
                val lUpperY = gaussian((v - (FaceLandmarks.L_EYE_Y - 0.012f)) / 0.022f)
                val rUpperY = gaussian((v - (FaceLandmarks.R_EYE_Y - 0.012f)) / 0.022f)
                dy += blink * maxEyelidDropPx * (lEyeX * lUpperY + rEyeX * rUpperY)
            }

            // --- 3. Subtle eyebrow expression & prosody articulation ---
            if (v in 0.275f..0.340f) {
                val lBrowX = gaussian((u - FaceLandmarks.L_BROW_X) / 0.088f)
                val rBrowX = gaussian((u - FaceLandmarks.R_BROW_X) / 0.088f)
                val browYMask = gaussian((v - 0.306f) / 0.022f)
                dy -= (browL * lBrowX + browR * rBrowX) * maxBrowLiftPx * browYMask
                // Subtle inward knit while thinking
                if (furrow > 0.01f) {
                    val lInner = gaussian((u - 0.455f) / 0.045f)
                    val rInner = gaussian((u - 0.560f) / 0.045f)
                    dx += (lInner - rInner) * furrow * width * 0.008f * browYMask
                    dy += (lInner + rInner) * furrow * height * 0.004f * browYMask
                }
            }

            // --- 4. Subtle shoulder / chest breathing expansion ---
            if (v > 0.62f) {
                val chestFactor = smoothStep(0.62f, 0.90f, v)
                dy -= (pose.breathScale - 1f) * height * 0.35f * chestFactor
            }

            verts[idx++] = baseX + dx
            verts[idx++] = baseY + dy
        }
    }
}

private fun gaussian(t: Float): Float = kotlin.math.exp(-t * t * 1.8f)

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Draws a recessed inner mouth cavity and subtle upper teeth glint inside the parting lips.
 * Alpha scales strictly with `jawOpen`, so when JARVIS is silent or lips close (`PP`), zero cavity shows.
 */
private fun drawMouthInterior(
    canvas: AndroidCanvas,
    width: Float,
    height: Float,
    pose: FaceRigPose,
    cavityPaint: Paint,
    teethPaint: Paint,
    lipShadePaint: Paint,
    path: Path
) {
    val open = pose.jawOpen.coerceIn(0f, 1f)
    if (open < 0.06f) return

    val cx = width * FaceLandmarks.MOUTH_X
    val cy = height * (FaceLandmarks.MOUTH_Y + 0.003f + open * 0.008f)
    val widthScale = (1f + pose.lipWidth * 0.14f - pose.lipRound * 0.22f).coerceIn(0.68f, 1.18f)
    val rx = width * FaceLandmarks.MOUTH_HW * 0.68f * widthScale
    val ry = height * (0.004f + open * 0.0195f)

    val topY = cy - ry * 0.78f
    val botY = cy + ry * 1.05f

    // Smooth curved mouth aperture matching natural lip corners
    path.reset()
    path.moveTo(cx - rx, cy)
    path.quadTo(cx, topY - ry * 0.25f, cx + rx, cy)
    path.quadTo(cx, botY + ry * 0.28f, cx - rx, cy)
    path.close()

    val cavityAlpha = ((open - 0.06f) / 0.55f).coerceIn(0f, 0.88f)
    cavityPaint.shader = RadialGradient(
        cx, cy, maxOf(rx, ry) * 1.15f,
        intArrayOf(
            android.graphics.Color.argb((cavityAlpha * 245).toInt(), 8, 6, 18),
            android.graphics.Color.argb((cavityAlpha * 215).toInt(), 20, 14, 34),
            android.graphics.Color.argb(0, 20, 14, 34)
        ),
        floatArrayOf(0f, 0.65f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawPath(path, cavityPaint)

    // Subtle upper teeth glint when speaking vowels/sibilants (never harsh white blocks)
    val teethAmt = (pose.teethVisible * cavityAlpha).coerceIn(0f, 0.72f)
    if (teethAmt > 0.08f) {
        val tw = rx * 0.68f
        val th = ry * 0.42f
        val teethRect = RectF(cx - tw, topY + ry * 0.10f, cx + tw, topY + ry * 0.10f + th)
        teethPaint.shader = LinearGradient(
            cx, teethRect.top, cx, teethRect.bottom,
            intArrayOf(
                android.graphics.Color.argb((teethAmt * 195).toInt(), 185, 208, 228),
                android.graphics.Color.argb((teethAmt * 120).toInt(), 120, 152, 182)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(teethRect, th * 0.45f, th * 0.45f, teethPaint)
    }

    // Soft inner rim shadow on lower lip so opening feels grounded & 3D
    lipShadePaint.shader = LinearGradient(
        cx, cy, cx, botY + ry * 0.45f,
        intArrayOf(
            android.graphics.Color.argb((cavityAlpha * 110).toInt(), 6, 10, 22),
            android.graphics.Color.argb(0, 6, 10, 22)
        ),
        null,
        Shader.TileMode.CLAMP
    )
    canvas.drawPath(path, lipShadePaint)
}

/**
 * Draws smooth curved skin-blended eyelids & soft lash creases during natural blinks,
 * plus subtle dynamic iris illumination and gaze-tracked glint reflections.
 */
private fun drawEyesAndBlink(
    canvas: AndroidCanvas,
    width: Float,
    height: Float,
    pose: FaceRigPose,
    accentArgb: Int,
    paint: Paint,
    lashPaint: Paint,
    path: Path
) {
    val blink = pose.blinkAmount.coerceIn(0f, 1f)

    fun drawSingleEye(cxNorm: Float, cyNorm: Float, hwNorm: Float, hhNorm: Float) {
        val cx = width * cxNorm
        val cy = height * cyNorm
        val hw = width * hwNorm
        val hh = height * hhNorm

        // Iris illumination & subtle gaze-tracked catchlight (visible when eye is open)
        val openVisibility = (1f - blink * 1.15f).coerceIn(0f, 1f)
        if (openVisibility > 0.1f) {
            val gx = pose.gazeX * hw * 0.18f
            val gy = pose.gazeY * hh * 0.22f
            val glowAlpha = ((pose.eyeGlow * 0.42f + pose.wakePulse * 0.38f) * openVisibility).coerceIn(0f, 0.72f)
            paint.shader = RadialGradient(
                cx + gx, cy + gy, hw * 0.72f,
                intArrayOf(
                    android.graphics.Color.argb(
                        (glowAlpha * 255).toInt(),
                        android.graphics.Color.red(accentArgb),
                        android.graphics.Color.green(accentArgb),
                        android.graphics.Color.blue(accentArgb)
                    ),
                    android.graphics.Color.argb(0, 46, 168, 255)
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx + gx, cy + gy, hw * 0.72f, paint)

            // Crisp micro-catchlight tracking eye gaze direction
            val catchAlpha = ((0.22f + pose.eyeGlow * 0.38f) * openVisibility).coerceIn(0f, 0.65f)
            paint.shader = null
            paint.color = android.graphics.Color.argb((catchAlpha * 255).toInt(), 215, 244, 255)
            canvas.drawCircle(cx + gx - hw * 0.13f, cy + gy - hh * 0.22f, hw * 0.085f, paint)
        }

        // Smooth curved eyelid closure matching the blue-lit cool skin tone of the portrait
        if (blink > 0.03f) {
            val lidTop = cy - hh * 1.18f
            val lidBot = cy - hh * 0.85f + blink * hh * 2.02f
            val lidAlpha = ((blink * 1.25f).coerceIn(0f, 1f) * 245).toInt()

            path.reset()
            path.moveTo(cx - hw * 1.05f, cy + hh * 0.15f)
            path.quadTo(cx, lidTop - hh * 0.45f, cx + hw * 1.05f, cy + hh * 0.15f)
            path.quadTo(cx, lidBot + hh * 0.15f, cx - hw * 1.05f, cy + hh * 0.15f)
            path.close()

            paint.shader = LinearGradient(
                cx, lidTop, cx, lidBot,
                intArrayOf(
                    android.graphics.Color.argb(lidAlpha, 84, 102, 138),
                    android.graphics.Color.argb(lidAlpha, 118, 136, 174),
                    android.graphics.Color.argb(lidAlpha, 64, 78, 112)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, paint)

            // Delicate dark eyelash fold along the closing edge
            lashPaint.color = android.graphics.Color.argb((blink * 215).toInt(), 18, 24, 42)
            lashPaint.strokeWidth = (hh * 0.24f).coerceAtLeast(1.5f)
            path.reset()
            path.moveTo(cx - hw * 0.98f, cy + hh * 0.12f)
            path.quadTo(cx, lidBot + hh * 0.08f, cx + hw * 0.98f, cy + hh * 0.12f)
            canvas.drawPath(path, lashPaint)
        }
    }

    drawSingleEye(FaceLandmarks.L_EYE_X, FaceLandmarks.L_EYE_Y, FaceLandmarks.L_EYE_HW, FaceLandmarks.L_EYE_HH)
    drawSingleEye(FaceLandmarks.R_EYE_X, FaceLandmarks.R_EYE_Y, FaceLandmarks.R_EYE_HW, FaceLandmarks.R_EYE_HH)
}

/**
 * The live, mesh-rigged talking cinematic AI face.
 * Tapping it runs the existing voice flow through [onClick].
 */
@Composable
fun CinematicFaceImage(
    faceState: FaceVisualState,
    audioLevel: Float,
    motion: CinematicFaceMotion,
    animated: Boolean,
    onClick: () -> Unit,
    faceHeight: Dp,
    modifier: Modifier = Modifier,
    lipFrame: SpeechLipFrame = SpeechLipFrame.SILENT,
    wakePulseAtMillis: Long = 0L
) {
    val faceWidth = faceHeight * CINEMATIC_FACE_ASPECT
    val glowColor = glowColorFor(faceState)
    val glowArgb = remember(glowColor) {
        android.graphics.Color.argb(
            255,
            (glowColor.red * 255).toInt(),
            (glowColor.green * 255).toInt(),
            (glowColor.blue * 255).toInt()
        )
    }
    val interaction = remember { MutableInteractionSource() }
    val faceBitmap = rememberCroppedFaceBitmap()

    // Track lifecycle so the 60fps rig loop pauses completely when backgrounded or locked.
    val lifecycleOwner = LocalLifecycleOwner.current
    var isStarted by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isStarted = event.targetState.isAtLeast(Lifecycle.State.STARTED)
        }
        isStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var rigPose by remember { mutableStateOf(FaceRigPose()) }
    var clockSec by remember { mutableFloatStateOf(0f) }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }

    // Pre-allocated mesh vertex buffer — zero per-frame garbage collection pressure.
    val vertexBuffer = remember { FloatArray((MESH_COLS + 1) * (MESH_ROWS + 1) * 2) }
    val cavityPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val teethPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val lipShadePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val eyePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val lashPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    }
    val reusablePath = remember { Path() }

    // Drive the live rig loop only while visible; also run whenever speaking/listening/wakePulse is active.
    val shouldTick = isStarted && (
        animated ||
            faceState == FaceVisualState.SPEAKING ||
            lipFrame.active ||
            wakePulseAtMillis > 0L
        )
    LaunchedEffect(shouldTick, faceState, animated, wakePulseAtMillis) {
        if (!shouldTick) return@LaunchedEffect
        lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dtSec = if (lastFrameNanos == 0L) 0.016f
                else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastFrameNanos = frameNanos
                clockSec += dtSec
                val wakePulse = FaceRigController.computeWakePulse(System.currentTimeMillis(), wakePulseAtMillis)
                rigPose = FaceRigController.updatePose(
                    prev = rigPose,
                    faceState = faceState,
                    lipFrame = lipFrame,
                    micAudioLevel = audioLevel,
                    timeSec = clockSec,
                    dtSec = dtSec,
                    wakePulse = wakePulse,
                    animated = animated
                )
            }
        }
    }

    val effectiveAudio = if (faceState == FaceVisualState.SPEAKING) lipFrame.energy else audioLevel

    Box(
        modifier = modifier
            .width(faceWidth)
            .height(faceHeight)
            .clipToBounds()
            .drawBehind {
                // Soft state-reactive aura behind the head
                val center = Offset(size.width / 2f, size.height * 0.40f)
                val radius = size.width * (0.50f + rigPose.wakePulse * 0.09f)
                val glowA = (faceGlowAlpha(faceState, effectiveAudio, motion.pulse.value) + rigPose.wakePulse * 0.25f)
                    .coerceIn(0f, 0.92f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = glowA), Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )

                // Restrained holographic HUD halo arcs (subtle, never overpowering the face)
                if (animated || rigPose.wakePulse > 0.05f) {
                    val arcR = size.width * 0.46f
                    val arcTopLeft = Offset(center.x - arcR, center.y - arcR)
                    val arcSize = androidx.compose.ui.geometry.Size(arcR * 2f, arcR * 2f)
                    val arcAlpha = (0.14f + rigPose.hudIntensity * 0.22f).coerceIn(0.10f, 0.55f)
                    val sweepOffset = if (faceState == FaceVisualState.THINKING) {
                        clockSec * 38f
                    } else {
                        clockSec * 6f
                    }
                    drawArc(
                        color = glowColor.copy(alpha = arcAlpha),
                        startAngle = -60f + sweepOffset,
                        sweepAngle = 72f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                    drawArc(
                        color = glowColor.copy(alpha = arcAlpha * 0.7f),
                        startAngle = 128f - sweepOffset * 0.75f,
                        sweepAngle = 64f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                }

                // Wake-up activation ripple ring when "JARVIS" is triggered
                if (rigPose.wakePulse > 0.02f) {
                    val expand = 1f - rigPose.wakePulse
                    val rippleR = size.width * (0.28f + expand * 0.34f)
                    drawCircle(
                        color = GlowIce.copy(alpha = rigPose.wakePulse * 0.55f),
                        radius = rippleR,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            .semantics {
                contentDescription = "JARVIS AI face, ${faceState.label}. Tap to talk."
                role = Role.Button
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (faceBitmap != null && !faceBitmap.isRecycled) {
            // Live 2D Mesh-Rigged Portrait with real jaw/lip/teeth, blink, gaze & expression overlays
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        scaleX = rigPose.breathScale
                        scaleY = rigPose.breathScale
                        rotationZ = rigPose.headTiltDeg
                        translationX = rigPose.headShiftX * 3.dp.toPx()
                        translationY = rigPose.headShiftY * 4.dp.toPx()
                    }
                    .fadeEdges()
            ) {
                computeDeformedMesh(vertexBuffer, size.width, size.height, rigPose)
                drawIntoCanvas { composeCanvas ->
                    val nc = composeCanvas.nativeCanvas
                    nc.drawBitmapMesh(
                        faceBitmap,
                        MESH_COLS,
                        MESH_ROWS,
                        vertexBuffer,
                        0,
                        null,
                        0,
                        null
                    )
                    drawMouthInterior(
                        canvas = nc,
                        width = size.width,
                        height = size.height,
                        pose = rigPose,
                        cavityPaint = cavityPaint,
                        teethPaint = teethPaint,
                        lipShadePaint = lipShadePaint,
                        path = reusablePath
                    )
                    drawEyesAndBlink(
                        canvas = nc,
                        width = size.width,
                        height = size.height,
                        pose = rigPose,
                        accentArgb = glowArgb,
                        paint = eyePaint,
                        lashPaint = lashPaint,
                        path = reusablePath
                    )
                }
            }
        } else {
            // Graceful fallback if bitmap decode ever fails
            Image(
                painter = painterResource(id = R.drawable.jarvis_cinematic_face),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        scaleX = rigPose.breathScale
                        scaleY = rigPose.breathScale
                        translationY = motion.drift.value * 4.dp.toPx()
                    }
                    .fadeEdges()
            )
        }

        // Very subtle restrained holographic scan shimmer
        if (animated) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val y = size.height * motion.scan.value
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, glowColor.copy(alpha = 0.055f), Color.Transparent),
                        startY = y - size.height * 0.06f,
                        endY = y + size.height * 0.06f
                    )
                )
                drawLine(
                    color = glowColor.copy(alpha = 0.16f + rigPose.wakePulse * 0.30f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 0.9.dp.toPx()
                )
            }
        }
    }
}

/**
 * Ambient particles that drift across the whole home screen. They are decorative only and do not
 * handle touch. The loop is seamless because every particle moves a whole number of cycles per loop.
 */
@Composable
fun CinematicAmbientField(motion: CinematicFaceMotion, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val px = 1.dp.toPx()
        val t = motion.clock.value
        for (i in 0 until AMBIENT_PARTICLES) {
            val seedX = frac(i * 0.6180339f)
            val seedY = frac(i * 0.7548776f)
            val speed = 1 + i % 3
            val x = size.width * seedX + 6f * px * sin(t * TAU * 2f + i)
            val y = size.height * frac(seedY - t * speed)
            val alpha = 0.08f + 0.22f * abs(sin(t * TAU * 3f + i))
            drawCircle(
                color = GlowBlue.copy(alpha = alpha),
                radius = (0.8f + 1.4f * seedX) * px,
                center = Offset(x, y)
            )
        }
    }
}

/** Multiplies the image alpha by a soft edge mask, so the image blends into the dark background. */
private fun Modifier.fadeEdges(): Modifier = drawWithCache {
    val fadeX = Brush.horizontalGradient(
        0f to Color.Transparent,
        FADE_X to Color.Black,
        (1f - FADE_X) to Color.Black,
        1f to Color.Transparent,
        startX = 0f,
        endX = size.width
    )
    val fadeY = Brush.verticalGradient(
        0f to Color.Transparent,
        FADE_TOP to Color.Black,
        (1f - FADE_BOTTOM) to Color.Black,
        1f to Color.Transparent,
        startY = 0f,
        endY = size.height
    )
    onDrawWithContent {
        drawContent()
        drawRect(brush = fadeX, blendMode = BlendMode.DstIn)
        drawRect(brush = fadeY, blendMode = BlendMode.DstIn)
    }
}

private fun frac(x: Float): Float = x - floor(x)
