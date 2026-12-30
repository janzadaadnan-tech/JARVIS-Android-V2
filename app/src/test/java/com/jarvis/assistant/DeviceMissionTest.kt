package com.jarvis.assistant

import com.jarvis.assistant.control.ActionVerification
import com.jarvis.assistant.control.AgentAction
import com.jarvis.assistant.control.AutomationPermission
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.control.ScreenAgentPlanner
import com.jarvis.assistant.data.model.InstalledAppInfo
import com.jarvis.assistant.domain.DeviceMissionParser
import com.jarvis.assistant.domain.DeviceStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMissionTest {
    @Test
    fun englishMissionKeepsEveryStepInOrder() {
        assertEquals(
            listOf(
                DeviceStep.OpenApp("YouTube"),
                DeviceStep.Search("Bebo song"),
                DeviceStep.TapResult(1),
                DeviceStep.Seek(10, true),
                DeviceStep.Back
            ),
            DeviceMissionParser.parse("Jarvis open YouTube and search Bebo song, play the first video, forward 10 seconds, go back")
        )
    }

    @Test
    fun romanUrduAndUrduAreUnderstood() {
        assertEquals(
            listOf(DeviceStep.OpenApp("YouTube"), DeviceStep.Search("Bebo song"), DeviceStep.TapResult(1)),
            DeviceMissionParser.parse("YouTube kholo aur Bebo song search karo aur pehli video chalao")
        )
        assertEquals(
            listOf(DeviceStep.OpenApp("YouTube"), DeviceStep.Search("بیبو گانا"), DeviceStep.Scroll(true)),
            DeviceMissionParser.parse("یوٹیوب کھولو اور بیبو گانا سرچ کرو پھر نیچے کرو")
        )
    }

    @Test
    fun searchTitleContainingAndStaysWhole() {
        assertEquals(
            listOf(DeviceStep.OpenApp("YouTube"), DeviceStep.Search("Tom and Jerry")),
            DeviceMissionParser.parse("open YouTube search Tom and Jerry")
        )
    }

    @Test
    fun otherSentencesAreLeftToTheExistingParser() {
        assertNull(DeviceMissionParser.parse("open YouTube"))
        assertNull(DeviceMissionParser.parse("open YouTube and play Kesariya"))
        assertNull(DeviceMissionParser.parse("open WhatsApp and send message to Ali"))
        assertNull(DeviceMissionParser.parse("search Bebo song"))
    }

    @Test
    fun partialNamesNeverPickOneOfSeveralApps() {
        val apps = listOf(
            InstalledAppInfo("Google Drive", "com.google.android.apps.docs"),
            InstalledAppInfo("Google Photos", "com.google.android.apps.photos"),
            InstalledAppInfo("Gmail", "com.google.android.gm")
        )
        assertNull(PhoneControlEngine.selectBestAppMatch(apps, "google"))
        assertNull(PhoneControlEngine.selectBestAppMatch(apps, "ai"))
        assertEquals("com.google.android.apps.photos", PhoneControlEngine.selectBestAppMatch(apps, "photos")?.packageName)
    }

    @Test
    fun videoResultsAreRecognisedAndAdsSkipped() {
        assertTrue(ActionVerification.isVideoResult("Bebo song - 3 minutes - 2M views - play video"))
        assertFalse(ActionVerification.isVideoResult("Sponsored - buy now - play video"))
        assertFalse(ActionVerification.isVideoResult("Search"))
    }

    @Test
    fun accessibilitySettingIsMatchedExactly() {
        val pkg = "com.jarvis.assistant"
        val name = "$pkg.control.JarvisControlService"
        assertTrue(AutomationPermission.listsService("a/b:$pkg/.control.JarvisControlService", pkg, name))
        assertFalse(AutomationPermission.listsService("a/b", pkg, name))
        assertFalse(AutomationPermission.listsService(null, pkg, name))
    }

    @Test
    fun screenAgentAcceptsSearchStep() {
        assertEquals(AgentAction.Search("Bebo"), ScreenAgentPlanner.parse("{\"action\":\"search\",\"arg\":\"Bebo\"}"))
    }
}
