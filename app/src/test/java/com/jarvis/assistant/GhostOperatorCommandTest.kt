package com.jarvis.assistant

import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostOperatorCommandTest {
    @Test fun parsesEnglishAndRomanUrduSeekCommands() {
        val forward = NaturalCommandParser.parse("10 seconds forward")
        assertTrue(forward is ParsedCommand.SeekMedia)
        assertEquals(true, (forward as ParsedCommand.SeekMedia).forward)
        assertEquals(10, forward.seconds)
        val backward = NaturalCommandParser.parse("20 seconds peeche karo")
        assertTrue(backward is ParsedCommand.SeekMedia)
        assertEquals(false, (backward as ParsedCommand.SeekMedia).forward)
        assertEquals(20, backward.seconds)
        val songSeek = NaturalCommandParser.parse("song 10 seconds aage karo")
        assertTrue(songSeek is ParsedCommand.SeekMedia)
        assertEquals(true, (songSeek as ParsedCommand.SeekMedia).forward)
    }
    @Test fun parsesAccessibleUiCommands() {
        assertTrue(NaturalCommandParser.parse("tap Search") is ParsedCommand.TapOnScreen)
        assertTrue(NaturalCommandParser.parse("type Karachi weather") is ParsedCommand.TypeOnScreen)
        assertTrue(NaturalCommandParser.parse("search in this app for Arijit Singh") is ParsedCommand.SearchInCurrentApp)
        assertTrue(NaturalCommandParser.parse("read this screen") is ParsedCommand.ReadCurrentScreen)
    }
    @Test fun parsesImmediateStop() {
        assertTrue(NaturalCommandParser.parse("JARVIS STOP") is ParsedCommand.StopSpeaking)
    }
}
