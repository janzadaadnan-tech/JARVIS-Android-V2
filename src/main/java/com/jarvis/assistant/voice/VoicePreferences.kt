package com.jarvis.assistant.voice

import android.content.Context

object VoicePreferences {
    private const val PREFS = "jarvis_conversation_prefs"
    private const val KEY_CONTINUOUS = "continuous_conversation"

    fun continuousConversation(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CONTINUOUS, true)

    fun setContinuousConversation(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_CONTINUOUS, enabled).apply()
    }
}
