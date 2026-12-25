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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import kotlin.math.sin

@Composable
fun JarvisOrb(
    status: AssistantStatus,
    audioLevel: Float,
    size: Dp = 148.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (status) {
        AssistantStatus.LISTENING -> JarvisCyan
        AssistantStatus.PROCESSING -> JarvisAmber
        AssistantStatus.SPEAKING -> JarvisEmerald
        AssistantStatus.OFFLINE, AssistantStatus.ERROR -> JarvisRose
        AssistantStatus.ONLINE, AssistantStatus.STANDBY -> JarvisElectricBlue
    }

    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_orb")
    val outerAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (status == AssistantStatus.PROCESSING) 2600 else 11000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_angle"
    )
    val innerAngle by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (status == AssistantStatus.LISTENING) 3400 else 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_angle"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) 550 else 1700,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val cdText = when (status) {
        AssistantStatus.LISTENING -> "Stop listening"
        AssistantStatus.SPEAKING -> "Stop speaking"
        else -> "Tap to speak to JARVIS"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = cdText }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = minDim * 0.44f
            val levelBoost = if (status == AssistantStatus.LISTENING) audioLevel * 0.14f else 0f
            val glowRadius = baseRadius * (pulse + levelBoost)

            // Radial aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.08f), Color.Transparent),
                    center = center,
                    radius = minDim * 0.52f
                ),
                radius = minDim * 0.52f,
                center = center
            )

            // Outer segmented HUD ring
            rotate(degrees = outerAngle, pivot = center) {
                val arcSize = Size(glowRadius * 1.9f, glowRadius * 1.9f)
                val topLeft = Offset(center.x - arcSize.width / 2f, center.y - arcSize.height / 2f)
                for (i in 0 until 3) {
                    drawArc(
                        color = accent.copy(alpha = 0.85f),
                        startAngle = i * 120f + 10f,
                        sweepAngle = 72f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Inner counter-rotating ring
            rotate(degrees = innerAngle, pivot = center) {
                val innerSize = Size(baseRadius * 1.48f, baseRadius * 1.48f)
                val topLeft = Offset(center.x - innerSize.width / 2f, center.y - innerSize.height / 2f)
                drawArc(
                    color = JarvisCyan.copy(alpha = 0.65f),
                    startAngle = 0f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = innerSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = accent.copy(alpha = 0.5f),
                    startAngle = 180f,
                    sweepAngle = 120f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = innerSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Core glowing disc with subtle Iron Man arc-reactor ticks
            for (tick in 0 until 24) {
                val angleRad = Math.toRadians((tick * 15.0) + outerAngle * 0.25)
                val innerR = baseRadius * (if (tick % 3 == 0) 0.90f else 0.94f)
                val outerR = baseRadius * 1.00f
                val cosA = kotlin.math.cos(angleRad).toFloat()
                val sinA = kotlin.math.sin(angleRad).toFloat()
                drawLine(
                    color = accent.copy(alpha = if (tick % 3 == 0) 0.65f else 0.28f),
                    start = Offset(center.x + cosA * innerR, center.y + sinA * innerR),
                    end = Offset(center.x + cosA * outerR, center.y + sinA * outerR),
                    strokeWidth = if (tick % 3 == 0) 1.8.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.50f), Color(0xFF0A1B33)),
                    center = center,
                    radius = baseRadius * 0.80f
                ),
                radius = baseRadius * 0.80f,
                center = center
            )
            drawCircle(
                color = accent,
                radius = baseRadius * 0.80f,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )
            drawCircle(
                color = JarvisCyan.copy(alpha = 0.45f),
                radius = baseRadius * 0.62f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
        }

        Icon(
            imageVector = if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                Icons.Filled.Stop
            } else {
                Icons.Filled.Mic
            },
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(34.dp)
        )
    }
}

@Composable
fun VoiceWaveform(
    isActive: Boolean,
    audioLevel: Float,
    color: Color = JarvisCyan,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(28.dp)
    ) {
        val bars = 11
        for (i in 0 until bars) {
            val weight = 1f - kotlin.math.abs(i - bars / 2f) / (bars / 2f + 1f)
            val wave = ((sin(phase + i * 0.7f) + 1f) / 2f)
            val heightDp = if (isActive) {
                val dynamic = (0.35f + audioLevel * 0.65f) * wave * weight
                (6f + dynamic * 20f).dp
            } else {
                4.dp
            }
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(heightDp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = if (isActive) 0.9f else 0.35f))
            )
        }
    }
}
