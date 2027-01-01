package com.jarvis.assistant.control

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real, in-memory record of what JARVIS did in hands-free mode: voice commands and the
 * automatic taps it performed. Nothing is written to disk.
 */
object ActionLog {
    data class Entry(val time: String, val text: String, val source: String, val ok: Boolean)

    private const val MAX_ENTRIES = 60
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    private val _steps = MutableStateFlow(0)
    val steps: StateFlow<Int> = _steps.asStateFlow()

    private val _autoTaps = MutableStateFlow(0)
    val autoTaps: StateFlow<Int> = _autoTaps.asStateFlow()

    fun record(text: String, source: String, ok: Boolean = true) {
        _steps.update { it + 1 }
        val entry = Entry(timeFormat.format(Date()), text, source, ok)
        _entries.update { (listOf(entry) + it).take(MAX_ENTRIES) }
    }

    /** Called only when JARVIS itself performed a tap on the screen. */
    fun recordAutoTap() {
        _autoTaps.update { it + 1 }
    }

    fun reset() {
        _entries.value = emptyList()
        _steps.value = 0
        _autoTaps.value = 0
    }
}
