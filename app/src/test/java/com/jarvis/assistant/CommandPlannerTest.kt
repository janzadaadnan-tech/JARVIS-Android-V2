package com.jarvis.assistant

import com.jarvis.assistant.domain.CommandPlanner
import com.jarvis.assistant.domain.ParsedCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandPlannerTest {

    @Test
    fun `splits two phone commands`() {
        val steps = CommandPlanner.plan("Jarvis, torch on karo aur battery batao")!!
        assertEquals(2, steps.size)
        assertTrue(steps[0].command is ParsedCommand.ToggleFlashlight)
        assertTrue(steps[1].command is ParsedCommand.CheckBattery)
    }

    @Test
    fun `keeps unsupported instruction as an honest failed step`() {
        val steps = CommandPlanner.plan("torch on karo, mujhe mausam batao, aur battery batao")!!
        assertEquals(3, steps.size)
        assertTrue(steps[1].command is ParsedCommand.None)
    }

    @Test
    fun `single commands are not split`() {
        assertNull(CommandPlanner.plan("torch on karo"))
        assertNull(CommandPlanner.plan("Play Tom and Jerry on YouTube"))
    }

    @Test
    fun `youtube open then play stays one request`() {
        assertNull(CommandPlanner.plan("YouTube kholo aur Tum Hi Ho chalao"))
    }

    @Test
    fun `message text with aur is never cut apart`() {
        assertNull(CommandPlanner.plan("Ali ko WhatsApp message karo ke torch on karo aur battery batao"))
    }

    @Test
    fun `long multi action request keeps ordered steps`() {
        val steps = CommandPlanner.plan(
            "Jarvis, torch on karo, volume 40 percent karo, brightness 60 percent karo aur battery batao"
        )!!
        assertEquals(4, steps.size)
        assertTrue(steps[0].command is ParsedCommand.ToggleFlashlight)
        assertTrue(steps[1].command is ParsedCommand.AdjustVolume)
        assertTrue(steps[2].command is ParsedCommand.SetBrightness)
        assertTrue(steps[3].command is ParsedCommand.CheckBattery)
    }
}
