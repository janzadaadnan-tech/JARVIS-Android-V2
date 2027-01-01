package com.jarvis.assistant

import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.domain.MemorySelector
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageAndMemoryTest {

    @Test
    fun `torch words inside a message do not toggle the torch`() {
        val cmd = NaturalCommandParser.parse("Ali ko WhatsApp message karo ke torch on karo")
        assertTrue("got $cmd", cmd is ParsedCommand.SendWhatsApp)
        assertEquals("torch on karo", (cmd as ParsedCommand.SendWhatsApp).message)
    }

    @Test
    fun `relevant memory is chosen over newer unrelated ones`() {
        val newer = (1..10).map { MemoryItem(title = "note $it", content = "unrelated entry $it") }
        val old = MemoryItem(title = "car", content = "my car number plate is blue")
        val picked = MemorySelector.select(newer + old, "what colour is my car plate")
        assertEquals(old, picked.first())
        assertEquals(8, picked.size)
    }

    @Test
    fun `spoken instructions are removed from the message`() {
        val cmd = NaturalCommandParser.parse("Ali ko WhatsApp pe message karo ke message ye karna hai ke torch on karo")
        assertTrue("got $cmd", cmd is ParsedCommand.SendWhatsApp)
        assertEquals("torch on karo", (cmd as ParsedCommand.SendWhatsApp).message)
    }
}
