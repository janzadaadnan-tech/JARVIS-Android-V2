package com.jarvis.assistant.control

import kotlinx.coroutines.delay

/** Result of an accessibility or phone action, after checking what actually happened. */
sealed class ActionOutcome {
    /** The action was performed and the screen changed as expected. */
    data class Verified(val message: String) : ActionOutcome()

    /** The action was sent, but the change could not be confirmed. The message says so. */
    data class Unverified(val message: String) : ActionOutcome()

    /** The action could not be performed at all. */
    data class Failed(val message: String) : ActionOutcome()
}

/**
 * Verification rules shared by accessibility actions. Kept free of Android types so the decisions
 * can be unit tested.
 *
 * An action is only reported as Verified when the visible screen text or the foreground app
 * changed afterwards. Otherwise it is Unverified, and the reply says that JARVIS could not confirm it.
 */
object ActionVerification {
    /** True when an accessibility description reads like a video search result, not an ad or button. */
    fun isVideoResult(description: String): Boolean {
        val label = description.lowercase()
        if (label.startsWith("sponsored") || label.contains("- sponsored")) return false
        return label.contains("play video") || (label.length > 25 && Regex("\\bviews\\b").containsMatchIn(label))
    }

    const val POLL_INTERVAL_MS = 250L
    const val WAIT_FOR_CHANGE_MS = 1_500L
    const val READBACK_DELAY_MS = 300L

    fun decide(
        performed: Boolean,
        before: List<String>,
        after: List<String>,
        verifiedMessage: String,
        unverifiedMessage: String,
        notPerformedMessage: String
    ): ActionOutcome = when {
        !performed -> ActionOutcome.Failed(notPerformedMessage)
        before != after -> ActionOutcome.Verified(verifiedMessage)
        else -> ActionOutcome.Unverified(unverifiedMessage)
    }

    /** Polls the screen until it differs from [before], or the wait time runs out. */
    suspend fun awaitChange(before: List<String>, read: () -> List<String>): List<String> {
        var current = read()
        var waited = 0L
        while (current == before && waited < WAIT_FOR_CHANGE_MS) {
            delay(POLL_INTERVAL_MS)
            waited += POLL_INTERVAL_MS
            current = read()
        }
        return current
    }

    /** True when the text read back from the field contains what was typed. */
    fun typedMatches(expected: String, actual: String?): Boolean {
        val wanted = expected.trim()
        if (wanted.isEmpty() || actual == null) return false
        return actual.contains(wanted, ignoreCase = true)
    }
}
