package com.jarvis.assistant

import com.jarvis.assistant.domain.AppNameMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppNameMatcherTest {
    private val apps = listOf("Snapchat", "Instagram", "Gallery", "Camera", "Facebook", "Netflix", "Amazon")

    @Test
    fun hindiAndUrduAppNamesMatchEnglishLabels() {
        val spoken = listOf("स्नैपचैट", "इंस्टाग्राम", "गैलरी", "कैमरा", "फेसबुक", "नेटफ्लिक्स", "अमेज\u093Cन")
        spoken.forEachIndexed { i, name -> assertEquals(name, i, AppNameMatcher.indexOfSoundMatch(apps, name)) }
        assertEquals(0, AppNameMatcher.indexOfSoundMatch(apps, "سنیپ چیٹ"))
    }

    @Test
    fun unknownOrEnglishNamesDoNotGuess() {
        assertNull(AppNameMatcher.indexOfSoundMatch(apps, "कैलकुलेटर"))
        assertNull(AppNameMatcher.indexOfSoundMatch(apps, "Gallry"))
    }
}
