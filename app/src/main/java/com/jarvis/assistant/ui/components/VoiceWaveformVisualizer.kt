package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import kotlin.math.abs
import kotlin.math.sin

/**
 * Iron Man HUD Voice Visualizer reacting to live microphone input and ElevenLabs speech output.
 */
@Composable
fun VoiceWaveformVisualizer(
    isSpeaking: Boolean = false,
    isListening: Boolean = false,
    isThinking: Boolean = false,
    audioLevel: Float = 0f,
    height: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform_anim")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    val activeColor = when {
        isListening -> JarvisEmerald
        isThinking -> JarvisAmber
        isSpeaking -> JarvisCyan
        else -> JarvisCyan.copy(alpha = 0.4f)
    }

    val isActive = isSpeaking || isListening || isThinking

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .testTag("voice_waveform_visualizer")
    ) {
        val width = size.width
        val canvasHeight = size.height
        val centerY = canvasHeight / 2f
        val bars = 32
        val step = width / bars

        for (i in 0 until bars) {
            val x = i * step + (step / 2f)
            val normalizedX = i.toFloat() / bars.toFloat()
            // Bell curve window so bars are higher in the center
            val envelope = sin(normalizedX * Math.PI).toFloat().coerceIn(0.2f, 1f)

            val factor = if (isActive) {
                val wave = sin((normalizedX * 6f + phase).toDouble()).toFloat()
                val level = if (isSpeaking) {
                    (0.35f + audioLevel * 0.65f)
                } else if (isListening) {
                    (0.30f + audioLevel * 0.70f)
                } else {
                    0.4f
                }
                ((0.15f + level * abs(wave)) * envelope).coerceIn(0.12f, 1f)
            } else {
                0.10f * envelope
            }

            val barHeight = canvasHeight * factor * 0.85f

            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        activeColor.copy(alpha = if (isActive) 0.95f else 0.35f),
                        activeColor.copy(alpha = if (isActive) 0.40f else 0.15f)
                    ),
                    startY = centerY - (barHeight / 2f),
                    endY = centerY + (barHeight / 2f)
                ),
                start = Offset(x, centerY - (barHeight / 2f)),
                end = Offset(x, centerY + (barHeight / 2f)),
                strokeWidth = (step * 0.55f).coerceAtMost(4.dp.toPx()),
                cap = StrokeCap.Round
            )
        }
    }
}
