package com.jarvis.assistant.futuristic

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.diagnostics.ExtendedHardwareSnapshot
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisDeepNavy
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.ui.theme.JarvisSurfaceElevated
import com.jarvis.assistant.ui.theme.JarvisTextMuted
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary
import java.util.Locale

/**
 * System Diagnostics Center (Feature 8):
 * Real Android hardware & OS telemetry via ExtendedHardwareMonitor plus honest labels
 * for OS-restricted fields (SELinux CPU clocks, IMEI, MAC addresses).
 */
@Composable
fun DiagnosticsCenterScreen(
    snapshot: ExtendedHardwareSnapshot?,
    onRefresh: () -> Unit,
    onRunFullDiagnostics: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("diagnostics_center_screen")
    ) {
        Text(
            text = "SYSTEM DIAGNOSTICS CENTER",
            style = MaterialTheme.typography.titleMedium,
            color = JarvisCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Live hardware health sourced exclusively from documented Android system APIs.",
            style = MaterialTheme.typography.bodySmall,
            color = JarvisTextSecondary
        )
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onRefresh,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("diagnostics_refresh_button")
            ) {
                Text("Refresh Telemetry", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onRunFullDiagnostics,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisSurfaceElevated, contentColor = JarvisCyan),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .border(1.dp, JarvisCyan, RoundedCornerShape(14.dp))
                    .testTag("diagnostics_run_suite_button")
            ) {
                Text("Run Health Scan", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(12.dp))
        if (snapshot == null) {
            Text("Collecting device telemetry…", color = JarvisTextSecondary)
            return
        }

        // Battery Card
        DiagCard("Battery & Thermal") {
            DiagRow("Charge Level", "${snapshot.batteryPercent}% (${if (snapshot.isCharging) "Charging" else "Discharging"})", if (snapshot.batteryPercent <= 20) JarvisRose else JarvisEmerald)
            DiagProgress(snapshot.batteryPercent / 100f, if (snapshot.batteryPercent <= 20) JarvisRose else JarvisEmerald)
            DiagRow("Health", snapshot.batteryHealthLabel)
            DiagRow("Temperature", snapshot.batteryTempCelsius?.let { String.format(Locale.US, "%.1f °C", it) } ?: "Unavailable on runtime")
            DiagRow("Voltage", snapshot.batteryVoltageMv?.let { "$it mV" } ?: "Unavailable")
            DiagRow("Chemistry", snapshot.batteryTechnology ?: "Unavailable")
        }

        Spacer(Modifier.height(10.dp))
        // Memory & Storage Card
        DiagCard("Memory & Internal Storage") {
            DiagRow("RAM Used", "${snapshot.ramUsedMb} / ${snapshot.ramTotalMb} MB (${snapshot.ramUsedPercent}%)", if (snapshot.isLowMemory) JarvisRose else JarvisCyan)
            DiagProgress(snapshot.ramUsedPercent / 100f, if (snapshot.isLowMemory) JarvisRose else JarvisCyan)
            DiagRow("Available RAM", "${snapshot.ramAvailableMb} MB")
            Spacer(Modifier.height(6.dp))
            DiagRow(
                "Storage Used",
                String.format(Locale.US, "%.1f / %.1f GB (%d%%)", snapshot.storageUsedGb, snapshot.storageTotalGb, snapshot.storageUsedPercent),
                if (snapshot.storageFreeGb < 1.5) JarvisAmber else JarvisCyan
            )
            DiagProgress(snapshot.storageUsedPercent / 100f, if (snapshot.storageFreeGb < 1.5) JarvisAmber else JarvisCyan)
            DiagRow("Free Storage", String.format(Locale.US, "%.2f GB", snapshot.storageFreeGb))
        }

        Spacer(Modifier.height(10.dp))
        // Network & CPU / OS Info
        DiagCard("Network & Compute Profile") {
            DiagRow("Network", snapshot.networkLabel, if (snapshot.isOnline) JarvisEmerald else JarvisRose)
            DiagRow("Metered", if (snapshot.isMetered) "Yes" else "No")
            DiagRow("CPU Logical Cores", "${snapshot.cpuCores}")
            DiagRow("ABI Architecture", snapshot.cpuAbis)
            DiagRow("CPU Thermal", snapshot.cpuThermalStatus, if (snapshot.cpuThermalStatus.contains("Restricted")) JarvisAmber else JarvisCyan)
            DiagRow("Device", "${snapshot.deviceManufacturer} ${snapshot.deviceModel}")
            DiagRow("Android OS", "Android ${snapshot.androidRelease} (SDK ${snapshot.sdkInt})")
            DiagRow("Uptime", String.format(Locale.US, "%.2f hours", snapshot.uptimeHours))
        }

        Spacer(Modifier.height(10.dp))
        DiagCard("Connected Audio Devices") {
            if (snapshot.connectedAudioDevices.isEmpty()) {
                Text("No external or speaker devices reported.", style = MaterialTheme.typography.bodySmall, color = JarvisTextMuted)
            } else {
                snapshot.connectedAudioDevices.forEach { d ->
                    Text("• $d", style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        DiagCard("Android OS Privacy & Security Restrictions") {
            snapshot.restrictedNotes.forEach { note ->
                Text("• $note", style = MaterialTheme.typography.labelSmall, color = JarvisAmber)
            }
        }
    }
}

@Composable
private fun DiagCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = JarvisSurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = JarvisCyan, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String, valueColor: Color = JarvisTextPrimary) {
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = valueColor, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DiagProgress(fraction: Float, color: Color) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        color = color,
        trackColor = JarvisSurfaceBorder,
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
    )
}
