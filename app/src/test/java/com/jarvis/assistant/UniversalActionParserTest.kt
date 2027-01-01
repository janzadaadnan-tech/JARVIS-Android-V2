package com.jarvis.assistant

import com.jarvis.assistant.domain.NavigationAction
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.YouTubeActionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UniversalActionParserTest {
    @Test
    fun stopPhrasesAlwaysInterrupt() {
        listOf("stop karo", "ruk jao", "ruko na", "bas karo", "band karo", "stop").forEach { phrase ->
            assertEquals(phrase, ParsedCommand.StopSpeaking, NaturalCommandParser.parse(phrase))
        }
    }

    @Test
    fun bandKaroInsideAPhraseIsStillMediaControl() {
        assertNotEquals(ParsedCommand.StopSpeaking, NaturalCommandParser.parse("gaana band karo"))
    }

    @Test
    fun plainScrollIsContinuous() {
        assertEquals(
            ParsedCommand.Navigate(NavigationAction.SCROLL_DOWN, continuous = true),
            NaturalCommandParser.parse("scroll karo")
        )
    }

    @Test
    fun fullPageScrollStaysSingleStep() {
        assertEquals(
            ParsedCommand.Navigate(NavigationAction.SCROLL_DOWN, continuous = false),
            NaturalCommandParser.parse("poora scroll karo")
        )
    }

    @Test
    fun likeIsATapOnTheLikeButton() {
        assertEquals(ParsedCommand.TapOnScreen("Like"), NaturalCommandParser.parse("like karo"))
    }

    @Test
    fun commentTextIsPosted() {
        assertEquals(ParsedCommand.PostComment("nice video"), NaturalCommandParser.parse("comment karo nice video"))
    }

    @Test
    fun firstVideoOfAnyPersonOpensOnYouTube() {
        assertEquals(
            ParsedCommand.PlayOnYouTube(query = "CarryMinati", mode = YouTubeActionMode.PLAY_VIDEO),
            NaturalCommandParser.parse("CarryMinati ki first video open karo")
        )
    }

    @Test
    fun photoAndProfileCommands() {
        assertEquals(ParsedCommand.CapturePhoto, NaturalCommandParser.parse("photo khincho"))
        assertEquals(ParsedCommand.TapOnScreen("Profile"), NaturalCommandParser.parse("profile kholo"))
    }
}
