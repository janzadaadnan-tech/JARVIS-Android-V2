package com.jarvis.assistant.control

import com.jarvis.assistant.domain.DeviceStep
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.domain.NavigationAction
import com.jarvis.assistant.domain.YouTubeActionMode
import kotlinx.coroutines.delay

data class MissionReport(val text: String, val failed: Boolean)

/**
 * Runs parsed steps one at a time. Stops at the first step that cannot be done, or if another app
 * comes to the front, and reports what really happened.
 */
class DeviceMissionRunner(
    private val phoneControl: PhoneControlEngine,
    private val mediaTransport: MediaTransport
) {
    suspend fun run(steps: List<DeviceStep>): MissionReport {
        val lines = mutableListOf<String>()
        var target: String? = null
        var index = 0
        while (index < steps.size) {
            val step = steps[index]
            if (step !is DeviceStep.OpenApp && target != null && !awaitForeground(target, 3_000L)) {
                lines += "❌ Another app came to the front, so I stopped."
                return MissionReport(lines.joinToString("\n"), failed = true)
            }
            val outcome = if (step is DeviceStep.OpenApp) {
                val pkg = phoneControl.resolveAppPackage(step.name)
                if (pkg == null) {
                    ActionOutcome.Failed("${step.name} is not installed.")
                } else {
                    target = pkg
                    val next = steps.getOrNull(index + 1)
                    // YouTube's own search link is more dependable than tapping through its screens.
                    if (next is DeviceStep.Search && pkg == YOUTUBE_PACKAGE) {
                        index++
                        openThen(pkg, "Opened YouTube search for \"${next.query}\".") {
                            phoneControl.openYouTube(next.query, YouTubeActionMode.SEARCH)
                        }
                    } else {
                        openThen(pkg, "Opened ${step.name}.") { phoneControl.launchApp(pkg, step.name) }
                    }
                }
            } else {
                execute(step)
            }
            lines += when (outcome) {
                is ActionOutcome.Verified -> "• ${outcome.message}"
                is ActionOutcome.Unverified -> "• ${outcome.message}"
                is ActionOutcome.Failed -> "❌ ${outcome.message}"
            }
            if (outcome is ActionOutcome.Failed) {
                val left = steps.size - index - 1
                if (left > 0) lines += "Stopped. $left step(s) not run."
                return MissionReport(lines.joinToString("\n"), failed = true)
            }
            index++
            delay(STEP_GAP_MS)
        }
        return MissionReport(lines.joinToString("\n"), failed = false)
    }

    private suspend fun openThen(pkg: String, success: String, launch: () -> PhoneActionResult): ActionOutcome {
        val result = launch()
        if (result is PhoneActionResult.Failed) return ActionOutcome.Failed(result.message)
        return if (awaitForeground(pkg, 8_000L)) {
            ActionOutcome.Verified(success)
        } else {
            ActionOutcome.Failed("The app did not come to the front. Allow 'Display over other apps' for JARVIS.")
        }
    }

    private suspend fun awaitForeground(pkg: String, timeoutMs: Long): Boolean {
        var waited = 0L
        while (JarvisControlService.foregroundPackage() != pkg) {
            if (waited >= timeoutMs) return false
            delay(POLL_MS)
            waited += POLL_MS
        }
        return true
    }

    private suspend fun execute(step: DeviceStep): ActionOutcome = when (step) {
        is DeviceStep.OpenApp -> ActionOutcome.Failed("Unexpected open step.")
        is DeviceStep.Search -> JarvisControlService.searchInApp(step.query)
        is DeviceStep.TapResult -> JarvisControlService.tapResult(step.position)
        is DeviceStep.Tap -> tap(step.label)
        is DeviceStep.Scroll -> JarvisControlService.verifiedNavigate(
            if (step.down) NavigationAction.SCROLL_DOWN else NavigationAction.SCROLL_UP
        )
        is DeviceStep.Back -> JarvisControlService.verifiedNavigate(NavigationAction.BACK)
        is DeviceStep.Seek -> seek(step)
        is DeviceStep.PlayPause -> {
            val outcome = mediaTransport.control(MediaAction.PLAY_PAUSE)
            if (outcome.fallbackToKeys) {
                when (val sent = phoneControl.dispatchMediaAction(MediaAction.PLAY_PAUSE)) {
                    is PhoneActionResult.Success -> ActionOutcome.Unverified(sent.message)
                    else -> ActionOutcome.Failed("Could not send play/pause.")
                }
            } else if (outcome.succeeded) {
                ActionOutcome.Unverified(outcome.message)
            } else {
                ActionOutcome.Failed(outcome.message)
            }
        }
    }

    private suspend fun tap(label: String): ActionOutcome {
        ScreenAgentPlanner.sensitiveReason(AgentAction.Tap(label))?.let {
            return ActionOutcome.Failed("I stopped because $it. Please press that yourself.")
        }
        var outcome = JarvisControlService.verifiedClick(label)
        repeat(2) {
            if (outcome !is ActionOutcome.Failed) return outcome
            delay(1_200L)
            outcome = JarvisControlService.verifiedClick(label)
        }
        return outcome
    }

    /** Exact media-session seek first; otherwise YouTube's double-tap, which jumps 10 seconds. */
    private suspend fun seek(step: DeviceStep.Seek): ActionOutcome {
        val outcome = mediaTransport.seekRelative(step.seconds, step.forward)
        if (!outcome.fallbackToKeys && outcome.succeeded) {
            return if (outcome.verified) ActionOutcome.Verified(outcome.message) else ActionOutcome.Unverified(outcome.message)
        }
        return JarvisControlService.doubleTapSeek(step.seconds, step.forward)
    }

    private companion object {
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        const val POLL_MS = 250L
        const val STEP_GAP_MS = 900L
    }
}
