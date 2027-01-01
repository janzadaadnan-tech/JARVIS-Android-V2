package com.jarvis.assistant.security.surveillance

import android.content.Context

/**
 * Holds the phone-camera monitor and its event history for the app process, so history survives
 * switching hub modules. The camera itself is only running while the Surveillance screen is open
 * (the screen stops it when it leaves composition).
 *
 * History is in memory only. It is cleared when the app process ends.
 */
object SurveillanceSession {

    private val log = SecurityEventLog()

    @Volatile
    private var monitor: PhoneCameraMotionMonitor? = null

    @Synchronized
    fun monitor(context: Context): PhoneCameraMotionMonitor {
        monitor?.let { return it }
        val created = PhoneCameraMotionMonitor(context.applicationContext, log)
        monitor = created
        return created
    }

    /** Newest first. */
    fun events(): List<SecurityEvent> = log.snapshot()
}
