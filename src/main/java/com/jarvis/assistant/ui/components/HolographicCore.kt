package com.jarvis.assistant.ui.components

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.futuristic.AvatarDetail
import com.jarvis.assistant.futuristic.AvatarPalette
import com.jarvis.assistant.futuristic.NeuralStage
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class Point3D(val x: Float, val y: Float, val z: Float)

private fun rotateX(p: Point3D, a: Float): Point3D {
    val c = cos(a)
    val s = sin(a)
    return Point3D(p.x, p.y * c - p.z * s, p.y * s + p.z * c)
}

private fun rotateY(p: Point3D, a: Float): Point3D {
    val c = cos(a)
    val s = sin(a)
    return Point3D(p.x * c + p.z * s, p.y, -p.x * s + p.z * c)
}

private fun rotateZ(p: Point3D, a: Float): Point3D {
    val c = cos(a)
    val s = sin(a)
    return Point3D(p.x * c - p.y * s, p.x * s + p.y * c, p.z)
}

private fun project3D(p: Point3D, center: Offset, scale: Float, camDist: Float = 3.2f): Pair<Offset, Float> {
    val persp = camDist / (camDist - p.z).coerceAtLeast(0.4f)
    return Offset(center.x + p.x * scale * persp, center.y + p.y * scale * persp) to persp
}

/**
 * True perspective-projected 3D Holographic Arc Reactor AI Core.
 * Automatically pauses its frame loop when the hosting lifecycle leaves RESUMED to save battery.
 */
@Composable
fun HolographicCoreView(
    status: AssistantStatus,
    neuralStage: NeuralStage,
    audioLevel: Float,
    palette: AvatarPalette = AvatarPalette.ARC_CYAN,
    detail: AvatarDetail = AvatarDetail.HIGH_GLOW,
    redAlertActive: Boolean = false,
    size: Dp = 260.dp,
    onTapCore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val accent = when {
        redAlertActive || status == AssistantStatus.ERROR || neuralStage == NeuralStage.ERROR -> JarvisRose
        status == AssistantStatus.LISTENING || neuralStage == NeuralStage.LISTENING -> palette.primary
        status == AssistantStatus.PROCESSING || neuralStage == NeuralStage.REASONING || neuralStage == NeuralStage.RESEARCHING || neuralStage == NeuralStage.PARSING -> JarvisAmber
        status == AssistantStatus.SPEAKING || neuralStage == NeuralStage.RESPONDING -> JarvisEmerald
        neuralStage == NeuralStage.VISION -> JarvisElectricBlue
        else -> palette.primary
    }

    val speedMultiplier = when (neuralStage) {
        NeuralStage.REASONING, NeuralStage.RESEARCHING, NeuralStage.VISION -> 2.1f
        NeuralStage.LISTENING, NeuralStage.RESPONDING -> 1.65f
        NeuralStage.PARSING -> 1.45f
        NeuralStage.ERROR -> 0.55f
        NeuralStage.IDLE -> 0.75f
    }

    var elapsed by remember { mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(isResumed, speedMultiplier) {
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsed += dt * speedMultiplier
                }
                lastNanos = now
            }
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "core_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) 520 else 1600
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val cdText = when (status) {
        AssistantStatus.LISTENING -> "Stop listening to JARVIS"
        AssistantStatus.SPEAKING -> "Stop JARVIS speech"
        else -> "Activate JARVIS voice core"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onTapCore)
            .semantics { contentDescription = cdText }
            .testTag("holographic_3d_core")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseR = this.size.minDimension * 0.36f
            val boost = 1f + audioLevel.coerceIn(0f, 1f) * 0.16f
            val reactiveR = baseR * (0.94f + (pulse - 0.9f) * 0.6f) * boost

            // Deep radial plasma aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.42f),
                        accent.copy(alpha = 0.14f),
                        palette.secondary.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = this.size.minDimension * 0.50f
                ),
                radius = this.size.minDimension * 0.50f,
                center = center
            )

            // Outer calibrated HUD tick ring
            val outerTickR = baseR * 1.24f
            for (i in 0 until 36) {
                val a = (i * 10.0 * PI / 180.0) + elapsed * 0.18
                val inner = outerTickR * (if (i % 3 == 0) 0.92f else 0.96f)
                val ca = cos(a).toFloat()
                val sa = sin(a).toFloat()
                drawLine(
                    color = accent.copy(alpha = if (i % 3 == 0) 0.72f else 0.25f),
                    start = Offset(center.x + ca * inner, center.y + sa * inner),
                    end = Offset(center.x + ca * outerTickR, center.y + sa * outerTickR),
                    strokeWidth = if (i % 3 == 0) 1.8.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 3D Gyroscopic orbital rings
            val ringCount = detail.ringCount.coerceIn(2, 6)
            val ringConfigs = listOf(
                Triple(1.12f, elapsed * 0.9f, elapsed * 0.4f),
                Triple(0.98f, -elapsed * 1.15f, elapsed * 0.7f + 0.8f),
                Triple(0.84f, elapsed * 0.65f + 1.2f, -elapsed * 1.2f),
                Triple(0.70f, -elapsed * 1.4f + 0.4f, elapsed * 0.55f + 1.9f),
                Triple(1.05f, elapsed * 0.45f + 2.1f, -elapsed * 0.85f),
                Triple(0.60f, elapsed * 1.7f, elapsed * 1.0f + 0.5f)
            )
            val segments = 56
            for (rIdx in 0 until ringCount) {
                val (radMult, ax, ay) = ringConfigs[rIdx]
                val az = elapsed * (if (rIdx % 2 == 0) 0.35f else -0.42f) + rIdx * 0.6f
                val frontPath = Path()
                val backPath = Path()
                var frontStarted = false
                var backStarted = false

                for (s in 0..segments) {
                    val theta = (s.toFloat() / segments) * (2f * PI.toFloat())
                    val p0 = Point3D(cos(theta) * radMult, sin(theta) * radMult, 0f)
                    val pRot = rotateZ(rotateY(rotateX(p0, ax), ay), az)
                    val (screen, _) = project3D(pRot, center, baseR * boost)

                    if (pRot.z >= 0f) {
                        if (!frontStarted) {
                            frontPath.moveTo(screen.x, screen.y)
                            frontStarted = true
                        } else {
                            frontPath.lineTo(screen.x, screen.y)
                        }
                        backStarted = false
                    } else {
                        if (!backStarted) {
                            backPath.moveTo(screen.x, screen.y)
                            backStarted = true
                        } else {
                            backPath.lineTo(screen.x, screen.y)
                        }
                        frontStarted = false
                    }
                }

                val ringColor = if (rIdx % 2 == 0) accent else palette.secondary
                drawPath(
                    path = backPath,
                    color = ringColor.copy(alpha = 0.24f),
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                )
                drawPath(
                    path = frontPath,
                    color = ringColor.copy(alpha = 0.88f),
                    style = Stroke(width = if (rIdx < 2) 2.5.dp.toPx() else 1.8.dp.toPx(), cap = StrokeCap.Round)
                )

                // Orbiting energy node along each ring
                val nodeTheta = elapsed * (1.4f + rIdx * 0.25f) + rIdx * 1.1f
                val nodeP = rotateZ(
                    rotateY(rotateX(Point3D(cos(nodeTheta) * radMult, sin(nodeTheta) * radMult, 0f), ax), ay),
                    az
                )
                val (nodePt, persp) = project3D(nodeP, center, baseR * boost)
                drawCircle(
                    color = Color.White.copy(alpha = if (nodeP.z >= 0f) 0.95f else 0.4f),
                    radius = (2.4f * persp).dp.toPx(),
                    center = nodePt
                )
                drawCircle(
                    color = ringColor.copy(alpha = if (nodeP.z >= 0f) 0.55f else 0.2f),
                    radius = (6.0f * persp).dp.toPx(),
                    center = nodePt
                )
            }

            // Inner geometric octahedron crystal core
            val verts = listOf(
                Point3D(0f, -0.44f, 0f),
                Point3D(0.44f, 0f, 0f),
                Point3D(0f, 0f, 0.44f),
                Point3D(-0.44f, 0f, 0f),
                Point3D(0f, 0f, -0.44f),
                Point3D(0f, 0.44f, 0f)
            ).map { rotateY(rotateX(it, elapsed * 0.5f), elapsed * 0.85f) }
                .map { project3D(it, center, reactiveR) }

            val edges = listOf(
                0 to 1, 0 to 2, 0 to 3, 0 to 4,
                5 to 1, 5 to 2, 5 to 3, 5 to 4,
                1 to 2, 2 to 3, 3 to 4, 4 to 1
            )
            edges.forEach { (a, b) ->
                drawLine(
                    color = accent.copy(alpha = 0.65f),
                    start = verts[a].first,
                    end = verts[b].first,
                    strokeWidth = 1.4.dp.toPx()
                )
            }

            // Plasma heart glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.85f), accent.copy(alpha = 0.72f), Color.Transparent),
                    center = center,
                    radius = reactiveR * 0.42f
                ),
                radius = reactiveR * 0.42f,
                center = center
            )
        }

        // Tactile center trigger icon
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0x55040D1B))
                .border(1.dp, accent.copy(alpha = 0.65f), CircleShape)
        ) {
            Icon(
                imageVector = if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                    Icons.Filled.Stop
                } else {
                    Icons.Filled.Mic
                },
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
fun HolographicCoreModuleScreen(
    status: AssistantStatus,
    neuralStage: NeuralStage,
    neuralRouteLabel: String,
    audioLevel: Float,
    palette: AvatarPalette,
    detail: AvatarDetail,
    redAlertActive: Boolean,
    onTapCore: () -> Unit,
    onSelectPalette: (AvatarPalette) -> Unit,
    onSelectDetail: (AvatarDetail) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "HOLOGRAPHIC 3D AI CORE",
            style = MaterialTheme.typography.titleMedium,
            color = palette.primary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${neuralStage.label} • ${neuralRouteLabel.ifBlank { neuralStage.description }}",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )
        Spacer(Modifier.height(16.dp))

        HolographicCoreView(
            status = status,
            neuralStage = neuralStage,
            audioLevel = audioLevel,
            palette = palette,
            detail = detail,
            redAlertActive = redAlertActive,
            size = 276.dp,
            onTapCore = onTapCore
        )

        Spacer(Modifier.height(12.dp))
        Text(
            text = if (status == AssistantStatus.LISTENING) "Listening live — tap core to stop"
            else "Tap the 3D core to start or interrupt voice",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextMuted
        )

        Spacer(Modifier.height(18.dp))
        Surface(
            color = JarvisSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Core Energy Spectrum",
                    style = MaterialTheme.typography.labelLarge,
                    color = JarvisTextPrimary
                )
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
                                .testTag("core_palette_${p.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(p.primary)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = p.label.substringBefore(" "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) p.primary else JarvisTextSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Gyro Ring Density (Battery / GPU)",
                    style = MaterialTheme.typography.labelLarge,
                    color = JarvisTextPrimary
                )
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
                                .testTag("core_detail_${d.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 12.dp)
                            ) {
                                Text(
                                    text = d.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) palette.primary else JarvisTextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Lifecycle-aware: 3D rendering pauses automatically when the app moves to the background.",
            style = MaterialTheme.typography.labelSmall,
            color = JarvisTextMuted
        )
    }
}
