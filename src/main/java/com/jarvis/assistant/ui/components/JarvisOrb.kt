package com.jarvis.assistant.ui.components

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.abs
import kotlin.math.cos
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

    val phase = rememberHudPhase(
        speed = when (status) {
            AssistantStatus.PROCESSING -> 3.4f
            AssistantStatus.LISTENING, AssistantStatus.SPEAKING -> 1.8f
            AssistantStatus.OFFLINE, AssistantStatus.ERROR -> 0.4f
            else -> 0.7f
        }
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
            drawAiCore(status, accent, audioLevel, phase.floatValue)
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

/** Layered AI core: gyroscope rings projected from 3D, orbiting particles, energy waves. */
private fun DrawScope.drawAiCore(status: AssistantStatus, accent: Color, audioLevel: Float, t: Float) {
    val d = size.minDimension
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = d * 0.44f
    val active = status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING
    val energy = when (status) {
        AssistantStatus.LISTENING -> audioLevel
        AssistantStatus.SPEAKING -> 0.35f + 0.35f * abs(sin(t * 7f) * sin(t * 3.1f))
        else -> 0f
    }
    val breathe = 1f + 0.03f * sin(t * 2.2f) + energy * 0.10f

    drawCircle(
        brush = Brush.radialGradient(listOf(accent.copy(alpha = 0.36f), accent.copy(alpha = 0.08f), Color.Transparent), c, d * 0.52f),
        radius = d * 0.52f,
        center = c
    )
    if (active) {
        for (i in 0 until 2) {
            val w = (t * 0.6f + i * 0.5f) % 1f
            drawCircle(accent.copy(alpha = (1f - w) * 0.55f), r * (0.6f + w * 0.55f), c, style = Stroke(1.5.dp.toPx()))
        }
    }

    // Three rings tilted in 3D; points at the back are drawn dimmer.
    for (ring in 0 until 3) {
        val tilt = 0.45f + ring * 0.5f + 0.25f * sin(t * 0.5f + ring)
        val spin = t * (0.45f + ring * 0.2f) * (if (ring == 1) -1f else 1f) + ring * 2.1f
        var previous = Offset.Unspecified
        for (step in 0..48) {
            val a = step / 48f * TWO_PI
            val x = cos(a)
            val y = sin(a) * cos(tilt)
            val z = sin(a) * sin(tilt)
            val scale = r * breathe * (1f + z * 0.08f)
            val point = Offset(c.x + (x * cos(spin) - y * sin(spin)) * scale, c.y + (x * sin(spin) + y * cos(spin)) * scale)
            if (previous != Offset.Unspecified) {
                drawLine(
                    accent.copy(alpha = 0.25f + 0.55f * ((z + 1f) / 2f)),
                    previous,
                    point,
                    strokeWidth = (1.2f + (z + 1f) * 0.6f).dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            previous = point
        }
    }

    for (i in 0 until 18) {
        val a = i * 2.39996f + t * (0.3f + (i % 4) * 0.12f)
        val orbit = r * (0.66f + (i % 5) * 0.085f) * breathe
        drawCircle(
            JarvisCyan.copy(alpha = 0.3f + (i % 3) * 0.2f),
            (0.8f + i % 3 * 0.5f).dp.toPx(),
            Offset(c.x + cos(a) * orbit, c.y + sin(a) * orbit * 0.92f)
        )
    }

    for (tick in 0 until 36) {
        val a = tick / 36f * TWO_PI - t * 0.15f
        val inner = r * (if (tick % 3 == 0) 0.90f else 0.95f)
        drawLine(
            accent.copy(alpha = if (tick % 3 == 0) 0.6f else 0.25f),
            Offset(c.x + cos(a) * inner, c.y + sin(a) * inner),
            Offset(c.x + cos(a) * r, c.y + sin(a) * r),
            strokeWidth = 1.dp.toPx()
        )
    }

    val coreRadius = r * 0.52f * breathe
    drawCircle(
        brush = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), accent.copy(alpha = 0.55f), Color(0xFF0A1B33)), c, coreRadius),
        radius = coreRadius,
        center = c
    )
    drawCircle(accent, coreRadius, c, style = Stroke(1.6.dp.toPx()))
    drawCircle(JarvisCyan.copy(alpha = 0.45f), coreRadius * 0.74f, c, style = Stroke(1.dp.toPx()))
}

private const val TWO_PI = 6.2831855f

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
