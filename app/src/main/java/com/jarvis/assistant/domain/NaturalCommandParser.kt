package com.jarvis.assistant.domain

import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.RepeatInterval
import java.util.Calendar

enum class SystemSettingType {
    WIFI, BLUETOOTH, SOUND, LOCATION, DISPLAY, GENERAL
}

enum class MediaAction {
    PLAY_PAUSE, NEXT, PREVIOUS
}

sealed class ParsedCommand {
    data class ToggleFlashlight(val enabled: Boolean, val brightnessPercent: Int? = null) : ParsedCommand()
    data class AdjustVolume(val delta: Int? = null, val absolutePercent: Int? = null, val mute: Boolean = false) : ParsedCommand()
    data class SetBrightness(val percent: Int) : ParsedCommand()
    data class OpenSetting(val type: SystemSettingType) : ParsedCommand()
    data class OpenApp(val appQuery: String) : ParsedCommand()
    data object OpenCamera : ParsedCommand()
    data object OpenGallery : ParsedCommand()
    data object OpenDialer : ParsedCommand()
    data object OpenContacts : ParsedCommand()
    data class CallContact(val target: String) : ParsedCommand()
    data class SendWhatsApp(val recipient: String, val message: String) : ParsedCommand()
    data class SendSms(val recipient: String, val message: String) : ParsedCommand()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : ParsedCommand()
    data class CreateReminder(
        val title: String,
        val triggerAtMillis: Long,
        val repeatInterval: RepeatInterval,
        val isAlarm: Boolean
    ) : ParsedCommand()
    data class CreateCalendarEvent(val title: String, val startMillis: Long) : ParsedCommand()
    data object CheckBattery : ParsedCommand()
    data object ShowDeviceInfo : ParsedCommand()
    data class MediaControl(val action: MediaAction) : ParsedCommand()
    data class ShareText(val text: String) : ParsedCommand()
    data class SaveMemory(val content: String, val category: MemoryCategory) : ParsedCommand()
    data class RecallMemory(val query: String) : ParsedCommand()
    data object StopSpeaking : ParsedCommand()
    data object None : ParsedCommand()
}

/**
 * Deterministic multilingual command parser for English, Roman Urdu, Urdu script, and Hindi.
 * Returns ParsedCommand.None for general conversation so JARVIS forwards it to the Groq AI backend.
 */
object NaturalCommandParser {

    private val wakePrefixRegex = Regex(
        """^\s*(hey\s+|hi\s+|ok\s+|okay\s+|please\s+)?jarvis[\s,:!\-]*""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawInput: String, nowMillis: Long = System.currentTimeMillis()): ParsedCommand {
        val original = rawInput.trim()
        if (original.isEmpty()) return ParsedCommand.None

        val cleaned = original.replace(wakePrefixRegex, "").trim()
        val text = cleaned.lowercase()

        if (text.isEmpty()) return ParsedCommand.None

        // Stop speaking
        if (text in setOf("stop", "stop speaking", "chup", "chup ho jao", "bas", "quiet", "silence", "ruko", "رک जाओ", "رک جاؤ")) {
            return ParsedCommand.StopSpeaking
        }

        // Memory save (requires confirmation in UI)
        parseSaveMemory(cleaned, text)?.let { return it }

        // Memory recall
        if (matchesAny(text, listOf("what do you remember", "recall memory", "show memories", "mera note", "meri yaad", "yaad hai"))) {
            val query = cleaned
                .replace(Regex("(?i)(what do you remember( about)?|recall memory|show memories|mera note|meri yaad|yaad hai)"), "")
                .trim()
            return ParsedCommand.RecallMemory(query)
        }

        // Flashlight / Torch (English, Roman Urdu, Urdu, Hindi)
        parseFlashlight(text)?.let { return it }

        // Volume controls
        parseVolume(text)?.let { return it }

        // Brightness
        parseBrightness(text)?.let { return it }

        // Settings shortcuts
        if (matchesAny(text, listOf("wifi setting", "wi-fi setting", "open wifi", "wifi kholo", "wifi on", "wifi off", "وائی فائی"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.WIFI)
        }
        if (matchesAny(text, listOf("bluetooth setting", "open bluetooth", "bluetooth kholo", "bluetooth on", "bluetooth off", "بلوٹوتھ"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.BLUETOOTH)
        }
        if (matchesAny(text, listOf("sound setting", "audio setting", "volume setting", "sound kholo", "ringtone setting"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.SOUND)
        }
        if (matchesAny(text, listOf("location setting", "gps setting", "open location", "location kholo", "gps on"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.LOCATION)
        }
        if (matchesAny(text, listOf("display setting", "screen setting", "brightness setting", "display kholo"))) {
            return ParsedCommand.OpenSetting(SystemSettingType.DISPLAY)
        }
        if (text in setOf("open settings", "settings", "setting kholo", "settings kholo", "android settings", "سیٹنگز")) {
            return ParsedCommand.OpenSetting(SystemSettingType.GENERAL)
        }

        // Share text
        parseShare(cleaned)?.let { return it }

        // WhatsApp messaging (before SMS/call/open-app so "Hussain ko WhatsApp message karo" never hits AI fallback)
        parseWhatsApp(cleaned)?.let { return it }

        // SMS (before generic open app/call)
        parseSms(cleaned)?.let { return it }

        // Phone call (ALWAYS requires confirmation)
        parseCall(cleaned, text)?.let { return it }

        // Calendar event (requires confirmation)
        parseCalendar(cleaned, text, nowMillis)?.let { return it }

        // Alarm / Reminder
        parseAlarmOrReminder(cleaned, text, nowMillis)?.let { return it }

        // Camera / Gallery / Dialer / Contacts
        if (matchesAny(text, listOf("open camera", "launch camera", "camera open", "camera kholo", "take photo", "selfie", "کیمرہ"))) {
            return ParsedCommand.OpenCamera
        }
        if (matchesAny(text, listOf("open gallery", "launch gallery", "gallery kholo", "open photos", "photos kholo", "گیلری"))) {
            return ParsedCommand.OpenGallery
        }
        if (matchesAny(text, listOf("open dialer", "dialer kholo", "phone app", "open keypad"))) {
            return ParsedCommand.OpenDialer
        }
        if (matchesAny(text, listOf("open contacts", "contacts kholo", "show contacts", "contact list"))) {
            return ParsedCommand.OpenContacts
        }

        // Battery & device info
        if (matchesAny(text, listOf("battery", "charging", "charge level", "بیٹری"))) {
            return ParsedCommand.CheckBattery
        }
        if (matchesAny(text, listOf("device info", "phone info", "system status", "storage", "android version", "model"))) {
            return ParsedCommand.ShowDeviceInfo
        }

        // Media playback
        if (matchesAny(text, listOf("next song", "next track", "skip song", "agla gana"))) {
            return ParsedCommand.MediaControl(MediaAction.NEXT)
        }
        if (matchesAny(text, listOf("previous song", "previous track", "pichla gana"))) {
            return ParsedCommand.MediaControl(MediaAction.PREVIOUS)
        }
        if (matchesAny(text, listOf("pause music", "play music", "resume music", "gaana band", "gaana chalao", "play pause"))) {
            return ParsedCommand.MediaControl(MediaAction.PLAY_PAUSE)
        }

        // Open installed app ("YouTube kholo", "open YouTube", "launch WhatsApp")
        parseOpenApp(cleaned)?.let { return it }

        return ParsedCommand.None
    }

    private fun parseFlashlight(text: String): ParsedCommand? {
        val mentionsFlash = matchesAny(text, listOf("flashlight", "torch", "flash light", "ٹارچ", "فلیش"))
        if (!mentionsFlash) return null

        val percent = extractPercent(text)
        if (percent != null && percent > 0) {
            return ParsedCommand.ToggleFlashlight(enabled = true, brightnessPercent = percent)
        }
        val off = matchesAny(text, listOf("off", "band", "close", "disable", "bujha", "بند"))
        val on = matchesAny(text, listOf("on", "chalu", "chalao", "open", "enable", "jala", "آن", "چالو"))
        return when {
            off -> ParsedCommand.ToggleFlashlight(enabled = false)
            on -> ParsedCommand.ToggleFlashlight(enabled = true)
            else -> null
        }
    }

    private fun parseVolume(text: String): ParsedCommand? {
        val mentionsVolume = matchesAny(text, listOf("volume", "awaaz", "awaz", "sound level", "آواز"))
        if (!mentionsVolume) return null

        if (matchesAny(text, listOf("mute", "silent", "band", "zero", "0%"))) {
            return ParsedCommand.AdjustVolume(mute = true)
        }
        val percent = extractPercent(text)
        if (percent != null) {
            return ParsedCommand.AdjustVolume(absolutePercent = percent)
        }
        return when {
            matchesAny(text, listOf("up", "increase", "raise", "high", "tez", "zyada", "barha", "barh", "loud", "تیز", "زیادہ")) ->
                ParsedCommand.AdjustVolume(delta = 2)
            matchesAny(text, listOf("down", "decrease", "lower", "low", "kam", "dheema", "slow", "quiet", "کم")) ->
                ParsedCommand.AdjustVolume(delta = -2)
            else -> null
        }
    }

    private fun parseBrightness(text: String): ParsedCommand? {
        if (!matchesAny(text, listOf("brightness", "roshni"))) return null
        val percent = extractPercent(text) ?: return null
        return ParsedCommand.SetBrightness(percent)
    }

    private fun parseOpenApp(cleaned: String): ParsedCommand? {
        val enRegex = Regex("""^(?:open|launch|start)\s+(.+)$""", RegexOption.IGNORE_CASE)
        enRegex.find(cleaned)?.let { match ->
            val app = match.groupValues[1].replace(Regex("""(?i)\s+app$"""), "").trim()
            if (app.length in 2..40 && !app.contains("settings") && !app.contains("?")) {
                return ParsedCommand.OpenApp(app)
            }
        }
        val urRegex = Regex("""^(.+?)\s+(?:kholo|khol\s+do|open\s+karo|chalao|chala\s+do|کھولو)$""", RegexOption.IGNORE_CASE)
        urRegex.find(cleaned)?.let { match ->
            val app = match.groupValues[1].trim()
            if (app.length in 2..40 && !app.contains("setting", ignoreCase = true) && !app.contains("flashlight", ignoreCase = true)) {
                return ParsedCommand.OpenApp(app)
            }
        }
        return null
    }

    private fun parseCall(cleaned: String, text: String): ParsedCommand? {
        val enCall = Regex("""^(?:call|dial|phone)\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (enCall != null) {
            val target = enCall.groupValues[1].trim()
            if (target.isNotEmpty() && !target.equals("dialer", ignoreCase = true)) {
                return ParsedCommand.CallContact(target)
            }
        }
        val urCall = Regex("""^(.+?)\s+ko\s+(?:call\s+karo|call\s+karna\s+hai|call\s+lagao|phone\s+karo|call)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (urCall != null) {
            return ParsedCommand.CallContact(urCall.groupValues[1].trim())
        }
        if (text.contains("call ") && text.contains("ko call")) {
            val target = cleaned.substringBefore("ko call").trim()
            if (target.isNotEmpty()) return ParsedCommand.CallContact(target)
        }
        return null
    }

    private fun parseWhatsApp(cleaned: String): ParsedCommand? {
        if (!cleaned.contains("whatsapp", ignoreCase = true) && !cleaned.contains("واٹس ایپ")) return null
        if (cleaned.trim().equals("open whatsapp", ignoreCase = true) ||
            cleaned.trim().equals("whatsapp kholo", ignoreCase = true) ||
            cleaned.trim().equals("launch whatsapp", ignoreCase = true) ||
            cleaned.trim().equals("whatsapp", ignoreCase = true)
        ) {
            return null
        }

        // Roman Urdu with optional message: "Hussain ko WhatsApp message karo salam" / "Hussain ko WhatsApp par message bhejo ..."
        val urRegex = Regex(
            """^(.+?)\s+ko\s+(?:whatsapp|واٹس\s*ایپ)\s*(?:par|pe|mein|me)?\s*(?:message|msg|sms)?\s*(?:bhejo|bhej\s*do|karo|kar\s*do|send\s*karo|likho|karna\s*hai)(?:\s+(?:ke|keh|saying|:)?\s*(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        urRegex.find(cleaned)?.let { match ->
            val recipient = match.groupValues[1].trim()
            val message = match.groupValues[2].trim()
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // English: "send WhatsApp message to Hussain saying hello" / "send WhatsApp to Hussain"
        val enSendRegex = Regex(
            """^(?:send\s+)?(?:a\s+)?whatsapp(?:\s+(?:message|msg|text))?\s+to\s+(.+?)(?:\s+(?:saying|that|:)\s+(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        enSendRegex.find(cleaned)?.let { match ->
            val recipient = match.groupValues[1].trim()
            val message = match.groupValues[2].trim()
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // English: "message Hussain on WhatsApp saying hello" / "text Hussain on WhatsApp"
        val enMsgOnWaRegex = Regex(
            """^(?:send\s+)?(?:message|msg|text)\s+(.+?)\s+on\s+whatsapp(?:\s+(?:saying|that|:)\s+(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        enMsgOnWaRegex.find(cleaned)?.let { match ->
            val recipient = match.groupValues[1].trim()
            val message = match.groupValues[2].trim()
            if (recipient.isNotEmpty()) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = message)
            }
        }

        // Short form: "WhatsApp Hussain hello" / "WhatsApp Hussain: hello"
        val shortRegex = Regex(
            """^whatsapp\s+(?:message\s+)?([a-zA-Z0-9+]+)(?:[:\s]+(.+))?$""",
            RegexOption.IGNORE_CASE
        )
        shortRegex.find(cleaned)?.let { match ->
            val recipient = match.groupValues[1].trim()
            if (recipient.lowercase() !in setOf("kholo", "open", "on", "chat", "message", "app")) {
                return ParsedCommand.SendWhatsApp(recipient = recipient, message = match.groupValues[2].trim())
            }
        }

        return null
    }

    private fun parseSms(cleaned: String): ParsedCommand? {
        val enSms = Regex("""^(?:send\s+)?(?:sms|text|message)\s+(?:to\s+)?(.+?)\s+(?:saying|that|:)\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (enSms != null) {
            return ParsedCommand.SendSms(
                recipient = enSms.groupValues[1].trim(),
                message = enSms.groupValues[2].trim()
            )
        }
        val urSms = Regex("""^(.+?)\s+ko\s+(?:sms|message)\s+(?:bhejo|likho|send\s+karo)\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (urSms != null) {
            return ParsedCommand.SendSms(
                recipient = urSms.groupValues[1].trim(),
                message = urSms.groupValues[2].trim()
            )
        }
        return null
    }

    private fun parseShare(cleaned: String): ParsedCommand? {
        val match = Regex("""^share\s+(?:this|text)?\s*:?\s*(.+)$""", RegexOption.IGNORE_CASE).find(cleaned)
            ?: return null
        val text = match.groupValues[1].trim()
        return if (text.isNotEmpty()) ParsedCommand.ShareText(text) else null
    }

    private fun parseSaveMemory(cleaned: String, text: String): ParsedCommand? {
        val match = Regex("""^(?:remember|save\s+(?:this|to\s+memory|note)|yaad\s+rakho|note\s+karlo|note\s+karo)\s*(?:that|:)?\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned) ?: return null
        val content = match.groupValues[1].trim()
        if (content.length < 3) return null
        val category = when {
            matchesAny(text, listOf("prefer", "like", "favorite", "favourite", "pasand")) -> MemoryCategory.PREFERENCE
            matchesAny(text, listOf("task", "todo", "do ", "kaam")) -> MemoryCategory.TASK
            matchesAny(text, listOf("my name", "i live", "birthday", "mera naam")) -> MemoryCategory.FACT
            else -> MemoryCategory.NOTE
        }
        return ParsedCommand.SaveMemory(content, category)
    }

    private fun parseCalendar(cleaned: String, text: String, nowMillis: Long): ParsedCommand? {
        if (!matchesAny(text, listOf("calendar", "schedule meeting", "add event", "event bana"))) return null
        val title = cleaned
            .replace(Regex("""(?i)(add|create|schedule)?\s*(to\s+calendar|calendar\s+event|event|meeting)\s*(:|for|called)?"""), "")
            .trim()
            .ifEmpty { "JARVIS Event" }
        val startMillis = computeFutureTimeMillis(text, nowMillis, defaultOffsetMinutes = 60)
        return ParsedCommand.CreateCalendarEvent(title, startMillis)
    }

    private fun parseAlarmOrReminder(cleaned: String, text: String, nowMillis: Long): ParsedCommand? {
        val isAlarm = matchesAny(text, listOf("alarm", "الارم"))
        val isReminder = matchesAny(text, listOf("remind", "reminder", "yaad dila", "yaad karwa", "یاد دلا"))
        if (!isAlarm && !isReminder) return null

        val repeat = when {
            matchesAny(text, listOf("every day", "daily", "har roz", "rozana")) -> RepeatInterval.DAILY
            matchesAny(text, listOf("every week", "weekly", "har hafte")) -> RepeatInterval.WEEKLY
            else -> RepeatInterval.ONCE
        }

        val relativeMinutes = extractRelativeMinutes(text)
        val explicitTime = extractClockTime(text)

        if (isAlarm && explicitTime != null) {
            val label = cleaned
                .replace(Regex("""(?i)(set|laga\s+do|lagao|alarm|for|at|kal|subah|shaam|raat|morning|evening|tomorrow|daily|every\s+day|\d{1,2}(:\d{2})?\s*(am|pm)?|baje)"""), "")
                .trim()
                .ifEmpty { "JARVIS Alarm" }
            return ParsedCommand.SetAlarm(explicitTime.first, explicitTime.second, label)
        }

        if (isAlarm && explicitTime == null && matchesAny(text, listOf("kal subah", "tomorrow morning", "subah"))) {
            return ParsedCommand.SetAlarm(7, 0, "Morning Alarm")
        }

        val triggerAt = when {
            relativeMinutes != null -> nowMillis + relativeMinutes * 60_000L
            explicitTime != null -> computeClockTimeMillis(explicitTime.first, explicitTime.second, text, nowMillis)
            else -> computeFutureTimeMillis(text, nowMillis, defaultOffsetMinutes = 30)
        }

        val title = cleaned
            .replace(Regex("""(?i)(remind\s+me|set\s+(?:a\s+)?(?:reminder|alarm)|mujhe|yaad\s+dila\s+do|yaad\s+dila|in\s+\d+\s*(?:min|minute|minutes|hour|hours|hr|hrs)|after\s+\d+\s*(?:min|minute|minutes|hour|hours)|at\s+\d{1,2}(:\d{2})?\s*(?:am|pm)?|tomorrow|kal|subah|shaam|raat|daily|every\s+day|weekly|every\s+week|to\s+|for\s+|laga\s+do)"""), "")
            .trim()
            .replace(Regex("""\s+"""), " ")
            .ifEmpty { if (isAlarm) "JARVIS Alarm" else "JARVIS Reminder" }

        return ParsedCommand.CreateReminder(
            title = title,
            triggerAtMillis = triggerAt,
            repeatInterval = repeat,
            isAlarm = isAlarm
        )
    }

    private fun extractPercent(text: String): Int? {
        val match = Regex("""(\d{1,3})\s*%""").find(text)
            ?: Regex("""(?:to|set)\s+(\d{1,3})\b""").find(text)
        return match?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
    }

    private fun extractRelativeMinutes(text: String): Long? {
        Regex("""(?:in|after)\s+(\d{1,3})\s*(?:min|mins|minute|minutes)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()
        }
        Regex("""(\d{1,3})\s*(?:min|mins|minute|minutes)\s*(?:baad|mein)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()
        }
        Regex("""(?:in|after)\s+(\d{1,2})\s*(?:hour|hours|hr|hrs)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()?.times(60L)
        }
        Regex("""(\d{1,2})\s*(?:ghante|ghanta)\s*(?:baad|mein)""").find(text)?.let {
            return it.groupValues[1].toLongOrNull()?.times(60L)
        }
        return null
    }

    private fun extractClockTime(text: String): Pair<Int, Int>? {
        val match = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje)?\b""").find(text) ?: return null
        val rawHour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val suffix = match.groupValues[3]
        if (suffix.isEmpty() && match.groupValues[2].isEmpty()) return null
        if (rawHour !in 0..23 || minute !in 0..59) return null

        var hour = rawHour
        when {
            suffix == "pm" && hour in 1..11 -> hour += 12
            suffix == "am" && hour == 12 -> hour = 0
            (matchesAny(text, listOf("shaam", "evening", "raat", "night")) && hour in 1..11) -> hour += 12
        }
        return hour to minute
    }

    private fun computeClockTimeMillis(hour: Int, minute: Int, text: String, nowMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (matchesAny(text, listOf("tomorrow", "kal")) && cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        } else if (matchesAny(text, listOf("tomorrow", "kal"))) {
            val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            if (cal.get(Calendar.DAY_OF_YEAR) == nowCal.get(Calendar.DAY_OF_YEAR)) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        } else if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun computeFutureTimeMillis(text: String, nowMillis: Long, defaultOffsetMinutes: Int): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when {
            matchesAny(text, listOf("kal subah", "tomorrow morning")) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 7)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.timeInMillis
            }
            matchesAny(text, listOf("kal", "tomorrow")) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 9)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.timeInMillis
            }
            else -> nowMillis + defaultOffsetMinutes * 60_000L
        }
    }

    private fun matchesAny(text: String, phrases: List<String>): Boolean =
        phrases.any { text.contains(it) }
}
