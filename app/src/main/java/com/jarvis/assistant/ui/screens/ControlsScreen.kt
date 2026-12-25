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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.automirrored.filled.Launch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.SystemSettingType
import com.jarvis.assistant.ui.JarvisUiState
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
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
    var torchBrightness by remember { mutableFloatStateOf(70f) }
    var screenBrightness by remember { mutableFloatStateOf(65f) }
    var volumeDraft by remember(state.mediaVolumePercent) { mutableFloatStateOf(state.mediaVolumePercent.toFloat()) }
    var appSearch by remember { mutableStateOf("") }

    val filteredApps = remember(state.installedApps, appSearch) {
        val q = appSearch.trim().lowercase()
        if (q.isEmpty()) state.installedApps.take(24)
        else state.installedApps.filter { it.label.lowercase().contains(q) }.take(30)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Phone Controls", style = MaterialTheme.typography.headlineSmall, color = JarvisCyan)
                    Text(
                        "Direct Android system actions",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefreshDevice, modifier = Modifier.testTag("refresh_device_button")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh device info", tint = JarvisCyan)
                }
            }
        }

        // Iron Man Futuristic Suite Launch Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = JarvisCyan.copy(alpha = 0.12f),
                border = BorderStroke(1.2.dp, JarvisCyan.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenFuturisticSuite)
                    .testTag("controls_open_suite_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Iron Man Futuristic Suite", style = MaterialTheme.typography.titleSmall, color = JarvisCyan)
                        Text(
                            "3D Core • Global Radar • Gestures • Avatar • AR • Lab • Alerts",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("OPEN", style = MaterialTheme.typography.labelLarge, color = JarvisCyan)
                }
            }
        }

        // V3 Master AI Evolution Studio Launch Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = JarvisEmerald.copy(alpha = 0.12f),
                border = BorderStroke(1.2.dp, JarvisEmerald.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenV3Studio)
                    .testTag("controls_open_v3_studio_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("V3 Master AI Studio (16 Modules)", style = MaterialTheme.typography.titleSmall, color = JarvisEmerald)
                        Text(
                            "Take Over • Council • CAD/STL/3MF • Twin • Robotics • Web/Code • Female Avatar",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("OPEN", style = MaterialTheme.typography.labelLarge, color = JarvisEmerald)
                }
            }
        }

        // YouTube Creator Command Center & Official vidIQ MCP Launch Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = JarvisCyan.copy(alpha = 0.10f),
                border = BorderStroke(1.2.dp, JarvisCyan.copy(alpha = 0.72f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenCreatorCenter)
                    .testTag("controls_open_creator_center_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "YouTube Creator Command Center",
                            style = MaterialTheme.typography.titleSmall,
                            color = JarvisCyan
                        )
                        Text(
                            "Official vidIQ MCP • Analytics • SEO • Keywords • Competitors • Upload Prep",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("OPEN", style = MaterialTheme.typography.labelLarge, color = JarvisCyan)
                }
            }
        }

        // Device Telemetry Card
        item {
            val info = state.deviceInfo
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, JarvisSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (info?.isCharging == true) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                            contentDescription = "Battery",
                            tint = JarvisEmerald
                        )
                        Text(
                            text = if (info != null) {
                                "${info.manufacturer} ${info.model} • Android ${info.androidVersion}"
                            } else "Reading device status…",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    if (info != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TelemetryPill("BATTERY", "${info.batteryPercent}%")
                            TelemetryPill("POWER", info.chargingSource)
                            TelemetryPill("FREE", "${String.format(Locale.US, "%.1f", info.freeStorageGb)} GB")
                            TelemetryPill("NET", if (info.isOnline) "ONLINE" else "OFFLINE")
                        }
                    }
                }
            }
        }

        // Flashlight Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, JarvisSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                if (state.flashlightOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                contentDescription = "Flashlight",
                                tint = if (state.flashlightOn) JarvisCyan else MaterialTheme.colorScheme.onSurfaceVariant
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

        // Volume & Brightness Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, JarvisSurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            Text("System Settings", style = MaterialTheme.typography.titleMedium)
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

        // Quick Apps & Media
        item {
            Text("Quick Launch & Media", style = MaterialTheme.typography.titleMedium)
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
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, JarvisSurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onMediaAction(MediaAction.PREVIOUS) }) {
                            Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous track", tint = JarvisCyan)
                        }
                        Button(
                            onClick = { onMediaAction(MediaAction.PLAY_PAUSE) },
                            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play or pause", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                        IconButton(onClick = { onMediaAction(MediaAction.NEXT) }) {
                            Icon(Icons.Filled.SkipNext, contentDescription = "Next track", tint = JarvisCyan)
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
            Text("Installed App Launcher", style = MaterialTheme.typography.titleMedium)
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
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, JarvisSurfaceBorder),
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
                    Icon(Icons.AutoMirrored.Filled.Launch, contentDescription = "Launch ${app.label}", tint = JarvisCyan)
                }
            }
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
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, JarvisSurfaceBorder),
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
            Icon(icon, contentDescription = null, tint = JarvisCyan, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TelemetryPill(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, color = JarvisCyan)
    }
}
