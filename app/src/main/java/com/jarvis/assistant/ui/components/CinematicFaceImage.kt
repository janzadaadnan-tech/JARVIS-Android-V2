package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.voice.LipSyncTracker
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/*
 * Cinematic AI face, built on the approved static image R.drawable.jarvis_cinematic_face.
 *
 * The face is NOT redrawn with Canvas. RiggedFace warps small patches of the approved image (eyelids,
 * eye gaze, mouth and jaw) with a mesh, and the Canvas layers here only add light and motion around it:
 * a state-coloured glow, a scan line, drifting ambient particles and a gentle float.
 * Blinking and gaze are timed by FaceAnimator. The mouth follows the real audio playback position
 * through LipSyncTracker and is closed whenever JARVIS is silent.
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

private val GlowBlue = Color(0xFF2EA8FF)
private val GlowIce = Color(0xFFBDEBFF)
private val TAU = (2.0 * PI).toFloat()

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
 * While speaking it uses a slow pulse. That pulse is not tied to the voice output.
 */
fun faceGlowAlpha(state: FaceVisualState, audioLevel: Float, pulse: Float): Float {
    val p = pulse.coerceIn(0f, 1f)
    val alpha = when (state) {
        FaceVisualState.LISTENING -> 0.30f + 0.35f * audioLevel.coerceIn(0f, 1f)
        FaceVisualState.SPEAKING -> 0.30f + 0.12f * p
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

/**
 * Infinite animations only when [animated] is true (animations on, not low-power). Otherwise every
 * value stays still, so the screen draws one frame and uses almost no battery.
 */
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
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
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
 * The face image: the approved asset, centre-cropped, with soft edges, a state-coloured glow,
 * a scan line and a gentle float. Tapping it runs the existing voice flow through [onClick].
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
    lipSync: LipSyncTracker? = null
) {
    val faceWidth = faceHeight * CINEMATIC_FACE_ASPECT
    val glowColor = glowColorFor(faceState)
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .width(faceWidth)
            .height(faceHeight)
            .clipToBounds()
            .drawBehind {
                // Soft glow behind the head. It fades to transparent inside the box.
                val center = Offset(size.width / 2f, size.height * 0.40f)
                val radius = size.width * 0.5f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = faceGlowAlpha(faceState, audioLevel, motion.pulse.value)),
                            Color.Transparent
                        ),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
            }
            .semantics {
                contentDescription = "JARVIS AI face, ${faceState.label}. Tap to talk."
                role = Role.Button
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        RiggedFace(
            faceState = faceState,
            audioLevel = audioLevel,
            animated = animated,
            lipSync = lipSync,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Offscreen so the edge fade below only affects the face, not the glow behind it.
                    compositingStrategy = CompositingStrategy.Offscreen
                    val breath = 1f + 0.006f * motion.pulse.value
                    scaleX = breath
                    scaleY = breath
                    translationY = motion.drift.value * 4.dp.toPx()
                }
                .fadeEdges()
        )

        if (animated) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val y = size.height * motion.scan.value
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, glowColor.copy(alpha = 0.10f), Color.Transparent),
                        startY = y - size.height * 0.08f,
                        endY = y + size.height * 0.08f
                    )
                )
                drawLine(
                    color = glowColor.copy(alpha = 0.35f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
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
