package com.jarvis.assistant.voice

import android.content.Context
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Makes the launch greeting play once per cold app start (one process).
 * Returning to the home screen or recreating the activity does not play it again,
 * because the flag lives in the process, not in the screen or the ViewModel.
 *
 * The greeting audio is synthesized once through the Worker and saved on the device, so later
 * cold launches play the saved file and make no cloud call. The file name carries a version so that
 * changing [GREETING_TEXT] invalidates the old copy.
 */
object LaunchGreetingGate {

    const val GREETING_TEXT = "Welcome back, Boss."
    private const val CACHE_NAME = "launch_greeting_v1.mp3"

    private val claimed = AtomicBoolean(false)

    /** True only for the first caller in this process. */
    fun tryClaim(): Boolean = claimed.compareAndSet(false, true)

    /** Where the synthesized greeting is saved (app private storage). */
    fun cacheFile(context: Context): File = File(File(context.filesDir, "voice"), CACHE_NAME)

    /** Test helper: makes the gate available again. Not used by the app. */
    internal fun resetForTests() {
        claimed.set(false)
    }
}
