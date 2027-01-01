package com.jarvis.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import android.app.Activity
import com.jarvis.assistant.control.ShizukuBridge
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.components.HoloBackdrop
import com.jarvis.assistant.ui.components.HoloCard
import com.jarvis.assistant.ui.components.HoloCircularRingGauge
import com.jarvis.assistant.ui.components.HoloHeader
import com.jarvis.assistant.ui.components.HoloStatusBadge
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import java.util.Locale

@Composable
fun ControlsScreen(
    state: JarvisUiState,
    onToggleFlashlight: (Boolean, Int?) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onOpenSetting: (SystemSettingType) -> Unit,
    onOpenCamera: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenDialer: () -> Unit,
    onOpenContacts: () -> Unit,
    onMediaAction: (MediaAction) -> Unit,
    onShareText: (String) -> Unit,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    onRefreshDevice: () -> Unit,
    onOpenFuturisticSuite: () -> Unit = {},
    onOpenV3Studio: () -> Unit = {},
    onOpenCreatorCenter: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    val context = LocalContext.current
    val shizukuStatus by ShizukuBridge.status.collectAsState()
    var torchBrightness by remember { mutableFloatStateOf(70f) }
    var screenBrightness by remember { mutableFloatStateOf(65f) }
    var volumeDraft by remember(state.mediaVolumePercent) { mutableFloatStateOf(state.mediaVolumePercent.toFloat()) }
    var appSearch by remember { mutableStateOf("") }

    val filteredApps = remember(state.installedApps, appSearch) {
        val q = appSearch.trim().lowercase()
        if (q.isEmpty()) state.installedApps.take(24)
        else state.installedApps.filter { it.label.lowercase().contains(q) }.take(30)
    }

    HoloBackdrop(modifier = modifier) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                HoloHeader(
                    title = "Phone Control Center",
                    subtitle = "Direct Android system actions",
                    trailing = {
                        IconButton(onClick = onRefreshDevice, modifier = Modifier.testTag("refresh_device_button")) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh device info", tint = hud.primary)
                        }
                    }
                )
            }

            item {
                HoloCard(accentColor = hud.primary, cornerLength = 16.dp, contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("SHIZUKU ENGINE", style = MaterialTheme.typography.titleSmall, color = hud.primary)
                                Text(
                                    when (shizukuStatus) {
                                        ShizukuBridge.Status.CONNECTED_ADB -> "Connected (ADB)"
                                        ShizukuBridge.Status.CONNECTED_ROOT -> "Connected (Root)"
                                        ShizukuBridge.Status.PERMISSION_REQUIRED -> "Permission Required"
                                        ShizukuBridge.Status.NOT_RUNNING -> "Shizuku Not Running"
                                        ShizukuBridge.Status.UNAVAILABLE -> "Unavailable"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (shizukuStatus == ShizukuBridge.Status.CONNECTED_ADB || shizukuStatus == ShizukuBridge.Status.CONNECTED_ROOT) JarvisEmerald else JarvisRose
                                )
                            }
                            Icon(Icons.Filled.Settings, contentDescription = "Shizuku status", tint = hud.primary)
                        }
                        Text(
                            "Start Shizuku with Wireless Debugging or USB debugging, then grant JARVIS permission.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    (context as? Activity)?.let { ShizukuBridge.requestPermission(it) }
                                    ShizukuBridge.refreshStatus()
                                },
                                modifier = Modifier.weight(1f).testTag("shizuku_request_permission")
                            ) { Text("Request Permission") }
                            androidx.compose.material3.OutlinedButton(
                                onClick = { ShizukuBridge.openShizukuApp(context) },
                                modifier = Modifier.weight(1f).testTag("shizuku_open_app")
                            ) { Text("Open Shizuku") }
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = ShizukuBridge::refreshStatus,
                            modifier = Modifier.fillMaxWidth().testTag("shizuku_refresh_status")
                        ) { Text("Refresh Status") }
                    }
                }
            }

            // Video 3 inspired circular telemetry ring deck with 100% REAL hardware values
            item {
                val info = state.deviceInfo
                val hw = state.hardwareSnapshot
                val batteryPct = (hw?.batteryPercent ?: info?.batteryPercent ?: 0).coerceIn(0, 100)
                val freeGb = hw?.storageFreeGb ?: info?.freeStorageGb ?: 0.0
                val totalGb = hw?.storageTotalGb ?: info?.totalStorageGb ?: 0.0
                val storageFreeRatio = if (totalGb > 0.0) (freeGb / totalGb).toFloat().coerceIn(0f, 1f) else 0f
                val ramUsedPct = hw?.ramUsedPercent ?: 0
                val isOnline = hw?.isOnline ?: info?.isOnline ?: false

                HoloCard(accentColor = hud.goldAccent, cornerLength = 16.dp, contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (info?.isCharging == true || hw?.isCharging == true) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                                    contentDescription = "Battery",
                                    tint = if (batteryPct > 20) JarvisEmerald else JarvisRose
                                )
                                Text(
                                    text = if (info != null) {
                                        "${info.manufacturer} ${info.model} • Android ${info.androidVersion}"
                                    } else "Reading device status…",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            HoloStatusBadge(
                                label = if (isOnline) "ONLINE" else "OFFLINE",
                                accentColor = if (isOnline) JarvisEmerald else JarvisRose
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HoloCircularRingGauge(
                                label = "BATTERY",
                                valueText = "$batteryPct%",
                                progress = batteryPct / 100f,
                                accentColor = if (batteryPct > 20) hud.primary else JarvisRose,
                                secondaryColor = hud.goldAccent,
                                size = 86.dp
                            )
                            HoloCircularRingGauge(
                                label = "RAM USED",
                                valueText = if (hw != null && hw.ramTotalMb > 0L) "$ramUsedPct%" else "N/A",
                                progress = if (hw != null && hw.ramTotalMb > 0L) ramUsedPct / 100f else 0f,
                                accentColor = hud.goldAccent,
                                secondaryColor = hud.primary,
                                size = 86.dp
                            )
                            HoloCircularRingGauge(
                                label = "FREE DISK",
                                valueText = "${String.format(Locale.US, "%.0fG", freeGb)}",
                                progress = storageFreeRatio,
                                accentColor = JarvisEmerald,
                                secondaryColor = hud.primary,
                                size = 86.dp
                            )
                        }
                    }
                }
            }

            // Studio Launchers
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioLauncherCard(
                        title = "Iron Man Futuristic Suite",
                        subtitle = "3D Core • Global Radar • Gestures • Avatar • AR • Lab • Alerts",
                        accent = hud.primary,
                        tag = "controls_open_suite_card",
                        onClick = onOpenFuturisticSuite
                    )
                    StudioLauncherCard(
                        title = "V3 Master AI Studio (16 Modules)",
                        subtitle = "Take Over • Council • CAD/STL/3MF • Twin • Robotics • Web/Code",
                        accent = JarvisEmerald,
                        tag = "controls_open_v3_studio_card",
                        onClick = onOpenV3Studio
                    )
                    StudioLauncherCard(
                        title = "YouTube Creator Command Center",
                        subtitle = "Official vidIQ MCP • Analytics • SEO • Keywords • Upload Prep",
                        accent = hud.goldAccent,
                        tag = "controls_open_creator_center_card",
                        onClick = onOpenCreatorCenter
                    )
                }
            }

            // Flashlight Card
            item {
                HoloCard(accentColor = if (state.flashlightOn) hud.goldAccent else hud.primary) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(
                                    if (state.flashlightOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                    contentDescription = "Flashlight",
                                    tint = if (state.flashlightOn) hud.goldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column {
                                    Text("Flashlight", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        if (state.flashlightOn) "Currently ON" else "Currently OFF",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = state.flashlightOn,
                                onCheckedChange = { enabled ->
                                    onToggleFlashlight(enabled, if (state.torchBrightnessSupported) torchBrightness.toInt() else null)
                                },
                                modifier = Modifier.testTag("flashlight_switch")
                            )
                        }
                        if (state.torchBrightnessSupported) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Torch Brightness: ${torchBrightness.toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = torchBrightness,
                                onValueChange = { torchBrightness = it },
                                onValueChangeFinished = {
                                    if (state.flashlightOn) onToggleFlashlight(true, torchBrightness.toInt())
                                },
                                valueRange = 10f..100f
                            )
                        }
                    }
                }
            }

            // Volume & Brightness Sliders
            item {
                HoloCard(accentColor = hud.primary) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Media Volume: ${volumeDraft.toInt()}%", style = MaterialTheme.typography.titleSmall)
                        Slider(
                            value = volumeDraft,
                            onValueChange = { volumeDraft = it },
                            onValueChangeFinished = { onVolumeChange(volumeDraft.toInt()) },
                            valueRange = 0f..100f,
                            modifier = Modifier.testTag("volume_slider")
                        )

                        Text("Screen Brightness: ${screenBrightness.toInt()}%", style = MaterialTheme.typography.titleSmall)
                        Slider(
                            value = screenBrightness,
                            onValueChange = { screenBrightness = it },
                            valueRange = 5f..100f
                        )
                        OutlinedButton(
                            onClick = { onBrightnessChange(screenBrightness.toInt()) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Brightness6, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Apply Brightness (Requires Write Settings)")
                        }
                    }
                }
            }

            // System Settings Grid
            item {
                Text("SYSTEM SETTINGS", style = MaterialTheme.typography.labelLarge, color = hud.primary)
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ControlTile("Wi-Fi", Icons.Filled.Wifi, Modifier.weight(1f)) { onOpenSetting(SystemSettingType.WIFI) }
                        ControlTile("Bluetooth", Icons.Filled.Bluetooth, Modifier.weight(1f)) { onOpenSetting(SystemSettingType.BLUETOOTH) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ControlTile("Sound", Icons.AutoMirrored.Filled.VolumeUp, Modifier.weight(1f)) { onOpenSetting(SystemSettingType.SOUND) }
                        ControlTile("Location", Icons.Filled.LocationOn, Modifier.weight(1f)) { onOpenSetting(SystemSettingType.LOCATION) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ControlTile("Display", Icons.Filled.Brightness6, Modifier.weight(1f)) { onOpenSetting(SystemSettingType.DISPLAY) }
                        ControlTile("All Settings", Icons.Filled.Settings, Modifier.weight(1f)) { onOpenSetting(SystemSettingType.GENERAL) }
                    }
                }
            }

            // Quick Launch & Media
            item {
                Text("QUICK LAUNCH & MEDIA", style = MaterialTheme.typography.labelLarge, color = hud.primary)
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ControlTile("Camera", Icons.Filled.CameraAlt, Modifier.weight(1f), onOpenCamera)
                        ControlTile("Gallery", Icons.Filled.PhotoLibrary, Modifier.weight(1f), onOpenGallery)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ControlTile("Dialer", Icons.Filled.Phone, Modifier.weight(1f), onOpenDialer)
                        ControlTile("Contacts", Icons.Filled.Contacts, Modifier.weight(1f), onOpenContacts)
                    }
                    HoloCard(contentPadding = 8.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { onMediaAction(MediaAction.PREVIOUS) }) {
                                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous track", tint = hud.primary)
                            }
                            Button(
                                onClick = { onMediaAction(MediaAction.PLAY_PAUSE) },
                                colors = ButtonDefaults.buttonColors(containerColor = hud.primary)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Play or pause", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                            IconButton(onClick = { onMediaAction(MediaAction.NEXT) }) {
                                Icon(Icons.Filled.SkipNext, contentDescription = "Next track", tint = hud.primary)
                            }
                            IconButton(onClick = { onShareText("Shared from JARVIS Android Assistant") }) {
                                Icon(Icons.Filled.Share, contentDescription = "Share text", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // Installed App Launcher
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text("INSTALLED APP LAUNCHER", style = MaterialTheme.typography.labelLarge, color = hud.primary)
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = appSearch,
                    onValueChange = { appSearch = it },
                    placeholder = { Text("Search installed apps…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            items(filteredApps, key = { it.packageName }) { app ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = hud.glassSurface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, hud.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLaunchApp(app) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.Launch, contentDescription = "Launch ${app.label}", tint = hud.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioLauncherCard(
    title: String,
    subtitle: String,
    accent: androidx.compose.ui.graphics.Color,
    tag: String,
    onClick: () -> Unit
) {
    HoloCard(
        accentColor = accent,
        cornerLength = 12.dp,
        contentPadding = 12.dp,
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = accent)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text("OPEN", style = MaterialTheme.typography.labelLarge, color = accent)
        }
    }
}

@Composable
private fun ControlTile(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val hud = LocalJarvisHudStyle.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = hud.glassSurface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, hud.primary.copy(alpha = 0.34f)),
        modifier = modifier
            .height(54.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = hud.primary, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
