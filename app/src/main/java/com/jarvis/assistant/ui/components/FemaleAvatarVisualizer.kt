package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Electric blue used for the hologram lines, glow and eyes. */
private val FaceBlue = Color(0xFF2EA8FF)
/** Pale ice tone for highlights and the speaking ripple. */
private val FaceIce = Color(0xFFBDEBFF)
/** Deep navy used for the inside of the open mouth. */
private val FaceDeep = Color(0xFF021629)

private val TAU = (2.0 * PI).toFloat()
private const val PARTICLE_COUNT = 36

/**
 * Cinematic holographic AI face (the JARVIS home face).
 *
 * Drawn entirely with Compose Canvas, so there are no image assets or external libraries.
 * - IDLE: calm breathing, blinking, slow orbit rings, drifting particles.
 * - LISTENING: rings and glow react to the microphone level ([audioLevel]).
 * - THINKING: fast amber energy arcs.
 * - SPEAKING: mouth moves. The app does not expose playback amplitude, so the movement is simulated
 *   (see [FaceMotion]) and a real level is used only if one is reported above silence.
 * - ERROR / OFFLINE: rose brackets pulse softly; the layout does not change.
 *
 * With [animated] = false (animations disabled or low-power mode) it draws one still frame and runs no
 * infinite animations, which keeps battery use low.
 */
@Composable
fun FemaleAvatarVisualizer(
    status: AssistantStatus = AssistantStatus.ONLINE,
    isListening: Boolean = false,
    isThinking: Boolean = false,
    isSpeaking: Boolean = false,
    audioLevel: Float = 0f,
    onClick: () -> Unit = {},
    avatarSize: Dp = 150.dp,
    modifier: Modifier = Modifier,
    animated: Boolean = true
) {
    val state = faceVisualStateFor(status, isListening, isThinking, isSpeaking)
    Box(
        modifier = modifier
            .size(avatarSize)
            .testTag("female_avatar_visualizer")
            .semantics { contentDescription = "JARVIS face, ${state.label}" }
            .clip(CircleShape)
            .background(Color(0xFF040A14).copy(alpha = 0.65f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (animated) {
            AnimatedFaceCanvas(state = state, audioLevel = audioLevel, modifier = Modifier.fillMaxSize().padding(4.dp))
        } else {
            StaticFaceCanvas(state = state, audioLevel = audioLevel, modifier = Modifier.fillMaxSize().padding(4.dp))
        }
    }
}

/** Everything the face needs for one frame. */
private class FaceFrame(
    val clock: Float,
    val breath: Float,
    val floatY: Float,
    val ringRot: Float,
    val coreRot: Float,
    val scanline: Float,
    val blink: Float,
    val glow: Float,
    val particlePhase: Float
)

@Composable
private fun AnimatedFaceCanvas(state: FaceVisualState, audioLevel: Float, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "cinematic_face")
    // Running clock in seconds (0..1000). Drives mouth motion and effects.
    val clock by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(1_000_000, easing = LinearEasing), RepeatMode.Restart),
        label = "face_clock"
    )
    val breath by transition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.015f,
        animationSpec = infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "face_breath"
    )
    val floatY by transition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(3600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "face_float"
    )
    val ring by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "face_ring"
    )
    val scan by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "face_scan"
    )
    val glow by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "face_glow"
    )

    // Random eyelid blink, with an occasional double blink.
    val blink = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3500L + (Math.random() * 2000).toLong())
            blink.animateTo(0.05f, animationSpec = tween(110, easing = FastOutSlowInEasing))
            blink.animateTo(1f, animationSpec = tween(140, easing = FastOutSlowInEasing))
            if (Math.random() > 0.7) {
                kotlinx.coroutines.delay(120L)
                blink.animateTo(0.05f, animationSpec = tween(90, easing = FastOutSlowInEasing))
                blink.animateTo(1f, animationSpec = tween(130, easing = FastOutSlowInEasing))
            }
        }
    }

    // Thinking spins the inner ticks faster; other states spin them slowly.
    val coreSpin = if (state == FaceVisualState.THINKING) 2.2f else 0.6f
    val frame = FaceFrame(
        clock = clock,
        breath = breath,
        floatY = floatY,
        ringRot = ring,
        coreRot = -ring * coreSpin,
        scanline = scan,
        blink = blink.value,
        glow = glow,
        particlePhase = (clock / 6f) % 1f
    )
    Canvas(modifier = modifier) {
        drawCinematicFace(frame, state, audioLevel)
    }
}

@Composable
private fun StaticFaceCanvas(state: FaceVisualState, audioLevel: Float, modifier: Modifier) {
    val frame = FaceFrame(
        clock = 0f,
        breath = 1f,
        floatY = 0f,
        ringRot = 0f,
        coreRot = 0f,
        scanline = 0.5f,
        blink = 1f,
        glow = 0.85f,
        particlePhase = 0f
    )
    Canvas(modifier = modifier) {
        drawCinematicFace(frame, state, audioLevel)
    }
}

private fun frac(x: Float): Float = x - floor(x)

private fun accentFor(state: FaceVisualState): Color = when (state) {
    FaceVisualState.LISTENING -> JarvisEmerald
    FaceVisualState.THINKING -> JarvisAmber
    FaceVisualState.ERROR -> JarvisRose
    FaceVisualState.SPEAKING -> FaceIce
    FaceVisualState.IDLE -> FaceBlue
}

private fun DrawScope.drawCinematicFace(f: FaceFrame, state: FaceVisualState, audioLevel: Float) {
    val base = (minOf(size.width, size.height) / 2f) * 0.9f
    val center = Offset(size.width / 2f, size.height / 2f + f.floatY)
    val u = base * f.breath * 0.012f
    val accent = accentFor(state)
    val eyeColor = when (state) {
        FaceVisualState.ERROR -> JarvisRose
        FaceVisualState.THINKING -> JarvisAmber
        else -> FaceBlue
    }
    val speaking = state == FaceVisualState.SPEAKING
    val mouth = FaceMotion.mouthOpen(f.clock, speaking, if (speaking) audioLevel else 0f)

    // 1. Ambient blue halo behind the head (layered light)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(FaceBlue.copy(alpha = 0.30f * f.glow), FaceBlue.copy(alpha = 0.07f), Color.Transparent),
            center = center,
            radius = base * 1.08f
        ),
        radius = base * 1.08f,
        center = center
    )

    drawParticles(center, base, f, accent)
    drawRings(center, base, f, state, audioLevel, accent)
    drawBustAndNeck(center, u)
    drawFaceBody(center, u, f)
    drawEyes(center, u, f.blink, eyeColor, f.glow)
    drawNoseAndBrows(center, u)
    drawMouth(center, u, mouth, speaking)

    // Holographic scanline sweeping down the face
    val scanY = center.y - base + 2f * base * f.scanline
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, FaceBlue.copy(alpha = 0.40f), Color.Transparent),
            startX = center.x - base * 0.8f,
            endX = center.x + base * 0.8f
        ),
        start = Offset(center.x - base * 0.8f, scanY),
        end = Offset(center.x + base * 0.8f, scanY),
        strokeWidth = 1.5.dp.toPx()
    )

    // Cinematic vignette: darkens the edges so the face glows in the centre
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)),
            center = center,
            radius = base * 1.15f
        ),
        radius = base * 1.15f,
        center = center
    )
}

/** Drifting particles around the head. Positions come from the frame phase, so no allocation per particle. */
private fun DrawScope.drawParticles(center: Offset, base: Float, f: FaceFrame, accent: Color) {
    val px = 1.dp.toPx()
    for (i in 0 until PARTICLE_COUNT) {
        val seed = frac(i * 0.6180339f)
        val orbit = f.particlePhase * TAU * (0.15f + (i % 4) * 0.06f) + i * 1.7f
        val radius = base * (0.95f + 0.4f * frac(i * 0.7548776f))
        val x = center.x + radius * cos(orbit)
        val y = center.y + radius * sin(orbit) * 0.82f
        val alpha = ((0.12f + 0.45f * abs(sin(f.particlePhase * TAU * 2f + i))) * f.glow).coerceIn(0f, 1f)
        drawCircle(
            color = accent.copy(alpha = alpha),
            radius = (0.8f + seed * 1.6f) * px,
            center = Offset(x, y)
        )
    }
}

/** HUD rings: rotating segments, state-driven pulses and ticks. */
private fun DrawScope.drawRings(
    center: Offset,
    base: Float,
    f: FaceFrame,
    state: FaceVisualState,
    audioLevel: Float,
    accent: Color
) {
    val px = 1.dp.toPx()
    val outerTopLeft = Offset(center.x - base * 0.97f, center.y - base * 0.97f)
    val outerSize = Size(base * 1.94f, base * 1.94f)

    drawCircle(color = accent.copy(alpha = 0.22f), radius = base, center = center, style = Stroke(width = px))

    // Listening: the ring swells with the microphone level
    if (state == FaceVisualState.LISTENING) {
        val react = audioLevel.coerceIn(0f, 1f)
        drawCircle(
            color = accent.copy(alpha = 0.25f + 0.5f * react),
            radius = base * (1.0f + 0.10f * react),
            center = center,
            style = Stroke(width = (1.2f + 2f * react) * px)
        )
    }

    val sweep = when (state) {
        FaceVisualState.LISTENING -> 52f
        FaceVisualState.THINKING -> 70f
        else -> 28f
    }
    for (i in 0 until 4) {
        drawArc(
            color = accent.copy(alpha = 0.7f),
            startAngle = f.ringRot + i * 90f + 12f,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(width = 2f * px, cap = StrokeCap.Round)
        )
    }

    // Speaking: soft ripples expand outward
    if (state == FaceVisualState.SPEAKING) {
        for (k in 0 until 3) {
            val p = frac(f.clock * 0.7f + k / 3f)
            drawCircle(
                color = FaceIce.copy(alpha = (1f - p) * 0.35f),
                radius = base * (0.92f + 0.22f * p),
                center = center,
                style = Stroke(width = 1.2f * px)
            )
        }
    }

    // Thinking: fast counter-rotating energy arcs
    if (state == FaceVisualState.THINKING) {
        val inner = base * 1.72f
        for (i in 0 until 6) {
            drawArc(
                color = JarvisAmber.copy(alpha = 0.6f),
                startAngle = f.coreRot + i * 60f,
                sweepAngle = 18f,
                useCenter = false,
                topLeft = Offset(center.x - inner / 2f, center.y - inner / 2f),
                size = Size(inner, inner),
                style = Stroke(width = 2f * px, cap = StrokeCap.Round)
            )
        }
    }

    // Error / offline: a soft rose pulse, layout unchanged
    if (state == FaceVisualState.ERROR) {
        val a = 0.3f + 0.3f * (0.5f + 0.5f * sin(f.clock * TAU * 0.5f))
        drawCircle(color = JarvisRose.copy(alpha = a), radius = base * 1.02f, center = center, style = Stroke(width = 1.5f * px))
    }

    // Tick marks that rotate with the core
    val mid = base * 0.88f
    for (j in 0 until 6) {
        val angle = Math.toRadians((f.coreRot + j * 60f).toDouble())
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        drawLine(
            color = accent.copy(alpha = if (state == FaceVisualState.THINKING) 0.85f else 0.45f),
            start = Offset(center.x + (mid - 4f * px) * c, center.y + (mid - 4f * px) * s),
            end = Offset(center.x + (mid + 4f * px) * c, center.y + (mid + 4f * px) * s),
            strokeWidth = 1.5f * px
        )
    }
}

private fun DrawScope.drawBustAndNeck(center: Offset, u: Float) {
    val px = 1.dp.toPx()
    val neckWidth = 18f * u
    val neckTopY = center.y + 24f * u
    val shoulderY = center.y + 44f * u
    val neck = Path().apply {
        moveTo(center.x - neckWidth, neckTopY)
        quadraticBezierTo(center.x - neckWidth * 1.5f, shoulderY - 8f * u, center.x - 48f * u, shoulderY)
        moveTo(center.x + neckWidth, neckTopY)
        quadraticBezierTo(center.x + neckWidth * 1.5f, shoulderY - 8f * u, center.x + 48f * u, shoulderY)
    }
    drawPath(neck, color = FaceBlue.copy(alpha = 0.30f), style = Stroke(width = 1.5f * px, cap = StrokeCap.Round))
    val collar = Path().apply {
        moveTo(center.x - 22f * u, shoulderY - 2f * u)
        quadraticBezierTo(center.x, shoulderY + 4f * u, center.x + 22f * u, shoulderY - 2f * u)
    }
    drawPath(collar, color = FaceBlue.copy(alpha = 0.22f), style = Stroke(width = 1.2f * px, cap = StrokeCap.Round))
}

/** Head outline with a translucent gradient fill, scanlines, a forehead highlight and hair. */
private fun DrawScope.drawFaceBody(center: Offset, u: Float, f: FaceFrame) {
    val px = 1.dp.toPx()
    val cheekW = 28f * u
    val templeY = center.y - 20f * u
    val chinY = center.y + 25f * u
    val cheekY = center.y + 2f * u

    val head = Path().apply {
        moveTo(center.x - cheekW, templeY)
        cubicTo(center.x - cheekW, cheekY, center.x - 12f * u, chinY, center.x, chinY)
        cubicTo(center.x + 12f * u, chinY, center.x + cheekW, cheekY, center.x + cheekW, templeY)
        quadraticBezierTo(center.x, center.y - 40f * u, center.x - cheekW, templeY)
        close()
    }
    drawPath(
        path = head,
        brush = Brush.verticalGradient(
            colors = listOf(FaceBlue.copy(alpha = 0.26f), FaceBlue.copy(alpha = 0.03f)),
            startY = center.y - 40f * u,
            endY = chinY
        )
    )
    drawPath(head, color = FaceBlue.copy(alpha = 0.85f), style = Stroke(width = 1.8f * px, cap = StrokeCap.Round))

    // Hologram scanlines across the face
    var y = center.y - 36f * u
    while (y < chinY) {
        drawLine(
            color = FaceBlue.copy(alpha = 0.08f),
            start = Offset(center.x - cheekW, y),
            end = Offset(center.x + cheekW, y),
            strokeWidth = 1f * px
        )
        y += 3f * px
    }

    // Forehead light (top-lit highlight)
    drawArc(
        color = FaceIce.copy(alpha = 0.35f * f.glow),
        startAngle = 200f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(center.x - cheekW, templeY - 14f * u),
        size = Size(cheekW * 2f, 40f * u),
        style = Stroke(width = 1.2f * px, cap = StrokeCap.Round)
    )

    // Hair: crown, cascading sides and a fringe
    val hair = Path().apply {
        moveTo(center.x - cheekW - 4f * u, templeY)
        cubicTo(center.x - 30f * u, center.y - 42f * u, center.x + 30f * u, center.y - 42f * u, center.x + cheekW + 4f * u, templeY)
        cubicTo(center.x + 34f * u, center.y + 8f * u, center.x + 24f * u, center.y + 28f * u, center.x + 20f * u, center.y + 34f * u)
        moveTo(center.x - cheekW - 4f * u, templeY)
        cubicTo(center.x - 34f * u, center.y + 8f * u, center.x - 24f * u, center.y + 28f * u, center.x - 20f * u, center.y + 34f * u)
    }
    drawPath(hair, color = FaceBlue.copy(alpha = 0.55f), style = Stroke(width = 1.5f * px, cap = StrokeCap.Round))
    val fringe = Path().apply {
        moveTo(center.x - 24f * u, templeY + 2f * u)
        quadraticBezierTo(center.x - 6f * u, center.y - 22f * u, center.x + 6f * u, center.y - 14f * u)
        quadraticBezierTo(center.x + 18f * u, center.y - 18f * u, center.x + cheekW - 2f * u, templeY + 2f * u)
    }
    drawPath(fringe, color = FaceBlue.copy(alpha = 0.40f), style = Stroke(width = 1.2f * px, cap = StrokeCap.Round))
}

/** Glowing almond eyes with a blink. Blue by default, rose on error and amber while thinking. */
private fun DrawScope.drawEyes(center: Offset, u: Float, blink: Float, eyeColor: Color, glow: Float) {
    val px = 1.dp.toPx()
    val eyeY = center.y - 2f * u
    val open = blink.coerceIn(0.05f, 1f)
    val eyeW = 10f * u
    val eyeH = 5f * u * open
    for (side in listOf(-1f, 1f)) {
        val c = Offset(center.x + side * 13f * u, eyeY)
        // Soft glow behind each eye
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(eyeColor.copy(alpha = 0.55f * glow), Color.Transparent),
                center = c,
                radius = 10f * u
            ),
            radius = 10f * u,
            center = c
        )
        val almond = Path().apply {
            moveTo(c.x - eyeW / 2f, c.y)
            quadraticBezierTo(c.x, c.y - eyeH, c.x + eyeW / 2f, c.y)
            quadraticBezierTo(c.x, c.y + eyeH, c.x - eyeW / 2f, c.y)
            close()
        }
        drawPath(almond, color = eyeColor.copy(alpha = 0.95f), style = Stroke(width = 1.6f * px, cap = StrokeCap.Round))
        if (open > 0.35f) {
            drawCircle(color = eyeColor.copy(alpha = 0.9f), radius = 2.8f * u * open, center = c)
            drawCircle(color = Color.White.copy(alpha = 0.95f), radius = 1.1f * u * open, center = c)
            drawCircle(color = Color.White.copy(alpha = 0.8f), radius = 0.45f * u, center = Offset(c.x + 0.9f * u, c.y - 0.9f * u))
        }
    }
}

private fun DrawScope.drawNoseAndBrows(center: Offset, u: Float) {
    val px = 1.dp.toPx()
    val browY = center.y - 8f * u
    val browLeft = Path().apply {
        moveTo(center.x - 20f * u, browY + 1f * u)
        quadraticBezierTo(center.x - 14f * u, browY - 3f * u, center.x - 6f * u, browY)
    }
    val browRight = Path().apply {
        moveTo(center.x + 6f * u, browY)
        quadraticBezierTo(center.x + 14f * u, browY - 3f * u, center.x + 20f * u, browY + 1f * u)
    }
    drawPath(browLeft, FaceIce.copy(alpha = 0.7f), style = Stroke(width = 1.5f * px, cap = StrokeCap.Round))
    drawPath(browRight, FaceIce.copy(alpha = 0.7f), style = Stroke(width = 1.5f * px, cap = StrokeCap.Round))

    val eyeY = center.y - 2f * u
    val noseTipY = center.y + 9f * u
    val nose = Path().apply {
        moveTo(center.x - 1f * u, eyeY + 1f * u)
        lineTo(center.x - 1.5f * u, noseTipY - 2f * u)
        quadraticBezierTo(center.x, noseTipY + 1f * u, center.x + 3f * u, noseTipY)
    }
    drawPath(nose, FaceBlue.copy(alpha = 0.55f), style = Stroke(width = 1.3f * px, cap = StrokeCap.Round))
}

/**
 * Lips. [open] is 0..1 from [FaceMotion]: the upper lip stays put, the lower lip drops and a dark
 * aperture appears behind it while JARVIS speaks.
 */
private fun DrawScope.drawMouth(center: Offset, u: Float, open: Float, speaking: Boolean) {
    val px = 1.dp.toPx()
    val mouthY = center.y + 17f * u
    val mouthW = 12f * u
    val left = Offset(center.x - mouthW / 2f, mouthY)
    val right = Offset(center.x + mouthW / 2f, mouthY)
    val drop = open * 7f * u
    val lowerCtrlY = mouthY + drop * 2f + 2f * u

    if (speaking && open > 0.08f) {
        // Aperture: dark inside of the mouth
        val aperture = Path().apply {
            moveTo(left.x, left.y)
            quadraticBezierTo(center.x, mouthY - 0.6f * u, right.x, right.y)
            quadraticBezierTo(center.x, lowerCtrlY, left.x, left.y)
            close()
        }
        drawPath(aperture, FaceDeep.copy(alpha = 0.85f * open))
        // Warm glow under the mouth while speaking
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(FaceBlue.copy(alpha = 0.25f * open), Color.Transparent),
                center = Offset(center.x, mouthY + drop),
                radius = 8f * u
            ),
            radius = 8f * u,
            center = Offset(center.x, mouthY + drop)
        )
    }

    val upper = Path().apply {
        moveTo(left.x, left.y)
        cubicTo(center.x - mouthW / 4f, mouthY - 2.5f * u, center.x, mouthY - 1f * u, center.x, mouthY - 1.5f * u)
        cubicTo(center.x, mouthY - 1f * u, center.x + mouthW / 4f, mouthY - 2.5f * u, right.x, right.y)
    }
    drawPath(upper, FaceBlue.copy(alpha = 0.95f), style = Stroke(width = 1.6f * px, cap = StrokeCap.Round))

    val lower = Path().apply {
        moveTo(left.x, left.y)
        quadraticBezierTo(center.x, lowerCtrlY, right.x, right.y)
    }
    drawPath(lower, FaceBlue.copy(alpha = 0.95f), style = Stroke(width = 1.6f * px, cap = StrokeCap.Round))
}
