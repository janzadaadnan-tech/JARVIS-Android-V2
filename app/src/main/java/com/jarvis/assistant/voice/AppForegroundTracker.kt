package com.jarvis.assistant.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks whether the JARVIS UI is visible. Android blocks background apps from
 * launching WhatsApp/YouTube, so hands-free commands received while the UI is
 * hidden are turned into a tap-to-run notification instead.
 */
object AppForegroundTracker {
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    fun setForeground(value: Boolean) {
        _isForeground.value = value
    }
}

/** Command handed from a notification tap to the UI, which runs it while in the foreground. */
object PendingVoiceCommand {
    private val _command = MutableStateFlow<String?>(null)
    val command: StateFlow<String?> = _command.asStateFlow()

    fun set(text: String) {
        _command.value = text
    }

    fun consume() {
        _command.value = null
    }
}
