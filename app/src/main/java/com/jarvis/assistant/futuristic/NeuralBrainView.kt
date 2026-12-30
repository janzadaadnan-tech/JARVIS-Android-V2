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
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisElectricBlue
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import kotlin.math.sin

private data class NeuralNodeSpec(val x: Float, val y: Float, val layer: Int)

/**
 * Neural Brain Visualization (Feature 9):
 * Live animated neural network graph showing real processing stages without faking success.
 */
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
        NeuralStage.VISION, NeuralStage.RESEARCHING -> 2
        NeuralStage.CALCULATING -> 3
        NeuralStage.REASONING -> 4
        NeuralStage.FALLBACK -> 5
        NeuralStage.RESPONDING -> 6
        NeuralStage.ERROR -> -2
    }

    val stageColor = when (neuralStage) {
        NeuralStage.IDLE -> JarvisElectricBlue
        NeuralStage.LISTENING -> JarvisCyan
        NeuralStage.PARSING -> JarvisAmber
        NeuralStage.RESEARCHING -> JarvisElectricBlue
        NeuralStage.CALCULATING -> JarvisAmber
        NeuralStage.REASONING -> JarvisAmber
        NeuralStage.FALLBACK -> JarvisAmber
        NeuralStage.VISION -> JarvisCyan
        NeuralStage.RESPONDING -> JarvisEmerald
        NeuralStage.COMPLETED -> JarvisEmerald
        NeuralStage.ERROR -> JarvisRose
    }

    val infinite = rememberInfiniteTransition(label = "neural_brain")
    val pulseT by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (activeLayer >= 0) 1100 else 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_t"
    )

    val visualPulse = if (activeLayer >= 0) pulseT else 0f

    val layers = listOf(
        "Input" to NeuralStage.LISTENING,
        "Parser" to NeuralStage.PARSING,
        "Intel/Vision" to NeuralStage.RESEARCHING,
        "Calculate" to NeuralStage.CALCULATING,
        "Model" to NeuralStage.REASONING,
        "Fallback" to NeuralStage.FALLBACK,
        "Output" to NeuralStage.RESPONDING
    )

    val nodes = listOf(
        // Layer 0: Input
        NeuralNodeSpec(0.10f, 0.28f, 0), NeuralNodeSpec(0.10f, 0.50f, 0), NeuralNodeSpec(0.10f, 0.72f, 0),
        // Layer 1: Parser
        NeuralNodeSpec(0.30f, 0.20f, 1), NeuralNodeSpec(0.30f, 0.40f, 1), NeuralNodeSpec(0.30f, 0.60f, 1), NeuralNodeSpec(0.30f, 0.80f, 1),
        // Layer 2: Intel / Vision / Memory
        NeuralNodeSpec(0.50f, 0.16f, 2), NeuralNodeSpec(0.50f, 0.34f, 2), NeuralNodeSpec(0.50f, 0.52f, 2), NeuralNodeSpec(0.50f, 0.70f, 2), NeuralNodeSpec(0.50f, 0.86f, 2),
        // Layer 3: Gemini Reasoning
        NeuralNodeSpec(0.70f, 0.22f, 3), NeuralNodeSpec(0.70f, 0.42f, 3), NeuralNodeSpec(0.70f, 0.62f, 3), NeuralNodeSpec(0.70f, 0.80f, 3),
        // Layer 4: Output / Voice
        NeuralNodeSpec(0.90f, 0.32f, 4), NeuralNodeSpec(0.90f, 0.52f, 4), NeuralNodeSpec(0.90f, 0.72f, 4)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("neural_brain_screen")
    ) {
        Text(
            text = "NEURAL BRAIN PIPELINE",
            style = MaterialTheme.typography.titleMedium,
            color = stageColor,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${neuralStage.label} — ${neuralStage.description}",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )

        Spacer(Modifier.height(12.dp))
        Surface(
            color = Color(0xFF040C18),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .border(1.2.dp, stageColor.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(vertical = 14.dp, horizontal = 8.dp)) {
                val w = size.width
                val h = size.height

                // Connect adjacent layers
                val grouped = nodes.groupBy { it.layer }
                for (l in 0 until 4) {
                    val srcList = grouped[l].orEmpty()
                    val dstList = grouped[l + 1].orEmpty()
                    srcList.forEachIndexed { si, s ->
                        dstList.forEachIndexed { di, d ->
                            val isEdgeHot = when {
                                activeLayer == -2 -> l <= 2
                                activeLayer >= 0 -> l == activeLayer || l == activeLayer - 1
                                else -> false
                            }
                            val start = Offset(s.x * w, s.y * h)
                            val end = Offset(d.x * w, d.y * h)
                            val edgeColor = when {
                                activeLayer == -2 -> JarvisRose.copy(alpha = 0.35f)
                                isEdgeHot -> stageColor.copy(alpha = 0.55f)
                                else -> JarvisCyan.copy(alpha = 0.14f)
                            }
                            drawLine(
                                color = edgeColor,
                                start = start,
                                end = end,
                                strokeWidth = if (isEdgeHot) 1.5.dp.toPx() else 0.9.dp.toPx()
                            )

                            // Travelling synaptic pulse particle
                            if (isEdgeHot && activeLayer >= 0) {
                                val offset = ((visualPulse + (si * 0.17f + di * 0.23f)) % 1f)
                                val px = start.x + (end.x - start.x) * offset
                                val py = start.y + (end.y - start.y) * offset
                                drawCircle(
                                    color = if (activeLayer == -2) JarvisRose else Color.White.copy(alpha = if (isEdgeHot) 0.92f else 0.38f),
                                    radius = if (isEdgeHot) 3.dp.toPx() else 1.8.dp.toPx(),
                                    center = Offset(px, py)
                                )
                            }
                        }
                    }
                }

                // Draw nodes
                nodes.forEachIndexed { idx, n ->
                    val center = Offset(n.x * w, n.y * h)
                    val isHot = n.layer == activeLayer || (activeLayer == -2 && n.layer == 2)
                    val breath = 1f + 0.18f * sin((visualPulse * 6.283f) + idx * 0.9f)
                    val nodeColor = when {
                        activeLayer == -2 && n.layer >= 2 -> JarvisRose
                        isHot -> stageColor
                        else -> JarvisElectricBlue
                    }
                    if (isHot) {
                        drawCircle(
                            color = nodeColor.copy(alpha = 0.28f),
                            radius = (11f * breath).dp.toPx(),
                            center = center
                        )
                    }
                    drawCircle(
                        color = if (isHot) nodeColor else nodeColor.copy(alpha = 0.55f),
                        radius = (if (isHot) 5.5f else 4f).dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = if (isHot) 0.9f else 0.35f),
                        radius = 2.dp.toPx(),
                        center = center
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        // Real stage status pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            layers.forEachIndexed { idx, (label, _) ->
                val isCurrent = idx == activeLayer
                val isErrorHere = activeLayer == -2 && idx == 2
                val color = when {
                    isErrorHere -> JarvisRose
                    isCurrent -> stageColor
                    else -> JarvisSurfaceBorder
                }
                Surface(
                    color = if (isCurrent || isErrorHere) color.copy(alpha = 0.20f) else JarvisSurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, color, RoundedCornerShape(10.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isCurrent || isErrorHere) color else JarvisTextMuted)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCurrent || isErrorHere) JarvisTextPrimary else JarvisTextMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Surface(
            color = JarvisSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Live Telemetry", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
                Text(
                    text = "Active Route: ${neuralRouteLabel.ifBlank { "Idle" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisCyan
                )
                Text(
                    text = "Configured / Last Used Provider: ${activeProviderLabel.ifBlank { "Not queried yet" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisTextSecondary
                )
                Text(
                    text = "Provider Health: ${providerHealthLabel.ifBlank { "Not observed yet" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisTextSecondary
                )
                Text(
                    text = "Last Round-Trip: ${lastLatencyMs?.let { "$it ms" } ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisTextSecondary
                )
                if (!neuralLastError.isNullOrBlank()) {
                    Text(
                        text = "Last Real Error: $neuralLastError",
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisRose
                    )
                }
            }
        }
    }
}
