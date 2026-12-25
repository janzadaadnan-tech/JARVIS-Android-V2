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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Realistic Female AI Assistant Holographic Avatar.
 * Features:
 * - Natural idle animations: periodic blinking, breathing/floating, subtle tilt.
 * - Reactive states:
 *     - Listening: emerald/cyan energetic pulses & orbital beacons.
 *     - Thinking: amber revolving quantum rings & nodes.
 *     - Speaking: audio-driven lip animation proportional to [audioLevel].
 *     - Error/Offline: crimson warning brackets.
 * - Iron Man HUD holographic presentation: scanlines, arc compass, data ticks.
 * - Fully accessible & tap-to-activate.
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
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "hologram_idle")

    // Breathing / subtle floating animation (2.8s cycle)
    val floatAnim by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floating"
    )

    // Breathing scale pulse
    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.015f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    // Continuous orbital rotation for Iron Man HUD ring
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_ring_rotation"
    )

    // Fast counter-rotation for thinking state or HUD core
    val coreRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isThinking) 2500 else 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hud_core_rotation"
    )

    // Holographic scanline sweep (top to bottom)
    val scanlineY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scanline"
    )

    // Periodic eyelid blink controller
    val blinkAnim = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3500L + (Math.random() * 2000).toLong())
            // Fast close and open (blink)
            blinkAnim.animateTo(0.05f, animationSpec = tween(110, easing = FastOutSlowInEasing))
            blinkAnim.animateTo(1f, animationSpec = tween(140, easing = FastOutSlowInEasing))
            // Occasional double-blink
            if (Math.random() > 0.7) {
                kotlinx.coroutines.delay(120L)
                blinkAnim.animateTo(0.05f, animationSpec = tween(90, easing = FastOutSlowInEasing))
                blinkAnim.animateTo(1f, animationSpec = tween(130, easing = FastOutSlowInEasing))
            }
        }
    }

    // Dynamic color theme based on assistant status
    val primaryHoloColor = when {
        status == AssistantStatus.OFFLINE || status == AssistantStatus.ERROR -> JarvisRose
        isListening || status == AssistantStatus.LISTENING -> JarvisEmerald
        isThinking || status == AssistantStatus.PROCESSING -> JarvisAmber
        isSpeaking || status == AssistantStatus.SPEAKING -> JarvisCyan
        else -> JarvisCyan
    }

    val glowAlpha = when {
        isListening -> 0.95f
        isThinking -> 0.85f
        isSpeaking -> 0.90f
        else -> 0.70f
    }

    Box(
        modifier = modifier
            .size(avatarSize)
            .testTag("female_avatar_visualizer")
            .clip(CircleShape)
            .background(Color(0xFF040A14).copy(alpha = 0.65f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val width = size.width
            val height = size.height
            val center = Offset(width / 2f, height / 2f + floatAnim)
            val baseRadius = (width.coerceAtMost(height) / 2f) * 0.92f

            // 1. Outer Iron Man HUD Calibration Rings
            drawHologramHud(
                center = center,
                radius = baseRadius,
                holoColor = primaryHoloColor,
                outerRotation = ringRotation,
                innerRotation = coreRotation,
                isThinking = isThinking,
                isListening = isListening
            )

            // 2. Holographic Glow Ambient Backdrop
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryHoloColor.copy(alpha = 0.22f * glowAlpha),
                        primaryHoloColor.copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 0.85f
                ),
                radius = baseRadius * 0.85f,
                center = center
            )

            // 3. Female Avatar Head Silhouette, Hair, Neck & Face Features
            drawFemaleFaceHologram(
                center = center,
                radius = baseRadius * breathScale,
                holoColor = primaryHoloColor,
                eyeOpenFactor = blinkAnim.value,
                isSpeaking = isSpeaking,
                audioLevel = audioLevel,
                isListening = isListening,
                isThinking = isThinking
            )

            // 4. Moving Holographic Scanline
            val scanY = (height * scanlineY)
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        primaryHoloColor.copy(alpha = 0.35f),
                        primaryHoloColor.copy(alpha = 0.65f),
                        primaryHoloColor.copy(alpha = 0.35f),
                        Color.Transparent
                    )
                ),
                start = Offset(center.x - baseRadius * 0.75f, scanY),
                end = Offset(center.x + baseRadius * 0.75f, scanY),
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }
}

/**
 * Draws HUD perimeter rings, arc brackets, ticks, and compass guides inspired by Iron Man.
 */
private fun DrawScope.drawHologramHud(
    center: Offset,
    radius: Float,
    holoColor: Color,
    outerRotation: Float,
    innerRotation: Float,
    isThinking: Boolean,
    isListening: Boolean
) {
    // Thin outer boundary circle
    drawCircle(
        color = holoColor.copy(alpha = 0.25f),
        radius = radius,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )

    // Rotating segment arcs (outer ring)
    val sweepAngle = if (isListening) 45f else 28f
    for (i in 0 until 4) {
        val startAngle = outerRotation + (i * 90f) + 12f
        drawArc(
            color = holoColor.copy(alpha = 0.75f),
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    // Inner reverse-rotating telemetry track
    val midRadius = radius * 0.88f
    drawCircle(
        color = holoColor.copy(alpha = 0.18f),
        radius = midRadius,
        center = center,
        style = Stroke(width = 0.8.dp.toPx())
    )

    for (j in 0 until 6) {
        val angleRad = Math.toRadians((innerRotation + j * 60f).toDouble())
        val tickStart = Offset(
            x = center.x + (midRadius - 4.dp.toPx()) * cos(angleRad).toFloat(),
            y = center.y + (midRadius - 4.dp.toPx()) * sin(angleRad).toFloat()
        )
        val tickEnd = Offset(
            x = center.x + (midRadius + 4.dp.toPx()) * cos(angleRad).toFloat(),
            y = center.y + (midRadius + 4.dp.toPx()) * sin(angleRad).toFloat()
        )
        drawLine(
            color = holoColor.copy(alpha = if (isThinking) 0.85f else 0.45f),
            start = tickStart,
            end = tickEnd,
            strokeWidth = 1.5.dp.toPx()
        )
    }
}

/**
 * Draws the realistic female facial portrait with holographic lines:
 * - Hair contours framing the face
 * - Neck & shoulders
 * - Elegant jawline, chin, and cheekbones
 * - Detailed eyes with pupils and blinking eyelids
 * - Eyebrows and nose bridge
 * - Holographic lips animated to audio level when speaking
 */
private fun DrawScope.drawFemaleFaceHologram(
    center: Offset,
    radius: Float,
    holoColor: Color,
    eyeOpenFactor: Float,
    isSpeaking: Boolean,
    audioLevel: Float,
    isListening: Boolean,
    isThinking: Boolean
) {
    val scale = radius * 0.012f

    // 1. Shoulders & Neck
    val neckWidth = 18f * scale
    val neckTopY = center.y + 24f * scale
    val shoulderY = center.y + 44f * scale

    val neckPath = Path().apply {
        moveTo(center.x - neckWidth, neckTopY)
        quadraticBezierTo(center.x - neckWidth * 1.5f, shoulderY - 8f * scale, center.x - 48f * scale, shoulderY)
        moveTo(center.x + neckWidth, neckTopY)
        quadraticBezierTo(center.x + neckWidth * 1.5f, shoulderY - 8f * scale, center.x + 48f * scale, shoulderY)
    }
    drawPath(
        path = neckPath,
        color = holoColor.copy(alpha = 0.35f),
        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
    )

    // Collarbone holographic highlight
    val collarPath = Path().apply {
        moveTo(center.x - 22f * scale, shoulderY - 2f * scale)
        quadraticBezierTo(center.x, shoulderY + 4f * scale, center.x + 22f * scale, shoulderY - 2f * scale)
    }
    drawPath(
        path = collarPath,
        color = holoColor.copy(alpha = 0.25f),
        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
    )

    // 2. Jawline and Face Oval (graceful tapered chin)
    val chinY = center.y + 25f * scale
    val cheekY = center.y + 2f * scale
    val templeY = center.y - 20f * scale
    val cheekWidth = 28f * scale
    val jawPath = Path().apply {
        moveTo(center.x - cheekWidth, templeY)
        cubicTo(
            center.x - cheekWidth, cheekY,
            center.x - 12f * scale, chinY,
            center.x, chinY
        )
        cubicTo(
            center.x + 12f * scale, chinY,
            center.x + cheekWidth, cheekY,
            center.x + cheekWidth, templeY
        )
    }
    drawPath(
        path = jawPath,
        color = holoColor.copy(alpha = 0.85f),
        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
    )

    // 3. Hair Strands & Silhouette (futuristic sleek bob / cascading locks)
    val hairPath = Path().apply {
        // Crown of hair
        moveTo(center.x - cheekWidth - 4f * scale, templeY)
        cubicTo(
            center.x - 30f * scale, center.y - 42f * scale,
            center.x + 30f * scale, center.y - 42f * scale,
            center.x + cheekWidth + 4f * scale, templeY
        )
        // Right side hair cascade
        cubicTo(
            center.x + 34f * scale, center.y + 8f * scale,
            center.x + 24f * scale, center.y + 28f * scale,
            center.x + 20f * scale, shoulderY - 10f * scale
        )
        // Left side hair cascade
        moveTo(center.x - cheekWidth - 4f * scale, templeY)
        cubicTo(
            center.x - 34f * scale, center.y + 8f * scale,
            center.x - 24f * scale, center.y + 28f * scale,
            center.x - 20f * scale, shoulderY - 10f * scale
        )
    }
    drawPath(
        path = hairPath,
        color = holoColor.copy(alpha = 0.55f),
        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
    )

    // Forehead bangs / hair parting curve
    val fringePath = Path().apply {
        moveTo(center.x - 24f * scale, templeY + 2f * scale)
        quadraticBezierTo(center.x - 6f * scale, center.y - 22f * scale, center.x + 6f * scale, center.y - 14f * scale)
        quadraticBezierTo(center.x + 18f * scale, center.y - 18f * scale, center.x + cheekWidth - 2f * scale, templeY + 2f * scale)
    }
    drawPath(
        path = fringePath,
        color = holoColor.copy(alpha = 0.40f),
        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
    )

    // 4. Eyebrows
    val browY = center.y - 8f * scale
    val browLeft = Path().apply {
        moveTo(center.x - 20f * scale, browY + 1f * scale)
        quadraticBezierTo(center.x - 14f * scale, browY - 3f * scale, center.x - 6f * scale, browY)
    }
    val browRight = Path().apply {
        moveTo(center.x + 6f * scale, browY)
        quadraticBezierTo(center.x + 14f * scale, browY - 3f * scale, center.x + 20f * scale, browY + 1f * scale)
    }
    drawPath(browLeft, holoColor.copy(alpha = 0.85f), style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
    drawPath(browRight, holoColor.copy(alpha = 0.85f), style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))

    // 5. Eyes & Blinking Animation
    val eyeY = center.y - 2f * scale
    val eyeWidth = 10f * scale
    val eyeHeight = 5f * scale * eyeOpenFactor.coerceIn(0.05f, 1f)

    // Left Eye
    val leftEyeCenter = Offset(center.x - 13f * scale, eyeY)
    val leftEyePath = Path().apply {
        moveTo(leftEyeCenter.x - eyeWidth / 2f, leftEyeCenter.y)
        quadraticBezierTo(leftEyeCenter.x, leftEyeCenter.y - eyeHeight, leftEyeCenter.x + eyeWidth / 2f, leftEyeCenter.y)
        quadraticBezierTo(leftEyeCenter.x, leftEyeCenter.y + eyeHeight, leftEyeCenter.x - eyeWidth / 2f, leftEyeCenter.y)
    }
    drawPath(leftEyePath, holoColor.copy(alpha = 0.95f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))

    // Right Eye
    val rightEyeCenter = Offset(center.x + 13f * scale, eyeY)
    val rightEyePath = Path().apply {
        moveTo(rightEyeCenter.x - eyeWidth / 2f, rightEyeCenter.y)
        quadraticBezierTo(rightEyeCenter.x, rightEyeCenter.y - eyeHeight, rightEyeCenter.x + eyeWidth / 2f, rightEyeCenter.y)
        quadraticBezierTo(rightEyeCenter.x, rightEyeCenter.y + eyeHeight, rightEyeCenter.x - eyeWidth / 2f, rightEyeCenter.y)
    }
    drawPath(rightEyePath, holoColor.copy(alpha = 0.95f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))

    // Glowing Iris/Pupil (visible when eyes are open)
    if (eyeOpenFactor > 0.35f) {
        val pupilRadius = 2.2f * scale * eyeOpenFactor
        drawCircle(
            color = Color.White.copy(alpha = 0.95f),
            radius = pupilRadius,
            center = leftEyeCenter
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.95f),
            radius = pupilRadius,
            center = rightEyeCenter
        )
    }

    // 6. Nose Bridge & Tip Highlight
    val noseTipY = center.y + 9f * scale
    val nosePath = Path().apply {
        moveTo(center.x - 1f * scale, eyeY + 1f * scale)
        lineTo(center.x - 1.5f * scale, noseTipY - 2f * scale)
        quadraticBezierTo(center.x, noseTipY + 1f * scale, center.x + 3f * scale, noseTipY)
    }
    drawPath(nosePath, holoColor.copy(alpha = 0.70f), style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round))

    // 7. Lips / Mouth with Real Audio-Driven Movement
    val mouthY = center.y + 17f * scale
    val mouthWidth = 12f * scale

    // Audio-driven mouth open height
    val openDelta = if (isSpeaking) {
        val baseVowel = (audioLevel * 14f * scale).coerceIn(1.5f * scale, 8f * scale)
        baseVowel
    } else {
        0.5f * scale
    }

    // Upper Lip
    val upperLip = Path().apply {
        moveTo(center.x - mouthWidth / 2f, mouthY)
        cubicTo(
            center.x - mouthWidth / 4f, mouthY - 2.5f * scale,
            center.x, mouthY - 1f * scale,
            center.x, mouthY - 1.5f * scale
        )
        cubicTo(
            center.x, mouthY - 1f * scale,
            center.x + mouthWidth / 4f, mouthY - 2.5f * scale,
            center.x + mouthWidth / 2f, mouthY
        )
    }
    drawPath(upperLip, holoColor.copy(alpha = 0.90f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))

    // Lower Lip & Aperture (moves dynamically during speech)
    val lowerLip = Path().apply {
        moveTo(center.x - mouthWidth / 2f, mouthY)
        quadraticBezierTo(
            center.x, mouthY + openDelta + (2f * scale),
            center.x + mouthWidth / 2f, mouthY
        )
    }
    drawPath(lowerLip, holoColor.copy(alpha = 0.90f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))

    // Speaking sound rings radiating from mouth
    if (isSpeaking && audioLevel > 0.08f) {
        val waveRadius = (audioLevel * 22f * scale)
        drawArc(
            color = holoColor.copy(alpha = (0.7f * audioLevel).coerceIn(0.2f, 0.8f)),
            startAngle = 30f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(center.x - waveRadius, mouthY - waveRadius / 2f),
            size = Size(waveRadius * 2, waveRadius),
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
