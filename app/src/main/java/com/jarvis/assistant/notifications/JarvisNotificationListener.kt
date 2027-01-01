package com.jarvis.assistant.notifications

import android.app.Notification
import android.app.RemoteInput
import android.os.Bundle
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Reads the notifications currently in the status bar, only when the user asks.
 * Nothing is saved to disk. Works after the user turns on "Notification access" for JARVIS.
 */
class JarvisNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: JarvisNotificationListener? = null

        fun hasAccess(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            val me = ComponentName(context, JarvisNotificationListener::class.java)
            return enabled?.split(":")?.any { ComponentName.unflattenFromString(it) == me } == true
        }

        fun openAccessSettings(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }

        /** Newest first; null when Android has not connected the listener yet. */
        /**
         * True when Android's system UI has posted a screen sharing or screen recording notification.
         * Only works when the device posts that notification and JARVIS has notification access.
         */
        fun screenShareActive(): Boolean {
            val service = instance ?: return false
            val items = runCatching { service.activeNotifications }.getOrNull() ?: return false
            return items.any { item ->
                if (item.packageName != "com.android.systemui") return@any false
                val extras = item.notification.extras
                val text = listOf(
                    extras.getCharSequence(Notification.EXTRA_TITLE),
                    extras.getCharSequence(Notification.EXTRA_TEXT)
                ).joinToString(" ").lowercase()
                "screen" in text && ("shar" in text || "record" in text)
            }
        }

        fun readRecent(context: Context, limit: Int = 5, appName: String? = null): List<String>? {
            val service = instance ?: return null
            val items = runCatching { service.activeNotifications }.getOrNull() ?: return null
            return items
                .filter { it.packageName != context.packageName && !it.isOngoing }
                .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
                .filter { appName == null || it.packageName in packagesFor(appName) }
                .sortedByDescending(StatusBarNotification::getPostTime)
                .mapNotNull { describe(context, it) }
                .distinct()
                .take(limit)
        }

        /** Sends text only through an app-provided notification RemoteInput action. */
        fun replyToLatest(context: Context, replyText: String, appName: String? = null): String {
            val service = instance ?: return "Notification access is not connected. Enable it in Android Settings first."
            if (!hasAccess(context)) return "JARVIS does not have notification access."
            if (replyText.isBlank()) return "Reply text is empty."
            val notifications = runCatching { service.activeNotifications }.getOrNull()
                ?: return "Android did not provide active notifications."
            val target = notifications
                .filter { it.packageName != context.packageName && !it.isOngoing }
                .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
                .filter { appName == null || it.packageName in packagesFor(appName) }
                .sortedByDescending(StatusBarNotification::getPostTime)
                .firstNotNullOfOrNull { sbn ->
                    sbn.notification.actions.orEmpty().firstNotNullOfOrNull { action ->
                        val inputs = action.remoteInputs?.filter { it.allowFreeFormInput }.orEmpty()
                        if (inputs.isNotEmpty()) Triple(sbn, action, inputs) else null
                    }
                } ?: return "No active notification with a supported reply field was found."
            return try {
                val fillIn = Intent()
                val results = Bundle().apply {
                    target.third.forEach { input -> putCharSequence(input.resultKey, replyText) }
                }
                RemoteInput.addResultsToIntent(target.third.toTypedArray(), fillIn, results)
                target.second.actionIntent.send(context, 0, fillIn)
                "Reply submitted through the notification action. The receiving app has not confirmed delivery."
            } catch (_: android.app.PendingIntent.CanceledException) {
                "The notification reply action expired. Open the app and try again."
            } catch (e: Exception) {
                "Could not submit the notification reply: ${e.message ?: "unknown error"}"
            }
        }

        private fun packagesFor(appName: String): Set<String> = when (appName) {
            "WhatsApp" -> setOf("com.whatsapp", "com.whatsapp.w4b")
            "Gmail" -> setOf("com.google.android.gm")
            "YouTube" -> setOf("com.google.android.youtube", "com.google.android.apps.youtube.creator")
            "Instagram" -> setOf("com.instagram.android")
            "Facebook" -> setOf("com.facebook.katana", "com.facebook.orca")
            else -> emptySet()
        }

        private fun describe(context: Context, item: StatusBarNotification): String? {
            val extras = item.notification.extras
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
            val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
            if (title.isEmpty() && body.isEmpty()) return null
            val app = runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(item.packageName, 0)).toString()
            }.getOrDefault("App")
            return "$app: ${NotificationRedactor.redact("$title. $body").take(160)}"
        }
    }
}

/** Keeps one-time codes from being read out loud. */
object NotificationRedactor {
    private val codeWords = Regex("(?i)\\b(otp|code|pin|password|verification)\\b|کوڈ|कोड")
    private val digits = Regex("\\b\\d{3,8}\\b|\\b\\d{3}[- ]\\d{3}\\b")

    fun redact(text: String): String =
        if (codeWords.containsMatchIn(text)) digits.replace(text, "[code hidden]") else text
}
