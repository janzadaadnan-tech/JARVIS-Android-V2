package com.jarvis.assistant.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.data.repository.JarvisRepository

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val repo = JarvisRepository(context)
        repo.loadReminders()
            .filter { !it.isCompleted }
            .forEach { ReminderScheduler.schedule(context, it) }
    }
}
