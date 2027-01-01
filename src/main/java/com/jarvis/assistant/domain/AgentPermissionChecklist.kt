package com.jarvis.assistant.domain

/** Pure permission snapshot used by the Settings onboarding and unit tests. */
data class AgentPermissionChecklist(
    val microphone: Boolean,
    val overlay: Boolean,
    val accessibility: Boolean,
    val notificationAccess: Boolean,
    val batteryUnrestricted: Boolean
) {
    val handsFreeListeningReady: Boolean get() = microphone
    val floatingOrbReady: Boolean get() = overlay
    val crossAppControlReady: Boolean get() = accessibility
    val notificationFeaturesReady: Boolean get() = notificationAccess
    val recommendedSetupComplete: Boolean
        get() = microphone && overlay && accessibility && notificationAccess && batteryUnrestricted

    fun missingItems(): List<String> = buildList {
        if (!microphone) add("Microphone")
        if (!overlay) add("Display over other apps")
        if (!accessibility) add("Accessibility service")
        if (!notificationAccess) add("Notification access")
        if (!batteryUnrestricted) add("Battery optimization exemption")
    }
}
