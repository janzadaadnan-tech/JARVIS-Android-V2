package com.jarvis.assistant.futuristic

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.diagnostics.ExtendedHardwareSnapshot
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import java.util.Locale

/**
 * Mission Control Room (Feature 5):
 * Futuristic unified command deck displaying real live backend, voice, wake-word, hardware,
 * reminders, audio devices, alerts summary, and quick-launch tiles for all 12 Iron Man modules.
 */
@Composable
fun MissionControlRoomScreen(
    snapshot: ExtendedHardwareSnapshot?,
    backendReachable: Boolean,
    activeProviderLabel: String,
    lastLatencyMs: Long?,
    voiceSourceLabel: String,
    wakeWordActive: Boolean,
    activeReminderCount: Int,
    alerts: List<TacticalAlert>,
    onSelectModule: (FuturisticModule) -> Unit,
    onRefreshAll: () -> Unit
) {
    val unackedAlerts = alerts.count { !it.acknowledged }
    val criticalAlerts = alerts.count { !it.acknowledged && it.severity == TacticalAlertSeverity.CRITICAL }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("mission_control_room_screen")
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "MISSION CONTROL ROOM",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (criticalAlerts > 0) JarvisRose else JarvisCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Live telemetry & rapid access to all 12 systems",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisTextSecondary
                )
            }
            Surface(
                color = JarvisCyan.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .border(1.dp, JarvisCyan, RoundedCornerShape(10.dp))
                    .clickable(onClick = onRefreshAll)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("mission_room_refresh")
            ) {
                Text("REFRESH", style = MaterialTheme.typography.labelSmall, color = JarvisCyan, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(12.dp))

        // Status Telemetry Grid
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TelemetryTile(
                title = "AI BACKEND",
                value = if (backendReachable) "ONLINE" else "OFFLINE",
                sub = lastLatencyMs?.let { "$it ms • $activeProviderLabel" } ?: activeProviderLabel.ifBlank { "Worker Ready" },
                accent = if (backendReachable) JarvisEmerald else JarvisRose,
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                title = "VOICE / WAKE",
                value = if (wakeWordActive) "ARMED" else "MANUAL",
                sub = voiceSourceLabel.ifBlank { "Android TTS" },
                accent = if (wakeWordActive) JarvisCyan else JarvisAmber,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TelemetryTile(
                title = "BATTERY",
                value = snapshot?.let { "${it.batteryPercent}%" } ?: "—",
                sub = snapshot?.let { if (it.isCharging) "Charging" else it.batteryHealthLabel } ?: "Sampling…",
                accent = when {
                    snapshot == null -> JarvisCyan
                    snapshot.batteryPercent <= 20 -> JarvisRose
                    else -> JarvisEmerald
                },
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                title = "NETWORK",
                value = snapshot?.networkLabel ?: "—",
                sub = if (snapshot?.isMetered == true) "Metered" else "Unmetered / OK",
                accent = if (snapshot?.isOnline == true) JarvisEmerald else JarvisRose,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TelemetryTile(
                title = "RAM USED",
                value = snapshot?.let { "${it.ramUsedPercent}%" } ?: "—",
                sub = snapshot?.let { "${it.ramAvailableMb} MB free" } ?: "—",
                accent = if (snapshot?.isLowMemory == true) JarvisRose else JarvisCyan,
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                title = "STORAGE FREE",
                value = snapshot?.let { String.format(Locale.US, "%.1f GB", it.storageFreeGb) } ?: "—",
                sub = snapshot?.let { "${it.storageUsedPercent}% used" } ?: "—",
                accent = JarvisCyan,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TelemetryTile(
                title = "ACTIVE TASKS",
                value = activeReminderCount.toString(),
                sub = "Scheduled / Pending",
                accent = if (activeReminderCount > 0) JarvisAmber else JarvisCyan,
                modifier = Modifier.weight(1f)
            )
            TelemetryTile(
                title = "ALERTS",
                value = unackedAlerts.toString(),
                sub = if (criticalAlerts > 0) "$criticalAlerts RED ALERT" else "Nominal",
                accent = when {
                    criticalAlerts > 0 -> JarvisRose
                    unackedAlerts > 0 -> JarvisAmber
                    else -> JarvisEmerald
                },
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectModule(FuturisticModule.ALERTS) }
            )
        }

        // Connected Audio Devices
        if (!snapshot?.connectedAudioDevices.isNullOrEmpty()) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("CONNECTED OUTPUT DEVICES", style = MaterialTheme.typography.labelSmall, color = JarvisCyan)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = snapshot?.connectedAudioDevices?.joinToString(" • ").orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = JarvisTextPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("ALL 12 FUTURISTIC MODULES", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
        Spacer(Modifier.height(8.dp))

        val rows = FuturisticModule.entries.chunked(3)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { module ->
                        Surface(
                            color = JarvisSurfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(14.dp))
                                .clickable { onSelectModule(module) }
                                .padding(horizontal = 8.dp, vertical = 14.dp)
                                .testTag("mission_tile_${module.name.lowercase()}")
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = String.format(Locale.US, "%02d", module.featureNumber),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = JarvisCyan
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = module.shortTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = JarvisTextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = module.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = JarvisTextMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    title: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = JarvisSurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                Text(title, style = MaterialTheme.typography.labelSmall, color = JarvisTextMuted)
            }
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = JarvisTextSecondary, maxLines = 1)
        }
    }
}
