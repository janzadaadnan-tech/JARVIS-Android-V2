package com.jarvis.assistant.control

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Counts real finger touches by reading `getevent -lt` through Shizuku. Each new touch contact
 * shows up as an ABS_MT_TRACKING_ID line with a real id (lift-off is ffffffff). Touches made by
 * JARVIS itself (accessibility gestures) do not go through the touch device, so they are not counted.
 * Without Shizuku the status stays "N/A (Shizuku needed)" and the count is never faked.
 */
object PhysicalTouchCounter {
    const val NOT_AVAILABLE = "N/A (Shizuku needed)"

    private val _touches = MutableStateFlow(0)
    val touches: StateFlow<Int> = _touches.asStateFlow()

    private val _status = MutableStateFlow(NOT_AVAILABLE)
    val status: StateFlow<String> = _status.asStateFlow()

    private var scope: CoroutineScope? = null
    @Volatile private var process: Process? = null

    /** Starts the counter. Does nothing when it already runs or Shizuku is not connected. */
    fun start() {
        if (scope != null) return
        val running = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = running
        running.launch {
            val stream = ShizukuBridge.openStream("getevent -lt")
            if (stream == null) {
                _status.value = NOT_AVAILABLE
                return@launch
            }
            process = stream
            _status.value = "Running"
            try {
                BufferedReader(InputStreamReader(stream.inputStream)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (isTouchDown(line)) _touches.update { it + 1 }
                    }
                }
                _status.value = "Stopped"
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _status.value = "Stopped (${t.message ?: "read error"})"
            } finally {
                stream.destroy()
                process = null
            }
        }
    }

    /** Stops reading and releases the privileged process. */
    fun stop() {
        scope?.cancel()
        scope = null
        process?.destroy()
        process = null
        if (_status.value == "Running") _status.value = "Paused"
    }

    /** A new contact: a tracking-id line that is not the lift-off value. */
    internal fun isTouchDown(line: String): Boolean {
        val trimmed = line.trimEnd()
        return trimmed.contains("ABS_MT_TRACKING_ID") && !trimmed.endsWith("ffffffff")
    }
}
