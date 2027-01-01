package com.jarvis.assistant

import com.jarvis.assistant.automation.AutomationDevice
import com.jarvis.assistant.automation.AutomationExecutor
import com.jarvis.assistant.automation.AutomationPlan
import com.jarvis.assistant.automation.AutomationStep
import com.jarvis.assistant.automation.LaunchResult
import com.jarvis.assistant.automation.MultiStepPlanner
import com.jarvis.assistant.automation.PermissionGuide
import com.jarvis.assistant.automation.ScreenHeuristics
import com.jarvis.assistant.automation.ScreenNode
import com.jarvis.assistant.automation.StepAction
import com.jarvis.assistant.control.ActionOutcome
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.domain.AppLaunchResolver
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutomationTest {

    private fun actions(command: String) = MultiStepPlanner.plan(command)?.steps?.map { it.action }

    @Test fun longRomanUrduCommandBecomesOrderedSteps() {
        val plan = MultiStepPlanner.plan(
            "Jarvis YouTube open karo aur Bebo song search karo phir scroll karke pehli video click karo 10 second aage karo back jao"
        )!!
        assertEquals(
            listOf(
                AutomationStep(StepAction.OPEN_APP, "YouTube"),
                AutomationStep(StepAction.SEARCH, "Bebo song"),
                AutomationStep(StepAction.SCROLL_DOWN),
                AutomationStep(StepAction.CLICK_RESULT, amount = 1),
                AutomationStep(StepAction.SEEK_FORWARD, amount = 10),
                AutomationStep(StepAction.BACK)
            ),
            plan.steps
        )
    }

    @Test fun englishAndVerbFirstSearchKeepTheQueryOnly() {
        assertEquals(
            listOf(StepAction.OPEN_APP, StepAction.SEARCH, StepAction.CLICK_RESULT),
            actions("open YouTube and search Bebo song then click first video")
        )
        val plan = MultiStepPlanner.plan("YouTube kholo aur search karo Tom and Jerry")!!
        assertEquals("Tom and Jerry", plan.steps[1].target)
    }

    @Test fun conversationAndMessagesAreLeftToExistingPaths() {
        assertNull(MultiStepPlanner.plan("Pakistan ka capital kya hai"))
        assertNull(MultiStepPlanner.plan("torch on karo aur battery batao"))
        assertNull(MultiStepPlanner.plan("Ali ko message karo ke YouTube open karo aur song search karo"))
        assertNull(MultiStepPlanner.plan("YouTube kholo aur Tum Hi Ho chalao"))
    }

    @Test fun planRoundTripsThroughJson() {
        val plan = MultiStepPlanner.plan("YouTube open karo aur Bebo search karo")!!
        assertEquals(plan, AutomationPlan.fromJson(plan.toJson()))
        assertNull(AutomationPlan.fromJson("{\"steps\":[{\"action\":\"format\"}]}"))
        assertNull(AutomationPlan.fromJson("not json"))
    }

    @Test fun partialAndScriptNamesResolveWithoutGuessing() {
        val apps = listOf(
            InstalledAppInfo("WhatsApp", "com.whatsapp"),
            InstalledAppInfo("YouTube", "com.google.android.youtube"),
            InstalledAppInfo("YouTube Music", "com.google.android.apps.youtube.music"),
            InstalledAppInfo("Easypaisa", "pk.easypaisa")
        )
        assertEquals("pk.easypaisa", AppLaunchResolver.resolve(apps, "easy paisa app")?.packageName)
        assertEquals("com.whatsapp", AppLaunchResolver.resolve(apps, "واٹس ایپ")?.packageName)
        assertEquals("com.google.android.youtube", AppLaunchResolver.resolve(apps, "یوٹیوب")?.packageName)
        assertNull(AppLaunchResolver.resolve(apps, "you"))
        assertNull(AppLaunchResolver.resolve(apps, "xyz"))
    }

    @Test fun permissionsMapToTheirExactScreens() {
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, PermissionGuide.screenFor(PermissionGuide.ACCESSIBILITY).action)
        assertEquals(
            android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
            PermissionGuide.screenFor(android.Manifest.permission.WRITE_SETTINGS).action
        )
        assertEquals(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            PermissionGuide.screenFor(android.Manifest.permission.CALL_PHONE).action
        )
    }

    @Test fun searchControlAndResultsAreFoundByLayout() {
        val icon = ScreenNode(description = "Search", clickable = true, left = 900, top = 80, right = 980, bottom = 160)
        val advert = ScreenNode(description = "Sponsored video 2 minutes", clickable = true, left = 0, top = 300, right = 1080, bottom = 800)
        val first = ScreenNode(description = "Bebo 3 minutes 1M views", clickable = true, left = 0, top = 900, right = 1080, bottom = 1500)
        val second = first.copy(description = "Other 4 minutes", top = 1600, bottom = 2100)
        val nodes = listOf(icon, advert, second, first)
        assertEquals(icon, ScreenHeuristics.searchControl(nodes))
        assertEquals(listOf(first, second), ScreenHeuristics.results(nodes, 1080, 2400))
        assertEquals(50 to 7, ScreenHeuristics.parseVisionPoint("{\"x\":50,\"y\":7}"))
        assertNull(ScreenHeuristics.parseVisionPoint("{\"found\":false}"))
    }

    private class FakeDevice(
        val outcomes: (AutomationStep) -> ActionOutcome = { ActionOutcome.Verified("ok") },
        override val canControlScreen: Boolean = true,
        var front: String = "launcher"
    ) : AutomationDevice {
        val performed = mutableListOf<AutomationStep>()
        override fun foregroundPackage() = front
        override fun launch(appName: String): LaunchResult {
            front = "pkg.$appName"
            return LaunchResult(front, "Opened")
        }
        override suspend fun perform(step: AutomationStep): ActionOutcome {
            performed += step
            return outcomes(step)
        }
    }

    private val plan = AutomationPlan(
        listOf(
            AutomationStep(StepAction.OPEN_APP, "YouTube"),
            AutomationStep(StepAction.SEARCH, "Bebo"),
            AutomationStep(StepAction.CLICK_RESULT, amount = 1)
        )
    )

    @Test fun executorStopsAtTheFirstFailureAndSaysSo() = runTest {
        val device = FakeDevice({ ActionOutcome.Failed("no search box") })
        val report = AutomationExecutor(device).run(plan)
        assertEquals(1, report.completed)
        assertTrue(!report.success)
        assertTrue(device.performed.all { it.action == StepAction.SEARCH })
    }

    @Test fun unconfirmedStepsAreNotCountedOrRepeated() = runTest {
        val device = FakeDevice({ ActionOutcome.Unverified("not sure") })
        val report = AutomationExecutor(device).run(plan)
        assertEquals(1, report.completed)
        assertEquals(2, device.performed.size)
    }

    @Test fun missingAccessibilityAndRiskyTapsAreRefused() = runTest {
        assertEquals(0, AutomationExecutor(FakeDevice(canControlScreen = false)).run(plan).completed)
        val device = FakeDevice()
        AutomationExecutor(device).run(AutomationPlan(listOf(AutomationStep(StepAction.CLICK, "Pay now"))))
        assertTrue(device.performed.isEmpty())
    }
}
