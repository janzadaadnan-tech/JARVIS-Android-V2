package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.data.model.HudRingStyle
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import com.jarvis.assistant.ui.theme.OrbitronFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class ArcVec3(val x: Float, val y: Float, val z: Float)

private fun rotX(p: ArcVec3, a: Float): ArcVec3 {
    val c = cos(a); val s = sin(a)
    return ArcVec3(p.x, p.y * c - p.z * s, p.y * s + p.z * c)
}

private fun rotY(p: ArcVec3, a: Float): ArcVec3 {
    val c = cos(a); val s = sin(a)
    return ArcVec3(p.x * c + p.z * s, p.y, -p.x * s + p.z * c)
}

private fun rotZ(p: ArcVec3, a: Float): ArcVec3 {
    val c = cos(a); val s = sin(a)
    return ArcVec3(p.x * c - p.y * s, p.x * s + p.y * c, p.z)
}

private fun proj(p: ArcVec3, center: Offset, scale: Float): Pair<Offset, Float> {
    val cam = 3.1f
    val persp = cam / (cam - p.z).coerceAtLeast(0.45f)
    return Offset(center.x + p.x * scale * persp, center.y + p.y * scale * persp) to persp
}

/**
 * Movie-inspired 3D-style Arc Reactor AI Core with concentric cyan & amber/gold rotating gyro rings,
 * orbiting particles, radial frequency spikes, and pulsing energy waves.
 * Lifecycle-aware and respects user-selected HudColorTheme, HudRingStyle, and Low-Power Mode.
 */
@Composable
fun ArcReactorCore(
    status: AssistantStatus,
    isListening: Boolean = status == AssistantStatus.LISTENING,
    isThinking: Boolean = status == AssistantStatus.PROCESSING,
    isSpeaking: Boolean = status == AssistantStatus.SPEAKING,
    audioLevel: Float = 0f,
    coreSize: Dp = 156.dp,
    ringStyleOverride: HudRingStyle? = null,
    showCenterLabel: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    val ringStyle = ringStyleOverride ?: hud.ringStyle
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isAlert = status == AssistantStatus.OFFLINE || status == AssistantStatus.ERROR
    val primary = when {
        isAlert -> JarvisRose
        isListening -> JarvisEmerald
        else -> hud.primary
    }
    val secondary = when {
        isAlert -> JarvisRose.copy(alpha = 0.7f)
        isThinking -> hud.goldAccent
        isSpeaking -> hud.glow
        else -> hud.goldAccent
    }

    val speedMult = when {
        isThinking -> 2.15f
        isSpeaking -> 1.75f
        isListening -> 1.45f
        isAlert -> 0.55f
        else -> 0.75f
    }

    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isResumed, hud.animatedEffects, speedMult) {
        if (!isResumed || !hud.animatedEffects) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsed += dt * speedMult
                }
                last = now
            }
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "arc_reactor_breath")
    val breath by pulseTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening || isSpeaking) 480 else 1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )
    val effectiveBreath = if (hud.animatedEffects) breath else 1f
    val reactiveAudio = audioLevel.coerceIn(0f, 1f)

    val cdText = when {
        isListening -> "Stop listening to JARVIS Arc Reactor"
        isSpeaking -> "Stop JARVIS voice"
        else -> "Activate JARVIS voice Arc Reactor"
    }

    val baseMod = modifier
        .size(coreSize)
        .clip(CircleShape)
        .semantics { contentDescription = cdText }
    val finalMod = if (onClick != null) baseMod.clickable(onClick = onClick) else baseMod

    Box(contentAlignment = Alignment.Center, modifier = finalMod) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.42f
            val activeBoost = 1f + reactiveAudio * 0.14f

            // Outer ambient holographic halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.40f),
                        secondary.copy(alpha = 0.14f),
                        primary.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = c,
                    radius = size.minDimension * 0.52f
                ),
                radius = size.minDimension * 0.52f,
                center = c
            )

            // Pulsating sonar energy wave during active states
            if (hud.animatedEffects && (isListening || isSpeaking || isThinking)) {
                for (w in 0..1) {
                    val phase = (elapsed * 0.65f + w * 0.5f) % 1f
                    drawCircle(
                        color = (if (w == 0) primary else secondary).copy(alpha = (1f - phase) * 0.45f),
                        radius = r * (0.68f + phase * 0.52f),
                        center = c,
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }

            // Outer calibrated degree tick marks (matches Video 1 & 2)
            val tickCount = if (ringStyle == HudRingStyle.TACTICAL) 48 else 36
            val outerR = r * 1.12f
            for (i in 0 until tickCount) {
                val deg = i * (360.0 / tickCount) + elapsed * 12.0
                val rad = deg * PI / 180.0
                val major = i % 3 == 0
                val innerR = outerR * (if (major) 0.90f else 0.95f)
                val ca = cos(rad).toFloat(); val sa = sin(rad).toFloat()
                drawLine(
                    color = (if (major) primary else secondary).copy(alpha = if (major) 0.85f else 0.35f),
                    start = Offset(c.x + ca * innerR, c.y + sa * innerR),
                    end = Offset(c.x + ca * outerR, c.y + sa * outerR),
                    strokeWidth = if (major) 1.7.dp.toPx() else 0.9.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Radial frequency spike burst around the core (matches Video 2 explosion burst)
            val spikeIntensity = when {
                isSpeaking -> 0.55f + reactiveAudio * 0.45f
                isListening -> 0.38f + reactiveAudio * 0.50f
                isThinking -> 0.30f
                else -> 0.14f
            }
            val spikeCount = 44
            for (i in 0 until spikeCount) {
                val a = (i.toFloat() / spikeCount) * (2f * PI.toFloat()) - elapsed * 0.25f
                val wave = 0.35f + 0.65f * kotlin.math.abs(sin(a * 5f + elapsed * 4.2f))
                val len = r * (0.04f + spikeIntensity * 0.28f * wave)
                val startR = r * 0.80f * activeBoost
                val ca = cos(a); val sa = sin(a)
                drawLine(
                    color = (if (i % 4 == 0) secondary else primary).copy(alpha = (0.28f + 0.55f * spikeIntensity * wave).coerceIn(0f, 0.92f)),
                    start = Offset(c.x + ca * startR, c.y + sa * startR),
                    end = Offset(c.x + ca * (startR + len), c.y + sa * (startR + len)),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Segmented cyan + amber concentric HUD arcs
            val arcRadius = r * 0.94f
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
            val arcTopLeft = Offset(c.x - arcRadius, c.y - arcRadius)
            val sweepBase = elapsed * 28f
            val arcSlices = when (ringStyle) {
                HudRingStyle.CLASSIC_ARC -> listOf(0f to 68f, 96f to 52f, 180f to 74f, 276f to 54f)
                HudRingStyle.DUAL_GYRO -> listOf(0f to 110f, 145f to 72f, 240f to 92f)
                HudRingStyle.TACTICAL -> listOf(0f to 36f, 52f to 36f, 108f to 44f, 174f to 36f, 228f to 44f, 294f to 36f)
            }
            arcSlices.forEachIndexed { idx, (start, sweep) ->
                val color = if (idx % 2 == 0) primary else secondary
                drawArc(
                    color = color.copy(alpha = 0.82f),
                    startAngle = start + sweepBase * (if (idx % 2 == 0) 1f else -0.7f),
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 3D perspective tilted gyroscopic rings (Video 2 orange/amber + cyan orbits)
            if (ringStyle != HudRingStyle.TACTICAL || !hud.lowPowerMode) {
                val gyroSpecs = when (ringStyle) {
                    HudRingStyle.CLASSIC_ARC -> listOf(
                        Triple(0.86f, 1.18f, 0.25f),
                        Triple(0.76f, -1.12f, 0.95f)
                    )
                    HudRingStyle.DUAL_GYRO -> listOf(
                        Triple(0.92f, 1.24f, 0.2f),
                        Triple(0.82f, -1.24f, -0.35f),
                        Triple(0.72f, 1.05f, 1.05f)
                    )
                    HudRingStyle.TACTICAL -> listOf(
                        Triple(0.80f, 1.1f, 0.4f)
                    )
                }
                val segs = 44
                gyroSpecs.forEachIndexed { idx, (radM, tiltX, tiltY) ->
                    val ax = tiltX + sin(elapsed * 0.4f + idx) * 0.22f
                    val ay = tiltY + elapsed * (if (idx % 2 == 0) 0.55f else -0.68f)
                    val az = elapsed * (if (idx % 2 == 0) 0.30f else -0.36f)
                    val front = Path()
                    val back = Path()
                    var fStart = false; var bStart = false
                    for (s in 0..segs) {
                        val theta = (s.toFloat() / segs) * (2f * PI.toFloat())
                        val p = rotZ(rotY(rotX(ArcVec3(cos(theta) * radM, sin(theta) * radM, 0f), ax), ay), az)
                        val (pt, _) = proj(p, c, r * activeBoost)
                        if (p.z >= 0f) {
                            if (!fStart) { front.moveTo(pt.x, pt.y); fStart = true } else front.lineTo(pt.x, pt.y)
                            bStart = false
                        } else {
                            if (!bStart) { back.moveTo(pt.x, pt.y); bStart = true } else back.lineTo(pt.x, pt.y)
                            fStart = false
                        }
                    }
                    val ringCol = if (idx % 2 == 0) secondary else primary
                    drawPath(back, color = ringCol.copy(alpha = 0.24f), style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(front, color = ringCol.copy(alpha = 0.90f), style = Stroke(2.0.dp.toPx(), cap = StrokeCap.Round))

                    // Orbiting luminous energy particle on each gyro ring
                    val nTheta = elapsed * (1.8f + idx * 0.3f) + idx * 1.6f
                    val np = rotZ(rotY(rotX(ArcVec3(cos(nTheta) * radM, sin(nTheta) * radM, 0f), ax), ay), az)
                    val (nPt, nPersp) = proj(np, c, r * activeBoost)
                    drawCircle(ringCol.copy(alpha = 0.45f), radius = (4.8f * nPersp).dp.toPx(), center = nPt)
                    drawCircle(Color.White.copy(alpha = 0.95f), radius = (1.9f * nPersp).dp.toPx(), center = nPt)
                }
            }

            // Orbiting ambient energy motes (skipped in low-power mode)
            if (!hud.lowPowerMode) {
                for (m in 0 until 12) {
                    val ma = m * (2f * PI.toFloat() / 12f) + elapsed * (if (m % 2 == 0) 0.42f else -0.32f)
                    val mr = r * (0.98f + 0.14f * sin(elapsed * 1.7f + m))
                    val mp = Offset(c.x + cos(ma) * mr, c.y + sin(ma) * mr)
                    drawCircle(
                        color = (if (m % 3 == 0) secondary else primary).copy(alpha = 0.72f),
                        radius = (if (m % 3 == 0) 2.2f else 1.4f).dp.toPx(),
                        center = mp
                    )
                }
            }

            // Inner reactor coil ring
            val innerR = r * 0.56f * effectiveBreath
            drawCircle(
                color = primary.copy(alpha = 0.85f),
                radius = innerR,
                center = c,
                style = Stroke(width = 2.2.dp.toPx())
            )
            for (i in 0 until 10) {
                val a = (i * 36.0 - elapsed * 40.0) * PI / 180.0
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                drawLine(
                    color = Color.White.copy(alpha = 0.75f),
                    start = Offset(c.x + ca * (innerR * 0.74f), c.y + sa * (innerR * 0.74f)),
                    end = Offset(c.x + ca * (innerR * 0.96f), c.y + sa * (innerR * 0.96f)),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Bright plasma energy heart
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.94f),
                        primary.copy(alpha = 0.82f),
                        primary.copy(alpha = 0.25f),
                        Color.Transparent
                    ),
                    center = c,
                    radius = innerR * 0.86f
                ),
                radius = innerR * 0.86f,
                center = c
            )
            drawCircle(
                color = Color(0xBB040B16),
                radius = innerR * 0.52f,
                center = c
            )
        }

        if (showCenterLabel) {
            Text(
                text = when {
                    isListening -> "LIVE"
                    isSpeaking -> "VOICE"
                    isThinking -> "SYNC"
                    else -> "ARC"
                },
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (coreSize >= 180.dp) 15.sp else 11.sp,
                letterSpacing = 1.4.sp,
                color = Color.White
            )
        }
    }
}
