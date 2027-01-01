package com.jarvis.assistant.voice

/**
 * Explicit, deterministic state machine for JARVIS hands-free listening:
 * IDLE -> WAKE_WORD_DETECTED -> LISTENING -> PROCESSING -> RESPONDING -> IDLE
 *
 * Also tracks PAUSED_FOR_TTS, PERMISSION_REQUIRED, and ERROR so UI and tests can verify
 * there are never duplicate mic sessions, duplicate wake triggers, or audio feedback loops.
 */
enum class ListeningState(val label: String) {
    IDLE("Idle"),
    WAKE_WORD_DETECTED("Wake Word Detected"),
    LISTENING("Listening"),
    PROCESSING("Processing"),
    RESPONDING("Responding"),
    PAUSED_FOR_TTS("Paused (Speaking)"),
    PERMISSION_REQUIRED("Mic Permission Required"),
    ERROR("Error")
}

class HandsFreeStateMachine(
    private val wakeCooldownMs: Long = WakeWordDetector.DEFAULT_COOLDOWN_MS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    var state: ListeningState = ListeningState.IDLE
        private set

    var lastWakeTimestampMs: Long = 0L
        private set

    var micSessionActive: Boolean = false
        private set

    var consecutiveErrors: Int = 0
        private set

    var wakeWordEnabled: Boolean = true
    var ttsPlaying: Boolean = false
    var manualMicActive: Boolean = false
    var hasMicPermission: Boolean = true

    fun canStartBackgroundMic(): Boolean {
        return hasMicPermission &&
            !ttsPlaying &&
            !manualMicActive &&
            !micSessionActive &&
            state != ListeningState.RESPONDING &&
            state != ListeningState.PAUSED_FOR_TTS &&
            state != ListeningState.PERMISSION_REQUIRED
    }

    fun onMicPermissionMissing() {
        hasMicPermission = false
        micSessionActive = false
        state = ListeningState.PERMISSION_REQUIRED
    }

    fun onMicPermissionGranted() {
        hasMicPermission = true
        if (state == ListeningState.PERMISSION_REQUIRED) {
            state = ListeningState.IDLE
        }
    }

    fun onManualMicChanged(active: Boolean) {
        manualMicActive = active
        if (active) {
            micSessionActive = false
            state = ListeningState.LISTENING
        } else if (!ttsPlaying && state == ListeningState.LISTENING) {
            state = ListeningState.IDLE
        }
    }

    fun onTtsStarted() {
        ttsPlaying = true
        micSessionActive = false
        state = ListeningState.RESPONDING
    }

    fun onTtsFinished() {
        ttsPlaying = false
        if (state == ListeningState.RESPONDING || state == ListeningState.PAUSED_FOR_TTS) {
            state = ListeningState.IDLE
        }
    }

    fun markMicSessionStarted(): Boolean {
        if (!canStartBackgroundMic()) return false
        micSessionActive = true
        consecutiveErrors = 0
        return true
    }

    fun markMicSessionEnded() {
        micSessionActive = false
    }

    /**
     * Attempts to transition to [ListeningState.WAKE_WORD_DETECTED].
     * Returns false when wake word is disabled, during cooldown, while TTS/manual mic is active,
     * or if already past wake detection.
     */
    /** After a spoken answer, accept the next command without the wake word. */
    fun armFollowUp(): Boolean {
        if (!wakeWordEnabled || !hasMicPermission || ttsPlaying || manualMicActive) return false
        micSessionActive = false
        state = ListeningState.WAKE_WORD_DETECTED
        return true
    }

    fun onWakeWordDetected(hasInlineCommand: Boolean = false): Boolean {
        if (!wakeWordEnabled || !hasMicPermission || ttsPlaying || manualMicActive) return false
        if (state == ListeningState.WAKE_WORD_DETECTED ||
            state == ListeningState.PROCESSING ||
            state == ListeningState.RESPONDING
        ) {
            return false
        }
        val now = clock()
        if (!WakeWordDetector.shouldTrigger(now, lastWakeTimestampMs, wakeCooldownMs)) {
            return false
        }
        lastWakeTimestampMs = now
        consecutiveErrors = 0
        state = if (hasInlineCommand) ListeningState.PROCESSING else ListeningState.WAKE_WORD_DETECTED
        return true
    }

    fun enterCommandListening(): Boolean {
        if (!hasMicPermission || ttsPlaying || manualMicActive) return false
        state = ListeningState.LISTENING
        return true
    }

    fun enterProcessing() {
        micSessionActive = false
        state = ListeningState.PROCESSING
    }

    fun enterResponding() {
        micSessionActive = false
        state = ListeningState.RESPONDING
    }

    fun returnToIdle() {
        micSessionActive = false
        if (!ttsPlaying && !manualMicActive) {
            state = if (hasMicPermission) ListeningState.IDLE else ListeningState.PERMISSION_REQUIRED
        }
    }

    fun recordError(isPermissionError: Boolean = false): Long {
        micSessionActive = false
        if (isPermissionError) {
            onMicPermissionMissing()
            return 0L
        }
        consecutiveErrors = (consecutiveErrors + 1).coerceAtMost(6)
        state = ListeningState.ERROR
        return adaptiveBackoffMs(consecutiveErrors)
    }

    fun clearError() {
        consecutiveErrors = 0
        if (state == ListeningState.ERROR) {
            state = ListeningState.IDLE
        }
    }

    fun reset() {
        micSessionActive = false
        consecutiveErrors = 0
        ttsPlaying = false
        manualMicActive = false
        state = if (hasMicPermission) ListeningState.IDLE else ListeningState.PERMISSION_REQUIRED
    }

    companion object {
        /**
         * Conservative adaptive backoff avoids tight SpeechRecognizer restart loops
         * (which cause battery drain and repeated system start/stop chimes).
         */
        fun adaptiveBackoffMs(errorCount: Int): Long = when {
            errorCount <= 1 -> 2_500L
            errorCount == 2 -> 4_000L
            errorCount == 3 -> 6_500L
            errorCount == 4 -> 10_000L
            else -> 15_000L
        }
    }
}
