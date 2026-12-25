package com.jarvis.assistant.futuristic

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reactive Voice Visualizer (Feature 6):
 * Dual-wave oscilloscope, 32-band animated frequency spectrum, and radial circular audio halo
 * synchronized to actual AssistantStatus, audioLevel, and voice engine source.
 */
@Composable
fun ReactiveVoiceVisualizerScreen(
    status: AssistantStatus,
    audioLevel: Float,
    activeVoiceSource: String,
    activeLanguageLabel: String,
    isContinuousListening: Boolean,
    onToggleMic: () -> Unit,
    onStopSpeaking: () -> Unit
) {
    val isListening = status == AssistantStatus.LISTENING
    val isSpeaking = status == AssistantStatus.SPEAKING
    val isThinking = status == AssistantStatus.PROCESSING
    val isError = status == AssistantStatus.ERROR || status == AssistantStatus.OFFLINE

    val primaryColor = when {
        isError -> JarvisRose
        isListening -> JarvisCyan
        isSpeaking -> JarvisEmerald
        isThinking -> JarvisAmber
        else -> JarvisCyan.copy(alpha = 0.72f)
    }

    val stateLabel = when {
        isListening -> "LIVE MICROPHONE INPUT"
        isSpeaking -> "SYNTHESIZED VOICE OUTPUT"
        isThinking -> "NEURAL PROCESSING"
        isError -> "AUDIO / BACKEND FAULT"
        else -> if (isContinuousListening) "WAKE WORD ARMED" else "STANDBY"
    }

    val energy = when {
        isListening -> (0.28f + audioLevel.coerceIn(0f, 1f) * 0.72f)
        isSpeaking -> (0.48f + audioLevel.coerceIn(0f, 1f) * 0.42f)
        isThinking -> 0.36f
        else -> 0.08f
    }

    val infinite = rememberInfiniteTransition(label = "voice_viz")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening || isSpeaking) 900 else 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val slowRot by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rot"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("reactive_voice_visualizer_screen")
    ) {
        Text(
            text = "REACTIVE VOICE VISUALIZER",
            style = MaterialTheme.typography.titleMedium,
            color = primaryColor,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stateLabel,
            style = MaterialTheme.typography.labelLarge,
            color = JarvisTextPrimary
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Engine: $activeVoiceSource • Lang: $activeLanguageLabel",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )

        Spacer(Modifier.height(14.dp))

        // Circular FFT Audio Halo
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(216.dp)
                .clip(CircleShape)
                .clickable {
                    if (isSpeaking) onStopSpeaking() else onToggleMic()
                }
                .testTag("visualizer_mic_trigger")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val innerR = size.minDimension * 0.28f
                val maxBarLen = size.minDimension * 0.18f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryColor.copy(alpha = 0.28f), Color.Transparent),
                        center = c,
                        radius = size.minDimension * 0.50f
                    ),
                    radius = size.minDimension * 0.50f,
                    center = c
                )

                val spokes = 48
                for (i in 0 until spokes) {
                    val deg = (i * (360f / spokes)) + slowRot * 0.35f
                    val rad = Math.toRadians(deg.toDouble())
                    val harmonic = (sin(phase * 2f + i * 0.55f) + cos(phase - i * 0.35f)) * 0.5f
                    val amp = ((harmonic + 1f) * 0.5f * energy).coerceIn(0.05f, 1f)
                    val len = maxBarLen * amp
                    val sx = c.x + cos(rad).toFloat() * innerR
                    val sy = c.y + sin(rad).toFloat() * innerR
                    val ex = c.x + cos(rad).toFloat() * (innerR + len)
                    val ey = c.y + sin(rad).toFloat() * (innerR + len)
                    drawLine(
                        color = primaryColor.copy(alpha = 0.35f + amp * 0.65f),
                        start = Offset(sx, sy),
                        end = Offset(ex, ey),
                        strokeWidth = 2.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                drawCircle(
                    color = primaryColor.copy(alpha = 0.8f),
                    radius = innerR - 4.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(primaryColor.copy(alpha = 0.16f))
                    .border(1.2.dp, primaryColor, CircleShape)
            ) {
                Icon(
                    imageVector = if (isListening || isSpeaking) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = if (isListening || isSpeaking) "Stop audio" else "Start voice input",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Dual-wave Oscilloscope Card
        Surface(
            color = JarvisSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Live Waveform Oscilloscope",
                    style = MaterialTheme.typography.labelLarge,
                    color = JarvisTextPrimary
                )
                Spacer(Modifier.height(8.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp)
                ) {
                    val midY = size.height / 2f
                    // Grid baseline
                    drawLine(
                        color = primaryColor.copy(alpha = 0.18f),
                        start = Offset(0f, midY),
                        end = Offset(size.width, midY),
                        strokeWidth = 1.dp.toPx()
                    )

                    val waveA = Path()
                    val waveB = Path()
                    val steps = 72
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = t * size.width
                        val env = sin(t * PI).toFloat()
                        val yA = midY + sin(t * 14f + phase) * env * (size.height * 0.42f * energy)
                        val yB = midY + cos(t * 10f - phase * 1.4f) * env * (size.height * 0.28f * energy)
                        if (i == 0) {
                            waveA.moveTo(x, yA)
                            waveB.moveTo(x, yB)
                        } else {
                            waveA.lineTo(x, yA)
                            waveB.lineTo(x, yB)
                        }
                    }
                    drawPath(waveB, color = primaryColor.copy(alpha = 0.38f), style = Stroke(width = 1.8.dp.toPx()))
                    drawPath(waveA, color = primaryColor, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // 32-Band Frequency Spectrum Bars
        Surface(
            color = JarvisSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "32-Band Harmonic Spectrum",
                        style = MaterialTheme.typography.labelLarge,
                        color = JarvisTextPrimary
                    )
                    Text(
                        text = "LVL ${(audioLevel.coerceIn(0f, 1f) * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = primaryColor
                    )
                }
                Spacer(Modifier.height(10.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                ) {
                    val bars = 32
                    val gap = 3.dp.toPx()
                    val barW = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(2f)
                    for (i in 0 until bars) {
                        val centerWeight = 1f - abs(i - bars / 2f) / (bars / 2f + 2f)
                        val wave = (sin(phase * 1.8f + i * 0.45f) + 1f) * 0.5f
                        val frac = (0.08f + energy * wave * centerWeight).coerceIn(0.06f, 1f)
                        val bh = size.height * frac
                        val x = i * (barW + gap)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.White.copy(alpha = 0.8f), primaryColor),
                                startY = size.height - bh,
                                endY = size.height
                            ),
                            topLeft = Offset(x, size.height - bh),
                            size = Size(barW, bh),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Input bars track Android SpeechRecognizer RMS audio. Speaking animation reflects live TTS playback state.",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }
}
