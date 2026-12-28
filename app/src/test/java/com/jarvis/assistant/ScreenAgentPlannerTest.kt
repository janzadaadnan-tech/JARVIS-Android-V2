package com.jarvis.assistant

import com.jarvis.assistant.control.AgentAction
import com.jarvis.assistant.control.ScreenAgentPlanner
import com.jarvis.assistant.domain.NavigationAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAgentPlannerTest {

    @Test fun parsesTapWithVisibleLabel() {
        assertEquals(AgentAction.Tap("Minecraft"), ScreenAgentPlanner.parse("{\"action\":\"tap\",\"arg\":\"Minecraft\"}"))
    }

    @Test fun parsesTypeAndUnescapesQuotes() {
        assertEquals(
            AgentAction.Type("say \"hi\""),
            ScreenAgentPlanner.parse("{\"action\":\"type\",\"arg\":\"say \\\"hi\\\"\"}")
        )
    }

    @Test fun parsesNavigationWithoutArg() {
        assertEquals(AgentAction.Navigate(NavigationAction.BACK), ScreenAgentPlanner.parse("{\"action\":\"back\",\"arg\":\"\"}"))
        assertEquals(AgentAction.Navigate(NavigationAction.SCROLL_DOWN), ScreenAgentPlanner.parse("{\"action\":\"scroll_down\"}"))
    }

    @Test fun parsesJsonInsideCodeFence() {
        val reply = "```json\n{\"action\":\"open_app\",\"arg\":\"YouTube\"}\n```"
        assertEquals(AgentAction.OpenApp("YouTube"), ScreenAgentPlanner.parse(reply))
    }

    @Test fun parsesChatAndDone() {
        assertEquals(AgentAction.Chat, ScreenAgentPlanner.parse("{\"action\":\"chat\",\"arg\":\"\"}"))
        assertEquals(AgentAction.Done("Video khul gaya."), ScreenAgentPlanner.parse("{\"action\":\"done\",\"arg\":\"Video khul gaya.\"}"))
    }

    @Test fun unreadableReplyIsUnknown() {
        assertTrue(ScreenAgentPlanner.parse("sorry, I cannot do that") is AgentAction.Unknown)
        assertTrue(ScreenAgentPlanner.parse("{\"action\":\"tap\",\"arg\":\"\"}") is AgentAction.Unknown)
        assertTrue(ScreenAgentPlanner.parse("{\"action\":\"fly\",\"arg\":\"x\"}") is AgentAction.Unknown)
    }

    @Test fun sendPayDeleteAndPermissionTapsAreStopped() {
        assertNotNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Tap("Send")))
        assertNotNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Tap("Pay now")))
        assertNotNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Tap("Delete")))
        assertNotNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Tap("Allow")))
        assertNotNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Type("my password")))
    }

    @Test fun ordinaryTapsAreAllowed() {
        assertNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Tap("Minecraft - Topic")))
        assertNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Tap("Play")))
        assertNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Navigate(NavigationAction.BACK)))
    }

    @Test fun promptCarriesGoalScreenAndLastResult() {
        val prompt = ScreenAgentPlanner.prompt(
            goal = "YouTube pe Motu Patlu chalao",
            screen = listOf("Search", "Motu Patlu"),
            lastResult = "OK: Tapped \"Search\".",
            step = 2
        )
        assertTrue(prompt.contains("YouTube pe Motu Patlu chalao"))
        assertTrue(prompt.contains("- Motu Patlu"))
        assertTrue(prompt.contains("OK: Tapped"))
        assertTrue(prompt.contains("Step: 2 of ${ScreenAgentPlanner.MAX_STEPS}"))
    }
}
