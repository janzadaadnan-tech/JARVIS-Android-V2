package com.jarvis.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue

/**
 * Animated HUD frame drawn over any card: corner brackets, a moving scan line and
 * a slow pulse. It is only drawing, so it costs little and needs no images.
 */
@Composable
fun HudFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val phase = rememberHudPhase(speed = 0.9f)
    Box(modifier = modifier) {
        content()
        Canvas(modifier = Modifier.fillMaxSize()) { drawFrame(phase.floatValue) }
    }
}

private fun DrawScope.drawFrame(t: Float) {
    val arm = 22.dp.toPx()
    val inset = 6.dp.toPx()
    val stroke = Stroke(1.5.dp.toPx())
    val pulse = 0.55f + 0.25f * kotlin.math.sin(t * 2.4f)
    val color = JarvisCyan.copy(alpha = pulse)
    val corners = listOf(
        Offset(inset, inset) to (1f to 1f),
        Offset(size.width - inset, inset) to (-1f to 1f),
        Offset(inset, size.height - inset) to (1f to -1f),
        Offset(size.width - inset, size.height - inset) to (-1f to -1f)
    )
    corners.forEach { (p, dir) ->
        drawLine(color, p, Offset(p.x + dir.first * arm, p.y), strokeWidth = stroke.width)
        drawLine(color, p, Offset(p.x, p.y + dir.second * arm), strokeWidth = stroke.width)
    }
    // Scan line sweeps top to bottom every few seconds.
    val y = ((t * 0.12f) % 1f) * size.height
    val band = 40.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color.Transparent, JarvisElectricBlue.copy(alpha = 0.12f), Color.Transparent),
            startY = y - band,
            endY = y + band
        ),
        topLeft = Offset(0f, y - band),
        size = androidx.compose.ui.geometry.Size(size.width, band * 2)
    )
}
