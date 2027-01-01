package com.jarvis.assistant.mood
import java.time.LocalTime
data class NudgeContext(val batteryPercent: Int, val isCharging: Boolean, val now: LocalTime, val lastNudgeAgeMinutes: Long, val doNotDisturb: Boolean, val enabled: Boolean)
/** Pure policy; caller owns opt-in, notification permission, DND checks and scheduling. */
object ProactiveNudgePolicy {
    fun reminder(context: NudgeContext): String? {
        if (!context.enabled || context.doNotDisturb || context.lastNudgeAgeMinutes < 45) return null
        val lateNight = context.now >= LocalTime.of(23, 30) || context.now < LocalTime.of(5, 0)
        if (context.batteryPercent in 0..19 && lateNight && !context.isCharging)
            return "Sir, battery ${context.batteryPercent}% hai. Phone charge par laga dein."
        if (lateNight) return "Sir, kaafi raat ho gayi hai. Agar zaroori kaam mukammal hain to araam kar lein."
        return null
    }
}
