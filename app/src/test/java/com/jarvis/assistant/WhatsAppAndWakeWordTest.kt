package com.jarvis.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.control.PhoneControlEngine
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.voice.WakeWordDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WhatsAppAndWakeWordTest {

    @Test
    fun `parses Roman Urdu and English WhatsApp messaging commands`() {
        val noMsg = NaturalCommandParser.parse("Hussain ko WhatsApp message karo")
        assertTrue(noMsg is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (noMsg as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("", noMsg.message)

        val withMsg = NaturalCommandParser.parse("JARVIS Hussain ko WhatsApp message karo Assalam o Alaikum")
        assertTrue(withMsg is ParsedCommand.SendWhatsApp)
        assertEquals("Hussain", (withMsg as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("Assalam o Alaikum", withMsg.message)

        val en = NaturalCommandParser.parse("send WhatsApp message to Ali saying I will call soon")
        assertTrue(en is ParsedCommand.SendWhatsApp)
        assertEquals("Ali", (en as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("I will call soon", en.message)

        val onWa = NaturalCommandParser.parse("message Sara on WhatsApp saying hello")
        assertTrue(onWa is ParsedCommand.SendWhatsApp)
        assertEquals("Sara", (onWa as ParsedCommand.SendWhatsApp).recipient)
        assertEquals("hello", onWa.message)

        // Plain "open WhatsApp" must stay OpenApp
        val openWa = NaturalCommandParser.parse("WhatsApp kholo")
        assertTrue(openWa is ParsedCommand.OpenApp)
    }

    @Test
    fun `normalizes phone numbers cleanly for WhatsApp links`() {
        assertEquals("923001234567", PhoneControlEngine.normalizePhoneForWhatsApp("+92 300-1234567"))
        assertEquals("923001234567", PhoneControlEngine.normalizePhoneForWhatsApp("00923001234567"))
        assertEquals("923001234567", PhoneControlEngine.normalizePhoneForWhatsApp("03001234567"))
        assertEquals("15551234567", PhoneControlEngine.normalizePhoneForWhatsApp("+1 (555) 123-4567"))
    }

    @Test
    fun `reports real error when WhatsApp is not installed and never claims message sent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = PhoneControlEngine(context)

        val prepResult = engine.prepareWhatsAppConfirmation("03001234567", "Salam")
        assertTrue(prepResult is PhoneActionResult.Failed)
        val msg = (prepResult as PhoneActionResult.Failed).message
        assertTrue(msg.contains("not installed", ignoreCase = true))
        assertFalse(msg.contains("sent", ignoreCase = true))

        val execResult = engine.executeOpenWhatsAppChat("Hussain", "03001234567", "Salam")
        assertTrue(execResult is PhoneActionResult.Failed)
        assertTrue((execResult as PhoneActionResult.Failed).message.contains("Nothing was sent", ignoreCase = true))
    }

    @Test
    fun `detects Jarvis wake word and extracts trailing commands`() {
        val bare = WakeWordDetector.detect("Hey Jarvis")
        assertTrue(bare.detected)
        assertEquals("", bare.trailingCommand)

        val inline = WakeWordDetector.detect("Jarvis Hussain ko WhatsApp message karo")
        assertTrue(inline.detected)
        assertEquals("Hussain ko WhatsApp message karo", inline.trailingCommand)

        val variant = WakeWordDetector.detect("ok jarvish battery status")
        assertTrue(variant.detected)
        assertEquals("battery status", variant.trailingCommand)

        val urdu = WakeWordDetector.detect("جاروس")
        assertTrue(urdu.detected)

        val hindi = WakeWordDetector.detect("जार्विस टॉर्च ऑन")
        assertTrue(hindi.detected)

        val ambient = WakeWordDetector.detect("What time is dinner tonight")
        assertFalse(ambient.detected)
    }

    @Test
    fun `enforces wake word cooldown to prevent double activation`() {
        assertTrue(WakeWordDetector.shouldTrigger(nowMillis = 5_000L, lastTriggerMillis = 0L))
        assertFalse(WakeWordDetector.shouldTrigger(nowMillis = 5_000L, lastTriggerMillis = 4_000L))
        assertTrue(WakeWordDetector.shouldTrigger(nowMillis = 7_500L, lastTriggerMillis = 5_000L))
    }
}
