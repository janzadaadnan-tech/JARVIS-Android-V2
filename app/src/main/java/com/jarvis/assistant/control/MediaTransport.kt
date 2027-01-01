package com.jarvis.assistant.control

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import com.jarvis.assistant.domain.MediaAction
import com.jarvis.assistant.notifications.JarvisNotificationListener
import kotlinx.coroutines.delay

/** Pure media-position maths, free of Android types so it can be unit tested. */
object MediaMath {
    const val SEEK_TOLERANCE_MS = 3_000L

    /** Clamps to zero and to the track duration when the duration is known. */
    fun targetPosition(currentMs: Long, deltaMs: Long, durationMs: Long?): Long {
        val raw = (currentMs + deltaMs).coerceAtLeast(0L)
        return if (durationMs != null && durationMs > 0L) raw.coerceAtMost(durationMs) else raw
    }

    /**
     * Playback position now. While playing, the last reported position is advanced by the elapsed
     * time at the playback speed. While paused it is returned unchanged.
     */
    fun estimatePosition(positionMs: Long, updateTimeMs: Long, speed: Float, playing: Boolean, nowMs: Long): Long {
        if (!playing) return positionMs.coerceAtLeast(0L)
        val elapsed = (nowMs - updateTimeMs).coerceAtLeast(0L)
        return (positionMs + elapsed * speed.coerceAtLeast(0f)).toLong().coerceAtLeast(0L)
    }

    fun isAtTarget(actualMs: Long, targetMs: Long): Boolean =
        kotlin.math.abs(actualMs - targetMs) <= SEEK_TOLERANCE_MS

    /** m:ss, or h:mm:ss for long media. */
    fun formatTime(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}

/**
 * Outcome of a media action. [fallbackToKeys] means the exact control was not available, so the
 * caller may send a media key event instead (that path cannot confirm the result).
 */
data class MediaOutcome(
    val succeeded: Boolean,
    val verified: Boolean,
    val message: String,
    val fallbackToKeys: Boolean = false
)

/**
 * Controls the active media session through MediaController, so seek and replay can be exact and
 * can be checked. Requires JARVIS notification access (the same listener component is used).
 */
class MediaTransport(private val context: Context) {

    private fun hasAccess(): Boolean = JarvisNotificationListener.hasAccess(context)

    /** The playing session if there is one, otherwise the first active session. */
    private fun controller(): MediaController? {
        if (!hasAccess()) return null
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return null
        val component = ComponentName(context, JarvisNotificationListener::class.java)
        return try {
            val sessions = manager.getActiveSessions(component)
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull()
        } catch (error: SecurityException) {
            null
        }
    }

    private fun positionOf(controller: MediaController): Long? {
        val state = controller.playbackState ?: return null
        return MediaMath.estimatePosition(
            positionMs = state.position,
            updateTimeMs = state.lastPositionUpdateTime,
            speed = state.playbackSpeed,
            playing = state.state == PlaybackState.STATE_PLAYING,
            nowMs = System.currentTimeMillis()
        )
    }

    private fun durationOf(controller: MediaController): Long? =
        controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L }

    private fun supports(controller: MediaController, action: Long): Boolean =
        ((controller.playbackState?.actions ?: 0L) and action) != 0L

    private fun title(controller: MediaController): String? =
        controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)

    /** Seeks by [seconds] relative to the current position, and checks the new position. */
    suspend fun seekRelative(seconds: Int, forward: Boolean): MediaOutcome {
        val controller = controller()
            ?: return noSession(fallback = !hasAccess(), action = "seek")
        if (!supports(controller, PlaybackState.ACTION_SEEK_TO)) {
            return MediaOutcome(false, false, "The active player does not support exact seeking. Use its on-screen seek controls.")
        }
        val before = positionOf(controller) ?: 0L
        val delta = seconds * 1000L * (if (forward) 1L else -1L)
        val target = MediaMath.targetPosition(before, delta, durationOf(controller))
        controller.transportControls.seekTo(target)
        delay(VERIFY_DELAY_MS)
        val direction = if (forward) "forward" else "back"
        val after = positionOf(controller)
        return if (after != null && MediaMath.isAtTarget(after, target)) {
            MediaOutcome(true, true, "Skipped $seconds seconds $direction, to ${MediaMath.formatTime(target)}. Verified.")
        } else {
            MediaOutcome(
                true,
                false,
                "Asked the player to skip $seconds seconds $direction to ${MediaMath.formatTime(target)}, but could not confirm the new position."
            )
        }
    }

    /** Restarts the current track from the beginning and resumes playback. */
    suspend fun replay(): MediaOutcome {
        val controller = controller()
            ?: return noSession(fallback = false, action = "replay")
        if (!supports(controller, PlaybackState.ACTION_SEEK_TO)) {
            return MediaOutcome(false, false, "The active player does not support restarting from the beginning.")
        }
        controller.transportControls.seekTo(0L)
        controller.transportControls.play()
        delay(VERIFY_DELAY_MS)
        val after = positionOf(controller)
        val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        return if (after != null && after <= MediaMath.SEEK_TOLERANCE_MS && playing) {
            MediaOutcome(true, true, "Playing from the beginning. Verified.")
        } else {
            MediaOutcome(true, false, "Asked the player to restart, but could not confirm it is playing from the beginning.")
        }
    }

    /** Play/pause, next and previous through the session, with a check where the state can be read. */
    suspend fun control(action: MediaAction): MediaOutcome {
        val controller = controller()
            ?: return noSession(fallback = !hasAccess(), action = "media control")
        return when (action) {
            MediaAction.PLAY_PAUSE -> {
                val wasPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                val wanted = if (wasPlaying) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING
                if (wasPlaying) controller.transportControls.pause() else controller.transportControls.play()
                delay(VERIFY_DELAY_MS)
                val now = controller.playbackState?.state
                val label = if (wanted == PlaybackState.STATE_PAUSED) "Paused" else "Playing"
                if (now == wanted) MediaOutcome(true, true, "$label. Verified.")
                else MediaOutcome(true, false, "Sent the ${label.lowercase()} command, but the player state did not confirm it.")
            }
            MediaAction.NEXT, MediaAction.PREVIOUS -> {
                val before = title(controller)
                if (action == MediaAction.NEXT) controller.transportControls.skipToNext()
                else controller.transportControls.skipToPrevious()
                delay(VERIFY_DELAY_MS)
                val after = title(controller)
                val label = if (action == MediaAction.NEXT) "Next track" else "Previous track"
                if (after != null && after != before) MediaOutcome(true, true, "$label. Now playing: $after.")
                else MediaOutcome(true, false, "Sent the $label command, but the track title did not change.")
            }
        }
    }

    private fun noSession(fallback: Boolean, action: String): MediaOutcome =
        if (fallback) {
            MediaOutcome(
                false,
                false,
                "Turn on JARVIS notification access so I can control the player exactly. Trying the basic $action key instead.",
                fallbackToKeys = true
            )
        } else {
            MediaOutcome(false, false, "No active media session. Start playback in the player first, then try again.")
        }

    companion object {
        /** Time given to the player to apply a command before its state is read back. */
        const val VERIFY_DELAY_MS = 600L
    }
}
