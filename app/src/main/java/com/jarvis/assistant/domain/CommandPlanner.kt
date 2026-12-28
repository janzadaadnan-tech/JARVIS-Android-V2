package com.jarvis.assistant.domain

/** One part of a multi-command sentence. [command] is [ParsedCommand.None] when JARVIS cannot do it. */
data class PlannedStep(val text: String, val command: ParsedCommand)

/**
 * Splits one sentence such as "torch on karo, kal 7 baje alarm lagao aur YouTube par song chalao"
 * into ordered steps. Returns null whenever the sentence should stay a single command, so the
 * existing [NaturalCommandParser] behaviour is unchanged for everything else.
 */
object CommandPlanner {

    private val separator = Regex(
        """(?i)\s*(?:[,;،؛।]|\b(?:and\s+then|and|aur\s+phir|aur|phir|then)\b|(?<=\s)(?:اور|پھر|और|फिर)(?=\s))\s*"""
    )

    private val wakeOnly = Regex("""(?i)^(?:(?:hey|hi|ok|okay|hello|suno)\s+)*(?:jarvis|jarves|jarvish|جاروس|जार्विस)\b[\s,:!\-]*""")

    /** Unrecognised parts are only reported as steps when they clearly sound like an instruction. */
    private val commandEnding = Regex(
        """(?i)(?:\b(?:karo|kar\s+do|batao|bata\s+do|bhejo|bhej\s+do|lagao|laga\s+do|chalao|kholo|dikhao|sunao)|کرو|بتاؤ|بھیجو|لگاؤ|چلاؤ|کھولو|करो|बताओ|भेजो|लगाओ|चलाओ|खोलो)[.!?۔।]*$"""
    )

    /** Dictated message text can contain other commands, so these sentences are never split. */
    private val messageWords = Regex("""(?i)\b(?:message|msg|sms|text)\b|میسج|پیغام|मैसेज|संदेश""")

    fun plan(rawInput: String, nowMillis: Long = System.currentTimeMillis()): List<PlannedStep>? {
        val input = rawInput.trim().replace(wakeOnly, "")
        if (input.isBlank() || messageWords.containsMatchIn(input)) return null

        // Free-text commands may legitimately contain "and"/commas: never cut a message or note apart.
        val whole = NaturalCommandParser.parse(input, nowMillis)
        if (isFreeText(whole)) return null

        val parts = input.split(separator).map { it.trim() }.filter { it.isNotBlank() }
        if (parts.size < 2) return null

        val steps = parts.map { PlannedStep(it, NaturalCommandParser.parse(it, nowMillis)) }
        val known = steps.filter { it.command !is ParsedCommand.None }
        if (known.size < 2) return null
        if (steps.any { it.command is ParsedCommand.None && !commandEnding.containsMatchIn(it.text) }) return null

        // "YouTube kholo aur Tum Hi Ho chalao" is one YouTube request, not two.
        // Likewise a title with "and" in it: "Play Tom and Jerry on YouTube".
        val opensYouTube = known.any { isBareYouTubeOpen(it.command) }
        if (opensYouTube && whole is ParsedCommand.PlayOnYouTube && !isBareYouTubeOpen(whole)) return null
        val youTubePlays = known.count { it.command is ParsedCommand.PlayOnYouTube && !isBareYouTubeOpen(it.command) }
        if (youTubePlays > 1 || (opensYouTube && youTubePlays > 0)) return null
        return steps
    }

    private fun isFreeText(command: ParsedCommand): Boolean = when (command) {
        is ParsedCommand.SendWhatsApp,
        is ParsedCommand.SendSms,
        is ParsedCommand.SaveMemory,
        is ParsedCommand.RecallMemory,
        is ParsedCommand.CopyToClipboard,
        is ParsedCommand.ShareText,
        is ParsedCommand.Calculate,
        is ParsedCommand.ChromeSearch,
        is ParsedCommand.RepeatLastSearch -> true
        is ParsedCommand.CreateReminder -> !command.isAlarm
        else -> false
    }

    private fun isBareYouTubeOpen(command: ParsedCommand): Boolean =
        (command is ParsedCommand.OpenApp && command.appQuery.replace(" ", "").equals("youtube", ignoreCase = true)) ||
            (command is ParsedCommand.PlayOnYouTube && command.mode == YouTubeActionMode.OPEN)
}
