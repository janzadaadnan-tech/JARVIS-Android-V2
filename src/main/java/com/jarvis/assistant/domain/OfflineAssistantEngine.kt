package com.jarvis.assistant.domain

import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.ReminderItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Fast, zero-network local assistant engine for morning briefings, safe arithmetic,
 * and helpful offline replies whenever the cloud AI Worker is unavailable or times out.
 */
object OfflineAssistantEngine {

    fun buildMorningBriefing(
        deviceInfo: DeviceInfo?,
        reminders: List<ReminderItem>,
        memories: List<MemoryItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            else -> "Hello"
        }

        val dateFmt = SimpleDateFormat("EEEE, d MMM yyyy • h:mm a", Locale.getDefault())
        val timeOnlyFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val lines = mutableListOf<String>()
        lines.add("$greeting! Here is your JARVIS briefing:")
        lines.add("• Time: ${dateFmt.format(Date(nowMillis))}")

        if (deviceInfo != null) {
            val batteryPart = if (deviceInfo.batteryPercent >= 0) {
                "${deviceInfo.batteryPercent}% (${deviceInfo.chargingSource})"
            } else {
                "Unavailable"
            }
            lines.add("• Battery: $batteryPart • Network: ${deviceInfo.networkStatus}")
        }

        val pending = reminders.filter { !it.isCompleted }.sortedBy { it.triggerAtMillis }
        val endOfToday = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val overdue = pending.count { it.triggerAtMillis < nowMillis }
        val dueToday = pending.filter { it.triggerAtMillis in nowMillis..endOfToday }

        when {
            pending.isEmpty() -> lines.add("• Tasks: You're all caught up with no pending reminders.")
            else -> {
                val summary = buildString {
                    append("${pending.size} pending")
                    if (dueToday.isNotEmpty()) append(", ${dueToday.size} due later today")
                    if (overdue > 0) append(", $overdue overdue")
                }
                lines.add("• Tasks: $summary")
                val next = pending.first()
                val nextTime = timeOnlyFmt.format(Date(next.triggerAtMillis))
                lines.add("• Next up: ${next.title} ($nextTime)")
            }
        }

        if (memories.isNotEmpty()) {
            lines.add("• Memory: ${memories.size} saved note${if (memories.size == 1) "" else "s"} ready offline.")
        }
        return lines.joinToString("\n")
    }

    fun tryOfflineReply(
        rawPrompt: String,
        deviceInfo: DeviceInfo?,
        reminders: List<ReminderItem>,
        memories: List<MemoryItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): String? {
        val text = rawPrompt.trim().lowercase().replace(Regex("""[?.!,،।]+$"""), "").trim()
        if (text.isEmpty()) return null

        // Check safe arithmetic expression directly
        evaluateSimpleMath(text)?.let { result ->
            return "Offline local calculation: $result"
        }

        // Greetings (English / Roman Urdu / Hindi)
        if (text in setOf("hi", "hello", "hey", "salam", "assalamualaikum", "assalam o alaikum", "aoa", "namaste", "jarvis")) {
            return "Offline reply: Assalamualaikum! Cloud AI is currently unreachable, but I'm ready for local commands like morning briefing, battery, time, flashlight, alarms, WhatsApp drafts, and YouTube search."
        }
        if (text in setOf("how are you", "kaise ho", "kya haal hai", "kaisa hai")) {
            return "Offline reply: All local phone systems are running smoothly! Cloud AI is unreachable right now — tap Retry later or give any phone command."
        }

        // Tasks / reminders summary
        if (text in setOf("my tasks", "pending tasks", "my reminders", "show tasks", "show reminders", "aaj ke tasks", "mere tasks")) {
            val pending = reminders.filter { !it.isCompleted }.sortedBy { it.triggerAtMillis }
            return if (pending.isEmpty()) {
                "Offline reply: You have no pending tasks or reminders."
            } else {
                val timeFmt = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                val items = pending.take(5).joinToString("\n") {
                    "• ${it.title} (${timeFmt.format(Date(it.triggerAtMillis))})"
                }
                "Offline reply — ${pending.size} pending task${if (pending.size == 1) "" else "s"}:\n$items"
            }
        }

        // Saved memories count
        if (text in setOf("my memories", "memory count", "kitni yaadein")) {
            return "Offline reply: You have ${memories.size} saved encrypted memor${if (memories.size == 1) "y" else "ies"} on this device."
        }

        // Offline help / capabilities
        if (text in setOf("help", "commands", "what can you do", "kya kar sakte ho", "offline commands")) {
            return "Offline commands that work right now:\n" +
                "• Morning briefing / time & date / battery / device info\n" +
                "• Flashlight on/off, volume, brightness, silent/vibrate mode\n" +
                "• Open apps, YouTube play/search, WhatsApp draft (with confirmation)\n" +
                "• Reminders, alarms, clipboard copy/read, calculator, simple math"
        }

        // Fallback if user asks for briefing/status phrasing loosely
        if (text.contains("briefing") || text.contains("aaj ka plan")) {
            return buildMorningBriefing(deviceInfo, reminders, memories, nowMillis)
        }

        return null
    }

    /**
     * Evaluates basic arithmetic (+, -, *, /, %, parentheses) using a safe recursive-descent parser.
     * Returns formatted result string or null if the input is not a valid arithmetic expression.
     */
    fun evaluateSimpleMath(rawInput: String): String? {
        val cleaned = rawInput.trim()
            .replace(Regex("""(?i)^(?:what\s+is|whats|calculate|calc|solve|compute|hisab)\s+"""), "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("x", "*", ignoreCase = false)
            .replace(Regex("""\s+"""), "")
            .trimEnd('=', '?')

        if (cleaned.length !in 3..64) return null
        if (!cleaned.any { it in "+-*/%" }) return null
        if (!cleaned.all { it.isDigit() || it in "+-*/%.()" }) return null
        if (Regex("""(?:\+\+|--|[+\-*/%][+*/%])""").containsMatchIn(cleaned)) return null
        // Avoid matching dates/phone-like patterns without spaces when no operator semantics
        if (cleaned.startsWith("+") && cleaned.count { it == '+' } == 1 && !cleaned.any { it in "-*/%(" }) return null

        val parser = SafeMathParser(cleaned)
        val value = parser.parse() ?: return null
        if (!value.isFinite()) return null

        return if (abs(value - value.toLong().toDouble()) < 1e-9 && abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
        }
    }

    private class SafeMathParser(private val input: String) {
        private var pos = 0

        fun parse(): Double? {
            val result = parseExpression() ?: return null
            return if (pos == input.length) result else null
        }

        private fun parseExpression(): Double? {
            var left = parseTerm() ?: return null
            while (pos < input.length) {
                val op = input[pos]
                if (op != '+' && op != '-') break
                pos++
                val right = parseTerm() ?: return null
                left = if (op == '+') left + right else left - right
            }
            return left
        }

        private fun parseTerm(): Double? {
            var left = parseFactor() ?: return null
            while (pos < input.length) {
                val op = input[pos]
                if (op != '*' && op != '/' && op != '%') break
                pos++
                val right = parseFactor() ?: return null
                left = when (op) {
                    '*' -> left * right
                    '/' -> if (right == 0.0) return null else left / right
                    else -> if (right == 0.0) return null else left % right
                }
            }
            return left
        }

        private fun parseFactor(): Double? {
            if (pos >= input.length) return null
            return when (input[pos]) {
                '+' -> {
                    pos++
                    parseFactor()
                }
                '-' -> {
                    pos++
                    parseFactor()?.unaryMinus()
                }
                '(' -> {
                    pos++
                    val inner = parseExpression() ?: return null
                    if (pos >= input.length || input[pos] != ')') return null
                    pos++
                    inner
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): Double? {
            val start = pos
            var dotSeen = false
            while (pos < input.length) {
                val c = input[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !dotSeen) {
                    dotSeen = true
                    pos++
                } else {
                    break
                }
            }
            if (pos == start) return null
            return input.substring(start, pos).toDoubleOrNull()
        }
    }
}
