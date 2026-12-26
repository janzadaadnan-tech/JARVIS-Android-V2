package com.jarvis.assistant.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.platform.LocalContext
import com.jarvis.assistant.ui.components.HudSounds
import com.jarvis.assistant.voice.VoicePreferences
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.reminder.ReminderScheduler
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.AppUpdatesCard
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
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
    onClearHistory: () -> Unit,
    onClearMemory: () -> Unit,
    modifier: Modifier = Modifier
) {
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

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineSmall, color = JarvisCyan)
            Text(
                "Voice, backend, privacy & permissions",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            SettingsCard(title = "Interface Sounds") {
                val context = androidx.compose.ui.platform.LocalContext.current
                var keepTalking by remember { mutableStateOf(VoicePreferences.continuousConversation(context)) }
                ToggleRow(
                    title = "Continuous Conversation",
                    subtitle = "Keep listening after each spoken answer",
                    checked = keepTalking,
                    onCheckedChange = {
                        keepTalking = it
                        VoicePreferences.setContinuousConversation(context, it)
                    }
                )
                var soundsOn by remember { mutableStateOf(HudSounds.isEnabled(context)) }
                var soundLevel by remember { mutableStateOf(HudSounds.volume(context)) }
                ToggleRow(
                    title = "HUD Sound Effects",
                    subtitle = "Start-up, button and microphone tones",
                    checked = soundsOn,
                    onCheckedChange = {
                        soundsOn = it
                        HudSounds.save(context, it, soundLevel)
                    }
                )
                Slider(
                    value = soundLevel,
                    enabled = soundsOn,
                    onValueChange = { soundLevel = it },
                    onValueChangeFinished = {
                        HudSounds.save(context, soundsOn, soundLevel)
                        HudSounds.play(context, HudSounds.Cue.ACTIVATE)
                    }
                )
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
                    color = JarvisCyan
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
                    subtitle = "Play ONE short gentle chime only when \"Jarvis\" is heard (system beeps are muted during idle standby).",
                    checked = settings.wakeSoundFeedbackEnabled,
                    onCheckedChange = onSetWakeSoundFeedbackEnabled
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, JarvisSurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Listening Status: ${state.listeningState.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.continuousServiceRunning) JarvisCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("handsfree_listening_status")
                        )
                        Text(
                            text = "Engine: ${state.listeningEngineMode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Android 14+ shows an ongoing microphone notification while active. Repeated system start/stop beeps are suppressed automatically during quiet standby.",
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
                    Text(
                        "Android may pause background wake-word listening unless battery optimization is set to Unrestricted for JARVIS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Interface & Notifications
        item {
            SettingsCard(title = "Interface & Notifications") {
                ToggleRow(
                    title = "Pure OLED Black Mode",
                    subtitle = "Switch deep navy surface to ultra-dark black",
                    checked = settings.oledBlackTheme,
                    onCheckedChange = { oled -> onUpdateSettings { it.copy(oledBlackTheme = oled) } }
                )
                ToggleRow(
                    title = "Reminder Notifications",
                    subtitle = "Allow scheduled reminders & alarms to alert you",
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(notificationsEnabled = enabled) } }
                )
            }
        }

        // Backend Configuration
        item {
            SettingsCard(title = "AI Backend (Cloudflare Worker)") {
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
                            state.workerTtsConfigured == true -> "Worker ready • provider: ${state.workerProvider} • TTS: ON"
                            else -> "Worker ready • provider: ${state.workerProvider} • TTS: OFF"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.backendReachable && !state.workerIsLegacyHealth) JarvisEmerald else JarvisRose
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
                        tint = if (vidIq.isConnected) JarvisEmerald else JarvisCyan,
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
                    text = "Uses official vidIQ OAuth 2.0 + PKCE in your browser (never asks for passwords). Read-only API key mode is available inside Creator Hub.",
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

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, JarvisSurfaceBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = JarvisCyan)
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
                tint = if (granted) JarvisEmerald else com.jarvis.assistant.ui.theme.JarvisAmber,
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
