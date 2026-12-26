package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle

/**
 * Stylized holographic biometric fingerprint emblem used in Security Center (matches Video 3).
 * Purely visual — actual verification always uses Android's real BiometricPrompt API.
 */
@Composable
fun SecurityFingerprintVisual(
    biometricReady: Boolean,
    size: Dp = 112.dp,
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    val accent = if (biometricReady) JarvisEmerald else JarvisAmber

    val infinite = rememberInfiniteTransition(label = "fp_scan")
    val scanY by infinite.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse),
        label = "scan_line"
    )

    Box(modifier = modifier.size(size)) {
        Canvas(modifier = Modifier.size(size)) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = this.size.minDimension * 0.44f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.24f), Color.Transparent),
                    center = c,
                    radius = this.size.minDimension * 0.50f
                ),
                radius = this.size.minDimension * 0.50f,
                center = c
            )

            // Outer scanner ring
            drawCircle(accent.copy(alpha = 0.42f), radius = r, center = c, style = Stroke(1.4.dp.toPx()))
            // Concentric stylized ridge arcs resembling a biometric print
            val ridgeFractions = listOf(0.80f, 0.65f, 0.50f, 0.36f, 0.22f)
            ridgeFractions.forEachIndexed { idx, frac ->
                val rx = r * frac * 0.82f
                val ry = r * frac * 1.05f
                val topLeft = Offset(c.x - rx, c.y - ry)
                val arcSize = Size(rx * 2f, ry * 2f)
                val col = if (idx % 2 == 0) accent.copy(alpha = 0.88f) else hud.primary.copy(alpha = 0.72f)
                drawArc(
                    color = col,
                    startAngle = 200f + idx * 12f,
                    sweepAngle = 140f - idx * 8f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = col.copy(alpha = 0.62f),
                    startAngle = 16f + idx * 10f,
                    sweepAngle = 135f - idx * 10f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Sweeping scanner beam when animated effects are enabled
            if (hud.animatedEffects) {
                val y = this.size.height * scanY
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, accent, Color.White, accent, Color.Transparent)
                    ),
                    start = Offset(c.x - r * 0.86f, y),
                    end = Offset(c.x + r * 0.86f, y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
