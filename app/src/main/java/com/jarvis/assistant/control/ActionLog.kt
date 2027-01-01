package com.jarvis.assistant.control

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real, in-memory record of what JARVIS did in hands-free mode. Nothing is written to disk.
 * Every number here is counted from an action that actually ran. Physical touches are not
 * counted here, because Android does not expose them to apps.
 */
object ActionLog {
    data class Entry(val time: String, val text: String, val source: String, val ok: Boolean)

    private const val MAX_ENTRIES = 60
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    /** Every recorded action step (voice commands and sequence steps). */
    private val _steps = MutableStateFlow(0)
    val steps: StateFlow<Int> = _steps.asStateFlow()

    /** Steps that finished successfully. */
    private val _successes = MutableStateFlow(0)
    val successes: StateFlow<Int> = _successes.asStateFlow()

    /** Voice commands that were understood and started. */
    private val _voiceCommands = MutableStateFlow(0)
    val voiceCommands: StateFlow<Int> = _voiceCommands.asStateFlow()

    /** Automatic taps JARVIS performed on screen. */
    private val _autoTaps = MutableStateFlow(0)
    val autoTaps: StateFlow<Int> = _autoTaps.asStateFlow()

    /** Progress of the latest sequence: current step and total. Zero when no sequence ran. */
    private val _sequence = MutableStateFlow(0 to 0)
    val sequence: StateFlow<Pair<Int, Int>> = _sequence.asStateFlow()

    fun record(text: String, source: String, ok: Boolean = true) {
        _steps.update { it + 1 }
        if (ok) _successes.update { it + 1 }
        if (source == "voice command") _voiceCommands.update { it + 1 }
        val entry = Entry(timeFormat.format(Date()), text, source, ok)
        _entries.update { (listOf(entry) + it).take(MAX_ENTRIES) }
    }

    fun setSequence(current: Int, total: Int) {
        _sequence.value = current to total
    }

    /** Called only when JARVIS itself performed a tap on the screen. */
    fun recordAutoTap() {
        _autoTaps.update { it + 1 }
    }

    fun reset() {
        _entries.value = emptyList()
        _steps.value = 0
        _successes.value = 0
        _voiceCommands.value = 0
        _autoTaps.value = 0
        _sequence.value = 0 to 0
    }
}
