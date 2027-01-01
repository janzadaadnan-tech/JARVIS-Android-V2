package com.jarvis.assistant.friday

/** Follow-up instructions a user can give while a mission is active. */
enum class MissionFollowUp { CONTINUE, SKIP_STEP, CANCEL }

/**
 * Recognises "Continue", "Skip this step" and "Cancel mission" (and Roman Urdu / Hindi-Latin
 * equivalents) as mission control, not as new commands.
 *
 * Deliberately narrow: approvals such as "yes" or "haan" are not accepted as CONTINUE, so a
 * sensitive step is only approved by an explicit instruction.
 */
object MissionCommandParser {

    private val wakePrefix = Regex("""^(?:(?:hey|ok|okay|friday|jarvis)[\s,:!.\-]+)+""")
    private val trailingPunctuation = Regex("""[\s.!?،۔।]+$""")
    private val whitespace = Regex("""\s+""")

    private val cancelPhrases = setOf(
        "cancel",
        "cancel mission",
        "mission cancel",
        "stop mission",
        "abort mission",
        "cancel karo",
        "mission cancel karo",
        "mission band karo",
        "mission khatam karo",
        "mission roko",
        "mission stop",
        "stop mission karo",
        "mission stop karo"
    )

    private val skipPhrases = setOf(
        "skip",
        "skip this step",
        "skip step",
        "skip karo",
        "step skip karo",
        "is step ko chhodo",
        "ye step chhodo",
        "is step chhodo",
        "step chhodo"
    )

    private val continuePhrases = setOf(
        "continue",
        "continue mission",
        "mission continue karo",
        "continue karo",
        "go on",
        "go ahead",
        "proceed",
        "aage badho",
        "aage chalo",
        "jari rakho"
    )

    fun parse(raw: String): MissionFollowUp? {
        val normalized = raw.trim()
            .lowercase()
            .replace(wakePrefix, "")
            .replace(trailingPunctuation, "")
            .replace(whitespace, " ")
        return when (normalized) {
            in cancelPhrases -> MissionFollowUp.CANCEL
            in skipPhrases -> MissionFollowUp.SKIP_STEP
            in continuePhrases -> MissionFollowUp.CONTINUE
            else -> null
        }
    }
}
