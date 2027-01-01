package com.jarvis.assistant

import com.jarvis.assistant.control.ActionOutcome
import com.jarvis.assistant.control.ActionVerification
import com.jarvis.assistant.control.MediaMath
import com.jarvis.assistant.domain.CommandPlanner
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.friday.MissionCommandParser
import com.jarvis.assistant.friday.MissionFollowUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostOperatorV2Test {

    // ---- Parser: replay, repeat search, Chrome search ----

    @Test fun songDobaraPlayKaroReplaysFromStart() {
        assertEquals(ParsedCommand.ReplayMedia, NaturalCommandParser.parse("song dobara play karo"))
    }

    @Test fun replayWordReplaysFromStart() {
        assertEquals(ParsedCommand.ReplayMedia, NaturalCommandParser.parse("replay"))
    }

    @Test fun dobaraTitleIsNotTreatedAsSongName() {
        val parsed = NaturalCommandParser.parse("song dobara play karo")
        assertFalse(parsed is ParsedCommand.PlayOnYouTube)
    }

    @Test fun wahiSearchKaroRepeatsLastSearch() {
        assertEquals(ParsedCommand.RepeatLastSearch, NaturalCommandParser.parse("wahi search karo"))
    }

    @Test fun chromeKholoAurSearchKaroBuildsChromeSearch() {
        val parsed = NaturalCommandParser.parse("Chrome kholo aur Google search karo Arijit Singh")
        assertEquals(ParsedCommand.ChromeSearch("Arijit Singh"), parsed)
    }

    @Test fun plainChromeOpenIsNotAChromeSearch() {
        assertFalse(NaturalCommandParser.parse("Chrome kholo") is ParsedCommand.ChromeSearch)
    }

    // ---- Planner: these sentences must stay whole, even when they contain "aur" ----

    @Test fun chromeSearchSentenceIsNotSplitByAur() {
        val sentence = "Chrome kholo aur Google search karo Arijit Singh"
        // Chrome search is a single free-text command; planner must leave it intact
        // for the normal parser instead of splitting on the Roman Urdu word "aur".
        val parsed = NaturalCommandParser.parse(sentence)
        assertEquals(ParsedCommand.ChromeSearch("Arijit Singh"), parsed)
        assertNull(CommandPlanner.plan(sentence))
    }

    // ---- Media maths (pure, no Android types) ----

    @Test fun seekTargetIsClampedToZeroAndDuration() {
        assertEquals(0L, MediaMath.targetPosition(10_000L, -20_000L, null))
        assertEquals(12_000L, MediaMath.targetPosition(10_000L, 5_000L, 12_000L))
    }

    @Test fun positionAdvancesOnlyWhilePlaying() {
        assertEquals(1_500L, MediaMath.estimatePosition(1_000L, 0L, 1.0f, true, 500L))
        assertEquals(1_000L, MediaMath.estimatePosition(1_000L, 0L, 1.0f, false, 500L))
    }

    @Test fun formatsTimeAsMinutesOrHours() {
        assertEquals("1:05", MediaMath.formatTime(65_000L))
        assertEquals("1:02:05", MediaMath.formatTime(3_725_000L))
    }

    // ---- Action verification (pure decision logic) ----

    @Test fun unchangedScreenIsNotReportedAsVerified() {
        val before = listOf("Play", "Next")
        val outcome = ActionVerification.decide(
            performed = true,
            before = before,
            after = before,
            verifiedMessage = "ok",
            unverifiedMessage = "unclear",
            notPerformedMessage = "missing"
        )
        assertTrue(outcome is ActionOutcome.Unverified)
    }

    @Test fun changedScreenIsVerified() {
        val outcome = ActionVerification.decide(
            performed = true,
            before = listOf("Home"),
            after = listOf("Settings"),
            verifiedMessage = "ok",
            unverifiedMessage = "unclear",
            notPerformedMessage = "missing"
        )
        assertTrue(outcome is ActionOutcome.Verified)
    }

    @Test fun notPerformedIsFailed() {
        val outcome = ActionVerification.decide(
            performed = false,
            before = emptyList(),
            after = emptyList(),
            verifiedMessage = "ok",
            unverifiedMessage = "unclear",
            notPerformedMessage = "missing"
        )
        assertTrue(outcome is ActionOutcome.Failed)
    }

    @Test fun readBackMatchesIgnoringCaseAndSurroundingSpace() {
        assertTrue(ActionVerification.typedMatches("  hello ", "Say HELLO there"))
        assertFalse(ActionVerification.typedMatches("", "anything"))
        assertFalse(ActionVerification.typedMatches("hello", null))
    }

    // ---- Mission follow-up phrases added in v2 ----

    @Test fun newMissionStopPhrasesCancelTheMission() {
        assertEquals(MissionFollowUp.CANCEL, MissionCommandParser.parse("mission roko"))
        assertEquals(MissionFollowUp.CANCEL, MissionCommandParser.parse("stop mission karo"))
        assertEquals(MissionFollowUp.CANCEL, MissionCommandParser.parse("mission stop karo"))
    }

    // ---- YouTube follow-ups and back navigation ----

    @Test fun playThisSongAfterSearchIsDeicticYouTubePlay() {
        val parsed = NaturalCommandParser.parse("is song ko play karo")
        assertEquals(
            ParsedCommand.PlayOnYouTube(query = "", mode = com.jarvis.assistant.domain.YouTubeActionMode.PLAY_VIDEO),
            parsed
        )
    }

    @Test fun youTubeBackAaoGoesBack() {
        assertEquals(
            ParsedCommand.Navigate(com.jarvis.assistant.domain.NavigationAction.BACK),
            NaturalCommandParser.parse("YouTube se back aao")
        )
    }

    @Test fun wapasAaoGoesBack() {
        assertEquals(
            ParsedCommand.Navigate(com.jarvis.assistant.domain.NavigationAction.BACK),
            NaturalCommandParser.parse("wapas aao")
        )
    }
}
