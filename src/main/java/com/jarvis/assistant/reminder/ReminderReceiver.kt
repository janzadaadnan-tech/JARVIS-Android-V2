package com.jarvis.assistant.reminder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.RepeatInterval
import com.jarvis.assistant.data.repository.JarvisRepository

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return
        val repo = JarvisRepository(context)

        when (intent.action) {
            ACTION_MARK_DONE -> {
                repo.markReminderCompleted(reminderId)
                val nm = context.getSystemService(NotificationManager::class.java)
                nm?.cancel(reminderId.hashCode())
                return
            }
            ACTION_TRIGGER -> {
                val settings = repo.loadSettings()
                if (!settings.notificationsEnabled) return

                val title = intent.getStringExtra(EXTRA_TITLE) ?: "JARVIS Reminder"
                val notes = intent.getStringExtra(EXTRA_NOTES).orEmpty()
                val isAlarm = intent.getBooleanExtra(EXTRA_IS_ALARM, false)

                showNotification(context, reminderId, title, notes, isAlarm)

                // Re-schedule if recurring
                val stored = repo.loadReminders().firstOrNull { it.id == reminderId } ?: return
                if (stored.repeatInterval != RepeatInterval.ONCE && !stored.isCompleted) {
                    val nextTime = ReminderScheduler.nextTriggerTime(stored, System.currentTimeMillis() + 1000L)
                    val updated = stored.copy(triggerAtMillis = nextTime)
                    repo.saveReminders(repo.loadReminders().map { if (it.id == reminderId) updated else it })
                    ReminderScheduler.schedule(context, updated)
                }
            }
        }
    }

    private fun showNotification(
        context: Context,
        reminderId: String,
        title: String,
        notes: String,
        isAlarm: Boolean
    ) {
        ReminderScheduler.ensureNotificationChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            reminderId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_MARK_DONE
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val donePending = PendingIntent.getBroadcast(
            context,
            reminderId.hashCode() + 1,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = RingtoneManager.getDefaultUri(
            if (isAlarm) RingtoneManager.TYPE_ALARM else RingtoneManager.TYPE_NOTIFICATION
        )

        val notification = NotificationCompat.Builder(context, JarvisConfig.CHANNEL_REMINDERS_ID)
            .setSmallIcon(R.drawable.ic_notification_jarvis)
            .setContentTitle(if (isAlarm) "⏰ $title" else title)
            .setContentText(notes.ifBlank { "Scheduled via JARVIS" })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(soundUri)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, context.getString(R.string.action_done), donePending)
            .build()

        nm.notify(reminderId.hashCode(), notification)
    }

    companion object {
        const val ACTION_TRIGGER = "com.jarvis.assistant.REMINDER_TRIGGER"
        const val ACTION_MARK_DONE = "com.jarvis.assistant.REMINDER_MARK_DONE"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_TITLE = "reminder_title"
        const val EXTRA_NOTES = "reminder_notes"
        const val EXTRA_IS_ALARM = "reminder_is_alarm"
    }
}
