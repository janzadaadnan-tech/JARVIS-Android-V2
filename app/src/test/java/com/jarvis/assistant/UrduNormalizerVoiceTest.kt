package com.jarvis.assistant

import com.jarvis.assistant.control.ActionStep
import com.jarvis.assistant.control.SequencePlanner
import com.jarvis.assistant.control.UrduNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrduNormalizerVoiceTest {
    @Test
    fun `Hindi search removes trailing scroll instruction`() {
        assertEquals(
            "आज की ताजा breaking news",
            UrduNormalizer.cleanSlot("आज की ताजा breaking news और थोड़ा सा स्क्रॉल कर दो")
        )
    }

    @Test
    fun `Roman Urdu search removes trailing scroll instruction`() {
        assertEquals(
            "aaj ki taza breaking news",
            UrduNormalizer.cleanSlot("aaj ki taza breaking news aur thora sa scroll kar do")
        )
    }

    @Test
    fun `Urdu script search removes trailing scroll instruction`() {
        assertEquals(
            "آج کی تازہ بریکنگ نیوز",
            UrduNormalizer.cleanSlot("آج کی تازہ بریکنگ نیوز اور تھوڑا سا اسکرول کر دو")
        )
    }

    @Test
    fun `meaningful conjunction inside a name is preserved`() {
        assertEquals("Tom and Jerry", UrduNormalizer.cleanSlot("Tom and Jerry"))
    }

    @Test
    fun `planner accepts exact relative media seek`() {
        val parsed = SequencePlanner.parsePlan(
            """{"intent_type":"action_only","mood":"neutral","tasks":[{"action":"seek_media","seconds":10,"direction":"forward"}]}"""
        )
        assertTrue(parsed?.steps?.singleOrNull() is ActionStep.SeekMedia)
        assertEquals(ActionStep.SeekMedia(10, true), parsed?.steps?.single())
    }
}
