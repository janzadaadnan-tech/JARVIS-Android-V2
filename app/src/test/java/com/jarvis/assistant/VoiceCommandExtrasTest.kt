package com.jarvis.assistant

import com.jarvis.assistant.domain.NaturalCommandParser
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
            .forEach { assertEquals(it, ParsedCommand.ReadNotifications, NaturalCommandParser.parse(it)) }
    }

    @Test
    fun gesturePhrasesAreRecognised() {
        listOf("gesture mode", "start hand gesture control", "ishare on karo")
            .forEach { assertEquals(it, ParsedCommand.StartGestureMode, NaturalCommandParser.parse(it)) }
    }

    @Test
    fun ordinarySentencesAreNotCaptured() {
        assertNotEquals(ParsedCommand.ReadNotifications, NaturalCommandParser.parse("how do I turn off notifications"))
    }

    @Test
    fun oneTimeCodesAreHidden() {
        assertFalse(NotificationRedactor.redact("Your OTP code is 482913").contains("482913"))
    }
}
