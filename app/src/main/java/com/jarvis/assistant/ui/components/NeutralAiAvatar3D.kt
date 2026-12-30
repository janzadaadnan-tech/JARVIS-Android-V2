package com.jarvis.assistant.ui.components

import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Cut-out portrait and its closed-eyelid overlay. Landmarks live in [FaceArt]. */
const val JARVIS_FACE_ASSET = "jarvis_face.webp"
const val JARVIS_EYES_CLOSED_ASSET = "jarvis_eyes_closed.webp"

private const val ART_W = FaceArt.SIZE
private const val ART_H = FaceArt.SIZE

// A row of the mesh falls exactly on the lip line (row 56 of 98).
private const val MESH_W = 64
private const val MESH_H = 98

private val Cyan = Color(0xFF16DFFF)
private val Blue = Color(0xFF087DFF)
private val Ice = Color(0xFFB8F4FF)
private val Cavity = Color(0xFF020E28)

/**
 * Holographic AI face: the bundled portrait with live eyelids, mouth, scanlines,
 * particles, HUD rings and pedestal. Draws with a transparent background.
 */
@Composable
fun NeutralAiAvatar3D(
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val art = remember {
        fun load(name: String): ImageBitmap? = runCatching {
            context.assets.open(name).use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }.getOrNull()
        FaceLayers(load(JARVIS_FACE_ASSET), load(JARVIS_EYES_CLOSED_ASSET))
    }
    val state by rememberUpdatedState(AvatarMotion.state(isListening, isThinking, isSpeaking))
    val level by rememberUpdatedState(audioLevel.coerceIn(0f, 1f))

    // Both values are read only while drawing, so frames redraw without recomposing.
    var time by remember { mutableFloatStateOf(0f) }
    var ringAngle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
            last = now
            time += delta
            ringAngle = (ringAngle + delta * AvatarMotion.ringSpeed(state)) % 3600f
        }
    }

    Box(
        modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null, // a ripple would paint a rectangle behind the hologram
            onClickLabel = "Talk to JARVIS",
            onClick = onClick
        )
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val frame = faceFrame()
            val pulse = pulseFor(state, time, level)
            drawAura(frame, pulse)
            drawRings(frame, ringAngle, pulse)
            drawPedestal(frame, ringAngle, pulse)
        }
        // Offscreen layer so scanlines and tint touch only the face pixels.
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
            if (art.face != null) drawFace(art, faceFrame(), time, state, level)
        }
        Canvas(Modifier.fillMaxSize()) {
            drawParticles(faceFrame(), time, state)
        }
    }
}

private class FaceLayers(val face: ImageBitmap?, val eyesClosed: ImageBitmap?) {
    val vertices = FloatArray((MESH_W + 1) * (MESH_H + 1) * 2)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
}

private fun pulseFor(state: AvatarState, time: Float, level: Float): Float = when (state) {
    AvatarState.IDLE -> 0.35f + 0.08f * sin(time * 1.6f)
    AvatarState.LISTENING -> 0.80f + 0.12f * sin(time * 6f) + 0.08f * level
    AvatarState.THINKING -> 0.55f + 0.15f * sin(time * 4f)
    AvatarState.SPEAKING -> 0.55f + 0.40f * AvatarMotion.mouthOpen(time, state)
}

/** Where the artwork sits: square, shoulders resting just above the bottom edge. */
private fun DrawScope.faceFrame(): Rect {
    val side = min(size.width, size.height * 0.96f)
    val left = (size.width - side) / 2f
    val top = (size.height * 0.98f - side).coerceAtLeast(0f) / 2f
    return Rect(left, top, left + side, top + side)
}

private fun DrawScope.drawAura(frame: Rect, pulse: Float) {
    val center = Offset(frame.center.x, frame.top + frame.height * 0.45f)
    val radius = frame.width * 0.72f
    drawCircle(
        Brush.radialGradient(
            listOf(Blue.copy(alpha = 0.34f * pulse), Color.Transparent),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

private fun DrawScope.drawRings(frame: Rect, angle: Float, pulse: Float) {
    val center = Offset(frame.center.x, frame.top + frame.height * 0.45f)
    val base = min(frame.width * 0.46f, size.width * 0.48f)
    fun arc(radius: Float, start: Float, sweep: Float, stroke: Float, alpha: Float, color: Color = Cyan) {
        drawArc(
            color.copy(alpha = alpha.coerceIn(0f, 1f)),
            start, sweep, false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
    }
    val unit = frame.width / 640f
    arc(base, 0f, 360f, 1.5f * unit, 0.22f)
    arc(base * 0.90f, 0f, 360f, 1f * unit, 0.16f)
    repeat(2) { arc(base, angle + it * 180f, 70f, 6f * unit, 0.35f + 0.6f * pulse) }
    repeat(3) { arc(base * 0.90f, -angle * 1.4f + it * 120f, 38f, 3f * unit, 0.30f + 0.5f * pulse, Blue) }
    repeat(36) { arc(base * 1.08f, angle * 0.4f + it * 10f, 2f, 7f * unit, 0.18f + 0.3f * pulse) }
}

private fun DrawScope.drawPedestal(frame: Rect, angle: Float, pulse: Float) {
    val center = Offset(frame.center.x, frame.bottom - frame.height * 0.01f)
    val unit = frame.width / 640f
    fun oval(scale: Float) = Rect(
        center.x - frame.width * 0.46f * scale, center.y - frame.width * 0.075f * scale,
        center.x + frame.width * 0.46f * scale, center.y + frame.width * 0.075f * scale
    )
    val glow = oval(1f)
    drawOval(
        Brush.radialGradient(listOf(Cyan.copy(alpha = 0.55f * pulse), Color.Transparent), center, glow.width / 2),
        glow.topLeft, glow.size
    )
    listOf(1f, 0.74f, 0.46f).forEachIndexed { index, scale ->
        val rect = oval(scale)
        drawOval(Cyan.copy(alpha = 0.28f), rect.topLeft, rect.size, style = Stroke(1.5f * unit))
        val direction = if (index % 2 == 0) 1f else -1f
        drawArc(
            Ice.copy(alpha = (0.35f + 0.6f * pulse).coerceAtMost(1f)),
            angle * direction * 1.6f + index * 90f, 80f, false,
            rect.topLeft, rect.size, style = Stroke(3.5f * unit, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawFace(art: FaceLayers, frame: Rect, time: Float, state: AvatarState, level: Float) {
    val bob = sin(time * 1.25f) * frame.height * 0.006f
    val breathe = 1f + 0.006f * sin(time * 1.25f + 0.8f)
    val tilt = if (state == AvatarState.THINKING) sin(time * 1.8f) * 1.2f else sin(time * 0.55f) * 0.5f
    val sway = sin(time * 0.4f) * frame.width * 0.004f
    val scale = frame.width / ART_W

    withTransform({
        translate(sway, bob)
        rotate(tilt, Offset(frame.center.x, frame.bottom))
        scale(breathe, breathe, Offset(frame.center.x, frame.bottom))
        translate(frame.left, frame.top)
        scale(scale, scale, Offset.Zero)
    }) {
        val open = AvatarMotion.mouthOpen(time, state)
        drawWarpedFace(art, open)
        drawMouthCavity(open)
        drawEyelids(art.eyesClosed, 1f - AvatarMotion.eyeOpenness(time))
    }

    // Moving scanlines plus a sweep bar, clipped to face pixels by SrcAtop.
    val spacing = 14f * scale
    var y = frame.top - spacing + (time * spacing * 1.4f) % spacing
    while (y < frame.bottom + spacing) {
        drawLine(Cavity.copy(alpha = 0.10f), Offset(0f, y), Offset(size.width, y), 2f * scale, blendMode = BlendMode.SrcAtop)
        y += spacing
    }
    val sweepSpeed = if (state == AvatarState.THINKING) 0.85f else 0.22f
    val sweepY = frame.top + frame.height * ((time * sweepSpeed) % 1f)
    val band = frame.height * 0.07f
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, Ice.copy(alpha = 0.20f), Color.Transparent), sweepY - band, sweepY + band),
        Offset(0f, sweepY - band), Size(size.width, band * 2), blendMode = BlendMode.SrcAtop
    )
    if (state == AvatarState.LISTENING) {
        val flash = 0.10f + 0.07f * sin(time * 6f) + 0.05f * level
        drawRect(Cyan.copy(alpha = flash.coerceIn(0f, 1f)), blendMode = BlendMode.SrcAtop)
    }
}

/** Draws the portrait through a mesh so the lower lip, chin and jaw move smoothly. */
private fun DrawScope.drawWarpedFace(art: FaceLayers, open: Float) {
    val face = art.face ?: return
    var index = 0
    for (row in 0..MESH_H) {
        val y = ART_H * row / MESH_H
        for (column in 0..MESH_W) {
            val x = ART_W * column / MESH_W
            art.vertices[index++] = x
            art.vertices[index++] = y + AvatarMotion.jawDrop(x, y, open)
        }
    }
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawBitmapMesh(face.asAndroidBitmap(), MESH_W, MESH_H, art.vertices, 0, null, 0, art.paint)
    }
}

/** Dark gap between the lips while speaking. */
private fun DrawScope.drawMouthCavity(open: Float) {
    if (open <= 0f) return
    val left = FaceArt.MOUTH_X - 74f
    val right = FaceArt.MOUTH_X + 74f
    val top = FaceArt.LIP_LINE - 1.5f
    val lens = Path().apply {
        moveTo(left, top)
        quadraticTo(FaceArt.MOUTH_X, top - 5f, right, top)
        quadraticTo(FaceArt.MOUTH_X, FaceArt.LIP_LINE + open * FaceArt.MAX_JAW_DROP * 2f, left, top)
        close()
    }
    drawPath(lens, Color(0xFF060A18).copy(alpha = (open * 4f).coerceAtMost(0.92f)))
}

/** Lowers the pre-rendered eyelids like a shutter with a curved edge. [closed] is 0..1. */
private fun DrawScope.drawEyelids(eyelids: ImageBitmap?, closed: Float) {
    if (eyelids == null || closed <= 0.02f) return
    val corner = FaceArt.EYE_Y - 6f + 12f * closed
    val control = FaceArt.EYE_Y - 18f + 84f * closed
    val shutter = Path().apply {
        for ((left, right) in FaceArt.EYES_X) {
            moveTo(left, FaceArt.EYE_Y - 50f)
            lineTo(right, FaceArt.EYE_Y - 50f)
            if (closed >= 0.98f) {
                lineTo(right, FaceArt.EYE_Y + 45f)
                lineTo(left, FaceArt.EYE_Y + 45f)
            } else {
                lineTo(right, corner)
                quadraticTo((left + right) / 2f, control, left, corner)
            }
            close()
        }
    }
    clipPath(shutter) { drawImage(eyelids) }
}

private fun DrawScope.drawParticles(frame: Rect, time: Float, state: AvatarState) {
    val speed = if (state == AvatarState.THINKING) 0.16f else 0.055f
    val unit = frame.width / 640f
    repeat(44) { i ->
        val rise = (i * 0.6180339f + time * speed * (0.6f + (i % 5) * 0.15f)) % 1f
        val angle = i * 2.3999632f + time * 0.15f
        val spread = frame.width * (0.40f + (i % 7) * 0.035f)
        val x = frame.center.x + cos(angle) * spread
        val y = frame.bottom - rise * frame.height
        val fade = sin(rise * PI.toFloat()).coerceIn(0f, 1f)
        drawCircle(Cyan.copy(alpha = 0.75f * fade), (1.6f + (i % 3)) * unit * 1.4f, Offset(x, y))
    }
}
