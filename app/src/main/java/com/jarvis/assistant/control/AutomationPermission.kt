package com.jarvis.assistant.control

/** Phone permissions that JARVIS automation relies on. */
enum class AutomationPermission(val title: String, val help: String) {
    ACCESSIBILITY("Accessibility", "Tap, type, scroll. If greyed out: App info → ⋮ → Allow restricted settings."),
    OVERLAY("Display over other apps", "Open apps while JARVIS is in the background."),
    NOTIFICATIONS("Notification access", "Exact 10-second seek and reading notifications."),
    MICROPHONE("Microphone", "Voice commands. Permissions → Microphone → Allow."),
    BATTERY("Ignore battery optimisation", "Stops Android from closing hands-free listening.");

    companion object {
        /** Whether Android's colon-separated enabled-services setting contains our service. */
        fun listsService(setting: String?, packageName: String, className: String): Boolean {
            val short = className.removePrefix(packageName)
            return setting.orEmpty().split(':').any {
                it.equals("$packageName/$className", ignoreCase = true) || it.equals("$packageName/$short", ignoreCase = true)
            }
        }
    }
}
