package com.jarvis.assistant.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechVoicePlannerTest {

    private fun voice(id: String, lang: String, offline: Boolean = true, installed: Boolean = true, quality: Int = 300) =
        SpeechVoiceOption(id, lang, offline, installed, quality)

    @Test fun installedOfflineUrduVoiceIsPreferred() {
        val choice = SpeechVoicePlanner.choose(
            listOf(voice("hi-in-a", "hi"), voice("ur-pk-local", "ur"))
        ) as SpeechVoiceChoice.Chosen
        assertEquals("ur-pk-local", choice.option.id)
        assertEquals(SpeechVoiceTier.URDU, choice.tier)
        assertNull(choice.warning)
    }

    @Test fun offlineVoiceBeatsNetworkVoiceEvenWithLowerQuality() {
        val choice = SpeechVoicePlanner.choose(
            listOf(voice("ur-net", "ur", offline = false, quality = 500), voice("ur-off", "ur", offline = true, quality = 200))
        ) as SpeechVoiceChoice.Chosen
        assertEquals("ur-off", choice.option.id)
    }

    @Test fun hindiIsUsedWithWarningWhenNoUrduVoiceExists() {
        val choice = SpeechVoicePlanner.choose(
            listOf(voice("hi-in", "hi"), voice("en-us", "en"))
        ) as SpeechVoiceChoice.Chosen
        assertEquals(SpeechVoiceTier.HINDI, choice.tier)
        assertTrue(choice.warning!!.contains("Hindi voice"))
    }

    @Test fun englishIsLastResortWithPoorPronunciationWarning() {
        val choice = SpeechVoicePlanner.choose(listOf(voice("en-us", "en"))) as SpeechVoiceChoice.Chosen
        assertEquals(SpeechVoiceTier.ENGLISH, choice.tier)
        assertTrue(choice.warning!!.contains("Pronunciation of Urdu words will be poor"))
    }

    @Test fun uninstalledUrduVoiceGivesClearMissingDataMessage() {
        val choice = SpeechVoicePlanner.choose(listOf(voice("ur-pk", "ur", installed = false)))
        assertTrue(choice is SpeechVoiceChoice.MissingData)
        assertEquals(SpeechVoicePlanner.URDU_MISSING, (choice as SpeechVoiceChoice.MissingData).message)
    }

    @Test fun uninstalledUrduButInstalledHindiStillSpeaksWithWarning() {
        val choice = SpeechVoicePlanner.choose(
            listOf(voice("ur-pk", "ur", installed = false), voice("hi-in", "hi"))
        ) as SpeechVoiceChoice.Chosen
        assertEquals(SpeechVoiceTier.HINDI, choice.tier)
    }

    @Test fun noVoicesAtAllIsNone() {
        assertEquals(SpeechVoiceChoice.None, SpeechVoicePlanner.choose(emptyList()))
    }

    @Test fun sentencesSplitOnPunctuationAndSkipBlanks() {
        assertEquals(
            listOf("Ab hum chalte hain.", "Yeh kya hai?", "Dekho!"),
            NarrationText.sentences("  Ab hum chalte hain.   Yeh kya hai?  Dekho!  ")
        )
    }

    @Test fun blankTextHasNoSentences() {
        assertTrue(NarrationText.sentences("   ").isEmpty())
    }

    @Test fun longSentenceIsBrokenIntoEngineSizedPieces() {
        val long = List(120) { "word$it" }.joinToString(" ") + "."
        val pieces = NarrationText.sentences(long)
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.length <= NarrationText.MAX_PIECE_LENGTH })
        assertEquals(long.replace(" ", ""), pieces.joinToString("").replace(" ", ""))
    }
}
