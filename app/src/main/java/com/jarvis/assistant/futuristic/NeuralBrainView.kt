package com.jarvis.assistant.futuristic

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.*
import kotlin.math.sin

private data class NeuralNodeSpec(val x: Float, val y: Float, val layer: Int)

/** Full-viewport graph: seven columns map to the seven real pipeline stages. */
@Composable
fun NeuralBrainScreen(
    neuralStage: NeuralStage,
    neuralRouteLabel: String,
    neuralLastError: String?,
    activeProviderLabel: String,
    lastLatencyMs: Long?,
    providerHealthLabel: String = ""
) {
    val activeLayer = when (neuralStage) {
        NeuralStage.IDLE, NeuralStage.COMPLETED -> -1
        NeuralStage.LISTENING -> 0
        NeuralStage.PARSING -> 1
        NeuralStage.RESEARCHING, NeuralStage.VISION -> 2
        NeuralStage.CALCULATING -> 3
        NeuralStage.REASONING -> 4
        NeuralStage.FALLBACK -> 5
        NeuralStage.RESPONDING -> 6
        NeuralStage.ERROR -> -2
    }
    val stageColor = when (neuralStage) {
        NeuralStage.IDLE -> JarvisElectricBlue
        NeuralStage.LISTENING, NeuralStage.VISION -> JarvisCyan
        NeuralStage.PARSING, NeuralStage.CALCULATING, NeuralStage.REASONING, NeuralStage.FALLBACK -> JarvisAmber
        NeuralStage.RESEARCHING -> JarvisElectricBlue
        NeuralStage.RESPONDING, NeuralStage.COMPLETED -> JarvisEmerald
        NeuralStage.ERROR -> JarvisRose
    }
    val infinite = rememberInfiniteTransition(label = "neural_brain")
    val pulse by infinite.animateFloat(
        0f, 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (activeLayer >= 0) 1100 else 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "neural_pulse"
    )

    val names = listOf("IN", "PARSE", "WEB", "MATH", "AI", "ALT", "OUT")
    val nodes = listOf(
        NeuralNodeSpec(.07f,.25f,0), NeuralNodeSpec(.07f,.5f,0), NeuralNodeSpec(.07f,.75f,0),
        NeuralNodeSpec(.215f,.18f,1), NeuralNodeSpec(.215f,.5f,1), NeuralNodeSpec(.215f,.82f,1),
        NeuralNodeSpec(.36f,.2f,2), NeuralNodeSpec(.36f,.5f,2), NeuralNodeSpec(.36f,.8f,2),
        NeuralNodeSpec(.5f,.25f,3), NeuralNodeSpec(.5f,.5f,3), NeuralNodeSpec(.5f,.75f,3),
        NeuralNodeSpec(.64f,.2f,4), NeuralNodeSpec(.64f,.5f,4), NeuralNodeSpec(.64f,.8f,4),
        NeuralNodeSpec(.785f,.18f,5), NeuralNodeSpec(.785f,.5f,5), NeuralNodeSpec(.785f,.82f,5),
        NeuralNodeSpec(.93f,.25f,6), NeuralNodeSpec(.93f,.5f,6), NeuralNodeSpec(.93f,.75f,6)
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("neural_brain_screen")
    ) {
        Text("NEURAL BRAIN PIPELINE", style = MaterialTheme.typography.titleMedium,
            color = stageColor, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(neuralStage.label + " — " + neuralStage.description,
            style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))

        Surface(
            color = Color(0xFF040C18), shape = RoundedCornerShape(20.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
                .border(1.2.dp, stageColor.copy(alpha = .65f), RoundedCornerShape(20.dp))
                .testTag("neural_brain_graph")
        ) {
            Canvas(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 12.dp)) {
                val w = size.width
                val h = size.height
                val grouped = nodes.groupBy { it.layer }
                for (layer in 0 until 6) {
                    val from = grouped[layer].orEmpty()
                    val to = grouped[layer + 1].orEmpty()
                    from.forEachIndexed { fi, source ->
                        to.forEachIndexed { ti, target ->
                            val hot = activeLayer >= 0 && (layer == activeLayer || layer == activeLayer - 1)
                            val start = Offset(source.x * w, source.y * h)
                            val end = Offset(target.x * w, target.y * h)
                            drawLine(
                                color = when {
                                    activeLayer == -2 && layer <= 3 -> JarvisRose.copy(alpha = .42f)
                                    hot -> stageColor.copy(alpha = .72f)
                                    else -> JarvisCyan.copy(alpha = .18f)
                                },
                                start = start, end = end,
                                strokeWidth = if (hot) 1.7.dp.toPx() else .9.dp.toPx()
                            )
                            if (hot) {
                                val fraction = (pulse + fi * .19f + ti * .27f) % 1f
                                drawCircle(Color.White.copy(alpha = .92f), 2.5.dp.toPx(),
                                    Offset(start.x + (end.x-start.x)*fraction, start.y + (end.y-start.y)*fraction))
                            }
                        }
                    }
                }
                nodes.forEachIndexed { index, node ->
                    val center = Offset(node.x*w, node.y*h)
                    val hot = node.layer == activeLayer || (activeLayer == -2 && node.layer == 3)
                    val breath = 1f + .16f * sin(pulse * 6.283f + index * .8f)
                    val color = when {
                        activeLayer == -2 && node.layer >= 3 -> JarvisRose
                        hot -> stageColor
                        else -> JarvisElectricBlue
                    }
                    if (hot) drawCircle(color.copy(alpha = .24f), 13.dp.toPx()*breath, center)
                    drawCircle(color.copy(alpha = if (hot) 1f else .62f),
                        if (hot) 6.dp.toPx() else 4.dp.toPx(), center)
                    drawCircle(Color.White.copy(alpha = if (hot) .95f else .38f), 2.dp.toPx(), center)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().testTag("neural_stage_strip"),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            names.forEachIndexed { index, name ->
                val current = index == activeLayer
                val failed = activeLayer == -2 && index == 3
                val color = when { failed -> JarvisRose; current -> stageColor; else -> JarvisSurfaceBorder }
                Surface(
                    color = if (current || failed) color.copy(alpha = .20f) else JarvisSurfaceElevated,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.weight(1f).border(1.dp, color, RoundedCornerShape(9.dp))
                ) {
                    Column(Modifier.padding(vertical = 6.dp, horizontal = 1.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(6.dp).clip(CircleShape)
                            .background(if (current || failed) color else JarvisTextMuted))
                        Spacer(Modifier.height(3.dp))
                        Text(name, style = MaterialTheme.typography.labelSmall,
                            color = if (current || failed) JarvisTextPrimary else JarvisTextMuted,
                            maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Surface(
            color = JarvisSurfaceElevated, shape = RoundedCornerShape(15.dp),
            modifier = Modifier.fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(15.dp))
                .testTag("neural_live_telemetry")
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("LIVE TELEMETRY  •  " + neuralStage.label,
                    style = MaterialTheme.typography.labelMedium, color = JarvisTextPrimary,
                    fontWeight = FontWeight.SemiBold)
                Text("Route: " + neuralRouteLabel.ifBlank { "Idle — no active request" },
                    style = MaterialTheme.typography.bodySmall, color = JarvisCyan,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Provider: " + activeProviderLabel.ifBlank { "Not queried yet" } +
                    "  •  " + (lastLatencyMs?.let { it.toString() + " ms" } ?: "No completed request"),
                    style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (providerHealthLabel.isNotBlank()) Text("Health: " + providerHealthLabel,
                    style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!neuralLastError.isNullOrBlank()) Text("Last error: " + neuralLastError,
                    style = MaterialTheme.typography.bodySmall, color = JarvisRose,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
