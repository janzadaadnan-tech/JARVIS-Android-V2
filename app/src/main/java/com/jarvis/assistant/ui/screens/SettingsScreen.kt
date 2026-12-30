package com.jarvis.assistant.ui.screens

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.os.PowerManager
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.audio.JarvisSoundEngine
import com.jarvis.assistant.control.JarvisControlService
import com.jarvis.assistant.notifications.JarvisNotificationListener
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.model.HudColorTheme
import com.jarvis.assistant.data.model.HudRingStyle
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.reminder.ReminderScheduler
import com.jarvis.assistant.security.BiometricCapability
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.AppUpdatesCard
import com.jarvis.assistant.ui.components.ArcReactorCore
import com.jarvis.assistant.ui.components.HoloBackdrop
import com.jarvis.assistant.ui.components.HoloCard
import com.jarvis.assistant.ui.components.HoloCircularRingGauge
import com.jarvis.assistant.ui.components.HoloHeader
import com.jarvis.assistant.ui.components.HoloStatusBadge
import com.jarvis.assistant.ui.components.SecurityFingerprintVisual
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import com.jarvis.assistant.update.ReleaseInfo
import java.util.Locale

@Composable
fun SettingsScreen(
    state: JarvisUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleContinuousListening: (Boolean) -> Unit,
    onSetWakeWordEnabled: (Boolean) -> Unit = {},
    onSetWakeSoundFeedbackEnabled: (Boolean) -> Unit = {},
    onRestartListeningService: () -> Unit = {},
    onOpenBatteryOptimization: () -> Unit,
    onPlayCustomVoice: () -> Unit,
    onTestVoice: () -> Unit,
    onUpdateWorkerUrl: (String) -> Boolean,
    onCheckBackend: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: (ReleaseInfo) -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onGrantInstallPermission: () -> Unit = {},
    onOpenReleasesPage: () -> Unit = {},
    onRefreshUpdatePermission: () -> Unit = {},
    onOpenCreatorCenter: () -> Unit = {},
    onConnectVidIqOAuth: () -> Unit = {},
    onDisconnectVidIq: () -> Unit = {},
    onReplayBoot: () -> Unit = {},
    onClearHistory: () -> Unit,
    onClearMemory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings = state.settings
    var urlDraft by remember(settings.workerUrl) { mutableStateOf(settings.workerUrl) }
    var permRefreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permRefreshTick++
                onRefreshUpdatePermission()
                if (com.jarvis.assistant.voice.ContinuousListeningService.isRunning.value) {
                    com.jarvis.assistant.voice.JarvisAgentService.start(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasMic = remember(permRefreshTick, state.bannerMessage) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val hasNotifications = remember(permRefreshTick, state.bannerMessage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val hasContacts = remember(permRefreshTick, state.bannerMessage) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }
    val hasCall = remember(permRefreshTick, state.bannerMessage) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    }
    val hasWriteSettings = remember(permRefreshTick, state.bannerMessage) {
        Settings.System.canWrite(context)
    }
    val hasExactAlarms = remember(permRefreshTick, state.bannerMessage) {
        ReminderScheduler.canScheduleExactAlarms(context)
    }
    val hasInstallUnknownApps = remember(permRefreshTick, state.canInstallUnknownApps, state.bannerMessage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    HoloBackdrop(modifier = modifier) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                HoloHeader(
                    title = "Settings Hub",
                    subtitle = "HUD theme, sound, voice, security & diagnostics"
                )
            }

            // Appearance & Personalization (Video 3 HUD Color Selection & Circular HUD Styles)
            item {
                SettingsCard(title = "Appearance & Personalization") {
                    Text("HUD Color Theme", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HudColorTheme.entries.forEach { theme ->
                            val selected = settings.hudColorTheme == theme
                            val swatch = Color(theme.primaryHex)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) swatch.copy(alpha = 0.16f) else Color.Transparent)
                                    .border(
                                        width = if (selected) 1.6.dp else 1.dp,
                                        color = if (selected) swatch else hud.border,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onUpdateSettings { it.copy(hudColorTheme = theme) }
                                        JarvisSoundEngine.playTap()
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                                    .testTag("hud_theme_${theme.name.lowercase()}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(2.dp, Color.White.copy(alpha = if (selected) 0.9f else 0.25f), CircleShape)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = theme.label.substringBefore(" "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) swatch else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Circular HUD Ring Style", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HudRingStyle.entries.forEach { style ->
                            val selected = settings.hudRingStyle == style
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) hud.primary.copy(alpha = 0.14f) else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (selected) hud.primary else hud.border,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onUpdateSettings { it.copy(hudRingStyle = style) }
                                        JarvisSoundEngine.playTap()
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .testTag("hud_ring_${style.name.lowercase()}")
                            ) {
                                ArcReactorCore(
                                    status = state.status,
                                    isListening = false,
                                    isThinking = false,
                                    isSpeaking = false,
                                    coreSize = 54.dp,
                                    ringStyleOverride = style,
                                    showCenterLabel = false
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) hud.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    ToggleRow(
                        title = "Use 3D Arc Reactor on Dashboard",
                        subtitle = "Switch hero core between Arc Reactor and Female AI Avatar",
                        checked = settings.preferReactorOnDashboard,
                        onCheckedChange = { on -> onUpdateSettings { it.copy(preferReactorOnDashboard = on) } }
                    )
                    ToggleRow(
                        title = "Pure OLED Black Mode",
                        subtitle = "Switch deep HUD surface to ultra-dark black",
                        checked = settings.oledBlackTheme,
                        onCheckedChange = { oled -> onUpdateSettings { it.copy(oledBlackTheme = oled) } }
                    )
                    ToggleRow(
                        title = "Animated Interface Effects",
                        subtitle = "Enable scanlines, drifting particles, and rotating HUD rings",
                        checked = settings.animatedEffectsEnabled,
                        onCheckedChange = { anim -> onUpdateSettings { it.copy(animatedEffectsEnabled = anim) } }
                    )
                    ToggleRow(
                        title = "Low-Power Animation Mode",
                        subtitle = "Reduce GPU/battery usage by pausing ambient motes & boot screen",
                        checked = settings.lowPowerMode,
                        onCheckedChange = { lp -> onUpdateSettings { it.copy(lowPowerMode = lp) } }
                    )
                    ToggleRow(
                        title = "Cinematic Boot Sequence",
                        subtitle = "Show skippable Arc Reactor startup overlay on cold launch",
                        checked = settings.bootSequenceEnabled,
                        onCheckedChange = { boot -> onUpdateSettings { it.copy(bootSequenceEnabled = boot) } }
                    )
                    OutlinedButton(
                        onClick = onReplayBoot,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("replay_boot_sequence_button")
                    ) {
                        Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Replay Boot Sequence")
                    }
                }
            }

            // Cinematic Sound Effects Card
            item {
                SettingsCard(title = "Cinematic Sound Effects") {
                    ToggleRow(
                        title = "Interface Sound Effects",
                        subtitle = "Procedural sci-fi chimes (automatically silenced while JARVIS speaks)",
                        checked = settings.soundEffectsEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(soundEffectsEnabled = enabled) } }
                    )
                    Text(
                        "SFX Volume: ${(settings.soundEffectsVolume * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.soundEffectsVolume,
                        onValueChange = { v -> onUpdateSettings { it.copy(soundEffectsVolume = v) } },
                        valueRange = 0f..1f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { JarvisSoundEngine.playStartup() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Startup") }
                        OutlinedButton(
                            onClick = { JarvisSoundEngine.playTap() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Tap") }
                        OutlinedButton(
                            onClick = { JarvisSoundEngine.playScan() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Scan") }
                    }
                }
            }

            // Voice Preferences
            item {
                SettingsCard(title = "Voice Assistant") {
                    ToggleRow(
                        title = "Speak Responses Automatically",
                        subtitle = "Automatically play voice output for JARVIS replies",
                        checked = settings.voiceOutputEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(voiceOutputEnabled = enabled) } }
                    )

                    val customVoiceSubtitle = when {
                        state.workerIsLegacyHealth -> "Your live Cloudflare Worker is running an older script without /tts. Deploy worker/index.js for dynamic ElevenLabs replies (intro MP3 plays for greeting only; Android TTS fallback active)."
                        state.workerTtsConfigured == true -> "Plays jarvis_voice.mp3 for the greeting and ElevenLabs voice for all chat replies via your Cloudflare Worker (Android TTS fallback on error)."
                        state.workerTtsConfigured == false -> "Plays jarvis_voice.mp3 for the greeting only. Configure ELEVENLABS_API_KEY and ELEVENLABS_VOICE_ID on your Cloudflare Worker for all chat replies (Android TTS fallback active)."
                        else -> "Plays jarvis_voice.mp3 for the greeting and calls dynamic ElevenLabs /tts on your Worker for chat replies (Android TTS fallback on error)."
                    }
                    ToggleRow(
                        title = "Use ElevenLabs Dynamic Voice",
                        subtitle = customVoiceSubtitle,
                        checked = settings.customVoiceEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(customVoiceEnabled = enabled) } }
                    )

                    val activeSourceText = when {
                        state.isSynthesizingVoice -> "Active Voice: Synthesizing ElevenLabs audio…"
                        state.isSpeaking && state.activeVoiceSource != com.jarvis.assistant.data.model.VoicePlaybackSource.NONE ->
                            "Active Voice: Playing ${state.activeVoiceSource.label}"
                        !settings.customVoiceEnabled -> "Active Voice: Android TTS (ElevenLabs disabled)"
                        state.workerTtsConfigured == true -> "Active Voice: Dynamic ElevenLabs TTS (greeting MP3 separate)"
                        else -> "Active Voice: Local Greeting MP3 + Android TTS Fallback"
                    }
                    Text(
                        text = activeSourceText,
                        style = MaterialTheme.typography.bodySmall,
                        color = hud.primary
                    )
                    state.ttsNote?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text("Language", style = MaterialTheme.typography.titleSmall)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        VoiceLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.voiceLanguage == lang,
                                onClick = { onUpdateSettings { it.copy(voiceLanguage = lang) } },
                                label = { Text(lang.shortLabel) }
                            )
                        }
                    }

                    Text(
                        "Speech Speed: ${String.format(Locale.US, "%.1fx", settings.speechSpeed)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.speechSpeed,
                        onValueChange = { speed -> onUpdateSettings { it.copy(speechSpeed = speed) } },
                        valueRange = 0.6f..1.6f
                    )

                    Text(
                        "Speech Pitch: ${String.format(Locale.US, "%.1fx", settings.speechPitch)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.speechPitch,
                        onValueChange = { pitch -> onUpdateSettings { it.copy(speechPitch = pitch) } },
                        valueRange = 0.7f..1.4f
                    )

                    Button(
                        onClick = onPlayCustomVoice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("play_custom_mp3_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Preview Greeting (jarvis_voice.mp3)")
                    }

                    OutlinedButton(
                        onClick = onTestVoice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_voice_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Dynamic Voice / TTS")
                    }

                    state.lastVoiceTestResult?.takeIf { it.isNotBlank() }?.let { resultText ->
                        val isFallback = resultText.startsWith("Android TTS", ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = (if (isFallback) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer).copy(alpha = 0.35f),
                            border = BorderStroke(
                                1.dp,
                                if (isFallback) MaterialTheme.colorScheme.error.copy(alpha = 0.6f) else hud.primary.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_test_result_banner")
                        ) {
                            Text(
                                text = "Last Voice Test: $resultText",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isFallback) MaterialTheme.colorScheme.error else hud.primary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    ToggleRow(
                        title = "Hands-Free Mode (\"Jarvis\" Wake Word)",
                        subtitle = "Listens on-device for \"Jarvis\" with a visible microphone notification. Audio is only sent to AI after wake activation.",
                        checked = state.continuousServiceRunning,
                        onCheckedChange = onToggleContinuousListening
                    )
                    ToggleRow(
                        title = "Wake Word Detection",
                        subtitle = "Enable or pause \"Jarvis\" detection while keeping Hands-Free service ready.",
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = onSetWakeWordEnabled
                    )
                    ToggleRow(
                        title = "Wake Confirmation Chime",
                        subtitle = "Play ONE short gentle chime only when \"Jarvis\" is heard.",
                        checked = settings.wakeSoundFeedbackEnabled,
                        onCheckedChange = onSetWakeSoundFeedbackEnabled
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, hud.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Listening Status: ${state.listeningState.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (state.continuousServiceRunning) hud.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("handsfree_listening_status")
                            )
                            Text(
                                text = "Engine: ${state.listeningEngineMode}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onRestartListeningService,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restart_listening_service_button")
                    ) {
                        Text("Restart Listening Service")
                    }

                    if (!state.batteryOptimizationIgnored) {
                        OutlinedButton(
                            onClick = onOpenBatteryOptimization,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("battery_optimization_button")
                        ) {
                            Text("Allow Unrestricted Battery for Hands-Free")
                        }
                    }
                }
            }

            // Notifications
            item {
                SettingsCard(title = "Notifications") {
                    ToggleRow(
                        title = "Reminder Notifications",
                        subtitle = "Allow scheduled reminders & alarms to alert you",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(notificationsEnabled = enabled) } }
                    )
                }
            }

            // Video 3 Security Center visual tied to real Android BiometricCapability & Keystore
            item {
                val bioReady = state.biometricCapability == BiometricCapability.READY
                SettingsCard(title = "Security Center") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SecurityFingerprintVisual(biometricReady = bioReady, size = 86.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HoloStatusBadge(
                                label = if (bioReady) "BIOMETRIC READY" else state.biometricCapability.name,
                                accentColor = if (bioReady) JarvisEmerald else JarvisAmber
                            )
                            Text(
                                text = if (state.isHardwareEncrypted) {
                                    "Android Keystore AES-256-GCM active for memory & chat history."
                                } else {
                                    "Private app sandbox storage active."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Connectivity & Real Hardware Diagnostics Gauges (Video 3)
            item {
                val hw = state.hardwareSnapshot
                SettingsCard(title = "Connectivity & AI Backend") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (state.backendReachable) Icons.Filled.CloudDone else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (state.backendReachable) JarvisEmerald else JarvisRose
                        )
                        Text(
                            when {
                                !state.backendReachable -> "Backend unreachable / offline"
                                state.workerIsLegacyHealth -> "Worker reachable (legacy script — /tts missing)"
                                state.workerTtsConfigured == true -> "Connected • ${state.workerLatencyMs}ms • ${state.workerProvider} • TTS: ON"
                                else -> "Connected • ${state.workerLatencyMs}ms • ${state.workerProvider} • TTS: OFF"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.backendReachable && !state.workerIsLegacyHealth) JarvisEmerald else JarvisRose
                        )
                    }

                    if (hw != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            HoloCircularRingGauge(
                                label = "RAM USED",
                                valueText = "${hw.ramUsedPercent}%",
                                progress = hw.ramUsedPercent / 100f,
                                accentColor = hud.primary,
                                secondaryColor = hud.goldAccent,
                                size = 76.dp
                            )
                            HoloCircularRingGauge(
                                label = "STORAGE",
                                valueText = "${hw.storageUsedPercent}%",
                                progress = hw.storageUsedPercent / 100f,
                                accentColor = JarvisEmerald,
                                secondaryColor = hud.primary,
                                size = 76.dp
                            )
                            HoloCircularRingGauge(
                                label = "BATTERY",
                                valueText = "${hw.batteryPercent}%",
                                progress = hw.batteryPercent / 100f,
                                accentColor = if (hw.batteryPercent > 20) hud.goldAccent else JarvisRose,
                                secondaryColor = hud.primary,
                                size = 76.dp
                            )
                        }
                        Text(
                            text = "Note: CPU clock frequency, IMEI & MAC addresses are restricted by Android SELinux on non-root devices.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("HTTPS Worker URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onUpdateWorkerUrl(urlDraft) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save URL")
                        }
                        OutlinedButton(
                            onClick = {
                                urlDraft = JarvisConfig.DEFAULT_WORKER_URL
                                onUpdateWorkerUrl(JarvisConfig.DEFAULT_WORKER_URL)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset")
                        }
                    }
                    OutlinedButton(
                        onClick = onCheckBackend,
                        enabled = !state.isTestingBackend,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_connection_button")
                    ) {
                        Text(if (state.isTestingBackend) "Testing Connection…" else "Test Connection")
                    }
                    state.backendTestMessage?.let { testMsg ->
                        Text(
                            text = testMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = when (state.backendTestSucceeded) {
                                true -> JarvisEmerald
                                false -> JarvisRose
                                null -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("test_connection_result")
                        )
                    }
                    Text(
                        "No API keys are stored inside the APK. Groq, Gemini, and ElevenLabs credentials stay protected inside the Cloudflare Worker.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Permissions Status
            item {
                SettingsCard(title = "Permissions Status") {
                    PermissionRow("Microphone (Voice Input)", hasMic)
                    PermissionRow("Notifications (Reminders & Service)", hasNotifications)
                    PermissionRow("Contacts (Call/SMS lookup)", hasContacts)
                    PermissionRow("Direct Phone Call (Confirmed)", hasCall)
                    PermissionRow("Modify System Settings (Brightness)", hasWriteSettings)
                    PermissionRow("Exact Alarms", hasExactAlarms)
                    PermissionRow("Install App Updates", hasInstallUnknownApps)
                    OutlinedButton(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Grant Runtime Permissions")
                    }
                    OutlinedButton(
                        onClick = onOpenAppSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_app_settings_button")
                    ) {
                        Text("Open Android App Settings")
                    }
                }
            }

            // Hands-free agent permission onboarding
            item {
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ).orEmpty()
                val accessibilityComponent = ComponentName(context, JarvisControlService::class.java).flattenToString()
                val hasAccessibility = enabledServices.split(':').any { it.equals(accessibilityComponent, ignoreCase = true) }
                val hasOverlay = Settings.canDrawOverlays(context)
                val hasNotificationAccess = JarvisNotificationListener.hasAccess(context)
                val powerManager = context.getSystemService(android.content.Context.POWER_SERVICE) as? PowerManager
                val batteryUnrestricted = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                    powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true

                SettingsCard(title = "Hands-Free Agent Setup") {
                    Text(
                        "Enable these Android access settings to let the voice agent work across apps. Android still protects secure screens and sensitive actions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PermissionRow("Accessibility control", hasAccessibility)
                    OutlinedButton(
                        onClick = { JarvisControlService.openSettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Enable Accessibility Service") }

                    PermissionRow("Floating voice orb (Overlay)", hasOverlay)
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Allow Display Over Other Apps") }

                    PermissionRow("Notification reading and replies", hasNotificationAccess)
                    OutlinedButton(
                        onClick = { JarvisNotificationListener.openAccessSettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Enable Notification Access") }

                    PermissionRow("Battery optimization exemption", batteryUnrestricted)
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Open Battery Optimization Settings") }
                }
            }

            // App Updates (GitHub Releases)
            item {
                AppUpdatesCard(
                    installedVersionName = state.installedVersionName,
                    installedVersionCode = state.installedVersionCode,
                    installedCertShort = state.installedCertSha256Short,
                    canInstallPackages = hasInstallUnknownApps,
                    updateState = state.appUpdateState,
                    onCheckForUpdates = onCheckForUpdates,
                    onDownloadUpdate = onDownloadUpdate,
                    onInstallUpdate = onInstallUpdate,
                    onGrantInstallPermission = onGrantInstallPermission,
                    onOpenReleasesPage = onOpenReleasesPage
                )
            }

            // YouTube Creator & Official vidIQ MCP Integration
            item {
                val vidIq = state.vidIqSession
                SettingsCard(title = "YouTube & vidIQ MCP Integration") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (vidIq.isConnected) Icons.Filled.CloudDone else Icons.Filled.Security,
                            contentDescription = null,
                            tint = if (vidIq.isConnected) JarvisEmerald else hud.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vidIq.connectionState.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (vidIq.isConnected) JarvisEmerald else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = buildString {
                                    append(vidIq.serverUrl)
                                    if (vidIq.discoveredTools.isNotEmpty()) {
                                        append(" • ${vidIq.discoveredTools.size} MCP tool(s)")
                                    }
                                    vidIq.creditBalanceText?.let { append(" • Credits: $it") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!vidIq.lastError.isNullOrBlank()) {
                        Text(
                            text = vidIq.lastError,
                            style = MaterialTheme.typography.bodySmall,
                            color = JarvisRose
                        )
                    }
                    Text(
                        text = "Uses official vidIQ OAuth 2.0 + PKCE in your browser (never asks for passwords).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (vidIq.isConnected) {
                        OutlinedButton(
                            onClick = onDisconnectVidIq,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_disconnect_vidiq_button")
                        ) {
                            Text("Disconnect vidIQ & Clear Tokens", color = JarvisRose)
                        }
                    } else {
                        Button(
                            onClick = onConnectVidIqOAuth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_connect_vidiq_button")
                        ) {
                            Text("CONNECT vidIQ (OAuth Browser)")
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenCreatorCenter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_open_creator_hub_button")
                    ) {
                        Text("Open YouTube Creator Command Center")
                    }
                }
            }

            // Privacy & Data Management
            item {
                SettingsCard(title = "Privacy & Memory Controls") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = JarvisEmerald, modifier = Modifier.size(18.dp))
                        Text(
                            if (state.isHardwareEncrypted) {
                                "Local memory & chat history use Android Keystore AES-256-GCM encryption."
                            } else {
                                "Local private app storage is active."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onClearHistory,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_clear_history")
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = JarvisRose)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Conversation History", color = JarvisRose)
                    }
                    Button(
                        onClick = onClearMemory,
                        colors = ButtonDefaults.buttonColors(containerColor = JarvisRose),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_clear_memory")
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear All Saved Memory")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    val hud = LocalJarvisHudStyle.current
    HoloCard(cornerLength = 12.dp, contentPadding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = title.uppercase(Locale.US),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = hud.primary
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = if (granted) JarvisEmerald else JarvisAmber,
                modifier = Modifier.size(16.dp)
            )
            Text(
                if (granted) "GRANTED" else "NOT GRANTED",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) JarvisEmerald else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
