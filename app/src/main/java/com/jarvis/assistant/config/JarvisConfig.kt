package com.jarvis.assistant.config

import com.jarvis.assistant.BuildConfig

object JarvisConfig {
    const val DEFAULT_WORKER_URL: String = BuildConfig.JARVIS_WORKER_URL
    const val CHAT_ENDPOINT: String = "/chat"
    const val TTS_ENDPOINT: String = "/tts"
    const val HEALTH_ENDPOINT: String = "/health"
    const val VISION_ENDPOINT: String = "/vision"
    const val INTEL_ENDPOINT: String = "/intel"

    const val CONNECT_TIMEOUT_MS: Int = 8_000
    const val READ_TIMEOUT_MS: Int = 28_000
    const val TTS_CONNECT_TIMEOUT_MS: Int = 6_000
    const val TTS_READ_TIMEOUT_MS: Int = 12_000
    const val MAX_HISTORY_MESSAGES: Int = 20
    const val MAX_MESSAGE_LENGTH: Int = 8_000
    const val MAX_MEMORY_CONTEXT_LENGTH: Int = 1_500
    const val MAX_TTS_TEXT_LENGTH: Int = 1_200
    const val MAX_TTS_AUDIO_BYTES: Int = 5 * 1024 * 1024
    const val MAX_VISION_BASE64_CHARS: Int = 4_200_000

    const val GITHUB_OWNER: String = "janzadaadnan-tech"
    const val GITHUB_REPO: String = "JARVIS-Android-V2"
    const val GITHUB_LATEST_RELEASE_URL: String =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val GITHUB_RELEASES_PAGE_URL: String =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
    const val UPDATE_CONNECT_TIMEOUT_MS: Int = 15_000
    const val UPDATE_READ_TIMEOUT_MS: Int = 60_000
    const val MAX_UPDATE_APK_BYTES: Long = 150L * 1024L * 1024L

    const val CHANNEL_LISTENING_ID: String = "jarvis_listening_channel"
    const val CHANNEL_REMINDERS_ID: String = "jarvis_reminders_channel"
    const val CHANNEL_SCREEN_CAPTURE_ID: String = "jarvis_screen_capture_channel"
    const val LISTENING_NOTIFICATION_ID: Int = 1001
    const val SCREEN_CAPTURE_NOTIFICATION_ID: Int = 1002

    const val SECURE_PREFS_NAME: String = "jarvis_secure_store"
    const val SETTINGS_PREFS_NAME: String = "jarvis_settings"
    const val KEYSTORE_ALIAS: String = "jarvis_master_aes_key"

    private val LEGACY_WORKER_URLS: Set<String> = setOf(
        "https://jarvis-ai-backend.adnanjazada.workers.dev"
    )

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

    fun resolveWorkerUrl(raw: String): String {
        val normalized = normalizeHttpsUrl(raw) ?: return DEFAULT_WORKER_URL
        val baseOnly = normalized
            .replace(Regex("""(?i)/(?:chat|tts|health|vision|intel)$"""), "")
            .trimEnd('/')
        val safeBase = normalizeHttpsUrl(baseOnly) ?: DEFAULT_WORKER_URL
        return if (safeBase.lowercase() in LEGACY_WORKER_URLS) {
            DEFAULT_WORKER_URL
        } else {
            safeBase
        }
    }
}
