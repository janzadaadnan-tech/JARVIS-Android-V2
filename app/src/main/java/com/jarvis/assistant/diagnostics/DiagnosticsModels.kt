package com.jarvis.assistant.diagnostics

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticSeverity {
    OK, WARNING, ERROR
}

data class DiagnosticCheck(
    val id: String,
    val title: String,
    val status: String,
    val severity: DiagnosticSeverity,
    val detail: String,
    val repairHint: String? = null
)

data class DiagnosticReport(
    val checks: List<DiagnosticCheck>,
    val overallHealthScore: Int,
    val generatedAtMillis: Long = System.currentTimeMillis(),
    val recentErrors: List<String> = emptyList()
) {
    val errorCount: Int get() = checks.count { it.severity == DiagnosticSeverity.ERROR }
    val warningCount: Int get() = checks.count { it.severity == DiagnosticSeverity.WARNING }
}

/**
 * Bounded in-memory ring buffer capturing real runtime errors from networking, TTS, vision,
 * security scans, and device actions so Self-Diagnostics can surface honest root causes.
 */
object DiagnosticsLog {
    private const val MAX_ENTRIES = 25
    private val lock = Any()
    private val entries = ArrayDeque<String>()

    fun record(component: String, message: String, nowMillis: Long = System.currentTimeMillis()) {
        val clean = message.trim().replace(Regex("""\s+"""), " ").take(220)
        if (clean.isEmpty()) return
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(nowMillis))
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast("[$stamp] $component: $clean")
        }
    }

    fun snapshot(): List<String> = synchronized(lock) { entries.toList().reversed() }

    fun clear() = synchronized(lock) { entries.clear() }
}
