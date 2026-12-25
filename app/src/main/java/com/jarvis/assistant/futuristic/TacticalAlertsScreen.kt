package com.jarvis.assistant.futuristic

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tactical Alert System (Feature 12):
 * Red Alert mode, animated critical warning panel, live system/security/battery/connectivity/reminder alerts,
 * configurable categories, optional tone effects, and POST_NOTIFICATIONS-aware test notification.
 */
@Composable
fun TacticalAlertsScreen(
    alerts: List<TacticalAlert>,
    prefs: AlertPreferences,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onUpdatePrefs: (AlertPreferences) -> Unit,
    onAcknowledge: (String) -> Unit,
    onClearAcknowledged: () -> Unit,
    onTriggerTestAlert: () -> Unit,
    onReevaluate: () -> Unit
) {
    val hasCritical = alerts.any { !it.acknowledged && it.severity == TacticalAlertSeverity.CRITICAL } && prefs.redAlertModeEnabled
    val infinite = rememberInfiniteTransition(label = "red_alert_pulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(animation = tween(700), repeatMode = RepeatMode.Reverse),
        label = "pulse_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("tactical_alerts_screen")
    ) {
        Text(
            text = "TACTICAL ALERT SYSTEM",
            style = MaterialTheme.typography.titleMedium,
            color = if (hasCritical) JarvisRose else JarvisCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (hasCritical) "RED ALERT ACTIVE — review unacknowledged critical events below."
            else "All monitored systems within normal thresholds or acknowledged.",
            style = MaterialTheme.typography.bodySmall,
            color = if (hasCritical) JarvisRose else JarvisTextSecondary
        )

        if (hasCritical) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = JarvisRose.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.8.dp, JarvisRose.copy(alpha = pulseAlpha), RoundedCornerShape(14.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(JarvisRose.copy(alpha = pulseAlpha)))
                    Text(
                        text = "CONDITION RED — IMMEDIATE ATTENTION RECOMMENDED",
                        style = MaterialTheme.typography.labelLarge,
                        color = JarvisRose,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onReevaluate,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisDeepNavy),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("alerts_scan_button")
            ) {
                Text("Scan Now", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = {
                    if (!hasNotificationPermission) {
                        onRequestNotificationPermission()
                    } else {
                        onTriggerTestAlert()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("alerts_test_button")
            ) {
                Text(if (hasNotificationPermission) "Test Alert" else "Allow Notifs", color = JarvisAmber, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Active Feed (${alerts.size})", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
            if (alerts.any { it.acknowledged }) {
                Text(
                    text = "Clear Ack'd",
                    style = MaterialTheme.typography.labelMedium,
                    color = JarvisCyan,
                    modifier = Modifier
                        .clickable(onClick = onClearAcknowledged)
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                )
            }
        }

        if (alerts.isEmpty()) {
            Surface(
                color = JarvisSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, JarvisEmerald.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = "No active tactical alerts. Systems nominal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JarvisEmerald,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                alerts.forEach { alert ->
                    val color = when (alert.severity) {
                        TacticalAlertSeverity.CRITICAL -> JarvisRose
                        TacticalAlertSeverity.WARNING -> JarvisAmber
                        TacticalAlertSeverity.INFO -> JarvisCyan
                    }
                    val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(alert.timestampMillis))
                    Surface(
                        color = if (alert.acknowledged) JarvisSurfaceElevated.copy(alpha = 0.6f) else color.copy(alpha = 0.11f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, if (alert.acknowledged) JarvisSurfaceBorder else color, RoundedCornerShape(14.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${alert.severity.label} • ${alert.category.label}", style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold)
                                Text(ts, style = MaterialTheme.typography.labelSmall, color = JarvisTextMuted)
                            }
                            Text(alert.title, style = MaterialTheme.typography.titleSmall, color = JarvisTextPrimary, fontWeight = FontWeight.Bold)
                            Text(alert.message, style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                            if (!alert.acknowledged) {
                                Text(
                                    text = "ACKNOWLEDGE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { onAcknowledge(alert.id) }
                                        .padding(top = 8.dp, bottom = 4.dp, end = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Surface(
            color = JarvisSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, JarvisSurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Alert Configuration", style = MaterialTheme.typography.labelLarge, color = JarvisTextPrimary)
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Red Alert Visual Mode", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                    Switch(
                        checked = prefs.redAlertModeEnabled,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(redAlertModeEnabled = it)) },
                        colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisRose),
                        modifier = Modifier.testTag("alerts_red_mode_switch")
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Alert Sound Effects", style = MaterialTheme.typography.bodySmall, color = JarvisTextSecondary)
                    Switch(
                        checked = prefs.soundEffectsEnabled,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(soundEffectsEnabled = it)) },
                        colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisCyan)
                    )
                }
                Text("Monitored Categories", style = MaterialTheme.typography.labelMedium, color = JarvisTextSecondary)
                TacticalAlertCategory.entries.forEach { cat ->
                    val enabled = cat in prefs.enabledCategories
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(cat.label, style = MaterialTheme.typography.bodySmall, color = JarvisTextPrimary)
                        Switch(
                            checked = enabled,
                            onCheckedChange = { on ->
                                val next = if (on) prefs.enabledCategories + cat else prefs.enabledCategories - cat
                                onUpdatePrefs(prefs.copy(enabledCategories = next))
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = JarvisDeepNavy, checkedTrackColor = JarvisCyan)
                        )
                    }
                }
            }
        }
    }
}
