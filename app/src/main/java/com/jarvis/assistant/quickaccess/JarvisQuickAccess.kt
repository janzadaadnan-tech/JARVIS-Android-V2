package com.jarvis.assistant.quickaccess

import android.content.Context
import android.content.Intent
import com.jarvis.assistant.MainActivity

object JarvisQuickAccess {
    const val EXTRA_LAUNCH_ACTION: String = "com.jarvis.assistant.EXTRA_LAUNCH_ACTION"
    const val ACTION_VOICE_LISTEN: String = "voice_listen"
    const val ACTION_MORNING_BRIEFING: String = "morning_briefing"
    const val ACTION_OPEN_CONTROLS: String = "open_controls"

    fun buildLaunchIntent(context: Context, action: String): Intent {
        return Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_LAUNCH_ACTION, action)
        }
    }
}
