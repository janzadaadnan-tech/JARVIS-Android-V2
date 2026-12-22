package com.jarvis.assistant

import com.jarvis.assistant.voice.CustomVoiceCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CustomVoiceCatalogTest {

    @Test
    fun `matches exact and normalized welcome transcript`() {
        val exact = CustomVoiceCatalog.findClipForText(CustomVoiceCatalog.WELCOME_TRANSCRIPT)
        assertNotNull(exact)
        assertEquals(CustomVoiceCatalog.WELCOME_CLIP_KEY, exact?.key)

        val loose = CustomVoiceCatalog.findClipForText("Hello! Main JARVIS hoon, aapka personal AI assistant.")
        assertNotNull(loose)
        assertEquals(CustomVoiceCatalog.WELCOME_CLIP_KEY, loose?.key)
    }

    @Test
    fun `matches legacy english welcome greeting`() {
        val legacy = CustomVoiceCatalog.findClipForText("Welcome back. I am JARVIS, ready to assist you.")
        assertNotNull(legacy)
        assertEquals(CustomVoiceCatalog.WELCOME_CLIP_KEY, legacy?.key)
    }

    @Test
    fun `returns null for dynamic AI replies so TTS fallback runs`() {
        assertNull(CustomVoiceCatalog.findClipForText("The capital of Pakistan is Islamabad."))
        assertNull(CustomVoiceCatalog.findClipForText("Battery is at 78% (Battery)."))
        assertNull(CustomVoiceCatalog.findClipForText(""))
    }

    @Test
    fun `looks up clip by stable key`() {
        assertNotNull(CustomVoiceCatalog.clipByKey(CustomVoiceCatalog.WELCOME_CLIP_KEY))
        assertNull(CustomVoiceCatalog.clipByKey("missing_clip"))
        assertNull(CustomVoiceCatalog.clipByKey(null))
    }
}
