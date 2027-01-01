package com.jarvis.assistant.automation

/** A destructive automation step waiting a short while for the user to say "confirm". */
object PendingAutomation {
    private const val WINDOW_MS = 30_000L
    private val yes = Regex(
        """^(?:(?:hey\s+)?jarvis[\s,]*)?(?:yes\s+)?(?:confirm|confirmed)(?:\s+(?:karo|kar do|it))?$|^(?:jarvis[\s,]*)?(?:haan|han|ji haan)\s+(?:confirm\s+)?(?:karo|kar do)$|^کنفرم(?:\s+کرو)?$|^कन्फर्म(?:\s+करो)?$""",
        RegexOption.IGNORE_CASE
    )
    private var plan: AutomationPlan? = null
    private var at = 0L

    fun hold(pending: AutomationPlan, now: Long = System.currentTimeMillis()) {
        plan = pending
        at = now
    }

    /** The waiting plan if [command] confirms it in time. Any other command drops it. */
    fun take(command: String, now: Long = System.currentTimeMillis()): AutomationPlan? {
        val waiting = plan
        plan = null
        return waiting?.takeIf { now - at <= WINDOW_MS && yes.matches(command.trim().trimEnd('.', '!', '۔', '।')) }
    }
}
