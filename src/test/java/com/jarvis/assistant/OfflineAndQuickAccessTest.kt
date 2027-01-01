package com.jarvis.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.data.model.MemoryCategory
import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.OfflineAssistantEngine
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.quickaccess.JarvisAppWidgetProvider
import com.jarvis.assistant.quickaccess.JarvisQuickAccess
import com.jarvis.assistant.quickaccess.JarvisQuickTileService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfflineAndQuickAccessTest {

    private fun fixedTime(hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 23, hour, minute, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun sampleDeviceInfo() = DeviceInfo(
        batteryPercent = 82,
        isCharging = false,
        chargingSource = "Battery",
        manufacturer = "Google",
        model = "Pixel",
        androidVersion = "15",
        sdkInt = 35,
        totalStorageGb = 128.0,
        freeStorageGb = 64.0,
        networkStatus = "Offline",
        isOnline = false
    )

    @Test
    fun `morning briefing includes greeting battery tasks and memory count`() {
        val now = fixedTime(8, 30)
        val overdue = ReminderItem(
            id = "overdue",
            title = "Pay electricity bill",
            triggerAtMillis = now - 30 * 60_000L
        )
        val laterToday = ReminderItem(
            id = "later",
            title = "Call Hussain",
            triggerAtMillis = now + 2 * 60 * 60_000L
        )
        val completed = ReminderItem(
            id = "done",
            title = "Completed task",
            triggerAtMillis = now - 60_000L,
            isCompleted = true
        )
        val memory = MemoryItem(
            title = "Coffee",
            content = "Black coffee",
            category = MemoryCategory.PREFERENCE
        )

        val briefing = OfflineAssistantEngine.buildMorningBriefing(
            deviceInfo = sampleDeviceInfo(),
            reminders = listOf(laterToday, overdue, completed),
            memories = listOf(memory),
            nowMillis = now
        )

        assertTrue(briefing.contains("Good morning!"))
        assertTrue(briefing.contains("82% (Battery)"))
        assertTrue(briefing.contains("Offline"))
        assertTrue(briefing.contains("2 pending"))
        assertTrue(briefing.contains("1 due later today"))
        assertTrue(briefing.contains("1 overdue"))
        assertTrue(briefing.contains("Pay electricity bill"))
        assertTrue(briefing.contains("1 saved note"))
    }

    @Test
    fun `morning briefing handles empty reminders cleanly`() {
        val briefing = OfflineAssistantEngine.buildMorningBriefing(
            deviceInfo = null,
            reminders = emptyList(),
            memories = emptyList(),
            nowMillis = fixedTime(14, 0)
        )
        assertTrue(briefing.contains("Good afternoon!"))
        assertTrue(briefing.contains("all caught up"))
    }

    @Test
    fun `evaluateSimpleMath supports valid expressions and rejects unsafe or invalid ones`() {
        assertEquals("46", OfflineAssistantEngine.evaluateSimpleMath("12 + 34"))
        assertEquals("14", OfflineAssistantEngine.evaluateSimpleMath("2 + 3 * 4"))
        assertEquals("20", OfflineAssistantEngine.evaluateSimpleMath("(2 + 3) * 4"))
        assertEquals("48", OfflineAssistantEngine.evaluateSimpleMath("what is 12 x 4"))
        assertEquals("2.5", OfflineAssistantEngine.evaluateSimpleMath("calculate 5 ÷ 2"))
        assertEquals("-3", OfflineAssistantEngine.evaluateSimpleMath("-5 + 2"))
        assertEquals("1", OfflineAssistantEngine.evaluateSimpleMath("10 % 3"))

        assertNull(OfflineAssistantEngine.evaluateSimpleMath("10 / 0"))
        assertNull(OfflineAssistantEngine.evaluateSimpleMath("10 % 0"))
        assertNull(OfflineAssistantEngine.evaluateSimpleMath("(2 + 3"))
        assertNull(OfflineAssistantEngine.evaluateSimpleMath("2 ++ 3"))
        assertNull(OfflineAssistantEngine.evaluateSimpleMath("+923001234567"))
        assertNull(OfflineAssistantEngine.evaluateSimpleMath("hello world"))
    }

    @Test
    fun `tryOfflineReply handles greetings tasks memories help math and passes through general queries`() {
        val now = fixedTime(9, 0)
        val reminders = listOf(ReminderItem(id = "r1", title = "Standup", triggerAtMillis = now + 3_600_000L))
        val memories = listOf(MemoryItem(title = "City", content = "Lahore", category = MemoryCategory.FACT))

        assertTrue(OfflineAssistantEngine.tryOfflineReply("Assalamualaikum!", sampleDeviceInfo(), reminders, memories, now)!!.contains("Offline reply"))
        assertTrue(OfflineAssistantEngine.tryOfflineReply("kaise ho", sampleDeviceInfo(), reminders, memories, now)!!.contains("Offline reply"))
        assertTrue(OfflineAssistantEngine.tryOfflineReply("my tasks", sampleDeviceInfo(), reminders, memories, now)!!.contains("Standup"))
        assertTrue(OfflineAssistantEngine.tryOfflineReply("my memories", sampleDeviceInfo(), reminders, memories, now)!!.contains("1 saved encrypted memory"))
        assertTrue(OfflineAssistantEngine.tryOfflineReply("help", sampleDeviceInfo(), reminders, memories, now)!!.contains("Morning briefing"))
        assertTrue(OfflineAssistantEngine.tryOfflineReply("15 * 4", sampleDeviceInfo(), reminders, memories, now)!!.contains("60"))
        assertTrue(OfflineAssistantEngine.tryOfflineReply("give me aaj ka plan", sampleDeviceInfo(), reminders, memories, now)!!.contains("JARVIS briefing"))

        assertNull(OfflineAssistantEngine.tryOfflineReply("Explain quantum entanglement in detail", sampleDeviceInfo(), reminders, memories, now))
    }

    @Test
    fun `parser routes morning briefing and math expressions locally`() {
        assertEquals(ParsedCommand.MorningBriefing, NaturalCommandParser.parse("Jarvis, morning briefing"))
        assertEquals(ParsedCommand.MorningBriefing, NaturalCommandParser.parse("Good morning"))
        assertEquals(ParsedCommand.MorningBriefing, NaturalCommandParser.parse("aaj ka plan"))

        val calc = NaturalCommandParser.parse("Jarvis what is 25 * 4")
        assertTrue(calc is ParsedCommand.Calculate)
        assertEquals("what is 25 * 4", (calc as ParsedCommand.Calculate).expression)

        assertEquals(ParsedCommand.None, NaturalCommandParser.parse("Write a poem about the ocean"))
    }

    @Test
    fun `quick access launch intent targets MainActivity with expected flags and extra`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = JarvisQuickAccess.buildLaunchIntent(context, JarvisQuickAccess.ACTION_MORNING_BRIEFING)

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(
            JarvisQuickAccess.ACTION_MORNING_BRIEFING,
            intent.getStringExtra(JarvisQuickAccess.EXTRA_LAUNCH_ACTION)
        )
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
    }

    @Test
    fun `quick settings tile and widget resources and manifest entries are present`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Ask JARVIS", context.getString(R.string.qs_tile_label))
        assertEquals("Speak", context.getString(R.string.widget_action_speak))
        assertEquals("Brief", context.getString(R.string.widget_action_brief))
        assertEquals("Controls", context.getString(R.string.widget_action_controls))

        val pm = context.packageManager
        val tileInfo = pm.getServiceInfo(ComponentName(context, JarvisQuickTileService::class.java), 0)
        assertNotNull(tileInfo)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tileInfo.permission)

        val widgetInfo = pm.getReceiverInfo(ComponentName(context, JarvisAppWidgetProvider::class.java), 0)
        assertNotNull(widgetInfo)
    }
}
