package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisPureBlack

/** Reactor start-up shown once per launch. Tap to skip. */
@Composable
fun BootSequence(onFinished: () -> Unit) {
    val context = LocalContext.current
    val lite = rememberHudLite()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        HudSounds.play(context, HudSounds.Cue.BOOT)
        progress.animateTo(1f, tween(if (lite) 600 else 2200, easing = LinearEasing))
        onFinished()
    }
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = ((1f - progress.value) / 0.15f).coerceIn(0f, 1f) }
            .background(JarvisPureBlack)
            .clickable(onClick = onFinished)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = progress.value
            val c = Offset(size.width / 2f, size.height * 0.45f)
            val unit = size.minDimension * 0.09f
            val core = (p * 2.2f).coerceAtMost(1f)
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = core), JarvisCyan.copy(alpha = core * 0.7f), Color.Transparent), c, unit * 1.8f),
                unit * 1.8f,
                c
            )
            for (ring in 0 until 4) {
                val appear = ((p - 0.12f - ring * 0.14f) * 4f).coerceIn(0f, 1f)
                if (appear == 0f) continue
                val r = unit * (1.5f + ring * 0.9f)
                val turn = p * 360f * (if (ring % 2 == 0) 1f else -1f)
                for (seg in 0 until 3) {
                    drawArc(
                        color = JarvisCyan.copy(alpha = 0.85f - ring * 0.15f),
                        startAngle = turn + seg * 120f,
                        sweepAngle = (95f - ring * 12f) * appear,
                        useCenter = false,
                        topLeft = Offset(c.x - r, c.y - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke((4 - ring).coerceAtLeast(1).dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            val wave = (p * 2f) % 1f
            drawCircle(JarvisElectricBlue.copy(alpha = (1f - wave) * 0.5f), size.maxDimension * wave, c, style = Stroke(2.dp.toPx()))
        }
        Text(
            "J.A.R.V.I.S  •  INITIALIZING",
            style = MaterialTheme.typography.titleMedium,
            color = JarvisCyan,
            modifier = Modifier.padding(bottom = 120.dp)
        )
    }
}
