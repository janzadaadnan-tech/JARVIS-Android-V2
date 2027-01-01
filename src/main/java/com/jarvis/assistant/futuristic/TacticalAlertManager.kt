package com.jarvis.assistant.futuristic

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.diagnostics.ExtendedHardwareSnapshot

/**
 * Evaluates real device/backend/security telemetry into prioritized tactical alerts
 * and optionally dispatches Android notifications while respecting POST_NOTIFICATIONS.
 */
object TacticalAlertManager {

    private const val CHANNEL_ID = "jarvis_tactical_alerts"
    private const val CHANNEL_NAME = "JARVIS Tactical Alerts"
    private const val PREFS_NAME = "jarvis_tactical_prefs"
    private const val KEY_RED_ALERT = "red_alert_enabled"
    private const val KEY_SOUND = "alert_sound_enabled"
    private const val KEY_CATS = "alert_categories"

    fun loadPrefs(context: Context): AlertPreferences {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawCats = prefs.getStringSet(KEY_CATS, null)
        val cats = rawCats?.mapNotNull { name ->
            TacticalAlertCategory.entries.firstOrNull { it.name == name }
        }?.toSet() ?: TacticalAlertCategory.entries.toSet()
        return AlertPreferences(
            redAlertModeEnabled = prefs.getBoolean(KEY_RED_ALERT, true),
            soundEffectsEnabled = prefs.getBoolean(KEY_SOUND, true),
            enabledCategories = cats
        )
    }

    fun savePrefs(context: Context, alertPrefs: AlertPreferences) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_RED_ALERT, alertPrefs.redAlertModeEnabled)
            .putBoolean(KEY_SOUND, alertPrefs.soundEffectsEnabled)
            .putStringSet(KEY_CATS, alertPrefs.enabledCategories.map { it.name }.toSet())
            .apply()
    }

    fun evaluateSystemAlerts(
        snapshot: ExtendedHardwareSnapshot,
        backendReachable: Boolean,
        activeReminderCount: Int,
        securityWarningCount: Int,
        prefs: AlertPreferences
    ): List<TacticalAlert> {
        val alerts = mutableListOf<TacticalAlert>()
        val enabled = prefs.enabledCategories

        if (TacticalAlertCategory.CONNECTIVITY in enabled) {
            if (!snapshot.isOnline) {
                alerts += TacticalAlert(
                    id = "alert_offline",
                    category = TacticalAlertCategory.CONNECTIVITY,
                    severity = TacticalAlertSeverity.CRITICAL,
                    title = "Network Offline",
                    message = "No active Wi-Fi or cellular connection. Offline commands and local memory remain available."
                )
            } else if (!backendReachable) {
                alerts += TacticalAlert(
                    id = "alert_backend_down",
                    category = TacticalAlertCategory.CONNECTIVITY,
                    severity = TacticalAlertSeverity.WARNING,
                    title = "AI Backend Unreachable",
                    message = "Could not reach the Cloudflare Worker AI endpoint. Check URL or connection."
                )
            }
        }

        if (TacticalAlertCategory.BATTERY in enabled) {
            if (!snapshot.isCharging && snapshot.batteryPercent in 1..20) {
                alerts += TacticalAlert(
                    id = "alert_low_battery",
                    category = TacticalAlertCategory.BATTERY,
                    severity = if (snapshot.batteryPercent <= 10) TacticalAlertSeverity.CRITICAL else TacticalAlertSeverity.WARNING,
                    title = "Low Battery (${snapshot.batteryPercent}%)",
                    message = "Battery is running low. Connect power to keep hands-free wake-word detection active."
                )
            }
            val temp = snapshot.batteryTempCelsius
            if (temp != null && temp >= 42.0f) {
                alerts += TacticalAlert(
                    id = "alert_overheat",
                    category = TacticalAlertCategory.BATTERY,
                    severity = if (temp >= 46.0f) TacticalAlertSeverity.CRITICAL else TacticalAlertSeverity.WARNING,
                    title = "High Battery Temperature (${String.format(java.util.Locale.US, "%.1f°C", temp)})",
                    message = "Device battery temperature is elevated. Consider pausing heavy camera/AR tasks."
                )
            }
        }

        if (TacticalAlertCategory.SYSTEM in enabled) {
            if (snapshot.isLowMemory) {
                alerts += TacticalAlert(
                    id = "alert_low_ram",
                    category = TacticalAlertCategory.SYSTEM,
                    severity = TacticalAlertSeverity.WARNING,
                    title = "Low Available RAM",
                    message = "Android reports low memory (${snapshot.ramAvailableMb} MB free). Close unused apps for smoother HUD performance."
                )
            }
            if (snapshot.storageFreeGb in 0.01..1.5) {
                alerts += TacticalAlert(
                    id = "alert_low_storage",
                    category = TacticalAlertCategory.SYSTEM,
                    severity = TacticalAlertSeverity.WARNING,
                    title = "Low Internal Storage",
                    message = String.format(java.util.Locale.US, "Only %.2f GB free storage remaining.", snapshot.storageFreeGb)
                )
            }
        }

        if (TacticalAlertCategory.SECURITY in enabled && securityWarningCount > 0) {
            alerts += TacticalAlert(
                id = "alert_security_findings",
                category = TacticalAlertCategory.SECURITY,
                severity = if (securityWarningCount >= 3) TacticalAlertSeverity.CRITICAL else TacticalAlertSeverity.WARNING,
                title = "$securityWarningCount Security Finding(s)",
                message = "Review Smart Security scan results in Command Center → Security."
            )
        }

        if (TacticalAlertCategory.REMINDERS in enabled && activeReminderCount > 0) {
            alerts += TacticalAlert(
                id = "alert_active_reminders",
                category = TacticalAlertCategory.REMINDERS,
                severity = TacticalAlertSeverity.INFO,
                title = "$activeReminderCount Active Task(s) / Reminder(s)",
                message = "Open Tasks tab to review or manage upcoming scheduled reminders."
            )
        }

        return alerts
    }

    fun playAlertTone(severity: TacticalAlertSeverity, enabled: Boolean) {
        if (!enabled) return
        try {
            val toneType = when (severity) {
                TacticalAlertSeverity.CRITICAL -> ToneGenerator.TONE_SUP_ERROR
                TacticalAlertSeverity.WARNING -> ToneGenerator.TONE_PROP_BEEP2
                TacticalAlertSeverity.INFO -> ToneGenerator.TONE_PROP_ACK
            }
            val gen = ToneGenerator(AudioManager.STREAM_MUSIC, 48)
            gen.startTone(toneType, 180)
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    gen.release()
                } catch (_: Exception) {
                }
            }, 300L)
        } catch (_: Exception) {
        }
    }

    fun postSystemNotificationIfAllowed(context: Context, alert: TacticalAlert): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Priority warnings for battery, connectivity, security, and tasks."
                }
                manager.createNotificationChannel(channel)
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_jarvis)
                .setContentTitle("${alert.severity.label}: ${alert.title}")
                .setContentText(alert.message)
                .setPriority(
                    if (alert.severity == TacticalAlertSeverity.CRITICAL) NotificationCompat.PRIORITY_HIGH
                    else NotificationCompat.PRIORITY_DEFAULT
                )
                .setAutoCancel(true)
                .build()
            manager.notify(alert.id.hashCode(), notification)
            true
        }.getOrDefault(false)
    }
}
