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

    /** Quota exhaustion: wait a full day before asking the cloud again. */
    const val QUOTA_RETRY_DELAY_MS = 24L * 60L * 60L * 1000L
    /** Any other cloud failure: wait an hour before trying again. */
    const val ERROR_RETRY_DELAY_MS = 60L * 60L * 1000L
    private const val PREFS_NAME = "jarvis_voice_greeting"
    private const val KEY_RETRY_AFTER_MS = "cloud_retry_after_ms"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** False while a recent cloud failure is still cooling down, so launches do not retry on every start. */
    fun cloudRetryAllowed(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs >= prefs(context).getLong(KEY_RETRY_AFTER_MS, 0L)

    /** Remembers a cloud failure. A quota error waits [QUOTA_RETRY_DELAY_MS], other errors wait [ERROR_RETRY_DELAY_MS]. */
    fun markCloudFailed(context: Context, quotaExceeded: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val delay = if (quotaExceeded) QUOTA_RETRY_DELAY_MS else ERROR_RETRY_DELAY_MS
        prefs(context).edit().putLong(KEY_RETRY_AFTER_MS, nowMs + delay).apply()
    }

    /** True when an error message from the Worker or ElevenLabs means the account quota is used up. */
    fun isQuotaError(message: String): Boolean =
        message.contains("quota", ignoreCase = true)

    /** Test helper: makes the gate available again. Not used by the app. */
    internal fun resetForTests() {
        claimed.set(false)
    }
}
