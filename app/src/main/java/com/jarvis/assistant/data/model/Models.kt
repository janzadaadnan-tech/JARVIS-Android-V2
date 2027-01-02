package com.jarvis.assistant.data.model

import java.util.UUID

enum class ChatRole(val apiValue: String) {
    USER("user"),
    ASSISTANT("assistant")
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
    val statusNote: String? = null,
    val audioClipKey: String? = null
)

data class ConversationSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Conversation",
    val messages: List<ChatMessage> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    NOTE("Note"),
    TASK("Task"),
    FACT("Personal")
}

data class MemoryItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val category: MemoryCategory = MemoryCategory.NOTE,
    val createdAt: Long = System.currentTimeMillis()
)

enum class RepeatInterval(val label: String) {
    ONCE("One-time"),
    DAILY("Daily"),
    WEEKLY("Weekly")
}

data class ReminderItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val notes: String = "",
    val triggerAtMillis: Long,
    val repeatInterval: RepeatInterval = RepeatInterval.ONCE,
    val isAlarm: Boolean = false,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

enum class VoiceLanguage(
    val code: String,
    val label: String,
    val shortLabel: String,
    val apiCode: String
) {
    AUTO("auto", "Auto Detect", "AUTO", "auto"),
    EN_US("en-US", "English", "ENGLISH", "en"),
    UR_PK("ur-PK", "Urdu (Pakistan)", "UR", "ur"),
    // User-facing name is ROMAN ENGLISH (Latin-script Roman Urdu). Enum id kept for persistence.
    ROMAN_URDU("ur-Latn", "Roman English", "ROMAN ENGLISH", "roman-ur"),
    HI_IN("hi-IN", "Hindi (India)", "HI", "hi");

    companion object {
        /** Exactly two user-facing modes: ENGLISH and ROMAN ENGLISH. */
        val selectableModes: List<VoiceLanguage> = listOf(EN_US, ROMAN_URDU)

        fun coerceToSelectable(language: VoiceLanguage): VoiceLanguage = when (language) {
            EN_US -> EN_US
            ROMAN_URDU, UR_PK, HI_IN, AUTO -> ROMAN_URDU
        }
    }
}

enum class AssistantStatus(val label: String) {
    ONLINE("SYSTEM ONLINE"),
    STANDBY("HANDS-FREE STANDBY"),
    LISTENING("LISTENING"),
    PROCESSING("PROCESSING"),
    SPEAKING("SPEAKING"),
    OFFLINE("OFFLINE"),
    ERROR("CONNECTION ISSUE")
}

enum class JarvisTab(val label: String) {
    CHAT("Assistant"),
    CONTROLS("Controls"),
    MEMORY("Memory"),
    TASKS("Tasks"),
    SETTINGS("Settings")
}

enum class VoicePlaybackSource(val label: String) {
    NONE(""),
    CUSTOM_MP3("ElevenLabs Local MP3"),
    ELEVENLABS_TTS("ElevenLabs Voice"),
    SYSTEM_TTS("Android TTS")
}

enum class HudColorTheme(
    val label: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val accentGlowHex: Long,
    val deepBgHex: Long,
    val surfaceHex: Long,
    val surfaceElevatedHex: Long,
    val borderHex: Long
) {
    CYAN_BLUE(
        label = "Cyan-Blue",
        primaryHex = 0xFF00E5FF,
        secondaryHex = 0xFF38BDF8,
        accentGlowHex = 0xFF67E8F9,
        deepBgHex = 0xFF030914,
        surfaceHex = 0xFF081426,
        surfaceElevatedHex = 0xFF0E2038,
        borderHex = 0xFF193C62
    ),
    DEEP_INDIGO(
        label = "Deep Indigo",
        primaryHex = 0xFF60A5FA,
        secondaryHex = 0xFF818CF8,
        accentGlowHex = 0xFFA5B4FC,
        deepBgHex = 0xFF040714,
        surfaceHex = 0xFF0B1126,
        surfaceElevatedHex = 0xFF131B3A,
        borderHex = 0xFF283568
    ),
    MARK_GOLD(
        label = "Mark Gold",
        primaryHex = 0xFFF5B041,
        secondaryHex = 0xFF00E5FF,
        accentGlowHex = 0xFFFFD54F,
        deepBgHex = 0xFF0A0804,
        surfaceHex = 0xFF14110A,
        surfaceElevatedHex = 0xFF211A0E,
        borderHex = 0xFF4A3818
    ),
    CRIMSON_RED(
        label = "Crimson Red",
        primaryHex = 0xFFFB566B,
        secondaryHex = 0xFFFF8A5B,
        accentGlowHex = 0xFFFF8FA3,
        deepBgHex = 0xFF0B0406,
        surfaceHex = 0xFF170B0F,
        surfaceElevatedHex = 0xFF241118,
        borderHex = 0xFF4F202D
    )
}

enum class HudRingStyle(val label: String) {
    CLASSIC_ARC("Classic Arc"),
    DUAL_GYRO("Dual Gyro"),
    TACTICAL("Tactical")
}

data class AppSettings(
    val voiceOutputEnabled: Boolean = true,
    val customVoiceEnabled: Boolean = true,
    val voiceLanguage: VoiceLanguage = VoiceLanguage.EN_US,
    val speechSpeed: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val continuousListeningEnabled: Boolean = false,
    val wakeWordEnabled: Boolean = true,
    val wakeSoundFeedbackEnabled: Boolean = true,
    val oledBlackTheme: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val workerUrl: String = com.jarvis.assistant.config.JarvisConfig.DEFAULT_WORKER_URL,
    val hudColorTheme: HudColorTheme = HudColorTheme.CYAN_BLUE,
    val hudRingStyle: HudRingStyle = HudRingStyle.CLASSIC_ARC,
    val animatedEffectsEnabled: Boolean = true,
    val lowPowerMode: Boolean = false,
    val bootSequenceEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
    val soundEffectsVolume: Float = 0.65f,
    val preferReactorOnDashboard: Boolean = true
)

data class DeviceInfo(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val chargingSource: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val totalStorageGb: Double,
    val freeStorageGb: Double,
    val networkStatus: String,
    val isOnline: Boolean
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

sealed class PhoneActionResult {
    data class Success(val message: String) : PhoneActionResult()
    data class NeedsPermission(val permission: String, val message: String) : PhoneActionResult()
    data class Failed(val message: String) : PhoneActionResult()
    data class RequiresConfirmation(val confirmation: PendingConfirmation) : PhoneActionResult()
}

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String,
    val normalizedPhone: String
)

sealed class PendingConfirmation {
    abstract val title: String
    abstract val description: String

    data class PhoneCall(
        val contactLabel: String,
        val phoneNumber: String
    ) : PendingConfirmation() {
        override val title: String = "Confirm Phone Call"
        override val description: String = "Place a call to $contactLabel ($phoneNumber)?"
    }

    data class PrepareSms(
        val recipientLabel: String,
        val phoneNumber: String,
        val messageBody: String
    ) : PendingConfirmation() {
        override val title: String = "Confirm SMS Message"
        override val description: String =
            "Open your SMS app to send \"$messageBody\" to $recipientLabel${if (phoneNumber.isNotBlank()) " ($phoneNumber)" else ""}?"
    }

    data class SelectWhatsAppContact(
        val query: String,
        val matches: List<ContactMatch>,
        val messageBody: String
    ) : PendingConfirmation() {
        override val title: String = "Choose WhatsApp Contact"
        override val description: String =
            "Multiple contacts matched \"$query\". Select the person you want to message in WhatsApp."
    }

    data class SendWhatsApp(
        val recipientLabel: String,
        val phoneNumber: String,
        val messageBody: String
    ) : PendingConfirmation() {
        override val title: String = "Review WhatsApp Message"
        override val description: String = if (phoneNumber.isNotBlank()) {
            "JARVIS will open WhatsApp chat for $recipientLabel (+$phoneNumber) with your message prefilled. You must review and tap Send in WhatsApp."
        } else {
            "JARVIS will open WhatsApp with your message ready so you can pick the recipient and tap Send manually."
        }
    }

    data class CreateCalendarEvent(
        val eventTitle: String,
        val startMillis: Long,
        val endMillis: Long,
        val descriptionText: String
    ) : PendingConfirmation() {
        override val title: String = "Create Calendar Event"
        override val description: String = "Open Calendar to add \"$eventTitle\"?"
    }

    data class SaveMemory(
        val memoryTitle: String,
        val memoryContent: String,
        val category: MemoryCategory
    ) : PendingConfirmation() {
        override val title: String = "Save to JARVIS Memory?"
        override val description: String =
            "Do you approve saving this encrypted locally on your device?\n\n\"$memoryContent\""
    }

    data object ClearHistory : PendingConfirmation() {
        override val title: String = "Clear Conversation History?"
        override val description: String = "All saved JARVIS chat sessions will be permanently removed from this device."
    }

    data object ClearMemory : PendingConfirmation() {
        override val title: String = "Clear All Saved Memory?"
        override val description: String = "All personal notes, preferences, and approved memories will be wiped permanently."
    }
}
