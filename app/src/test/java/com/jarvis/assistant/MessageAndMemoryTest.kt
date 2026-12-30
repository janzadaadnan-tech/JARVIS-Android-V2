package com.jarvis.assistant

import com.jarvis.assistant.data.model.MemoryItem
import com.jarvis.assistant.domain.MemorySelector
import com.jarvis.assistant.domain.OfflineAssistantEngine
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
        assertEquals(old, picked.single())
        assertEquals(1, picked.size)
        assertTrue(picked.none { it.content.contains("unrelated") })
    }

    @Test
    fun `spoken instructions are removed from the message`() {
        val cmd = NaturalCommandParser.parse("Ali ko WhatsApp pe message karo ke message ye karna hai ke torch on karo")
        assertTrue("got $cmd", cmd is ParsedCommand.SendWhatsApp)
        assertEquals("torch on karo", (cmd as ParsedCommand.SendWhatsApp).message)
    }
    @Test
    fun `roman urdu memory query matches english memory without unrelated entries`() {
        val relevant = MemoryItem(title = "Car", content = "My car colour is blue")
        val unrelated = MemoryItem(title = "Work", content = "Meeting is on Friday")
        val picked = MemorySelector.select(listOf(unrelated, relevant), "meri gaari ka rang kya hai")
        assertEquals(listOf(relevant), picked)
    }

    @Test
    fun `empty relevance query returns no memories`() {
        val memories = listOf(MemoryItem(title = "Car", content = "Blue car"))
        assertTrue(MemorySelector.select(memories, "kya hai").isEmpty())
        assertTrue(MemorySelector.select(memories, "کیا ہے").isEmpty())
        assertTrue(MemorySelector.select(memories, "क्या है").isEmpty())
    }

    @Test
    fun `large integer square is routed through the deterministic calculator`() {
        val command = NaturalCommandParser.parse("square of 98765432123456789")
        assertTrue(command is ParsedCommand.Calculate)
        val expression = (command as ParsedCommand.Calculate).expression
        assertEquals(
            "9754610582533150213077274750190521",
            OfflineAssistantEngine.evaluateSimpleMath(expression)
        )
    }

}
