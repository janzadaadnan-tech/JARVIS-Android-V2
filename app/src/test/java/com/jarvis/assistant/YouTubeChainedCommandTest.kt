package com.jarvis.assistant

import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.YouTubeActionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression: a YouTube command that carries the NEXT steps in the same sentence
 * ("... aur thoda scroll karo, latest video pe click karo, 10 second forward karo")
 * must search only for the topic. The later steps must not be typed into the search box.
 */
class YouTubeChainedCommandTest {

    @Test
    fun `search query stops before chained scroll click and forward steps`() {
        val cmd = NaturalCommandParser.parse(
            "YouTube kholo aur search karo aaj ki taza breaking news aur thoda sa scroll karo, latest video pe click karo aur 10 second forward karo"
        )
        assertTrue("Expected PlayOnYouTube but got $cmd", cmd is ParsedCommand.PlayOnYouTube)
        val yt = cmd as ParsedCommand.PlayOnYouTube
        assertEquals(YouTubeActionMode.SEARCH, yt.mode)
        assertEquals("aaj ki taza breaking news", yt.query)
    }

    @Test
    fun `plain search query without chained steps is unchanged`() {
        val cmd = NaturalCommandParser.parse("YouTube par AI technology ki video search karo.")
        assertTrue("Expected PlayOnYouTube but got $cmd", cmd is ParsedCommand.PlayOnYouTube)
        val yt = cmd as ParsedCommand.PlayOnYouTube
        assertEquals(YouTubeActionMode.SEARCH, yt.mode)
        assertTrue(yt.query.contains("AI technology", ignoreCase = true))
        assertTrue(!yt.query.contains("karo", ignoreCase = true))
    }
}
