package com.jarvis.assistant

import com.jarvis.assistant.automation.AgentPhone
import com.jarvis.assistant.automation.AutomationDevice
import com.jarvis.assistant.automation.AutomationExecutor
import com.jarvis.assistant.automation.AutomationPlan
import com.jarvis.assistant.automation.AutomationStep
import com.jarvis.assistant.automation.ButtonIntent
import com.jarvis.assistant.automation.LaunchResult
import com.jarvis.assistant.automation.MultiStepPlanner
import com.jarvis.assistant.automation.PendingConfirmation
import com.jarvis.assistant.automation.ScreenAgentLoop
import com.jarvis.assistant.automation.ScreenHeuristics
import com.jarvis.assistant.automation.ScreenNode
import com.jarvis.assistant.automation.StepAction
import com.jarvis.assistant.control.ActionOutcome
import com.jarvis.assistant.control.AgentAction
import com.jarvis.assistant.control.ScreenAgentPlanner
import com.jarvis.assistant.domain.NavigationAction
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UniversalAgentTest {

    private fun plan(command: String) =
        MultiStepPlanner.plan(command) { it.lowercase() in setOf("instagram", "whatsapp", "chrome", "daraz", "settings") }!!.steps

    @Test fun anyInstalledAppCanBeOpenedSearchedAndActedOn() {
        assertEquals(
            listOf(
                AutomationStep(StepAction.OPEN_APP, "Daraz"),
                AutomationStep(StepAction.SEARCH, "shoes"),
                AutomationStep(StepAction.CLICK_RESULT, amount = 2)
            ),
            plan("Daraz par shoes search karo phir doosri item kholo")
        )
        assertEquals(
            listOf(AutomationStep(StepAction.OPEN_APP, "Instagram"), AutomationStep(StepAction.SEARCH, "cricket")),
            plan("search for cricket on Instagram")
        )
    }

    @Test fun buttonsSwipesAndTogglesParse() {
        assertEquals(
            listOf(StepAction.OPEN_APP, StepAction.CLICK_RESULT, StepAction.BUTTON, StepAction.SWIPE_LEFT),
            plan("Instagram kholo aur first post kholo aur like karo aur swipe left").map { it.action }
        )
        assertEquals(
            listOf(AutomationStep(StepAction.OPEN_APP, "Settings"), AutomationStep(StepAction.TOGGLE, "wifi", 1)),
            plan("Settings kholo aur wifi on karo")
        )
        assertEquals(listOf(AutomationStep(StepAction.TOGGLE, "bluetooth", 0)), plan("bluetooth band karo"))
        assertEquals(AutomationStep(StepAction.BUTTON, ButtonIntent.SUBSCRIBE.name), plan("subscribe karo").single())
    }

    @Test fun buttonsAndGridItemsAreFoundByMeaning() {
        val liked = ScreenNode(description = "Liked", clickable = true, left = 0, top = 900, right = 90, bottom = 990)
        val like = liked.copy(description = "Like", left = 100, right = 190)
        val count = liked.copy(description = "1,204 likes", left = 200, right = 400)
        assertEquals(like, ButtonIntent.LIKE.find(listOf(liked, count, like)))
        assertNull(ButtonIntent.FOLLOW.find(listOf(like)))
        val grid = (0..5).map {
            ScreenNode(clickable = true, left = it % 3 * 360, right = it % 3 * 360 + 350, top = 400 + it / 3 * 360, bottom = 750 + it / 3 * 360)
        }
        assertEquals(grid[3], ScreenHeuristics.results(grid.reversed(), 1080, 2400)[3])
    }

    @Test fun deletingWaitsForASpokenConfirmAndMoneyIsNeverTapped() = runTest {
        val tapped = mutableListOf<AutomationStep>()
        val device = object : AutomationDevice {
            override val canControlScreen = true
            override fun foregroundPackage() = "app"
            override fun launch(appName: String) = LaunchResult("app", "")
            override suspend fun perform(step: AutomationStep): ActionOutcome {
                tapped += step
                return ActionOutcome.Verified("ok")
            }
        }
        val delete = AutomationPlan(listOf(AutomationStep(StepAction.CLICK, "Delete")))
        val held = AutomationExecutor(device).run(delete)
        assertNotNull(held.pending)
        assertTrue(tapped.isEmpty())
        PendingConfirmation.hold(held.pending!!, now = 0)
        assertEquals(delete, PendingConfirmation.take("Jarvis confirm", now = 5_000))
        PendingConfirmation.hold(delete, now = 0)
        assertNull(PendingConfirmation.take("confirm", now = 60_000))
        assertTrue(AutomationExecutor(device, confirmedFirst = true).run(delete).success)
        val pay = AutomationPlan(listOf(AutomationStep(StepAction.CLICK, "Pay now")))
        assertNull(AutomationExecutor(device, confirmedFirst = true).run(pay).pending)
        assertEquals(1, tapped.size)
    }

    private class FakePhone(private val replies: MutableList<String>, private val screen: List<ScreenNode>) : AgentPhone {
        val acts = mutableListOf<String>()
        private fun done(what: String): ActionOutcome {
            acts += what
            return ActionOutcome.Verified("ok")
        }
        override fun observe() = screen
        override fun foregroundPackage() = "app"
        override suspend fun ask(prompt: String) = replies.removeFirstOrNull()
        override suspend fun locate(description: String): Pair<Int, Int> = 50 to 50
        override suspend fun tap(node: ScreenNode) = done("tap ${node.text}")
        override suspend fun tapText(label: String) = done("text $label")
        override suspend fun tapPoint(x: Int, y: Int) = done("point $x,$y")
        override suspend fun type(text: String) = done("type $text")
        override suspend fun navigate(action: NavigationAction) = done(action.name)
        override suspend fun openApp(name: String) = done("open $name")
        override suspend fun settle() = Unit
    }

    private val screen = listOf(
        ScreenNode(text = "Explore", clickable = true),
        ScreenNode(text = "Delete account", clickable = true),
        ScreenNode(text = "hunter2", password = true, editable = true)
    )

    @Test fun observePlanActRunsUntilDone() = runTest {
        val phone = FakePhone(
            mutableListOf("{\"action\":\"tap_id\",\"arg\":\"0\"}", "{\"action\":\"done\",\"arg\":\"Opened Explore.\"}"), screen
        )
        val result = ScreenAgentLoop(phone).run("open explore")
        assertTrue(result.success)
        assertEquals(listOf("tap Explore"), phone.acts)
    }

    @Test fun agentHidesPasswordsAndRefusesDestructiveTaps() = runTest {
        assertTrue(ScreenAgentPlanner.describe(screen).none { "hunter2" in it })
        val phone = FakePhone(mutableListOf("{\"action\":\"tap_id\",\"arg\":\"1\"}"), screen)
        assertTrue(!ScreenAgentLoop(phone).run("open explore").success)
        assertTrue(phone.acts.isEmpty())
        assertNull(ScreenAgentPlanner.sensitiveReason(AgentAction.Tap("Send"), goal = "hello send karo"))
    }
}
