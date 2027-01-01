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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D Holographic JARVIS Avatar (Feature 4):
 * Animated 3D-projected wireframe head/bust with holographic visor, real-time lip-sync jaw/mouth bars,
 * expressions (IDLE, LISTENING, THINKING, SPEAKING, ALERT), and customizable palette/detail.
 */
@Composable
fun JarvisAvatarScreen(
    status: AssistantStatus,
    neuralStage: NeuralStage,
    audioLevel: Float,
    palette: AvatarPalette,
    detail: AvatarDetail,
    redAlertActive: Boolean,
    onSelectPalette: (AvatarPalette) -> Unit,
    onSelectDetail: (AvatarDetail) -> Unit,
    onSpeakOrStop: () -> Unit
) {
    val expression = when {
        redAlertActive || status == AssistantStatus.ERROR -> "ALERT"
        status == AssistantStatus.SPEAKING -> "SPEAKING"
        status == AssistantStatus.LISTENING -> "LISTENING"
        status == AssistantStatus.PROCESSING || neuralStage == NeuralStage.REASONING || neuralStage == NeuralStage.RESEARCHING -> "THINKING"
        else -> "IDLE"
    }

    val accent = when (expression) {
        "ALERT" -> JarvisRose
        "SPEAKING" -> JarvisEmerald
        "THINKING" -> JarvisAmber
        else -> palette.primary
    }

    val infinite = rememberInfiniteTransition(label = "jarvis_avatar")
    val sway by infinite.animateFloat(
        initialValue = -0.22f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sway"
    )
    val lipSync by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "lip_sync"
    )
    val scanY by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scan_y"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("jarvis_avatar_screen")
    ) {
        Text(
            text = "3D JARVIS AVATAR",
            style = MaterialTheme.typography.titleMedium,
            color = accent,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Expression: $expression • Hologram Density: ${detail.label}",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )
        Spacer(Modifier.height(14.dp))

        Surface(
            color = Color(0xFF030B16),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .border(1.2.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height * 0.44f
                val headRx = size.minDimension * 0.25f
                val headRy = size.minDimension * 0.31f
                val yawShift = sin(sway) * headRx * 0.16f

                // Holographic pedestal radial glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.52f
                    ),
                    radius = size.minDimension * 0.52f,
                    center = Offset(cx, cy)
                )

                // Projector pedestal rings at bottom
                val pedY = size.height * 0.89f
                for (i in 0 until 3) {
                    val rw = size.width * (0.48f - i * 0.1f)
                    val rh = 18.dp.toPx() * (1f - i * 0.22f)
                    drawOval(
                        color = accent.copy(alpha = 0.42f - i * 0.08f),
                        topLeft = Offset(cx - rw / 2f, pedY - rh / 2f),
                        size = Size(rw, rh),
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }

                // Wireframe cranial latitude rings (3D illusion)
                val latCount = when (detail) {
                    AvatarDetail.MINIMAL -> 4
                    AvatarDetail.STANDARD -> 6
                    AvatarDetail.HIGH_GLOW -> 9
                }
                for (i in 1..latCount) {
                    val frac = i.toFloat() / (latCount + 1)
                    val y = (cy - headRy) + frac * (headRy * 2f)
                    val widthFactor = sin(frac * PI).toFloat()
                    val rx = headRx * widthFactor
                    val ry = headRx * 0.12f * widthFactor
                    drawOval(
                        color = accent.copy(alpha = 0.25f + widthFactor * 0.35f),
                        topLeft = Offset(cx - rx + yawShift * (0.5f - frac), y - ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                }

                // Wireframe meridian curves
                val merCount = when (detail) {
                    AvatarDetail.MINIMAL -> 4
                    AvatarDetail.STANDARD -> 6
                    AvatarDetail.HIGH_GLOW -> 8
                }
                for (m in 0 until merCount) {
                    val angle = ((m.toFloat() / merCount) - 0.5f) * PI.toFloat() + sway
                    val xScale = sin(angle)
                    val path = Path()
                    val steps = 28
                    for (s in 0..steps) {
                        val t = s.toFloat() / steps
                        val phi = (t - 0.5f) * PI.toFloat()
                        val px = cx + cos(phi) * xScale * headRx
                        val py = cy + sin(phi) * headRy
                        if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(
                        path = path,
                        color = palette.secondary.copy(alpha = 0.35f),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }

                // Outer armored helmet/face contour
                val facePath = Path().apply {
                    moveTo(cx + yawShift * 0.4f, cy - headRy * 1.02f)
                    cubicTo(
                        cx + headRx * 1.1f + yawShift * 0.2f, cy - headRy * 0.9f,
                        cx + headRx * 1.15f + yawShift * 0.2f, cy + headRy * 0.28f,
                        cx + headRx * 0.52f + yawShift * 0.3f, cy + headRy * 0.85f
                    )
                    lineTo(cx + yawShift * 0.5f, cy + headRy * 1.02f)
                    lineTo(cx - headRx * 0.52f + yawShift * 0.3f, cy + headRy * 0.85f)
                    cubicTo(
                        cx - headRx * 1.15f + yawShift * 0.2f, cy + headRy * 0.28f,
                        cx - headRx * 1.1f + yawShift * 0.2f, cy - headRy * 0.9f,
                        cx + yawShift * 0.4f, cy - headRy * 1.02f
                    )
                    close()
                }
                drawPath(facePath, color = accent.copy(alpha = 0.88f), style = Stroke(width = 2.dp.toPx()))

                // Visor / optical eyes synced to expression
                val eyeY = cy - headRy * 0.14f
                val eyeOffsetX = headRx * 0.38f
                val eyeW = headRx * 0.34f
                val eyeH = when (expression) {
                    "ALERT" -> 11.dp.toPx()
                    "LISTENING" -> 9.dp.toPx()
                    "THINKING" -> 6.dp.toPx()
                    "SPEAKING" -> 8.dp.toPx()
                    else -> 7.dp.toPx()
                }
                val eyeTilt = if (expression == "ALERT") 4.dp.toPx() else 0f
                for (side in listOf(-1f, 1f)) {
                    val ex = cx + side * eyeOffsetX + yawShift * 0.65f
                    drawLine(
                        color = accent,
                        start = Offset(ex - eyeW / 2f, eyeY - side * eyeTilt),
                        end = Offset(ex + eyeW / 2f, eyeY + side * eyeTilt),
                        strokeWidth = eyeH,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.85f),
                        start = Offset(ex - eyeW * 0.3f, eyeY - side * eyeTilt * 0.6f),
                        end = Offset(ex + eyeW * 0.3f, eyeY + side * eyeTilt * 0.6f),
                        strokeWidth = (eyeH * 0.4f).coerceAtLeast(2f),
                        cap = StrokeCap.Round
                    )
                }

                // Real-time lip-sync / vocalizer mouth grid
                val mouthY = cy + headRy * 0.48f
                val bars = 11
                val barSpan = headRx * 1.05f
                val barStep = barSpan / (bars - 1)
                val speakingBoost = if (expression == "SPEAKING") 1f else if (expression == "LISTENING") 0.35f + audioLevel * 0.65f else 0.16f
                for (b in 0 until bars) {
                    val bx = (cx - barSpan / 2f) + b * barStep + yawShift * 0.6f
                    val centerWeight = 1f - kotlin.math.abs(b - bars / 2f) / (bars / 2f + 1.2f)
                    val osc = (sin(lipSync * 2.2f + b * 0.85f) + 1f) * 0.5f
                    val halfH = (2.dp.toPx() + 14.dp.toPx() * osc * centerWeight * speakingBoost)
                    drawLine(
                        color = accent.copy(alpha = if (expression == "SPEAKING") 0.95f else 0.65f),
                        start = Offset(bx, mouthY - halfH),
                        end = Offset(bx, mouthY + halfH),
                        strokeWidth = 2.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Shoulder silhouette wireframe
                val shoulderY = cy + headRy * 1.15f
                val shoulderPath = Path().apply {
                    moveTo(cx - headRx * 0.35f, cy + headRy * 0.95f)
                    lineTo(cx - headRx * 1.55f, shoulderY + 34.dp.toPx())
                    moveTo(cx + headRx * 0.35f, cy + headRy * 0.95f)
                    lineTo(cx + headRx * 1.55f, shoulderY + 34.dp.toPx())
                    moveTo(cx - headRx * 0.35f, cy + headRy * 0.95f)
                    lineTo(cx, shoulderY + 12.dp.toPx())
                    lineTo(cx + headRx * 0.35f, cy + headRy * 0.95f)
                }
                drawPath(shoulderPath, color = accent.copy(alpha = 0.45f), style = Stroke(width = 1.6.dp.toPx()))

                // Holographic scanline sweep
                val sy = scanY * size.height
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, accent.copy(alpha = 0.5f), Color.Transparent)
                    ),
                    start = Offset(0f, sy),
                    end = Offset(size.width, sy),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onSpeakOrStop,
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JarvisDeepNavy),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("avatar_voice_button")
        ) {
            Text(
                text = when (status) {
                    AssistantStatus.LISTENING -> "STOP LISTENING"
                    AssistantStatus.SPEAKING -> "INTERRUPT SPEECH"
                    else -> "SPEAK TO AVATAR"
                },
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(14.dp))
        Surface(
            color = JarvisSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Avatar Palette", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AvatarPalette.entries.forEach { p ->
                        val selected = p == palette
                        Surface(
                            color = if (selected) p.primary.copy(alpha = 0.22f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(1.dp, if (selected) p.primary else JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                                .clickable { onSelectPalette(p) }
                                .testTag("avatar_palette_${p.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 10.dp)
                            ) {
                                Box(Modifier.size(14.dp).clip(CircleShape).background(p.primary))
                                Spacer(Modifier.height(4.dp))
                                Text(p.label.substringBefore(" "), style = MaterialTheme.typography.labelSmall, color = if (selected) p.primary else JarvisTextSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Mesh Detail", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AvatarDetail.entries.forEach { d ->
                        val selected = d == detail
                        Surface(
                            color = if (selected) palette.primary.copy(alpha = 0.20f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(1.dp, if (selected) palette.primary else JarvisSurfaceBorder, RoundedCornerShape(12.dp))
                                .clickable { onSelectDetail(d) }
                                .testTag("avatar_detail_${d.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 12.dp)) {
                                Text(d.label, style = MaterialTheme.typography.labelMedium, color = if (selected) palette.primary else JarvisTextSecondary)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Mouth animation approximates real-time speaking cadence synced to JARVIS TTS/listening state.",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }
}
