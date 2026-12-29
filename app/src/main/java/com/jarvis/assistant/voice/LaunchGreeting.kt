package com.jarvis.assistant.voice

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Makes the launch greeting play once per cold app start (one process).
 * Returning to the home screen or recreating the activity does not play it again,
 * because the flag lives in the process, not in the screen or the ViewModel.
 */
object LaunchGreetingGate {

    const val GREETING_TEXT = "Welcome back, Boss."

    private val claimed = AtomicBoolean(false)

    /** True only for the first caller in this process. */
    fun tryClaim(): Boolean = claimed.compareAndSet(false, true)

    /** Test helper: makes the gate available again. Not used by the app. */
    internal fun resetForTests() {
        claimed.set(false)
    }
}
