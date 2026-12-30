package com.jarvis.assistant.ui.screens

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.jarvis.assistant.control.AutomationPermission
import com.jarvis.assistant.control.JarvisControlService
import com.jarvis.assistant.notifications.JarvisNotificationListener
import com.jarvis.assistant.ui.components.HoloCard
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle

/** Shows which phone permissions automation still needs and opens the exact screen for each. */
@Composable
internal fun AutomationSetupCard() {
    val context = LocalContext.current
    val hud = LocalJarvisHudStyle.current
    var granted by remember { mutableStateOf(grantedPermissions(context)) }
    LifecycleResumeEffect(Unit) {
        granted = grantedPermissions(context)
        onPauseOrDispose { }
    }
    HoloCard(accentColor = hud.primary, modifier = Modifier.testTag("automation_setup_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Automation Setup", style = MaterialTheme.typography.titleSmall, color = hud.primary)
            AutomationPermission.entries.forEach { permission ->
                val ok = permission in granted
                Row(
                    Modifier.fillMaxWidth().clickable { openSettingsFor(context, permission) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(permission.title, style = MaterialTheme.typography.bodyMedium)
                        Text(permission.help, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (ok) "ON" else "GRANT", style = MaterialTheme.typography.labelLarge, color = if (ok) JarvisEmerald else hud.goldAccent)
                }
            }
        }
    }
}

private fun grantedPermissions(context: Context): Set<AutomationPermission> {
    val accessibility = ComponentName(context, JarvisControlService::class.java)
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    val power = context.getSystemService(PowerManager::class.java)
    return AutomationPermission.entries.filter {
        when (it) {
            AutomationPermission.ACCESSIBILITY -> AutomationPermission.listsService(enabled, accessibility.packageName, accessibility.className)
            AutomationPermission.OVERLAY -> Settings.canDrawOverlays(context)
            AutomationPermission.NOTIFICATIONS -> JarvisNotificationListener.hasAccess(context)
            AutomationPermission.MICROPHONE -> context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            AutomationPermission.BATTERY -> power?.isIgnoringBatteryOptimizations(context.packageName) == true
        }
    }.toSet()
}

private fun openSettingsFor(context: Context, permission: AutomationPermission) {
    val appUri = Uri.parse("package:${context.packageName}")
    val intent = when (permission) {
        AutomationPermission.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        AutomationPermission.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri)
        AutomationPermission.NOTIFICATIONS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        AutomationPermission.MICROPHONE -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri)
        AutomationPermission.BATTERY -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
