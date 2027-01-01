package com.jarvis.assistant.friday

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MissionCommandParserTest {

    @Test
    fun continuePhrasesAreRecognised() {
        assertEquals(MissionFollowUp.CONTINUE, MissionCommandParser.parse("Continue"))
        assertEquals(MissionFollowUp.CONTINUE, MissionCommandParser.parse("continue mission."))
        assertEquals(MissionFollowUp.CONTINUE, MissionCommandParser.parse("FRIDAY, continue"))
        assertEquals(MissionFollowUp.CONTINUE, MissionCommandParser.parse("aage badho"))
    }

    @Test
    fun skipPhrasesAreRecognised() {
        assertEquals(MissionFollowUp.SKIP_STEP, MissionCommandParser.parse("Skip this step"))
        assertEquals(MissionFollowUp.SKIP_STEP, MissionCommandParser.parse("skip"))
        assertEquals(MissionFollowUp.SKIP_STEP, MissionCommandParser.parse("is step ko chhodo"))
    }

    @Test
    fun cancelPhrasesAreRecognised() {
        assertEquals(MissionFollowUp.CANCEL, MissionCommandParser.parse("Cancel mission"))
        assertEquals(MissionFollowUp.CANCEL, MissionCommandParser.parse("jarvis cancel karo!"))
    }

    @Test
    fun ordinaryCommandsAndWeakApprovalsAreNotFollowUps() {
        // "yes" and "haan" are not accepted as approval. Sensitive steps need an explicit Continue.
        assertNull(MissionCommandParser.parse("yes"))
        assertNull(MissionCommandParser.parse("haan"))
        assertNull(MissionCommandParser.parse("open YouTube"))
        assertNull(MissionCommandParser.parse("continue watching my show on Netflix"))
        assertNull(MissionCommandParser.parse(""))
    }
}
