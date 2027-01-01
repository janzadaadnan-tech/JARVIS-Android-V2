package com.jarvis.assistant.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.audio.JarvisSoundEngine
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JetBrainsMonoFamily
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import com.jarvis.assistant.ui.theme.OrbitronFamily
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Full-screen skippable cinematic JARVIS boot-up overlay inspired by the reference startup videos.
 * Displays ONLY real device, battery, storage, network, and backend telemetry — zero fabricated metrics.
 */
@Composable
fun JarvisBootSequence(
    state: JarvisUiState,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    var stage by remember { mutableIntStateOf(0) }
    val pulseRadius = remember { Animatable(0f) }
    val coreScale = remember { Animatable(0.42f) }
    val overlayAlpha = remember { Animatable(1f) }
    val progressAnim = remember { Animatable(0.05f) }

    LaunchedEffect(Unit) {
        JarvisSoundEngine.playStartup()
        stage = 1
        pulseRadius.animateTo(1f, animationSpec = tween(700, easing = FastOutSlowInEasing))
        progressAnim.snapTo(0.28f)
        stage = 2
        coreScale.animateTo(1f, animationSpec = tween(680, easing = FastOutSlowInEasing))
        progressAnim.animateTo(0.62f, animationSpec = tween(420))
        stage = 3
        progressAnim.animateTo(0.92f, animationSpec = tween(720))
        delay(260)
        stage = 4
        progressAnim.snapTo(1f)
        delay(560)
        overlayAlpha.animateTo(0f, animationSpec = tween(380))
        onFinished()
    }

    val dev = state.deviceInfo
    val hw = state.hardwareSnapshot
    val batteryText = when {
        hw != null -> "${hw.batteryPercent}%"
        dev != null && dev.batteryPercent >= 0 -> "${dev.batteryPercent}%"
        else -> "READING"
    }
    val freeStorageText = when {
        hw != null && hw.storageTotalGb > 0.0 -> "${String.format(Locale.US, "%.1f", hw.storageFreeGb)} GB"
        dev != null && dev.totalStorageGb > 0.0 -> "${String.format(Locale.US, "%.1f", dev.freeStorageGb)} GB"
        else -> "SCANNING"
    }
    val networkText = hw?.networkLabel ?: dev?.networkStatus ?: "CHECKING"
    val backendText = when {
        !state.backendReachable -> "OFFLINE"
        state.workerLatencyMs > 0L -> "ONLINE • ${state.workerLatencyMs}ms"
        else -> "ONLINE"
    }
    val voiceText = when {
        !state.settings.customVoiceEnabled -> "ANDROID TTS"
        state.workerTtsConfigured == true -> "ELEVENLABS"
        else -> "HYBRID TTS"
    }
    val osText = hw?.let { "ANDROID ${it.androidRelease}" }
        ?: dev?.let { "ANDROID ${it.androidVersion}" }
        ?: "ANDROID OS"

    val stageLabel = when (stage) {
        0, 1 -> "INITIALIZING ARC CORE…"
        2 -> "CALIBRATING HOLOGRAPHIC MATRIX…"
        3 -> "SYNCING REAL TELEMETRY & AI LINK…"
        else -> "ALL SYSTEMS ONLINE"
    }

    HoloBackdrop(
        showScanLine = true,
        modifier = modifier
            .alpha(overlayAlpha.value)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onFinished
            )
            .testTag("jarvis_boot_sequence")
    ) {
        // Expanding radial energy pulse wave on ignition
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height * 0.45f)
            val maxR = size.maxDimension * 0.65f
            val r = pulseRadius.value * maxR
            if (r > 4f && pulseRadius.value < 1f) {
                drawCircle(
                    color = hud.primary.copy(alpha = (1f - pulseRadius.value) * 0.7f),
                    radius = r,
                    center = c,
                    style = Stroke(width = 2.8.dp.toPx())
                )
                drawCircle(
                    color = hud.goldAccent.copy(alpha = (1f - pulseRadius.value) * 0.45f),
                    radius = r * 0.72f,
                    center = c,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar with branding & skip affordance
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "J.A.R.V.I.S",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        letterSpacing = 2.4.sp,
                        color = hud.primary
                    )
                    Text(
                        text = osText,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = hud.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, hud.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .clickable(onClick = onFinished)
                        .testTag("boot_skip_button")
                ) {
                    Text(
                        text = "SKIP",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = hud.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }

            // Center Arc Reactor spinning up
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.scale(coreScale.value)) {
                    ArcReactorCore(
                        status = if (stage >= 4) AssistantStatus.ONLINE else AssistantStatus.PROCESSING,
                        isListening = stage == 2,
                        isThinking = stage in 1..3,
                        isSpeaking = stage >= 4,
                        audioLevel = if (stage >= 3) 0.65f else 0.3f,
                        coreSize = 224.dp,
                        showCenterLabel = true
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stageLabel,
                    fontFamily = OrbitronFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 1.6.sp,
                    color = if (stage >= 4) JarvisEmerald else hud.primary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.backendReachable) {
                        "Provider: ${state.workerProvider.uppercase(Locale.US)} • Tap anywhere to skip"
                    } else {
                        "Offline mode • Tap anywhere to skip"
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Bottom floating real-telemetry panels
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(
                    visible = stage >= 3,
                    enter = fadeIn(tween(380)) + slideInHorizontally(tween(380)) { -it / 4 }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BootStatCard("BATTERY", batteryText, hud.primary, Modifier.weight(1f))
                        BootStatCard("FREE STORAGE", freeStorageText, hud.goldAccent, Modifier.weight(1f))
                        BootStatCard("NETWORK", networkText.uppercase(Locale.US), JarvisEmerald, Modifier.weight(1f))
                    }
                }
                AnimatedVisibility(
                    visible = stage >= 3,
                    enter = fadeIn(tween(420)) + slideInHorizontally(tween(420)) { it / 4 }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BootStatCard(
                            "WORKER LINK",
                            backendText,
                            if (state.backendReachable) JarvisEmerald else JarvisRose,
                            Modifier.weight(1f)
                        )
                        BootStatCard("VOICE ENGINE", voiceText, hud.primary, Modifier.weight(1f))
                    }
                }
                LinearProgressIndicator(
                    progress = { progressAnim.value },
                    color = if (stage >= 4) JarvisEmerald else hud.primary,
                    trackColor = hud.primary.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }
        }
    }
}

@Composable
private fun BootStatCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    HoloCard(
        modifier = modifier,
        accentColor = accent,
        cornerLength = 9.dp,
        cornerRadius = 12.dp,
        contentPadding = 10.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = accent,
                maxLines = 1
            )
        }
    }
}
