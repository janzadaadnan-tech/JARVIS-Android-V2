package com.jarvis.assistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRouterTest {

    @Test fun parsesJsonEvenWhenModelAddsExtraText() {
        val intent = IntentRouter.parse(
            "Sure! {\"action\":\"youtube_play\",\"app\":\"\",\"query\":\"Tum Hi Ho\"} hope this helps"
        )
        assertEquals("youtube_play", intent?.action)
        assertEquals("Tum Hi Ho", intent?.query)
        assertNull(intent?.app)
    }

    @Test fun rejectsUnknownActionsAndBrokenJson() {
        assertNull(IntentRouter.parse("{\"action\":\"delete_everything\"}"))
        assertNull(IntentRouter.parse("{not json}"))
        assertNull(IntentRouter.parse("no braces at all"))
        assertNull(IntentRouter.parse(""))
    }

    @Test fun blankYouTubePlayStaysDeicticSoTheExistingFallbackCanHandleIt() {
        val routed = IntentRouter.route(IntentRouter.Intent("youtube_play", query = null))
        val command = (routed as IntentRouter.Routed.Command).command as ParsedCommand.PlayOnYouTube
        assertEquals("", command.query)
        assertEquals(YouTubeActionMode.PLAY_VIDEO, command.mode)
    }

    @Test fun namedSongBecomesPlayOnYouTubeWithThatQuery() {
        val routed = IntentRouter.route(IntentRouter.Intent("youtube_play", query = "Arijit Singh Tum Hi Ho"))
        val command = (routed as IntentRouter.Routed.Command).command as ParsedCommand.PlayOnYouTube
        assertEquals("Arijit Singh Tum Hi Ho", command.query)
    }

    @Test fun openAppWithoutNameGoesToScreenAgentInsteadOfGuessing() {
        assertTrue(IntentRouter.route(IntentRouter.Intent("open_app", app = null)) is IntentRouter.Routed.ScreenAgent)
        val routed = IntentRouter.route(IntentRouter.Intent("open_app", app = "YouTube"))
        assertEquals("YouTube", ((routed as IntentRouter.Routed.Command).command as ParsedCommand.OpenApp).appQuery)
    }

    @Test fun backAndHomeMapToNavigation() {
        val back = IntentRouter.route(IntentRouter.Intent("back")) as IntentRouter.Routed.Command
        assertEquals(ParsedCommand.Navigate(NavigationAction.BACK), back.command)
        val home = IntentRouter.route(IntentRouter.Intent("home")) as IntentRouter.Routed.Command
        assertEquals(ParsedCommand.Navigate(NavigationAction.HOME), home.command)
    }

    @Test fun screenActionAndChatRouteToTheRightPath() {
        assertTrue(IntentRouter.route(IntentRouter.Intent("screen_action", query = "play the second video")) is IntentRouter.Routed.ScreenAgent)
        assertTrue(IntentRouter.route(IntentRouter.Intent("chat")) is IntentRouter.Routed.Chat)
        assertTrue(IntentRouter.route(null) is IntentRouter.Routed.Chat)
    }

    @Test fun strongPhoneWordsAreRouterCandidates() {
        assertTrue(IntentRouter.isCandidate("ye gaana play karo"))
        assertTrue(IntentRouter.isCandidate("YouTube kholo"))
        assertTrue(IntentRouter.isCandidate("wapas jao"))
        assertTrue(IntentRouter.isCandidate("گانا چلاؤ"))
    }

    @Test fun ordinaryQuestionsAreNotRouterCandidates() {
        // These words were in the old, broad regex and caused an extra AI call for plain questions.
        assertFalse(IntentRouter.isCandidate("mujhe ek app ki recommendation do"))
        assertFalse(IntentRouter.isCandidate("screen ka resolution kya hai"))
        assertFalse(IntentRouter.isCandidate("next election kab hai"))
        assertFalse(IntentRouter.isCandidate("mosam kaisa hai"))
    }

    @Test fun routeLogHasOnlyActionAndRouteNoUserText() {
        val intent = IntentRouter.Intent("youtube_play", query = "private song name")
        val line = IntentRouter.logLine(intent, IntentRouter.route(intent))
        assertEquals("action=youtube_play route=command", line)
        assertFalse(line.contains("private song name"))
        assertEquals("action=none route=chat", IntentRouter.logLine(null, IntentRouter.route(null)))
    }

    @Test fun promptAsksForAnyLanguageAndJsonOnly() {
        val prompt = IntentRouter.prompt("dusra gana chalao", listOf("Video A", "Video B"), "Tum Hi Ho")
        assertTrue(prompt.contains("Urdu"))
        assertTrue(prompt.contains("ONLY one JSON object"))
        assertTrue(prompt.contains("Last YouTube query used: Tum Hi Ho"))
        assertTrue(prompt.contains("Video A"))
    }
}
