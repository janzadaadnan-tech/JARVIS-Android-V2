package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.AppSettings
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.ConversationSession
import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.data.model.RepeatInterval
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.reminder.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class JarvisRepositoryRobolectricTest {

    @Test
    fun `app name resource is JARVIS`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("JARVIS", context.getString(R.string.app_name))
    }

    @Test
    fun `settings persist and enforce HTTPS worker URL`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JarvisRepository(context)
        repo.saveSettings(
            AppSettings(
                voiceOutputEnabled = false,
                customVoiceEnabled = false,
                voiceLanguage = VoiceLanguage.UR_PK,
                speechSpeed = 1.2f,
                speechPitch = 0.9f,
                oledBlackTheme = true,
                workerUrl = "http://bad-insecure-url.test"
            )
        )
        val loaded = repo.loadSettings()
        assertEquals(false, loaded.voiceOutputEnabled)
        assertEquals(false, loaded.customVoiceEnabled)
        assertEquals(VoiceLanguage.UR_PK, loaded.voiceLanguage)
        assertEquals(true, loaded.oledBlackTheme)
        assertEquals(JarvisConfig.DEFAULT_WORKER_URL, loaded.workerUrl)

        repo.saveSettings(
            AppSettings(workerUrl = "https://jarvis-ai-backend.adnanjazada.workers.dev/")
        )
        assertEquals(
            "https://jarvis-ai-backend.jarvisbackend.workers.dev",
            repo.loadSettings().workerUrl
        )
    }

    @Test
    fun `custom jarvis_voice mp3 resource exists in raw`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val stream = context.resources.openRawResource(R.raw.jarvis_voice)
        stream.use { input ->
            assertTrue(input.read() >= 0)
        }
    }

    @Test
    fun `conversations and memories persist and clear cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JarvisRepository(context)

        val session = ConversationSession(
            title = "Test Chat",
            messages = listOf(
                ChatMessage(
                    role = ChatRole.USER,
                    content = "Salam JARVIS",
                    audioClipKey = "jarvis_voice"
                )
            )
        )
        repo.saveSessions(listOf(session))
        val loadedSessions = repo.loadSessions()
        assertEquals(1, loadedSessions.size)
        assertEquals("Salam JARVIS", loadedSessions.first().messages.first().content)
        assertEquals("jarvis_voice", loadedSessions.first().messages.first().audioClipKey)

        val memory = MemoryItem(
            title = "Language",
            content = "User prefers Roman Urdu",
            category = MemoryCategory.PREFERENCE
        )
        repo.saveMemories(listOf(memory))
        assertEquals(1, repo.loadMemories().size)
        assertEquals("User prefers Roman Urdu", repo.loadMemories().first().content)

        repo.clearAllPrivateData()
        assertTrue(repo.loadSessions().isEmpty())
        assertTrue(repo.loadMemories().isEmpty())
    }

    @Test
    fun `reminder completion and recurring next trigger time work`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JarvisRepository(context)

        val past = System.currentTimeMillis() - 60_000L
        val daily = ReminderItem(
            id = "r1",
            title = "Morning Check",
            triggerAtMillis = past,
            repeatInterval = RepeatInterval.DAILY
        )
        repo.saveReminders(listOf(daily))
        val next = ReminderScheduler.nextTriggerTime(daily)
        assertTrue(next > System.currentTimeMillis())

        repo.markReminderCompleted("r1")
        assertTrue(repo.loadReminders().first().isCompleted)
    }
}
