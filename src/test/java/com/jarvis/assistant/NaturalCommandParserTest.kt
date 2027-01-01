package com.jarvis.assistant

import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.SystemSettingType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalCommandParserTest {

    @Test
    fun `parses flashlight commands in English and Roman Urdu`() {
        val onCmd = NaturalCommandParser.parse("JARVIS flashlight on")
        assertTrue(onCmd is ParsedCommand.ToggleFlashlight)
        assertTrue((onCmd as ParsedCommand.ToggleFlashlight).enabled)

        val offCmd = NaturalCommandParser.parse("torch band karo")
        assertTrue(offCmd is ParsedCommand.ToggleFlashlight)
        assertEquals(false, (offCmd as ParsedCommand.ToggleFlashlight).enabled)

        val brightCmd = NaturalCommandParser.parse("JARVIS flashlight 60%")
        assertTrue(brightCmd is ParsedCommand.ToggleFlashlight)
        assertEquals(60, (brightCmd as ParsedCommand.ToggleFlashlight).brightnessPercent)
    }

    @Test
    fun `parses volume commands in Roman Urdu and English`() {
        val down = NaturalCommandParser.parse("JARVIS volume kam karo")
        assertTrue(down is ParsedCommand.AdjustVolume)
        assertEquals(-2, (down as ParsedCommand.AdjustVolume).delta)

        val up = NaturalCommandParser.parse("volume up")
        assertTrue(up is ParsedCommand.AdjustVolume)
        assertEquals(2, (up as ParsedCommand.AdjustVolume).delta)

        val mute = NaturalCommandParser.parse("awaaz mute")
        assertTrue(mute is ParsedCommand.AdjustVolume)
        assertTrue((mute as ParsedCommand.AdjustVolume).mute)
    }

    @Test
    fun `parses app launch commands`() {
        val yt = NaturalCommandParser.parse("JARVIS YouTube kholo")
        assertTrue(yt is ParsedCommand.OpenApp)
        assertEquals("YouTube", (yt as ParsedCommand.OpenApp).appQuery)

        val chrome = NaturalCommandParser.parse("open Chrome")
        assertTrue(chrome is ParsedCommand.OpenApp)
        assertEquals("Chrome", (chrome as ParsedCommand.OpenApp).appQuery)
    }

    @Test
    fun `parses combined app launch and search commands`() {
        val command = NaturalCommandParser.parse("TikTok kholo aur cartoon search karo")
        assertTrue(command is ParsedCommand.OpenAndSearch)
        assertEquals("TikTok", (command as ParsedCommand.OpenAndSearch).appQuery)
        assertEquals("cartoon", (command as ParsedCommand.OpenAndSearch).query)
    }
    @Test
    fun `parses settings and device shortcuts`() {
        assertEquals(
            ParsedCommand.OpenSetting(SystemSettingType.BLUETOOTH),
            NaturalCommandParser.parse("JARVIS Bluetooth settings kholo")
        )
        assertEquals(
            ParsedCommand.OpenSetting(SystemSettingType.WIFI),
            NaturalCommandParser.parse("open wifi settings")
        )
        assertEquals(ParsedCommand.OpenCamera, NaturalCommandParser.parse("JARVIS camera open karo"))
        assertEquals(ParsedCommand.CheckBattery, NaturalCommandParser.parse("battery status"))
        assertEquals(ParsedCommand.MediaControl(MediaAction.NEXT), NaturalCommandParser.parse("next song"))
    }

    @Test
    fun `parses sensitive call and sms commands`() {
        val call = NaturalCommandParser.parse("JARVIS Ali ko call karna hai")
        assertTrue(call is ParsedCommand.CallContact)
        assertEquals("Ali", (call as ParsedCommand.CallContact).target)

        val sms = NaturalCommandParser.parse("Ali ko message bhejo I am on my way")
        assertTrue(sms is ParsedCommand.SendSms)
        assertEquals("Ali", (sms as ParsedCommand.SendSms).recipient)
        assertEquals("I am on my way", sms.message)
    }

    @Test
    fun `parses screen long press drag and notification reply commands`() {
        assertEquals(
            ParsedCommand.LongPressOnScreen("Profile photo"),
            NaturalCommandParser.parse("long press Profile photo")
        )
        assertEquals(
            ParsedCommand.DragOnScreen(10, 20, 80, 90),
            NaturalCommandParser.parse("drag from 10,20 to 80,90")
        )
        assertEquals(
            ParsedCommand.ReplyToNotification("I will call you"),
            NaturalCommandParser.parse("reply to latest notification: I will call you")
        )
    }

    @Test
    fun `parses alarm and reminder commands`() {
        val alarm = NaturalCommandParser.parse("JARVIS mujhe kal subah alarm laga do")
        assertTrue(alarm is ParsedCommand.SetAlarm)
        assertEquals(7, (alarm as ParsedCommand.SetAlarm).hour)

        val now = 1_700_000_000_000L
        val reminder = NaturalCommandParser.parse("Remind me in 15 min to drink water", now)
        assertTrue(reminder is ParsedCommand.CreateReminder)
        assertEquals(now + 15 * 60_000L, (reminder as ParsedCommand.CreateReminder).triggerAtMillis)
    }

    @Test
    fun `parses memory save and general conversation`() {
        val save = NaturalCommandParser.parse("remember that I prefer Roman Urdu replies")
        assertTrue(save is ParsedCommand.SaveMemory)

        val chat = NaturalCommandParser.parse("Explain quantum computing simply")
        assertEquals(ParsedCommand.None, chat)
    }
    @Test
    fun `parses spoken percent values for volume and brightness`() {
        val volume = NaturalCommandParser.parse("volume 40 percent karo")
        assertTrue(volume is ParsedCommand.AdjustVolume)
        assertEquals(40, (volume as ParsedCommand.AdjustVolume).absolutePercent)

        val brightness = NaturalCommandParser.parse("brightness 60 percent karo")
        assertTrue(brightness is ParsedCommand.SetBrightness)
        assertEquals(60, (brightness as ParsedCommand.SetBrightness).percent)

        val spacedPercent = NaturalCommandParser.parse("brightness 60 per cent karo")
        assertTrue(spacedPercent is ParsedCommand.SetBrightness)
        assertEquals(60, (spacedPercent as ParsedCommand.SetBrightness).percent)

        val symbolPercent = NaturalCommandParser.parse("volume 40%")
        assertTrue(symbolPercent is ParsedCommand.AdjustVolume)
        assertEquals(40, (symbolPercent as ParsedCommand.AdjustVolume).absolutePercent)
    }

}
