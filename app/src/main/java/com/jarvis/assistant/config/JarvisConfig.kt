package com.jarvis.assistant.config

import com.jarvis.assistant.BuildConfig

object JarvisConfig {
    const val DEFAULT_WORKER_URL: String = BuildConfig.JARVIS_WORKER_URL
    const val CHAT_ENDPOINT: String = "/chat"
    const val HEALTH_ENDPOINT: String = "/health"

    const val CONNECT_TIMEOUT_MS: Int = 15_000
    const val READ_TIMEOUT_MS: Int = 30_000
    const val MAX_HISTORY_MESSAGES: Int = 20
    const val MAX_MESSAGE_LENGTH: Int = 8_000
    const val MAX_MEMORY_CONTEXT_LENGTH: Int = 1_500

    const val CHANNEL_LISTENING_ID: String = "jarvis_listening_channel"
    const val CHANNEL_REMINDERS_ID: String = "jarvis_reminders_channel"
    const val LISTENING_NOTIFICATION_ID: Int = 1001

    const val SECURE_PREFS_NAME: String = "jarvis_secure_store"
    const val SETTINGS_PREFS_NAME: String = "jarvis_settings"
    const val KEYSTORE_ALIAS: String = "jarvis_master_aes_key"

    fun normalizeHttpsUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        return try {
            val uri = java.net.URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (scheme != "https" || host.isBlank()) return null
            trimmed
        } catch (_: Exception) {
            null
        }
    }
}
