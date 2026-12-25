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
    EN_US("en-US", "English (US)", "EN", "en"),
    UR_PK("ur-PK", "Urdu (Pakistan)", "UR", "ur"),
    ROMAN_URDU("ur-Latn", "Roman Urdu", "ROM", "roman-ur"),
    HI_IN("hi-IN", "Hindi (India)", "HI", "hi")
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
    val workerUrl: String = com.jarvis.assistant.config.JarvisConfig.DEFAULT_WORKER_URL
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
