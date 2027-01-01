package com.jarvis.assistant.v3

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisSurfaceOled
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlin.math.abs
import kotlin.math.sin

/**
 * Module 18: Selectable Female Holographic 3D Avatar with expressions,
 * audio-driven lip-sync aperture, blinking, and real TTS voice gender switching.
 */
@Composable
fun FemaleAvatarScreen(
    femaleVoiceEnabled: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    audioLevel: Float,
    voicePackNote: String?,
    onToggleFemaleVoice: (Boolean) -> Unit,
    onPreviewVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "female_holo")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    val blinkPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3800, easing = LinearEasing), RepeatMode.Restart),
        label = "blink"
    )
    val eyeOpen = if (blinkPhase > 0.94f && blinkPhase < 0.98f) 0.12f else 1f
    val stateLabel = when {
        isSpeaking -> "SPEAKING"
        isListening -> "LISTENING"
        isThinking -> "THINKING"
        else -> "STANDBY"
    }
    val glowColor = when {
        isSpeaking -> JarvisCyan
        isListening -> JarvisEmerald
        isThinking -> Color(0xFFB388FF)
        else -> JarvisElectricBlue
    }
    val lipOpen = if (isSpeaking) (0.28f + audioLevel.coerceIn(0f, 1f) * 0.72f + abs(sin(pulse * 5f)) * 0.25f).coerceIn(0.15f, 1f) else 0.08f

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.FaceRetouchingNatural, contentDescription = null, tint = glowColor, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("FEMALE HOLOGRAPHIC AI AVATAR", color = glowColor, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.radialGradient(listOf(glowColor.copy(alpha = 0.18f), JarvisSurfaceOled)))
                .border(1.dp, glowColor.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.48f
                val r = minOf(size.width, size.height) * 0.30f
                val bob = sin(pulse) * 6f

                // Outer holographic aura rings
                for (i in 1..3) {
                    drawCircle(
                        color = glowColor.copy(alpha = 0.14f / i),
                        radius = r * (1.15f + i * 0.22f) + sin(pulse * 2f + i) * 4f,
                        center = Offset(cx, cy + bob),
                        style = Stroke(width = 1.5f)
                    )
                }

                // Graceful sculpted holographic head silhouette
                val headPath = Path().apply {
                    moveTo(cx, cy - r * 1.15f + bob)
                    cubicTo(cx + r * 0.92f, cy - r * 1.12f + bob, cx + r * 0.88f, cy - r * 0.05f + bob, cx + r * 0.58f, cy + r * 0.62f + bob)
                    cubicTo(cx + r * 0.35f, cy + r * 1.0f + bob, cx + r * 0.12f, cy + r * 1.10f + bob, cx, cy + r * 1.12f + bob)
                    cubicTo(cx - r * 0.12f, cy + r * 1.10f + bob, cx - r * 0.35f, cy + r * 1.0f + bob, cx - r * 0.58f, cy + r * 0.62f + bob)
                    cubicTo(cx - r * 0.88f, cy - r * 0.05f + bob, cx - r * 0.92f, cy - r * 1.12f + bob, cx, cy - r * 1.15f + bob)
                    close()
                }
                drawPath(headPath, color = glowColor.copy(alpha = 0.12f))
                drawPath(headPath, color = glowColor.copy(alpha = 0.85f), style = Stroke(width = 2.6f))

                // Wireframe cranial latitude curves for 3D depth
                for (lat in listOf(-0.55f, -0.15f, 0.28f, 0.65f)) {
                    val y = cy + r * lat + bob
                    val span = r * (0.82f - abs(lat) * 0.42f)
                    drawLine(
                        color = glowColor.copy(alpha = 0.24f),
                        start = Offset(cx - span, y),
                        end = Offset(cx + span, y),
                        strokeWidth = 1.1f
                    )
                }

                // Glowing holographic eyes with blink & thinking gaze
                val eyeY = cy - r * 0.12f + bob
                val eyeOffsetX = r * 0.34f
                val eyeW = r * 0.26f
                val eyeH = r * 0.11f * eyeOpen
                val gazeShift = if (isThinking) sin(pulse * 2f) * 6f else 0f
                listOf(-1f, 1f).forEach { side ->
                    val ex = cx + side * eyeOffsetX + gazeShift
                    drawOval(
                        color = glowColor.copy(alpha = 0.92f),
                        topLeft = Offset(ex - eyeW * 0.5f, eyeY - eyeH * 0.5f),
                        size = Size(eyeW, eyeH.coerceAtLeast(3f))
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = (eyeH * 0.35f).coerceAtLeast(1.5f),
                        center = Offset(ex, eyeY)
                    )
                }

                // Subtle nose contour line
                drawLine(
                    color = glowColor.copy(alpha = 0.45f),
                    start = Offset(cx, cy + r * 0.05f + bob),
                    end = Offset(cx, cy + r * 0.34f + bob),
                    strokeWidth = 1.6f,
                    cap = StrokeCap.Round
                )

                // Lip-sync aperture reacting to voice amplitude
                val mouthY = cy + r * 0.62f + bob
                val mouthW = r * 0.40f
                val mouthH = (r * 0.22f * lipOpen).coerceAtLeast(3f)
                drawOval(
                    color = glowColor.copy(alpha = if (isSpeaking) 0.88f else 0.55f),
                    topLeft = Offset(cx - mouthW * 0.5f, mouthY - mouthH * 0.5f),
                    size = Size(mouthW, mouthH),
                    style = Stroke(width = 2.4f)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(JarvisDeepNavy.copy(alpha = 0.8f))
                    .border(1.dp, glowColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(stateLabel, color = glowColor, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(JarvisSurfaceElevated)
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Use Female Assistant Voice", color = JarvisTextPrimary, fontWeight = FontWeight.SemiBold)
                Text(
                    "Switches Android TTS to a female voice matching English, Urdu, or Hindi (preserves classic JARVIS voice when off).",
                    color = JarvisTextSecondary,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = femaleVoiceEnabled,
                onCheckedChange = onToggleFemaleVoice,
                colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisCyan),
                modifier = Modifier.testTag("female_voice_switch")
            )
        }

        voicePackNote?.let {
            Text(it, color = JarvisTextSecondary, fontSize = 11.sp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onPreviewVoice,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                modifier = Modifier.weight(1f).height(48.dp).testTag("female_voice_preview")
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Preview Voice", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onToggleFemaleVoice(false) },
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("Classic JARVIS")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
