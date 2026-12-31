package com.jarvis.assistant.ui.components

import android.graphics.BitmapFactory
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Replace this file (same framing, transparent PNG) to change the face. */
const val JARVIS_FACE_ASSET = "jarvis_face.png"

// Landmarks are expressed in the coordinate space of the 640x840 face artwork.
private val Cyan = Color(0xFF16DFFF)
private val Blue = Color(0xFF087DFF)
private val Ice = Color(0xFFB8F4FF)
private val Cavity = Color(0xFF020E28)

/**
 * The locked portrait, cut out from its background, popping out of the HUD: real-pixel blinking and
 * lip movement, 3D head turn, depth shadow, rim light and rings that pass behind and in front.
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
    val face: ImageBitmap? = remember {
        runCatching {
            context.assets.open(JARVIS_FACE_ASSET).use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }.getOrNull()
    }
    val parts = remember(face) { face?.let { FaceParts(it.asAndroidBitmap()) } }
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
        // Behind the face: glow, far halves of the rings and the floating pedestal.
        Canvas(Modifier.fillMaxSize()) {
            val frame = faceFrame()
            val pulse = pulseFor(state, time, level)
            // Moves against the head turn, which reads as depth.
            translate(left = -sin(time * 0.6f) * frame.width * 0.018f) {
                drawAura(frame, pulse)
                drawRings(frame, ringAngle, pulse)
                drawPedestal(frame, ringAngle, pulse)
                drawOrbit(frame, ringAngle, pulse, front = false)
            }
        }
        // The head itself, turned in perspective.
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                val thinking = state == AvatarState.THINKING
                rotationY = sin(time * if (thinking) 1.4f else 0.6f) * 7f
                rotationX = sin(time * 0.45f) * 2.5f + if (state == AvatarState.LISTENING) 3f else 0f
                cameraDistance = 10f * density
                val breathe = 1.015f + 0.012f * sin(time * 1.25f)
                scaleX = breathe
                scaleY = breathe
                translationY = sin(time * 1.25f) * size.height * 0.008f
                compositingStrategy = CompositingStrategy.Offscreen
            }
        ) {
            val art = face ?: return@Canvas
            val frame = faceFrame()
            val pulse = pulseFor(state, time, level)
            drawDepth(art, frame, pulse)
            parts?.let { drawFace(art, it, frame, time, state, level) }
        }
        // In front of the face: near half of the orbit ring and rising particles.
        Canvas(Modifier.fillMaxSize()) {
            val frame = faceFrame()
            drawOrbit(frame, ringAngle, pulseFor(state, time, level), front = true)
            drawParticles(frame, time, state)
        }
    }
}

/** Cropped eye and mouth pieces that get bent by [AvatarWarp]. */
private class FaceParts(source: Bitmap) {
    class Part(source: Bitmap, val patch: AvatarWarp.Patch) {
        private val sx = source.width / AvatarWarp.ART
        private val sy = source.height / AvatarWarp.ART
        val bitmap: Bitmap = Bitmap.createBitmap(
            source, (patch.left * sx).toInt(), (patch.top * sy).toInt(),
            (patch.width * sx).toInt(), (patch.height * sy).toInt()
        )
        val vertices = FloatArray(AvatarWarp.vertexCount(patch) * 2)
    }

    val leftEye = Part(source, AvatarWarp.leftEye.patch)
    val rightEye = Part(source, AvatarWarp.rightEye.patch)
    val mouth = Part(source, AvatarWarp.mouth)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
}

private fun pulseFor(state: AvatarState, time: Float, level: Float): Float = when (state) {
    AvatarState.IDLE -> 0.35f + 0.08f * sin(time * 1.6f)
    AvatarState.LISTENING -> 0.80f + 0.12f * sin(time * 6f) + 0.08f * level
    AvatarState.THINKING -> 0.55f + 0.15f * sin(time * 4f)
    AvatarState.SPEAKING -> 0.55f + 0.40f * AvatarMotion.mouthOpen(time, state, level)
}

/** Square artwork, centred, with a little room for the pedestal. */
private fun DrawScope.faceFrame(): Rect {
    val side = min(size.width, size.height) * 0.96f
    val left = (size.width - side) / 2f
    val top = (size.height - side) * 0.3f
    return Rect(left, top, left + side, top + side)
}

private fun DrawScope.image(art: ImageBitmap, rect: Rect, alpha: Float = 1f, filter: ColorFilter? = null) {
    drawImage(
        art,
        dstOffset = IntOffset(rect.left.toInt(), rect.top.toInt()),
        dstSize = IntSize(rect.width.toInt(), rect.height.toInt()),
        alpha = alpha,
        colorFilter = filter
    )
}

/** Drop shadow and cyan rim from the portrait's own silhouette, so there is no box edge. */
private fun DrawScope.drawDepth(art: ImageBitmap, frame: Rect, pulse: Float) {
    val d = frame.width * 0.012f
    image(art, frame.translate(d * 2.5f, d * 3f), 0.45f, ColorFilter.tint(Color.Black, BlendMode.SrcIn))
    val rim = ColorFilter.tint(Cyan, BlendMode.SrcIn)
    val alpha = (0.18f + 0.28f * pulse).coerceAtMost(0.5f)
    image(art, frame.translate(-d, -d * 0.6f), alpha, rim)
    image(art, frame.translate(d, -d * 0.6f), alpha, rim)
}

private fun DrawScope.drawFace(art: ImageBitmap, parts: FaceParts, frame: Rect, time: Float, state: AvatarState, level: Float) {
    image(art, frame)
    val closed = 1f - AvatarMotion.eyeOpenness(time)
    val open = AvatarMotion.mouthOpen(time, state, level)
    val scale = frame.width / AvatarWarp.ART
    withTransform({
        translate(frame.left, frame.top)
        scale(scale, scale, Offset.Zero)
    }) {
        drawIntoCanvas { canvas ->
            fun bend(part: FaceParts.Part, mapY: (Float, Float) -> Float) {
                AvatarWarp.mesh(part.patch, part.vertices, mapY)
                canvas.nativeCanvas.drawBitmapMesh(
                    part.bitmap, part.patch.columns, part.patch.rows, part.vertices, 0, null, 0, parts.paint
                )
            }
            if (closed > 0.01f) {
                bend(parts.leftEye) { x, y -> AvatarWarp.eyeY(AvatarWarp.leftEye, x, y, closed) }
                bend(parts.rightEye) { x, y -> AvatarWarp.eyeY(AvatarWarp.rightEye, x, y, closed) }
            }
            if (open > 0.01f) {
                bend(parts.mouth) { x, y -> AvatarWarp.mouthY(x, y, open) }
                // Soft shade inside the parted lips.
                val drop = open * AvatarWarp.MAX_JAW_DROP
                val inside = Path().apply {
                    moveTo(566f, 717f)
                    quadraticTo(637f, 715f, 708f, 717f)
                    quadraticTo(637f, 717f + drop * 1.7f, 566f, 717f)
                    close()
                }
                drawPath(inside, Cavity.copy(alpha = 0.6f * open))
            }
        }
    }
    if (state == AvatarState.THINKING) {
        val sweepY = frame.top + frame.height * ((time * 0.85f) % 1f)
        val band = frame.height * 0.07f
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Ice.copy(alpha = 0.30f), Color.Transparent), sweepY - band, sweepY + band),
            Offset(0f, sweepY - band), Size(size.width, band * 2), blendMode = BlendMode.SrcAtop
        )
    }
}

/** A tilted ring around the shoulders; its far half is drawn behind the head, its near half in front. */
private fun DrawScope.drawOrbit(frame: Rect, angle: Float, pulse: Float, front: Boolean) {
    val width = frame.width * 1.04f
    val height = frame.width * 0.22f
    val topLeft = Offset(frame.center.x - width / 2f, frame.top + frame.height * 0.80f - height / 2f)
    val box = Size(width, height)
    val start = if (front) 0f else 180f
    val unit = frame.width / AvatarWarp.ART
    drawArc(Cyan.copy(alpha = 0.30f + 0.35f * pulse), start, 180f, false, topLeft, box, style = Stroke(3f * unit))
    repeat(3) {
        val dot = ((angle * 1.5f + it * 120f) % 360f)
        if ((dot < 180f) == front) {
            drawArc(Ice.copy(alpha = 0.9f), dot, 14f, false, topLeft, box, style = Stroke(9f * unit, cap = StrokeCap.Round))
        }
    }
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
    val base = min(frame.width * 0.62f, size.width * 0.48f)
    fun arc(radius: Float, start: Float, sweep: Float, stroke: Float, alpha: Float, color: Color = Cyan) {
        drawArc(
            color.copy(alpha = alpha.coerceIn(0f, 1f)),
            start, sweep, false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
    }
    val unit = frame.width / AvatarWarp.ART
    arc(base, 0f, 360f, 1.5f * unit * 2f, 0.22f)
    arc(base * 0.90f, 0f, 360f, 1f * unit * 2f, 0.16f)
    repeat(2) { arc(base, angle + it * 180f, 70f, 6f * unit * 2f, 0.35f + 0.6f * pulse) }
    repeat(3) { arc(base * 0.90f, -angle * 1.4f + it * 120f, 38f, 3f * unit * 2f, 0.30f + 0.5f * pulse, Blue) }
    repeat(36) { arc(base * 1.08f, angle * 0.4f + it * 10f, 2f, 7f * unit * 2f, 0.18f + 0.3f * pulse) }
}

private fun DrawScope.drawPedestal(frame: Rect, angle: Float, pulse: Float) {
    val center = Offset(frame.center.x, frame.bottom - frame.height * 0.01f)
    val unit = frame.width / AvatarWarp.ART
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
        drawOval(Cyan.copy(alpha = 0.28f), rect.topLeft, rect.size, style = Stroke(1.5f * unit * 2f))
        val direction = if (index % 2 == 0) 1f else -1f
        drawArc(
            Ice.copy(alpha = (0.35f + 0.6f * pulse).coerceAtMost(1f)),
            angle * direction * 1.6f + index * 90f, 80f, false,
            rect.topLeft, rect.size, style = Stroke(3.5f * unit * 2f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawParticles(frame: Rect, time: Float, state: AvatarState) {
    val speed = if (state == AvatarState.THINKING) 0.16f else 0.055f
    val unit = frame.width / AvatarWarp.ART
    repeat(44) { i ->
        val rise = (i * 0.6180339f + time * speed * (0.6f + (i % 5) * 0.15f)) % 1f
        val angle = i * 2.3999632f + time * 0.15f
        val spread = frame.width * (0.40f + (i % 7) * 0.035f)
        val x = frame.center.x + cos(angle) * spread
        val y = frame.bottom - rise * frame.height
        val fade = sin(rise * PI.toFloat()).coerceIn(0f, 1f)
        drawCircle(Cyan.copy(alpha = 0.75f * fade), (1.6f + (i % 3)) * unit * 2.8f, Offset(x, y))
    }
}
