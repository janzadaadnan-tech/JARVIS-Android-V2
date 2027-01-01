package com.jarvis.assistant

import com.jarvis.assistant.control.ActionStep
import com.jarvis.assistant.control.SequencePlanner
import com.jarvis.assistant.control.UrduNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrduNormalizerTest {

    @Test
    fun misheardSearchWordAndCommandWordsAreStrippedFromQuery() {
        // Whisper heard "سرچ" as "برج"; the query must be the clean entity only.
        val clean = UrduNormalizer.cleanSlot("برج میں لکھو کہ آج کی تازہ بریکنگ نیوز اور")
        assertEquals("آج کی تازہ بریکنگ نیوز", clean)
    }

    @Test
    fun englishCommandWordsAreStrippedAndNameKept() {
        assertEquals("Adnan Khan", UrduNormalizer.cleanSlot("search mein Adnan Khan likho"))
    }

    @Test
    fun urduSearchSentenceBecomesTypeAndSubmitSteps() {
        val steps = SequencePlanner.segment("برج میں لکھو کہ آج کی تازہ بریکنگ نیوز اور")
        assertTrue(steps != null && steps.contains(ActionStep.TypeText("آج کی تازہ بریکنگ نیوز")))
    }

    @Test
    fun compoundCommandNeverPutsCommandWordsInsideSearchBox() {
        val steps = SequencePlanner.segment(
            "YouTube open karke search mein Adnan Khan likho, search karo aur pehli video pe click karo"
        )
        assertTrue(steps != null)
        val typed = steps!!.filterIsInstance<ActionStep.TypeText>().map { it.text }
        assertEquals(listOf("Adnan Khan"), typed)
        assertTrue(steps.contains(ActionStep.ClickFirstResult("video")))
    }

    @Test
    fun youtubeSpellingVariantsNormalize() {
        assertEquals("YouTube", UrduNormalizer.canonicalApp("یوٹیوب"))
    }

    @Test
    fun alarmSentenceParsesToTwentyFourHourTime() {
        val steps = SequencePlanner.segment("Subah 10 baje ka alarm set kar do aur YouTube kholo")
        assertTrue(steps != null && steps.first() == ActionStep.SetAlarm(10, 0))
    }

    @Test
    fun brainJsonReadsNewSchemaWithReplyFields() {
        val json = """{"intent_type":"chat_and_action","mood":"sad","reply_text":"Ji bilkul","speak_reply":true,
            "needs_clarification":false,"tasks":[{"action":"media_control","op":"volume_up"}]}"""
        val plan = SequencePlanner.parsePlan(json)
        assertTrue(plan != null)
        assertEquals("actions", plan!!.intent)
        assertEquals("Ji bilkul", plan.replyText)
        assertTrue(plan.speakReply)
        assertEquals(1, plan.steps.size)
    }
}
