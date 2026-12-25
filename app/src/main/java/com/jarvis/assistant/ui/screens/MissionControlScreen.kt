package com.jarvis.assistant.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeviceHub
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.model.AssistantStatus
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.VoiceWaveformVisualizer
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissionControlScreen(
    state: JarvisUiState,
    onClose: () -> Unit,
    onRefreshTelemetry: () -> Unit = {},
    onOpenCyberOps: () -> Unit = {},
    onOpenCreatorCenter: () -> Unit = {},
    onOpenFuturisticSuite: () -> Unit = {},
    onOpenV3Studio: () -> Unit = {},
    onRunDiagnostics: () -> Unit = {},
    onToggleHandsFree: (Boolean) -> Unit = {},
    onTestTacticalAlert: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val info = state.deviceInfo
    val batteryPct = info?.batteryPercent ?: 0
    val isCharging = info?.isCharging ?: false
    val statusColor = when (state.status) {
        AssistantStatus.ONLINE, AssistantStatus.STANDBY -> JarvisEmerald
        AssistantStatus.LISTENING -> JarvisCyan
        AssistantStatus.PROCESSING -> JarvisAmber
        AssistantStatus.SPEAKING -> JarvisCyan
        AssistantStatus.OFFLINE, AssistantStatus.ERROR -> JarvisRose
    }

    Scaffold(
        modifier = modifier.fillMaxSize().testTag("mission_control_screen"),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "MISSION CONTROL",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = JarvisCyan,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.2.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                        }
                        Text(
                            text = "Tactical Telemetry & Cyber Defense Hub",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("mission_control_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Close Mission Control",
                            tint = JarvisCyan
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshTelemetry,
                        modifier = Modifier.testTag("mission_control_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh Telemetry",
                            tint = JarvisCyan
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF040B16),
                    titleContentColor = JarvisCyan
                )
            )
        },
        containerColor = Color(0xFF030712)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF040B16),
                            Color(0xFF02040A),
                            Color(0xFF040E1E)
                        )
                    )
                ),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 1: Reactive Voice & Audio Visualizer Strip
            item(key = "audio_hud_strip") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF081528).copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "CORE FREQUENCY VISUALIZER",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = JarvisCyan,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = state.status.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        VoiceWaveformVisualizer(
                            isSpeaking = state.isSpeaking,
                            isListening = state.isListening,
                            isThinking = state.isProcessing,
                            audioLevel = state.audioLevel,
                            height = 40.dp
                        )
                    }
                }
            }

            // Section 2: Device Telemetry HUD Matrix
            item(key = "telemetry_hud_grid") {
                Text(
                    text = "SYSTEM TELEMETRY",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = JarvisCyan,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryCard(
                        title = "POWER MATRIX",
                        value = "$batteryPct%",
                        subtitle = if (isCharging) "Charging (${info?.chargingSource ?: "AC"})" else "Discharging",
                        icon = if (isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.Bolt,
                        tint = if (batteryPct > 20) JarvisEmerald else JarvisRose,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryCard(
                        title = "NETWORK LINK",
                        value = if (info?.isOnline == true) "ONLINE" else "OFFLINE",
                        subtitle = info?.networkStatus ?: "Unknown Link",
                        icon = Icons.Filled.Wifi,
                        tint = if (info?.isOnline == true) JarvisCyan else JarvisAmber,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val freeGb = info?.freeStorageGb ?: 0.0
                    val totalGb = info?.totalStorageGb ?: 0.0
                    TelemetryCard(
                        title = "STORAGE ARRAY",
                        value = "${String.format("%.1f", freeGb)} GB FREE",
                        subtitle = "Total: ${String.format("%.1f", totalGb)} GB",
                        icon = Icons.Filled.Memory,
                        tint = JarvisCyan,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryCard(
                        title = "CORE HARDWARE",
                        value = info?.model?.take(14) ?: "Android Device",
                        subtitle = "Android ${info?.androidVersion ?: "15"} (API ${info?.sdkInt ?: 35})",
                        icon = Icons.Filled.Speed,
                        tint = JarvisEmerald,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Section 3: AI Engine & Hands-free Mode
            item(key = "ai_engine_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF081528).copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, JarvisSurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "HANDS-FREE LISTENING",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = if (state.continuousServiceRunning) "Continuous wake-word engine active" else "Push-to-talk mode",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { onToggleHandsFree(!state.continuousServiceRunning) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (state.continuousServiceRunning) JarvisEmerald else JarvisCyan.copy(alpha = 0.2f),
                                    contentColor = if (state.continuousServiceRunning) Color.Black else JarvisCyan
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("toggle_continuous_listening_btn")
                            ) {
                                Text(
                                    text = if (state.continuousServiceRunning) "ENABLED" else "ENABLE",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }

            // Section 4: Mission Control Launchers (Cyber Ops, Creator Hub, Futuristic Suite)
            item(key = "shortcuts_section") {
                Text(
                    text = "COMMAND SHORTCUTS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = JarvisCyan,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CommandLauncherRow(
                        title = "Mobile Cyber Operations Center",
                        subtitle = "Device Security Scanner, Port Scanner, APK Analyzer, CTF Lab",
                        icon = Icons.Filled.Security,
                        tint = JarvisCyan,
                        onClick = onOpenCyberOps,
                        testTag = "launch_cyber_ops_btn"
                    )
                    CommandLauncherRow(
                        title = "YouTube Creator Dashboard",
                        subtitle = "Channel analytics, AI title/script generators, FLUX thumbnails",
                        icon = Icons.Filled.VideoLibrary,
                        tint = JarvisRose,
                        onClick = onOpenCreatorCenter,
                        testTag = "launch_creator_hub_btn"
                    )
                    CommandLauncherRow(
                        title = "Iron Man Futuristic Suite",
                        subtitle = "Hologram HUD, Global Radar, 3D Scanner, Tactical Alert Center",
                        icon = Icons.Filled.DeviceHub,
                        tint = JarvisAmber,
                        onClick = onOpenFuturisticSuite,
                        testTag = "launch_futuristic_suite_btn"
                    )
                    CommandLauncherRow(
                        title = "V3 Creative Studio",
                        subtitle = "FLUX Schnell Image Studio, Veo 3.1 Fast Video, Website Studio",
                        icon = Icons.Filled.Language,
                        tint = JarvisEmerald,
                        onClick = onOpenV3Studio,
                        testTag = "launch_v3_studio_btn"
                    )
                }
            }

            // Section 5: Diagnostics & Tactical Alert Test
            item(key = "diagnostics_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRunDiagnostics,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF132845)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("run_diagnostics_btn")
                    ) {
                        Icon(Icons.Filled.BugReport, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("DIAGNOSTICS", color = JarvisCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                    }
                    Button(
                        onClick = onTestTacticalAlert,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF351220)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("test_alert_btn")
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = JarvisRose, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("TEST ALERT", color = JarvisRose, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF09172B).copy(alpha = 0.9f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CommandLauncherRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF071424),
        border = BorderStroke(1.dp, JarvisSurfaceBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = tint.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
