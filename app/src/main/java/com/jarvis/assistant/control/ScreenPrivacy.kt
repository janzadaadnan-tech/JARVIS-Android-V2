package com.jarvis.assistant.control

import com.jarvis.assistant.notifications.JarvisNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Screen-share / recording detector. Two signals:
 *  1. The system's screen-share notification, seen through the NotificationListenerService.
 *  2. `dumpsys media_projection` through Shizuku, when Shizuku is running.
 * The dumpsys line format is not verified on every device, so the check only counts a projection
 * that is actually set (not `null`). When neither signal is available, sharing is reported as off.
 */
object ScreenPrivacy {
    private val _sharing = MutableStateFlow(false)
    val sharing: StateFlow<Boolean> = _sharing.asStateFlow()

    private val activeProjection = Regex("""mProjection\s*[=:]\s*(?!null\b)\S+""")

    /** Refreshes [sharing]. Call every few seconds while the hands-free panel is visible. */
    suspend fun refresh() {
        val notification = runCatching { JarvisNotificationListener.screenShareActive() }.getOrDefault(false)
        val projection = runCatching {
            ShizukuBridge.execute("dumpsys media_projection").getOrNull()?.let { activeProjection.containsMatchIn(it) } ?: false
        }.getOrDefault(false)
        _sharing.value = notification || projection
    }
}
