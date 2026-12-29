package com.jarvis.assistant.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.ConversationSession
import com.jarvis.assistant.data.model.HudColorTheme
import com.jarvis.assistant.data.model.HudRingStyle
import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.data.model.RepeatInterval
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.security.SecureStore
import org.json.JSONArray
import org.json.JSONObject

class JarvisRepository(context: Context) {

    private val secureStore = SecureStore(context)
    private val settingsPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(JarvisConfig.SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)

    val isEncryptionHardwareBacked: Boolean
        get() = secureStore.isKeystoreActive()

    // region Settings
    fun loadSettings(): AppSettings {
        val langCode = settingsPrefs.getString(KEY_VOICE_LANG, VoiceLanguage.EN_US.code)
        val lang = VoiceLanguage.entries.firstOrNull { it.code == langCode } ?: VoiceLanguage.EN_US
        val rawUrl = settingsPrefs.getString(KEY_WORKER_URL, JarvisConfig.DEFAULT_WORKER_URL)
            ?: JarvisConfig.DEFAULT_WORKER_URL
        val safeUrl = JarvisConfig.resolveWorkerUrl(rawUrl)
        val themeName = settingsPrefs.getString(KEY_HUD_COLOR_THEME, HudColorTheme.CYAN_BLUE.name)
        val hudTheme = HudColorTheme.entries.firstOrNull { it.name == themeName } ?: HudColorTheme.CYAN_BLUE
        val ringName = settingsPrefs.getString(KEY_HUD_RING_STYLE, HudRingStyle.CLASSIC_ARC.name)
        val ringStyle = HudRingStyle.entries.firstOrNull { it.name == ringName } ?: HudRingStyle.CLASSIC_ARC
        return AppSettings(
            voiceOutputEnabled = settingsPrefs.getBoolean(KEY_VOICE_ENABLED, true),
            customVoiceEnabled = settingsPrefs.getBoolean(KEY_CUSTOM_VOICE_ENABLED, true),
            voiceLanguage = lang,
            speechSpeed = settingsPrefs.getFloat(KEY_SPEECH_SPEED, 1.0f).coerceIn(0.6f, 1.6f),
            speechPitch = settingsPrefs.getFloat(KEY_SPEECH_PITCH, 1.0f).coerceIn(0.7f, 1.4f),
            continuousListeningEnabled = settingsPrefs.getBoolean(KEY_CONTINUOUS_LISTEN, false),
            wakeWordEnabled = settingsPrefs.getBoolean(KEY_WAKE_WORD_ENABLED, true),
            wakeSoundFeedbackEnabled = settingsPrefs.getBoolean(KEY_WAKE_SOUND_FEEDBACK, true),
            oledBlackTheme = settingsPrefs.getBoolean(KEY_OLED_THEME, false),
            notificationsEnabled = settingsPrefs.getBoolean(KEY_NOTIFICATIONS, true),
            workerUrl = safeUrl,
            hudColorTheme = hudTheme,
            hudRingStyle = ringStyle,
            animatedEffectsEnabled = settingsPrefs.getBoolean(KEY_ANIMATED_EFFECTS, true),
            lowPowerMode = settingsPrefs.getBoolean(KEY_LOW_POWER_MODE, false),
            bootSequenceEnabled = settingsPrefs.getBoolean(KEY_BOOT_SEQUENCE, true),
            soundEffectsEnabled = settingsPrefs.getBoolean(KEY_SOUND_FX_ENABLED, true),
            soundEffectsVolume = settingsPrefs.getFloat(KEY_SOUND_FX_VOLUME, 0.65f).coerceIn(0f, 1f),
            preferReactorOnDashboard = settingsPrefs.getBoolean(KEY_PREFER_REACTOR, true),
            startWithFace = settingsPrefs.getBoolean(KEY_START_WITH_FACE, true)
        )
    }

    fun saveSettings(settings: AppSettings) {
        val safeUrl = JarvisConfig.resolveWorkerUrl(settings.workerUrl)
        settingsPrefs.edit()
            .putBoolean(KEY_VOICE_ENABLED, settings.voiceOutputEnabled)
            .putBoolean(KEY_CUSTOM_VOICE_ENABLED, settings.customVoiceEnabled)
            .putString(KEY_VOICE_LANG, settings.voiceLanguage.code)
            .putFloat(KEY_SPEECH_SPEED, settings.speechSpeed.coerceIn(0.6f, 1.6f))
            .putFloat(KEY_SPEECH_PITCH, settings.speechPitch.coerceIn(0.7f, 1.4f))
            .putBoolean(KEY_CONTINUOUS_LISTEN, settings.continuousListeningEnabled)
            .putBoolean(KEY_WAKE_WORD_ENABLED, settings.wakeWordEnabled)
            .putBoolean(KEY_WAKE_SOUND_FEEDBACK, settings.wakeSoundFeedbackEnabled)
            .putBoolean(KEY_OLED_THEME, settings.oledBlackTheme)
            .putBoolean(KEY_NOTIFICATIONS, settings.notificationsEnabled)
            .putString(KEY_WORKER_URL, safeUrl)
            .putString(KEY_HUD_COLOR_THEME, settings.hudColorTheme.name)
            .putString(KEY_HUD_RING_STYLE, settings.hudRingStyle.name)
            .putBoolean(KEY_ANIMATED_EFFECTS, settings.animatedEffectsEnabled)
            .putBoolean(KEY_LOW_POWER_MODE, settings.lowPowerMode)
            .putBoolean(KEY_BOOT_SEQUENCE, settings.bootSequenceEnabled)
            .putBoolean(KEY_SOUND_FX_ENABLED, settings.soundEffectsEnabled)
            .putFloat(KEY_SOUND_FX_VOLUME, settings.soundEffectsVolume.coerceIn(0f, 1f))
            .putBoolean(KEY_PREFER_REACTOR, settings.preferReactorOnDashboard)
            .putBoolean(KEY_START_WITH_FACE, settings.startWithFace)
            .apply()
    }
    // endregion

    // region Conversations
    fun loadSessions(): List<ConversationSession> {
        val raw = secureStore.getString(KEY_SESSIONS) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val msgsArr = obj.optJSONArray("messages") ?: JSONArray()
                    val messages = buildList {
                        for (j in 0 until msgsArr.length()) {
                            val m = msgsArr.getJSONObject(j)
                            val role = if (m.optString("role") == ChatRole.ASSISTANT.apiValue) {
                                ChatRole.ASSISTANT
                            } else {
                                ChatRole.USER
                            }
                            add(
                                ChatMessage(
                                    id = m.optString("id"),
                                    role = role,
                                    content = m.optString("content"),
                                    timestamp = m.optLong("timestamp"),
                                    isError = m.optBoolean("isError", false),
                                    statusNote = if (!m.isNull("statusNote")) m.optString("statusNote").takeIf { it.isNotBlank() } else null,
                                    audioClipKey = if (!m.isNull("audioClipKey")) m.optString("audioClipKey").takeIf { it.isNotBlank() } else null
                                )
                            )
                        }
                    }
                    add(
                        ConversationSession(
                            id = obj.optString("id"),
                            title = obj.optString("title", "Conversation"),
                            messages = messages,
                            updatedAt = obj.optLong("updatedAt")
                        )
                    )
                }
            }.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSessions(sessions: List<ConversationSession>) {
        val trimmed = sessions.sortedByDescending { it.updatedAt }.take(MAX_SAVED_SESSIONS)
        val array = JSONArray()
        trimmed.forEach { session ->
            val obj = JSONObject().apply {
                put("id", session.id)
                put("title", session.title.take(80))
                put("updatedAt", session.updatedAt)
                val msgs = JSONArray()
                session.messages.takeLast(MAX_MESSAGES_PER_SESSION).forEach { msg ->
                    msgs.put(JSONObject().apply {
                        put("id", msg.id)
                        put("role", msg.role.apiValue)
                        put("content", msg.content)
                        put("timestamp", msg.timestamp)
                        put("isError", msg.isError)
                        msg.statusNote?.let { put("statusNote", it) }
                        msg.audioClipKey?.let { put("audioClipKey", it) }
                    })
                }
                put("messages", msgs)
            }
            array.put(obj)
        }
        secureStore.putString(KEY_SESSIONS, array.toString())
    }

    fun clearSessions() {
        secureStore.remove(KEY_SESSIONS)
    }
    // endregion

    // region Memories
    fun loadMemories(): List<MemoryItem> {
        val raw = secureStore.getString(KEY_MEMORIES) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val categoryName = obj.optString("category", MemoryCategory.NOTE.name)
                    val category = MemoryCategory.entries.firstOrNull { it.name == categoryName }
                        ?: MemoryCategory.NOTE
                    add(
                        MemoryItem(
                            id = obj.optString("id"),
                            title = obj.optString("title"),
                            content = obj.optString("content"),
                            category = category,
                            createdAt = obj.optLong("createdAt")
                        )
                    )
                }
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveMemories(memories: List<MemoryItem>) {
        val array = JSONArray()
        memories.sortedByDescending { it.createdAt }.take(MAX_MEMORIES).forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title.take(100))
                put("content", item.content.take(2000))
                put("category", item.category.name)
                put("createdAt", item.createdAt)
            })
        }
        secureStore.putString(KEY_MEMORIES, array.toString())
    }

    fun clearMemories() {
        secureStore.remove(KEY_MEMORIES)
    }
    // endregion

    // region Reminders
    fun loadReminders(): List<ReminderItem> {
        val raw = secureStore.getString(KEY_REMINDERS) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val repeatName = obj.optString("repeatInterval", RepeatInterval.ONCE.name)
                    val repeat = RepeatInterval.entries.firstOrNull { it.name == repeatName }
                        ?: RepeatInterval.ONCE
                    add(
                        ReminderItem(
                            id = obj.optString("id"),
                            title = obj.optString("title"),
                            notes = obj.optString("notes"),
                            triggerAtMillis = obj.optLong("triggerAtMillis"),
                            repeatInterval = repeat,
                            isAlarm = obj.optBoolean("isAlarm", false),
                            isCompleted = obj.optBoolean("isCompleted", false),
                            createdAt = obj.optLong("createdAt")
                        )
                    )
                }
            }.sortedBy { it.triggerAtMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveReminders(reminders: List<ReminderItem>) {
        val array = JSONArray()
        reminders.sortedBy { it.triggerAtMillis }.take(MAX_REMINDERS).forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title.take(140))
                put("notes", item.notes.take(500))
                put("triggerAtMillis", item.triggerAtMillis)
                put("repeatInterval", item.repeatInterval.name)
                put("isAlarm", item.isAlarm)
                put("isCompleted", item.isCompleted)
                put("createdAt", item.createdAt)
            })
        }
        secureStore.putString(KEY_REMINDERS, array.toString())
    }

    fun markReminderCompleted(reminderId: String) {
        val updated = loadReminders().map {
            if (it.id == reminderId) it.copy(isCompleted = true) else it
        }
        saveReminders(updated)
    }

    fun clearAllPrivateData() {
        secureStore.remove(KEY_SESSIONS)
        secureStore.remove(KEY_MEMORIES)
        secureStore.remove(KEY_REMINDERS)
    }
    // endregion

    // region Evolution Preferences & Encrypted Smart Home
    fun loadWeatherCity(): String = settingsPrefs.getString(KEY_WEATHER_CITY, "").orEmpty()

    fun saveWeatherCity(city: String) {
        settingsPrefs.edit().putString(KEY_WEATHER_CITY, city.trim().take(80)).apply()
    }

    fun loadVoiceStyleName(): String =
        settingsPrefs.getString(KEY_VOICE_STYLE, "PROFESSIONAL") ?: "PROFESSIONAL"

    fun saveVoiceStyleName(styleName: String) {
        settingsPrefs.edit().putString(KEY_VOICE_STYLE, styleName).apply()
    }

    fun loadAutoToneEnabled(): Boolean = settingsPrefs.getBoolean(KEY_AUTO_TONE, true)

    fun saveAutoToneEnabled(enabled: Boolean) {
        settingsPrefs.edit().putBoolean(KEY_AUTO_TONE, enabled).apply()
    }

    fun loadSmartHomeUrl(): String = secureStore.getString(KEY_SMART_HOME_URL).orEmpty()

    fun loadSmartHomeToken(): String = secureStore.getString(KEY_SMART_HOME_TOKEN).orEmpty()

    fun saveSmartHomeConfig(serverUrl: String, token: String) {
        val cleanUrl = serverUrl.trim()
        val cleanToken = token.trim()
        if (cleanUrl.isEmpty()) {
            secureStore.remove(KEY_SMART_HOME_URL)
        } else {
            secureStore.putString(KEY_SMART_HOME_URL, cleanUrl)
        }
        if (cleanToken.isNotEmpty()) {
            secureStore.putString(KEY_SMART_HOME_TOKEN, cleanToken)
        }
    }

    fun clearSmartHomeConfig() {
        secureStore.remove(KEY_SMART_HOME_URL)
        secureStore.remove(KEY_SMART_HOME_TOKEN)
    }
    // endregion

    companion object {
        private const val KEY_VOICE_ENABLED = "voice_enabled"
        private const val KEY_CUSTOM_VOICE_ENABLED = "custom_voice_enabled"
        private const val KEY_VOICE_LANG = "voice_language"
        private const val KEY_SPEECH_SPEED = "speech_speed"
        private const val KEY_SPEECH_PITCH = "speech_pitch"
        private const val KEY_CONTINUOUS_LISTEN = "continuous_listen"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_WAKE_SOUND_FEEDBACK = "wake_sound_feedback"
        private const val KEY_OLED_THEME = "oled_theme"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_WORKER_URL = "worker_url"
        private const val KEY_HUD_COLOR_THEME = "hud_color_theme"
        private const val KEY_HUD_RING_STYLE = "hud_ring_style"
        private const val KEY_ANIMATED_EFFECTS = "animated_effects_enabled"
        private const val KEY_LOW_POWER_MODE = "low_power_mode"
        private const val KEY_BOOT_SEQUENCE = "boot_sequence_enabled"
        private const val KEY_SOUND_FX_ENABLED = "sound_effects_enabled"
        private const val KEY_SOUND_FX_VOLUME = "sound_effects_volume"
        private const val KEY_PREFER_REACTOR = "prefer_reactor_dashboard"
        private const val KEY_START_WITH_FACE = "start_with_face"

        private const val KEY_SESSIONS = "encrypted_sessions"
        private const val KEY_MEMORIES = "encrypted_memories"
        private const val KEY_REMINDERS = "encrypted_reminders"
        private const val KEY_SMART_HOME_URL = "smart_home_url"
        private const val KEY_SMART_HOME_TOKEN = "smart_home_token"
        private const val KEY_WEATHER_CITY = "weather_city"
        private const val KEY_VOICE_STYLE = "voice_style"
        private const val KEY_AUTO_TONE = "auto_tone_enabled"

        private const val MAX_SAVED_SESSIONS = 30
        private const val MAX_MESSAGES_PER_SESSION = 60
        private const val MAX_MEMORIES = 200
        private const val MAX_REMINDERS = 200
    }
}
