package com.jarvis.assistant.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import android.app.Activity
import kotlinx.coroutines.delay
import com.jarvis.assistant.control.JarvisControlService
import com.jarvis.assistant.control.ShizukuBridge
import com.jarvis.assistant.voice.ContinuousListeningService
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.agent.MissionStepStatus
import com.jarvis.assistant.diagnostics.DiagnosticSeverity
import com.jarvis.assistant.security.BiometricCapability
import com.jarvis.assistant.security.SecurityRiskLevel
import com.jarvis.assistant.smarthome.SmartHomeDevice
import com.jarvis.assistant.ui.CommandCenterSection
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.voice.VoiceStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandCenterSheet(
    state: JarvisUiState,
    onDismiss: () -> Unit,
    onSelectSection: (CommandCenterSection) -> Unit,
    onFetchWeather: (String) -> Unit,
    onRunLiveSearch: (String) -> Unit,
    onRunDailyBriefing: () -> Unit,
    onCaptureCameraVision: (String) -> Unit,
    onCaptureScreenVision: (String) -> Unit,
    onSetVoiceStyle: (VoiceStyle, Boolean) -> Unit,
    onRunSecurityScan: () -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onUpdateBiometricGate: (Boolean) -> Unit,
    onTestBiometricPrompt: () -> Unit,
    onUpdateVoiceConsent: (Boolean) -> Unit,
    onEnrollPassphrase: (String) -> Unit,
    onVerifyPassphrase: (String) -> Boolean = { false },
    onClearPassphrase: () -> Unit = {},
    onAddTrustedContact: (String, String) -> Unit,
    onRemoveTrustedContact: (String) -> Unit,
    onPrepareSos: (String, Boolean) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onSaveSmartHome: (String, String) -> Unit,
    onClearSmartHome: () -> Unit,
    onRefreshSmartHome: () -> Unit,
    onToggleSmartHomeDevice: (SmartHomeDevice, Boolean) -> Unit,
    onOpenYouTubeStudio: () -> Unit,
    onRunDiagnostics: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "COMMAND CENTER HUD",
                        style = MaterialTheme.typography.titleMedium,
                        color = JarvisCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Missions • Vision • Security • Smart • Diagnostics",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("command_center_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close Command Center")
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(CommandCenterSection.entries) { section ->
                    val selected = state.commandCenterSection == section
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSection(section) },
                        label = { Text(section.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JarvisCyan.copy(alpha = 0.2f),
                            selectedLabelColor = JarvisCyan
                        ),
                        modifier = Modifier.testTag("cc_tab_${section.name.lowercase()}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                when (state.commandCenterSection) {
                    CommandCenterSection.MISSION -> item {
                        com.jarvis.assistant.ui.components.MissionHologram(
                            backendOnline = state.backendReachable,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        MissionAndIntelContent(
                            state = state,
                            onFetchWeather = onFetchWeather,
                            onRunLiveSearch = onRunLiveSearch,
                            onRunDailyBriefing = onRunDailyBriefing,
                            onRequestCalendarPermission = onRequestCalendarPermission,
                            onSetVoiceStyle = onSetVoiceStyle
                        )
                    }
                    CommandCenterSection.VISION -> item {
                        VisionContent(
                            state = state,
                            onCaptureCameraVision = onCaptureCameraVision,
                            onCaptureScreenVision = onCaptureScreenVision
                        )
                    }
                    CommandCenterSection.SECURITY -> item {
                        SecurityAndEmergencyContent(
                            state = state,
                            onRunSecurityScan = onRunSecurityScan,
                            onOpenAppInfo = onOpenAppInfo,
                            onUpdateBiometricGate = onUpdateBiometricGate,
                            onTestBiometricPrompt = onTestBiometricPrompt,
                            onUpdateVoiceConsent = onUpdateVoiceConsent,
                            onEnrollPassphrase = onEnrollPassphrase,
                            onVerifyPassphrase = onVerifyPassphrase,
                            onClearPassphrase = onClearPassphrase,
                            onAddTrustedContact = onAddTrustedContact,
                            onRemoveTrustedContact = onRemoveTrustedContact,
                            onPrepareSos = onPrepareSos,
                            onRequestLocationPermission = onRequestLocationPermission
                        )
                    }
                    CommandCenterSection.SMART -> item {
                        SmartHomeAndIntegrationsContent(
                            state = state,
                            onSaveSmartHome = onSaveSmartHome,
                            onClearSmartHome = onClearSmartHome,
                            onRefreshSmartHome = onRefreshSmartHome,
                            onToggleSmartHomeDevice = onToggleSmartHomeDevice,
                            onOpenYouTubeStudio = onOpenYouTubeStudio,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings
                        )
                    }
                    CommandCenterSection.DIAG -> item {
                        DiagnosticsContent(
                            state = state,
                            onRunDiagnostics = onRunDiagnostics
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MissionAndIntelContent(
    state: JarvisUiState,
    onFetchWeather: (String) -> Unit,
    onRunLiveSearch: (String) -> Unit,
    onRunDailyBriefing: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onSetVoiceStyle: (VoiceStyle, Boolean) -> Unit
) {
    val context = LocalContext.current
    var cityInput by remember(state.weatherCity) { mutableStateOf(state.weatherCity) }
    var searchInput by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Active Mission Card
        HudCard(title = "Autonomous Mission Control") {
            val active = state.activeMission
            if (active == null) {
                Text(
                    "Speak a multi-step command (e.g., \"Torch on karo, kal 7 baje alarm lagao, aur battery batao\") to track steps here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = active.rawCommand,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { active.progressFraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = JarvisCyan,
                    trackColor = JarvisSurfaceBorder
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "${active.completedCount}/${active.totalCount} done • ${active.failedCount} failed",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                active.steps.forEach { step ->
                    val color = when (step.status) {
                        MissionStepStatus.COMPLETED -> JarvisEmerald
                        MissionStepStatus.FAILED -> JarvisRose
                        MissionStepStatus.AWAITING_CONFIRMATION -> JarvisAmber
                        MissionStepStatus.RUNNING -> JarvisCyan
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${step.index + 1}. ${step.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = step.status.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Live Weather & Daily Intelligence Report
        HudCard(title = "Live Weather & Daily Briefing") {
            OutlinedTextField(
                value = cityInput,
                onValueChange = { cityInput = it },
                label = { Text("City for Open-Meteo Weather") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("intel_city_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onFetchWeather(cityInput) },
                    enabled = !state.isLoadingIntel,
                    modifier = Modifier.weight(1f).testTag("fetch_weather_button")
                ) {
                    Icon(Icons.Filled.WbSunny, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Weather")
                }
                OutlinedButton(
                    onClick = onRunDailyBriefing,
                    enabled = !state.isLoadingIntel,
                    modifier = Modifier.weight(1f).testTag("daily_briefing_button")
                ) {
                    Text("Briefing")
                }
            }
            TextButton(
                onClick = onRequestCalendarPermission,
                modifier = Modifier.testTag("grant_calendar_button")
            ) {
                Text("Allow Optional Calendar Events")
            }
            state.lastWeather?.let { w ->
                Text(
                    text = "${w.locationLabel}: ${w.temperatureC}°C • ${w.condition} • Wind ${w.windKph} km/h • Humidity ${w.humidityPercent}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisCyan
                )
            }
        }

        // Live Grounded Internet Search
        HudCard(title = "Live Internet Intelligence") {
            OutlinedTextField(
                value = searchInput,
                onValueChange = { searchInput = it },
                label = { Text("Ask live web question (Gemini Grounded)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("intel_search_input")
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (searchInput.isNotBlank()) onRunLiveSearch(searchInput)
                },
                enabled = !state.isLoadingIntel && searchInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("intel_search_button")
            ) {
                if (state.isLoadingIntel) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Search Live Web")
                }
            }
            if (state.lastIntelSources.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Sources", style = MaterialTheme.typography.labelSmall, color = JarvisCyan)
                state.lastIntelSources.take(4).forEach { src ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(src.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open source link", tint = JarvisCyan, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = src.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            src.publishedAt?.takeIf { it.isNotBlank() }?.let { pubDate ->
                                Text(
                                    text = pubDate,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Conversational Voice Style
        HudCard(title = "Voice Speaking Style") {
            Text(
                "Modulates speaking pace & tone (TTS rate/pitch + Worker voiceStyle). Does not claim to read real emotions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VoiceStyle.entries) { style ->
                    FilterChip(
                        selected = state.activeVoiceStyle == style,
                        onClick = { onSetVoiceStyle(style, state.autoToneEnabled) },
                        label = { Text(style.label) },
                        modifier = Modifier.testTag("voice_style_${style.apiValue}")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto-adapt style from reply text", style = MaterialTheme.typography.bodySmall)
                Switch(
                    checked = state.autoToneEnabled,
                    onCheckedChange = { onSetVoiceStyle(state.activeVoiceStyle, it) }
                )
            }
        }
    }
}

@Composable
private fun VisionContent(
    state: JarvisUiState,
    onCaptureCameraVision: (String) -> Unit,
    onCaptureScreenVision: (String) -> Unit
) {
    var visionPrompt by remember { mutableStateOf("") }
    var screenConsentAccepted by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HudCard(title = "Camera & Screen Vision (Gemini Multimodal)") {
            Text(
                "Single-frame only. Frames are compressed in memory and never saved to disk. Requires deployed Worker /vision endpoint.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = visionPrompt,
                onValueChange = { visionPrompt = it },
                label = { Text("What should JARVIS look for? (Optional)") },
                modifier = Modifier.fillMaxWidth().testTag("vision_prompt_input")
            )
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val quickPrompts = listOf(
                    "Summarize" to "Summarize what is on this screen clearly and list key actions.",
                    "Read Text" to "Extract and transcribe all readable text clearly.",
                    "Explain Error" to "Explain any error or warning shown and suggest how to fix it."
                )
                items(quickPrompts) { (label, promptText) ->
                    FilterChip(
                        selected = visionPrompt == promptText,
                        onClick = { visionPrompt = promptText },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { onCaptureCameraVision(visionPrompt) },
                enabled = !state.isAnalyzingVision,
                modifier = Modifier.fillMaxWidth().testTag("camera_vision_button")
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (state.isAnalyzingVision) "Analyzing…" else "Snap & Analyze with Camera")
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = JarvisAmber.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, JarvisAmber.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Allow single-frame screen inspection (Android MediaProjection prompt will appear).",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = screenConsentAccepted,
                            onCheckedChange = { screenConsentAccepted = it },
                            modifier = Modifier.testTag("screen_consent_switch")
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { onCaptureScreenVision(visionPrompt) },
                        enabled = screenConsentAccepted && !state.isAnalyzingVision,
                        modifier = Modifier.fillMaxWidth().testTag("screen_vision_button")
                    ) {
                        Icon(Icons.Filled.Screenshot, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Inspect Current Screen (1 Frame)")
                    }
                }
            }
            state.lastVisionSummary?.let { summary ->
                Spacer(Modifier.height(10.dp))
                Text(summary, style = MaterialTheme.typography.bodySmall, color = JarvisCyan)
            }
        }
    }
}

@Composable
private fun SecurityAndEmergencyContent(
    state: JarvisUiState,
    onRunSecurityScan: () -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onUpdateBiometricGate: (Boolean) -> Unit,
    onTestBiometricPrompt: () -> Unit,
    onUpdateVoiceConsent: (Boolean) -> Unit,
    onEnrollPassphrase: (String) -> Unit,
    onVerifyPassphrase: (String) -> Boolean,
    onClearPassphrase: () -> Unit,
    onAddTrustedContact: (String, String) -> Unit,
    onRemoveTrustedContact: (String) -> Unit,
    onPrepareSos: (String, Boolean) -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    var passInput by remember { mutableStateOf("") }
    var passVerifyResult by remember { mutableStateOf<String?>(null) }
    var contactName by remember { mutableStateOf("") }
    var contactPhone by remember { mutableStateOf("") }
    var sosNote by remember { mutableStateOf("") }
    var includeLoc by remember { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Owner Security (Face/Biometric & Voice Consent)
        HudCard(title = "Owner Identity & Authentication") {
            val bioText = when (state.biometricCapability) {
                BiometricCapability.READY -> "Hardware Biometric / Face / Device Credential READY"
                BiometricCapability.NOT_ENROLLED -> "No biometric or screen lock enrolled yet"
                BiometricCapability.UNAVAILABLE -> "Biometric authentication unavailable on this device"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = JarvisCyan)
                Text(bioText, style = MaterialTheme.typography.bodySmall)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Enable owner biometric gate", style = MaterialTheme.typography.bodySmall)
                Switch(
                    checked = state.ownerSecurityConfig.biometricGateEnabled,
                    onCheckedChange = onUpdateBiometricGate,
                    enabled = state.biometricCapability == BiometricCapability.READY
                )
            }
            OutlinedButton(
                onClick = onTestBiometricPrompt,
                enabled = state.biometricCapability == BiometricCapability.READY,
                modifier = Modifier.fillMaxWidth().testTag("test_biometric_button")
            ) {
                Text("Verify Owner Now (BiometricPrompt)")
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Voice Identity Note: No ML speaker-embedding voiceprint model is bundled. Use explicit consent + salted SHA-256 fallback passphrase below.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Voice identity consent enrolled", style = MaterialTheme.typography.bodySmall)
                Switch(
                    checked = state.ownerSecurityConfig.voiceConsentEnrolled,
                    onCheckedChange = onUpdateVoiceConsent
                )
            }
            OutlinedTextField(
                value = passInput,
                onValueChange = { passInput = it },
                label = { Text(if (state.ownerSecurityConfig.hasPassphraseFallback) "Update fallback passphrase" else "Set fallback passphrase (min 4 chars)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onEnrollPassphrase(passInput)
                        passInput = ""
                        passVerifyResult = null
                    },
                    enabled = passInput.length >= 4,
                    modifier = Modifier.weight(1f).testTag("save_passphrase_button")
                ) {
                    Text("Save Passphrase")
                }
                if (state.ownerSecurityConfig.hasPassphraseFallback) {
                    OutlinedButton(
                        onClick = {
                            val ok = onVerifyPassphrase(passInput)
                            passVerifyResult = if (ok) "Passphrase verified." else "Passphrase did not match."
                            passInput = ""
                        },
                        enabled = passInput.isNotEmpty(),
                        modifier = Modifier.weight(1f).testTag("verify_passphrase_button")
                    ) {
                        Text("Verify")
                    }
                }
            }
            if (state.ownerSecurityConfig.hasPassphraseFallback) {
                TextButton(
                    onClick = {
                        onClearPassphrase()
                        passVerifyResult = null
                    },
                    modifier = Modifier.testTag("clear_passphrase_button")
                ) {
                    Text("Clear Saved Passphrase", color = JarvisRose)
                }
            }
            passVerifyResult?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (msg.contains("verified", ignoreCase = true)) JarvisEmerald else JarvisRose
                )
            }
        }

        // On-device Security Scanner
        HudCard(title = "Smart Security Audit (Local Only)") {
            Button(
                onClick = onRunSecurityScan,
                enabled = !state.isScanningSecurity,
                modifier = Modifier.fillMaxWidth().testTag("run_security_scan_button")
            ) {
                Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (state.isScanningSecurity) "Scanning…" else "Scan Installed App Permissions")
            }
            state.securityReport?.let { report ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "Scanned ${report.scannedAppCount} user apps • ${report.highRiskCount} high • ${report.mediumRiskCount} medium • ${report.permissionChangesDetected} newly granted",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (report.highRiskCount > 0) JarvisRose else JarvisEmerald
                )
                report.findings.take(6).forEach { finding ->
                    val badgeColor = when (finding.level) {
                        SecurityRiskLevel.HIGH -> JarvisRose
                        SecurityRiskLevel.MEDIUM -> JarvisAmber
                        SecurityRiskLevel.LOW -> JarvisCyan
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(finding.title, style = MaterialTheme.typography.bodySmall, color = badgeColor, fontWeight = FontWeight.SemiBold)
                            Text(finding.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (finding.packageName != null) {
                            TextButton(onClick = { onOpenAppInfo(finding.packageName) }) {
                                Text("Info")
                            }
                        }
                    }
                }
            }
        }

        // Emergency SOS Assistant
        HudCard(title = "Emergency Assistant (Explicit Consent)") {
            Text(
                "JARVIS never sends silent SMS or background location. SOS opens a confirmation dialog and then drafts SMS / dials your primary contact.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            state.trustedContacts.forEach { c ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${c.name} • ${c.phoneNumber}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onRemoveTrustedContact(c.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove trusted contact ${c.name}", tint = JarvisRose)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = contactName,
                    onValueChange = { contactName = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = contactPhone,
                    onValueChange = { contactPhone = it },
                    label = { Text("Phone") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    onAddTrustedContact(contactName, contactPhone)
                    contactName = ""
                    contactPhone = ""
                },
                enabled = contactName.isNotBlank() && contactPhone.length >= 3,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add Trusted Contact")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = sosNote,
                onValueChange = { sosNote = it },
                label = { Text("Optional SOS message note") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Include last-known GPS link", style = MaterialTheme.typography.bodySmall)
                Switch(checked = includeLoc, onCheckedChange = { includeLoc = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRequestLocationPermission, modifier = Modifier.weight(1f)) {
                    Text("Allow Location")
                }
                Button(
                    onClick = { onPrepareSos(sosNote, includeLoc) },
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisRose),
                    modifier = Modifier.weight(1f).testTag("trigger_sos_button")
                ) {
                    Text("Prepare SOS")
                }
            }
        }
    }
}

@Composable
private fun SmartHomeAndIntegrationsContent(
    state: JarvisUiState,
    onSaveSmartHome: (String, String) -> Unit,
    onClearSmartHome: () -> Unit,
    onRefreshSmartHome: () -> Unit,
    onToggleSmartHomeDevice: (SmartHomeDevice, Boolean) -> Unit,
    onOpenYouTubeStudio: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    var haUrl by remember(state.smartHomeConfig.serverUrl) { mutableStateOf(state.smartHomeConfig.serverUrl) }
    var haToken by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HudCard(title = "Smart Home (Home Assistant HTTPS API)") {
            Text(
                "Token is encrypted via Android Keystore. Sensitive devices (locks/covers) require explicit action.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = haUrl,
                onValueChange = { haUrl = it },
                label = { Text("https://your-home.example.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("smarthome_url_input")
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = haToken,
                onValueChange = { haToken = it },
                label = { Text(if (state.smartHomeConfig.hasToken) "Token saved (leave blank to keep)" else "Long-Lived Access Token") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("smarthome_token_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onSaveSmartHome(haUrl, haToken)
                        haToken = ""
                    },
                    modifier = Modifier.weight(1f).testTag("smarthome_save_button")
                ) {
                    Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Connect")
                }
                OutlinedButton(
                    onClick = onRefreshSmartHome,
                    enabled = state.smartHomeConfig.isConfigured && !state.isLoadingSmartHome,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Refresh")
                }
            }
            if (state.smartHomeConfig.isConfigured) {
                TextButton(onClick = onClearSmartHome) { Text("Clear Credentials", color = JarvisRose) }
            }
            state.smartHomeError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = JarvisRose)
            }
            if (state.isLoadingSmartHome) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp).padding(top = 6.dp))
            }
            state.smartHomeDevices.forEach { device ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(device.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text(
                            "${device.domain} • ${device.state}${if (device.requiresConfirmation) " (sensitive)" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = device.isOn,
                        onCheckedChange = { onToggleSmartHomeDevice(device, it) }
                    )
                }
            }
        }

        HudCard(title = "YouTube Channel Manager") {
            Text(
                state.youTubeBridgeStatus?.summary
                    ?: "Opens YouTube Studio app or web. Direct YouTube Data API uploads, editing, deletion, and analytics require an external Google Cloud OAuth 2.0 Client ID setup.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onOpenYouTubeStudio,
                modifier = Modifier.fillMaxWidth().testTag("open_youtube_studio_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open YouTube Studio")
            }
        }

        HudCard(title = "JARVIS Setup") {
            val context = LocalContext.current
            val shizukuStatus by ShizukuBridge.status.collectAsState()
            val handsFreeRunning by ContinuousListeningService.isRunning.collectAsState()
            var accessibilityOn by remember { mutableStateOf(JarvisControlService.isEnabled) }
            LaunchedEffect(Unit) {
                while (true) {
                    accessibilityOn = JarvisControlService.isEnabled
                    delay(1500)
                }
            }
            val providerOn = remember(shizukuStatus) { ShizukuBridge.providerEnabled(context) }
            val shizukuOk = shizukuStatus == ShizukuBridge.Status.CONNECTED_ADB ||
                shizukuStatus == ShizukuBridge.Status.CONNECTED_ROOT

            Text(
                "Complete these three steps so JARVIS can act across apps. Safe actions run directly; destructive ones still ask first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            SetupStepRow(label = "1. Accessibility Service", ok = accessibilityOn, okText = "ON", badText = "OFF")
            SetupStepRow(
                label = "2. Shizuku / Root",
                ok = shizukuOk,
                okText = if (shizukuStatus == ShizukuBridge.Status.CONNECTED_ROOT) "Connected (Root)" else "Connected (ADB)",
                badText = when (shizukuStatus) {
                    ShizukuBridge.Status.PERMISSION_REQUIRED -> "Permission required"
                    ShizukuBridge.Status.NOT_RUNNING ->
                        if (providerOn) "Stop & Start Shizuku once, then Refresh" else "Not running"
                    ShizukuBridge.Status.UNAVAILABLE -> "Not checked: tap Refresh"
                    else -> "Unavailable"
                }
            )
            SetupStepRow(label = "3. Hands-Free", ok = handsFreeRunning, okText = "ON", badText = "OFF")

            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenAccessibilitySettings,
                modifier = Modifier.fillMaxWidth().testTag("open_accessibility_button")
            ) {
                Icon(Icons.Filled.AccessibilityNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Enable Accessibility")
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    // Lazy: Shizuku is only activated by this user tap, never at app start.
                    ShizukuBridge.activateOnDemand(context)
                    (context as? Activity)?.let { ShizukuBridge.requestPermission(it) }
                },
                modifier = Modifier.fillMaxWidth().testTag("setup_shizuku_permission_button")
            ) {
                Text("Request Shizuku Permission")
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { ShizukuBridge.openShizukuApp(context) },
                    modifier = Modifier.weight(1f).testTag("open_shizuku_button")
                ) {
                    Text("Open Shizuku")
                }
                OutlinedButton(
                    onClick = { ShizukuBridge.activateOnDemand(context) },
                    modifier = Modifier.weight(1f).testTag("refresh_shizuku_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh")
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(label: String, ok: Boolean, okText: String, badText: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        Text(
            if (ok) okText else badText,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) JarvisEmerald else JarvisRose
        )
    }
}

@Composable
private fun DiagnosticsContent(
    state: JarvisUiState,
    onRunDiagnostics: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HudCard(title = "Self-Diagnostics & System Health") {
            Button(
                onClick = onRunDiagnostics,
                enabled = !state.isRunningDiagnostics,
                modifier = Modifier.fillMaxWidth().testTag("run_diagnostics_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (state.isRunningDiagnostics) "Running Checks…" else "Run Full Diagnostics")
            }
            val report = state.diagnosticReport
            if (report != null) {
                Spacer(Modifier.height(10.dp))
                val scoreColor = when {
                    report.overallHealthScore >= 85 -> JarvisEmerald
                    report.overallHealthScore >= 60 -> JarvisAmber
                    else -> JarvisRose
                }
                Text(
                    "Overall Health Score: ${report.overallHealthScore}/100",
                    style = MaterialTheme.typography.titleSmall,
                    color = scoreColor,
                    fontWeight = FontWeight.Bold
                )
                LinearProgressIndicator(
                    progress = { report.overallHealthScore / 100f },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = scoreColor,
                    trackColor = JarvisSurfaceBorder
                )
                report.checks.forEach { check ->
                    val (icon, tint) = when (check.severity) {
                        DiagnosticSeverity.OK -> Icons.Filled.CheckCircle to JarvisEmerald
                        DiagnosticSeverity.WARNING -> Icons.Filled.Warning to JarvisAmber
                        DiagnosticSeverity.ERROR -> Icons.Filled.Error to JarvisRose
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${check.title}: ${check.status}", style = MaterialTheme.typography.bodySmall, color = tint, fontWeight = FontWeight.SemiBold)
                            Text(check.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            check.repairHint?.let { hint ->
                                Text("Fix: $hint", style = MaterialTheme.typography.labelSmall, color = JarvisCyan)
                            }
                        }
                    }
                }
                if (report.recentErrors.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Recent Runtime Log", style = MaterialTheme.typography.labelSmall, color = JarvisRose)
                    report.recentErrors.take(8).forEach { entry ->
                        Text(entry, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun HudCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, JarvisSurfaceBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(JarvisCyan)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = JarvisCyan,
                    fontWeight = FontWeight.SemiBold
                )
            }
            content()
        }
    }
}

@Composable
fun EmergencyConfirmDialog(
    messageBody: String,
    contactNames: String,
    onConfirmSms: () -> Unit,
    onConfirmCall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm Emergency SOS", color = JarvisRose) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recipients: $contactNames", style = MaterialTheme.typography.bodySmall)
                Text(messageBody, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "SMS will open pre-filled in your messaging app so you remain in full control.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmSms,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisRose),
                modifier = Modifier.testTag("sos_confirm_sms_button")
            ) {
                Text("Draft SOS SMS")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onConfirmCall) { Text("Call First") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
