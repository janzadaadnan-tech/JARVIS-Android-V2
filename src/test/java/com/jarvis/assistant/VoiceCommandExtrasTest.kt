package com.jarvis.assistant

import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.NavigationAction
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.notifications.NotificationRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class VoiceCommandExtrasTest {
    @Test
    fun notificationPhrasesAreRecognised() {
        listOf("read my notifications", "Jarvis notifications sunao", "messages parho", "मेरी नोटिफिकेशन सुनाओ")
            .forEach { assertEquals(it, ParsedCommand.ReadNotifications(), NaturalCommandParser.parse(it)) }
    }

    @Test
    fun gesturePhrasesAreRecognised() {
        listOf("gesture mode", "start hand gesture control", "ishare on karo")
            .forEach { assertEquals(it, ParsedCommand.StartGestureMode, NaturalCommandParser.parse(it)) }
    }

    @Test
    fun ordinarySentencesAreNotCaptured() {
        assertNotEquals(ParsedCommand.ReadNotifications(), NaturalCommandParser.parse("how do I turn off notifications"))
    }

    @Test
    fun appMessageChecksPickTheApp() {
        mapOf(
            "WhatsApp pe kis ka message aaya" to "WhatsApp",
            "Gmail check karo" to "Gmail",
            "youtube par kis ka comment aaya" to "YouTube",
            "جی میل چیک کرو" to "Gmail"
        ).forEach { (said, app) -> assertEquals(said, ParsedCommand.ReadNotifications(app), NaturalCommandParser.parse(said)) }
    }

    @Test
    fun navigationPhrasesAreRecognised() {
        mapOf(
            "back karo" to NavigationAction.BACK,
            "ye youtube ko back karo" to NavigationAction.BACK,
            "यूट्यूब को ये बैक करो" to NavigationAction.BACK,
            "Jarvis peeche jao" to NavigationAction.BACK,
            "home jao" to NavigationAction.HOME,
            "neeche scroll karo" to NavigationAction.SCROLL_DOWN,
            "ऊपर करो" to NavigationAction.SCROLL_UP
        ).forEach { (said, action) -> assertEquals(said, ParsedCommand.Navigate(action, continuous = action == NavigationAction.SCROLL_DOWN || action == NavigationAction.SCROLL_UP), NaturalCommandParser.parse(said)) }
    }

    @Test
    fun whatsAppPerIsNotTakenAsTheName() {
        val command = NaturalCommandParser.parse("WhatsApp per Sajjad ko message karo ki kaise ho")
        assertEquals("Sajjad", (command as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("kaise ho", command.message.lowercase())
    }

    @Test
    fun scrollBackAndMusicPhrasesAreStronger() {
        mapOf(
            "scroll down" to NavigationAction.SCROLL_DOWN,
            "neeche scroll karo" to NavigationAction.SCROLL_DOWN,
            "upar scroll karo" to NavigationAction.SCROLL_UP,
            "skroll karo" to NavigationAction.SCROLL_DOWN
        ).forEach { (said, action) -> assertEquals(said, ParsedCommand.Navigate(action, continuous = action == NavigationAction.SCROLL_DOWN || action == NavigationAction.SCROLL_UP), NaturalCommandParser.parse(said)) }
        assertEquals(ParsedCommand.MediaControl(MediaAction.PLAY_PAUSE), NaturalCommandParser.parse("gaana lagao"))
        assertEquals(ParsedCommand.MediaControl(MediaAction.PLAY_PAUSE), NaturalCommandParser.parse("gaana band karo"))
    }

    @Test
    fun oneTimeCodesAreHidden() {
        assertFalse(NotificationRedactor.redact("Your OTP code is 482913").contains("482913"))
    }
}
