package com.jarvis.assistant.voice

import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.automation.HandsFreeRunner
import com.jarvis.assistant.domain.NaturalCommandParser
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.network.BrainClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.jarvis.assistant.diagnostics.DiagnosticsLog
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-controlled, Android 14–compliant foreground service for Hands-Free "Jarvis" wake word.
 *
 * Key repairs in this audit:
 * 1. Explicit state machine: IDLE -> WAKE_WORD_DETECTED -> LISTENING -> PROCESSING -> RESPONDING -> IDLE.
 * 2. Eliminates repeated "Tun Tun" system beeps:
 *    - Prefers silent on-device Vosk when bundled (`assets/vosk-model-en`).
 *    - When falling back to Android SpeechRecognizer (no Vosk model bundled), temporarily
 *      mutes STREAM_SYSTEM / STREAM_NOTIFICATION ONLY during idle wake-word recognizer cycles
 *      (and restores original volume immediately on pause, wake-word hit, error, or destroy).
 *    - Plays at most ONE short subtle confirmation chime when the wake word is detected,
 *      and ONLY if Sound Feedback is enabled.
 * 3. Coordinates cleanly with TTS playback and manual mic button to prevent duplicate mic
 *    sessions and audio feedback loops.
 * 4. Detects wake word in partial results (with brief settle wait for trailing command) so
 *    saying "Jarvis" reliably activates command mode across English, Urdu, Hindi & Roman Urdu.
 */
class ContinuousListeningService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val stateMachine = HandsFreeStateMachine()
    private var audioManager: AudioManager? = null
    private var recognizer: SpeechRecognizer? = null
    private var offlineWake: OfflineWakeWordDetector? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isStopping = false

    private var activeLanguageCode: String = "en-US"
    private var wakeWordEnabled: Boolean = true
    private var soundFeedbackEnabled: Boolean = true
    private var usingOfflineVosk: Boolean = false
    private var pendingPartialWake: Boolean = false
    private var lastNotificationStatus: String = ""

    // Saved stream mute state so SpeechRecognizer fallback never permanently changes user volume
    private var savedNotificationMuted = false
    private var savedSystemMuted = false
    private var streamsMutedByUs = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        activeInstance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_PREFS -> {
                activeLanguageCode = intent.getStringExtra(EXTRA_LANGUAGE_CODE) ?: activeLanguageCode
                wakeWordEnabled = intent.getBooleanExtra(EXTRA_WAKE_WORD_ENABLED, wakeWordEnabled)
                soundFeedbackEnabled = intent.getBooleanExtra(EXTRA_SOUND_FEEDBACK_ENABLED, soundFeedbackEnabled)
                stateMachine.wakeWordEnabled = wakeWordEnabled
                if (!wakeWordEnabled) {
                    stopActiveRecognizers()
                    restoreSystemStreams()
                    publishState(ListeningState.IDLE)
                    updateNotification("Wake word paused (Hands-Free standby)")
                } else if (stateMachine.canStartBackgroundMic()) {
                    scheduleRestart(350L)
                }
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                activeLanguageCode = intent.getStringExtra(EXTRA_LANGUAGE_CODE) ?: activeLanguageCode
                wakeWordEnabled = intent.getBooleanExtra(EXTRA_WAKE_WORD_ENABLED, wakeWordEnabled)
                soundFeedbackEnabled = intent.getBooleanExtra(EXTRA_SOUND_FEEDBACK_ENABLED, soundFeedbackEnabled)
                externalTtsSpeaking = false
                externalManualMicActive = false
                stateMachine.reset()
                stateMachine.wakeWordEnabled = wakeWordEnabled
                destroySpeechRecognizer()
                offlineWake?.stop()
                restoreSystemStreams()
                _lastError.value = null
                publishState(ListeningState.IDLE)
                updateNotification("Restarting hands-free listener…")
                scheduleRestart(450L)
                return START_NOT_STICKY
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            stateMachine.onMicPermissionMissing()
            publishState(ListeningState.PERMISSION_REQUIRED)
            _lastError.value = "Microphone permission is required for Hands-Free Mode."
            stopSelf()
            return START_NOT_STICKY
        }

        activeLanguageCode = intent?.getStringExtra(EXTRA_LANGUAGE_CODE) ?: "en-US"
        wakeWordEnabled = intent?.getBooleanExtra(EXTRA_WAKE_WORD_ENABLED, true) ?: true
        soundFeedbackEnabled = intent?.getBooleanExtra(EXTRA_SOUND_FEEDBACK_ENABLED, true) ?: true
        stateMachine.onMicPermissionGranted()
        stateMachine.wakeWordEnabled = wakeWordEnabled

        handler.removeCallbacks(restartRunnable)
        handler.removeCallbacks(commandTimeoutRunnable)
        handler.removeCallbacks(partialWakeCommitRunnable)
        pendingPartialWake = false
        _lastError.value = null

        ensureChannel()
        val initialStatus = if (wakeWordEnabled) {
            "Say \"Jarvis\" to activate hands-free"
        } else {
            "Hands-Free ready (wake word OFF)"
        }
        val notification = buildNotification(initialStatus)
        try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                JarvisConfig.LISTENING_NOTIFICATION_ID,
                notification,
                fgsType
            )
        } catch (e: Exception) {
            DiagnosticsLog.record("HandsFree", "startForeground blocked: ${e.localizedMessage}")
            _lastError.value =
                "Android prevented starting Hands-Free Mode in the background. Open JARVIS and turn it on again."
            publishState(ListeningState.ERROR)
            stopSelf()
            return START_NOT_STICKY
        }

        isStopping = false
        _isRunning.value = true
        _isAwakeForCommand.value = false
        publishState(ListeningState.IDLE)

        if (wakeWordEnabled) {
            scheduleRestart(250L)
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        if (isStopping) return
        handler.post {
            if (isStopping) return@post

            // Never compete with TTS playback or manual mic input
            if (externalTtsSpeaking) {
                stateMachine.onTtsStarted()
                publishState(ListeningState.RESPONDING)
                stopActiveRecognizers()
                restoreSystemStreams()
                return@post
            }
            if (externalManualMicActive) {
                stateMachine.onManualMicChanged(true)
                publishState(ListeningState.LISTENING)
                stopActiveRecognizers()
                restoreSystemStreams()
                return@post
            }

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                stateMachine.onMicPermissionMissing()
                publishState(ListeningState.PERMISSION_REQUIRED)
                _lastError.value = "Microphone permission was revoked."
                stopSelf()
                return@post
            }

            val awaitingCommand = stateMachine.state == ListeningState.WAKE_WORD_DETECTED ||
                stateMachine.state == ListeningState.LISTENING

            if (!awaitingCommand && !wakeWordEnabled) {
                restoreSystemStreams()
                publishState(ListeningState.IDLE)
                return@post
            }

            // Wake-word wait prefers completely silent on-device Vosk when bundled
            if (!awaitingCommand && tryStartOfflineVosk()) {
                usingOfflineVosk = true
                _engineMode.value = "Offline Vosk (Silent)"
                restoreSystemStreams()
                publishState(ListeningState.IDLE)
                return@post
            }

            usingOfflineVosk = false
            _engineMode.value = "Android SpeechRecognizer (Quiet Mode)"

            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                _lastError.value = "Speech recognition service isn't available on this device."
                publishState(ListeningState.ERROR)
                stopSelf()
                return@post
            }

            if (!awaitingCommand && !stateMachine.canStartBackgroundMic()) {
                return@post
            }

            // Ensure Vosk is stopped before SpeechRecognizer claims the mic
            offlineWake?.stop()
            pendingPartialWake = false

            // Suppress Android's repeated "Tun Tun" start/stop chime during silent wake-word wait
            if (!awaitingCommand) {
                muteSystemChimesForWakeWait()
            } else {
                restoreSystemStreams()
                acquireShortWakeLock()
                // No audio focus here: SpeechRecognizer takes focus itself, and reacting to that
                // loss cancelled and restarted it in a loop (repeated beeps, nothing heard).
            }

            try {
                if (awaitingCommand) {
                    // Fresh recognizer after cancel/Vosk prevents ERROR_RECOGNIZER_BUSY drops on Android 11–15
                    destroySpeechRecognizer()
                }
                if (recognizer == null) {
                    recognizer = SpeechEngines.create(applicationContext).also {
                        it.setRecognitionListener(listener)
                    }
                } else {
                    recognizer?.cancel()
                }

                val rawLang = if (awaitingCommand) activeLanguageCode else "en-US"
                val listenLang = when (rawLang.lowercase()) {
                    "auto", "" -> "en-US"
                    "ur-latn", "roman-ur" -> "ur-PK"
                    else -> rawLang
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, listenLang)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, listenLang)
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    // Do NOT force EXTRA_PREFER_OFFLINE=true: devices without downloaded en-US pack fail silently.
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, if (awaitingCommand) 1_800L else 1_100L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, if (awaitingCommand) 1_200L else 800L)
                }

                if (awaitingCommand) {
                    stateMachine.enterCommandListening()
                    publishState(ListeningState.LISTENING)
                    stateMachine.markMicSessionEnded()
                } else if (!stateMachine.markMicSessionStarted()) {
                    return@post
                }

                // Command phase: record with Groq Whisper when available, Android recognizer otherwise.
                if (awaitingCommand && whisperCommandAllowed()) {
                    startWhisperCommand()
                    return@post
                }

                recognizer?.startListening(intent)
            } catch (e: Exception) {
                DiagnosticsLog.record("HandsFree", "startListening failed: ${e.localizedMessage}")
                destroySpeechRecognizer()
                restoreSystemStreams()
                val delay = stateMachine.recordError(isPermissionError = false)
                publishState(stateMachine.state)
                scheduleRestart(delay)
            }
        }
    }

    private fun destroySpeechRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            recognizer = null
        }
    }

    private fun tryStartOfflineVosk(): Boolean {
        val detector = offlineWake ?: OfflineWakeWordDetector(
            context = applicationContext,
            onWakeWord = { handler.post { onOfflineWakeHeard() } },
            onFailed = { reason ->
                handler.post {
                    if (isStopping) return@post
                    DiagnosticsLog.record("HandsFree:Vosk", reason)
                    usingOfflineVosk = false
                    _engineMode.value = "Android SpeechRecognizer (Quiet Mode)"
                    if (wakeWordEnabled && !externalTtsSpeaking && !externalManualMicActive) {
                        scheduleRestart(600L)
                    }
                }
            }
        ).also { offlineWake = it }
        return detector.start()
    }

    private fun onOfflineWakeHeard() {
        if (isStopping) return
        if (!stateMachine.onWakeWordDetected(hasInlineCommand = false)) {
            scheduleRestart(500L)
            return
        }
        activateWakeWordMode()
    }

    private fun activateWakeWordMode() {
        restoreSystemStreams()
        _isAwakeForCommand.value = true
        publishState(ListeningState.WAKE_WORD_DETECTED)
        acquireShortWakeLock()
        playSingleWakeConfirmationTone()
        updateNotification("Heard \"Jarvis\" — listening for your command…")
        _wakeTriggered.tryEmit(Unit)

        handler.removeCallbacks(commandTimeoutRunnable)
        handler.postDelayed(commandTimeoutRunnable, COMMAND_TIMEOUT_MS)

        // Start command capture smoothly after the single confirmation tone completes
        scheduleRestart(280L)
    }

    private fun returnToWakeWait(delayMs: Long = IDLE_RESTART_MS) {
        handler.removeCallbacks(commandTimeoutRunnable)
        handler.removeCallbacks(partialWakeCommitRunnable)
        pendingPartialWake = false
        _isAwakeForCommand.value = false
        releaseWakeLock()
        stateMachine.returnToIdle()
        publishState(stateMachine.state)
        updateNotification(
            if (wakeWordEnabled) "Say \"Jarvis\" to activate hands-free" else "Hands-Free ready (wake word OFF)"
        )
        if (wakeWordEnabled && !externalTtsSpeaking && !externalManualMicActive) {
            scheduleRestart(delayMs)
        }
    }

    private fun pauseRecognizerForExternalAudio() {
        handler.removeCallbacks(restartRunnable)
        handler.removeCallbacks(partialWakeCommitRunnable)
        pendingPartialWake = false
        stopActiveRecognizers()
        restoreSystemStreams()
        stateMachine.markMicSessionEnded()
        publishState(if (externalTtsSpeaking) ListeningState.RESPONDING else ListeningState.IDLE)
    }

    private fun stopActiveRecognizers() {
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        offlineWake?.stop()
        stateMachine.markMicSessionEnded()
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isStopping) return
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    private val restartRunnable = Runnable { startSession() }

    private val commandTimeoutRunnable = Runnable {
        if (stateMachine.state == ListeningState.WAKE_WORD_DETECTED ||
            stateMachine.state == ListeningState.LISTENING
        ) {
            returnToWakeWait(delayMs = IDLE_RESTART_MS)
        }
    }

    private val partialWakeCommitRunnable = Runnable {
        if (!pendingPartialWake || isStopping) return@Runnable
        pendingPartialWake = false
        if (stateMachine.onWakeWordDetected(hasInlineCommand = false)) {
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
            activateWakeWordMode()
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            stateMachine.clearError()
            if (stateMachine.state == ListeningState.ERROR) {
                publishState(ListeningState.IDLE)
            }
        }

        // A long command must not be cut off by the wait-for-command timer.
        override fun onBeginningOfSpeech() {
            handler.removeCallbacks(commandTimeoutRunnable)
        }
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (stateMachine.state != ListeningState.IDLE || externalTtsSpeaking || externalManualMicActive) return
            val candidates = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val detection = candidates.firstNotNullOfOrNull { phrase ->
                val det = WakeWordDetector.detect(phrase)
                if (det.detected) det else null
            } ?: return

            if (detection.trailingCommand.isNotBlank()) {
                // User is speaking an inline command ("Jarvis open settings") — cancel bare-wake timer
                // so onResults() delivers the complete utterance without being cut off.
                pendingPartialWake = false
                handler.removeCallbacks(partialWakeCommitRunnable)
                return
            }

            if (!pendingPartialWake) {
                pendingPartialWake = true
                handler.removeCallbacks(partialWakeCommitRunnable)
                handler.postDelayed(partialWakeCommitRunnable, 750L)
            }
        }

        override fun onError(error: Int) {
            stateMachine.markMicSessionEnded()
            handler.removeCallbacks(partialWakeCommitRunnable)
            pendingPartialWake = false

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                restoreSystemStreams()
                val appHasMic = ContextCompat.checkSelfPermission(
                    this@ContinuousListeningService, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (appHasMic) {
                    // The speech service refused, not JARVIS: try another one and keep listening.
                    destroySpeechRecognizer()
                    if (SpeechEngines.switchToNext(applicationContext)) {
                        scheduleRestart(400L)
                    } else {
                        _lastError.value = "No speech service could use the microphone. Installed: " +
                            SpeechEngines.installedNames(applicationContext)
                        returnToWakeWait(IDLE_RESTART_MS)
                    }
                    return
                }
                stateMachine.onMicPermissionMissing()
                publishState(ListeningState.PERMISSION_REQUIRED)
                _lastError.value = "Microphone permission is required for Hands-Free Mode."
                stopSelf()
                return
            }

            if (externalTtsSpeaking || externalManualMicActive) {
                restoreSystemStreams()
                return
            }

            if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            ) {
                destroySpeechRecognizer()
                if (SpeechEngines.switchToNext(applicationContext)) {
                    scheduleRestart(400L)
                } else {
                    _lastError.value = "This voice language is not available. Download it in the Google app."
                    returnToWakeWait(IDLE_RESTART_MS)
                }
                return
            }

            val wasAwaitingCommand = stateMachine.state == ListeningState.WAKE_WORD_DETECTED ||
                stateMachine.state == ListeningState.LISTENING
            if (wasAwaitingCommand &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                returnToWakeWait(delayMs = IDLE_RESTART_MS)
                return
            }

            // Quietly back off on normal silence errors so we never spam errors or beep loops
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                publishState(ListeningState.IDLE)
                scheduleRestart(IDLE_RESTART_MS)
                return
            }

            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
                destroySpeechRecognizer()
            }
            val delay = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                3_500L
            } else {
                stateMachine.recordError(isPermissionError = false)
            }
            publishState(stateMachine.state)
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            stateMachine.markMicSessionEnded()
            handler.removeCallbacks(partialWakeCommitRunnable)
            pendingPartialWake = false

            if (externalTtsSpeaking || externalManualMicActive) {
                restoreSystemStreams()
                return
            }

            val candidates = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            if (candidates.isEmpty()) {
                if (stateMachine.state == ListeningState.LISTENING) {
                    returnToWakeWait(IDLE_RESTART_MS)
                } else {
                    scheduleRestart(IDLE_RESTART_MS)
                }
                return
            }

            val awaitingCommand = stateMachine.state == ListeningState.WAKE_WORD_DETECTED ||
                stateMachine.state == ListeningState.LISTENING

            if (!awaitingCommand) {
                val matched = candidates.firstNotNullOfOrNull { phrase ->
                    val det = WakeWordDetector.detect(phrase)
                    if (det.detected) det else null
                }
                if (matched != null && stateMachine.onWakeWordDetected(hasInlineCommand = matched.trailingCommand.isNotBlank())) {
                    if (matched.trailingCommand.isNotBlank()) {
                        restoreSystemStreams()
                        acquireShortWakeLock()
                        playSingleWakeConfirmationTone()
                        _wakeTriggered.tryEmit(Unit)
                        publishState(ListeningState.PROCESSING)
                        updateNotification("Running: \"${matched.trailingCommand}\"")
                        dispatchCommand(matched.trailingCommand)
                        handler.postDelayed({
                            if (!isStopping && !externalTtsSpeaking) {
                                returnToWakeWait(delayMs = POST_COMMAND_RESUME_MS)
                            }
                        }, 1_600L)
                    } else {
                        activateWakeWordMode()
                    }
                } else {
                    // Ambient speech without wake word — ignore silently
                    scheduleRestart(IDLE_RESTART_MS)
                }
            } else {
                // Full command heard right after wake word
                onCommandHeard(candidates.first())
            }
        }
    }

    /**
     * Plays exactly ONE short, gentle confirmation chime when the wake word is detected,
     * and ONLY if the user left Sound Feedback enabled. Never loops.
     */
    private fun playSingleWakeConfirmationTone() {
        if (!soundFeedbackEnabled) return
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 42)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 95)
            handler.postDelayed({
                try {
                    tone.release()
                } catch (_: Exception) {
                }
            }, 220L)
        } catch (_: Exception) {
        }
    }

    /**
     * Android's SpeechRecognizer plays a system beep on start/stop. During silent idle wake-word
     * standby (when Vosk is not bundled), temporarily mute STREAM_SYSTEM / STREAM_NOTIFICATION
     * so the phone never repeatedly plays "Tun Tun". Always restored immediately on wake, TTS, or stop.
     */
    private fun muteSystemChimesForWakeWait() {
        if (streamsMutedByUs) return
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                savedNotificationMuted = am.isStreamMute(AudioManager.STREAM_NOTIFICATION)
                savedSystemMuted = am.isStreamMute(AudioManager.STREAM_SYSTEM)
                if (!savedNotificationMuted) {
                    am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_MUTE, 0)
                }
                if (!savedSystemMuted) {
                    am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_MUTE, 0)
                }
                streamsMutedByUs = true
            }
        } catch (_: SecurityException) {
            // Device policy (e.g., DND) disallowed stream mute; continue without crashing
        } catch (_: Exception) {
        }
    }

    private fun restoreSystemStreams() {
        if (!streamsMutedByUs) return
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (!savedNotificationMuted) {
                    am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0)
                }
                if (!savedSystemMuted) {
                    am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_UNMUTE, 0)
                }
            }
        } catch (_: Exception) {
        } finally {
            streamsMutedByUs = false
        }
    }

    private fun acquireShortWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:wake_word_hold")
                wakeLock?.setReferenceCounted(false)
            }
            wakeLock?.acquire(10_000L)
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                JarvisConfig.CHANNEL_LISTENING_ID,
                getString(R.string.notification_channel_listening),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_listening_desc)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private var followUpRequestedAt = 0L

    /** Keeps the conversation open: listen again, without "Jarvis", once the answer has been spoken. */
    private fun startFollowUpIfRequested(): Boolean {
        val requestedAt = followUpRequestedAt
        followUpRequestedAt = 0L
        if (requestedAt == 0L || System.currentTimeMillis() - requestedAt > FOLLOW_UP_EXPIRY_MS) return false
        if (!VoicePreferences.continuousConversation(applicationContext) || !stateMachine.armFollowUp()) return false
        _isAwakeForCommand.value = true
        publishState(ListeningState.WAKE_WORD_DETECTED)
        acquireShortWakeLock()
        updateNotification("Listening for a follow-up…")
        handler.removeCallbacks(commandTimeoutRunnable)
        handler.postDelayed(commandTimeoutRunnable, COMMAND_TIMEOUT_MS)
        scheduleRestart(300L)
        return true
    }

    private val whisperScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var whisperCommandJob: Job? = null
    @Volatile private var whisperDisabledUntil = 0L
    private val whisperRetryAfterMs = 600_000L

    /** A full command was heard right after the wake word (from the Android recognizer or Whisper). */
    private fun onCommandHeard(best: String) {
        val cleaned = WakeWordDetector.detect(best).let {
            if (it.detected && it.trailingCommand.isNotBlank()) it.trailingCommand else best
        }
        stateMachine.enterProcessing()
        publishState(ListeningState.PROCESSING)
        updateNotification("Processing: \"$cleaned\"")
        dispatchCommand(cleaned)
        handler.postDelayed({
            if (!isStopping && !externalTtsSpeaking) {
                returnToWakeWait(delayMs = POST_COMMAND_RESUME_MS)
            }
        }, 1_200L)
    }

    private fun whisperCommandAllowed(): Boolean = System.currentTimeMillis() >= whisperDisabledUntil

    /** Records the command and transcribes it with Whisper. Falls back to the Android recognizer when Whisper cannot run. */
    private fun startWhisperCommand() {
        whisperCommandJob?.cancel()
        whisperCommandJob = whisperScope.launch {
            val worker = withContext(Dispatchers.IO) {
                BrainClient.baseUrl(JarvisRepository(applicationContext).loadSettings().workerUrl)
            }
            val result = WhisperCapture(applicationContext, worker).capture()
            if (isStopping) return@launch
            when (result) {
                is WhisperResult.Text -> onCommandHeard(result.text)
                WhisperResult.NoSpeech -> returnToWakeWait(IDLE_RESTART_MS)
                is WhisperResult.Unavailable -> {
                    whisperDisabledUntil = System.currentTimeMillis() + whisperRetryAfterMs
                    DiagnosticsLog.record("HandsFree", "Whisper unavailable (${result.reason}); using Android recognizer")
                    startSession()
                }
            }
        }
    }

    private fun dispatchCommand(command: String) {
        followUpRequestedAt = if (NaturalCommandParser.parse(command) is ParsedCommand.StopSpeaking) {
            0L
        } else {
            System.currentTimeMillis()
        }
        // Hidden UI: phone actions run right here, without opening JARVIS.
        if (!AppForegroundTracker.isForeground.value &&
            HandsFreeRunner.handle(this, command) { updateNotification(it) }
        ) {
            // Keep the follow-up window armed while headless JARVIS speaks its reply.
            // TTS completion will resume listening without requiring another wake word.
            return
        }
        when {
            AppForegroundTracker.isForeground.value -> _recognizedCommands.tryEmit(command)
            android.provider.Settings.canDrawOverlays(this) -> launchCommandTrampoline(command)
            else -> postCommandNotification(command)
        }
    }

    private fun launchCommandTrampoline(command: String) {
        val intent = Intent(this, CommandTrampolineActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_RUN_COMMAND, command)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            postCommandNotification(command)
        }
    }

    private fun postCommandNotification(command: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val tapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_RUN_COMMAND, command)
        }
        val tapPending = PendingIntent.getActivity(
            this,
            COMMAND_REQUEST_CODE,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, JarvisConfig.CHANNEL_LISTENING_ID)
            .setSmallIcon(R.drawable.ic_notification_jarvis)
            .setContentTitle("JARVIS: $command")
            .setContentText("Tap to run this voice command")
            .setContentIntent(tapPending)
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(COMMAND_NOTIFICATION_ID, notification)
    }

    private fun updateNotification(statusText: String) {
        if (statusText == lastNotificationStatus) return
        lastNotificationStatus = statusText
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(JarvisConfig.LISTENING_NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ContinuousListeningService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, JarvisConfig.CHANNEL_LISTENING_ID)
            .setSmallIcon(R.drawable.ic_notification_jarvis)
            .setContentTitle(
                if (_isAwakeForCommand.value) "JARVIS Listening" else "JARVIS Hands-Free Active"
            )
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.action_stop), stopPending)
            .build()
    }

    private fun publishState(next: ListeningState) {
        _listeningState.value = next
    }

    override fun onDestroy() {
        isStopping = true
        whisperCommandJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        restoreSystemStreams()
        releaseWakeLock()
        destroySpeechRecognizer()
        offlineWake?.release()
        offlineWake = null
        _isRunning.value = false
        _isAwakeForCommand.value = false
        _engineMode.value = "Inactive"
        _listeningState.value = ListeningState.IDLE
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }

    private fun resumeAfterExternalAudio(delayMs: Long = 500L) {
        if (isStopping || !wakeWordEnabled || externalTtsSpeaking || externalManualMicActive) return
        stateMachine.onTtsFinished()
        stateMachine.onManualMicChanged(false)
        publishState(stateMachine.state)
        scheduleRestart(delayMs)
    }

    private fun pauseFromExternalAudio(isTts: Boolean) {
        if (isStopping) return
        if (isTts) {
            stateMachine.onTtsStarted()
        } else {
            stateMachine.onManualMicChanged(true)
        }
        pauseRecognizerForExternalAudio()
    }

    companion object {
        @Volatile
        private var activeInstance: ContinuousListeningService? = null

        const val ACTION_STOP = "com.jarvis.assistant.ACTION_STOP_LISTENING"
        const val ACTION_UPDATE_PREFS = "com.jarvis.assistant.ACTION_UPDATE_LISTENING_PREFS"
        const val ACTION_RESTART = "com.jarvis.assistant.ACTION_RESTART_LISTENING"
        const val EXTRA_LANGUAGE_CODE = "language_code"
        const val EXTRA_WAKE_WORD_ENABLED = "wake_word_enabled"
        const val EXTRA_SOUND_FEEDBACK_ENABLED = "sound_feedback_enabled"
        const val EXTRA_RUN_COMMAND = "com.jarvis.assistant.EXTRA_RUN_COMMAND"

        private const val COMMAND_NOTIFICATION_ID = 1002
        private const val COMMAND_REQUEST_CODE = 2
        private const val COMMAND_TIMEOUT_MS = 10_000L
        private const val IDLE_RESTART_MS = 3_500L
        private const val POST_COMMAND_RESUME_MS = 2_200L
        private const val FOLLOW_UP_EXPIRY_MS = 60_000L

        @Volatile
        private var externalTtsSpeaking = false

        @Volatile
        private var externalManualMicActive = false

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isAwakeForCommand = MutableStateFlow(false)
        val isAwakeForCommand: StateFlow<Boolean> = _isAwakeForCommand.asStateFlow()

        private val _listeningState = MutableStateFlow(ListeningState.IDLE)
        val listeningState: StateFlow<ListeningState> = _listeningState.asStateFlow()

        private val _engineMode = MutableStateFlow("Inactive")
        val engineMode: StateFlow<String> = _engineMode.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        private val _wakeTriggered = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val wakeTriggered: SharedFlow<Unit> = _wakeTriggered.asSharedFlow()

        private val _recognizedCommands = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val recognizedCommands: SharedFlow<String> = _recognizedCommands.asSharedFlow()

        fun notifyTtsSpeaking(speaking: Boolean) {
            externalTtsSpeaking = speaking
            val instance = activeInstance
            if (instance != null) {
                instance.handler.post {
                    if (speaking) {
                        instance.pauseFromExternalAudio(isTts = true)
                    } else {
                        instance.resumeAfterExternalAudio(delayMs = 600L)
                        instance.startFollowUpIfRequested()
                    }
                }
            } else if (_isRunning.value) {
                _listeningState.value = if (speaking) ListeningState.RESPONDING else ListeningState.IDLE
            }
        }

        fun notifyManualMicActive(active: Boolean) {
            externalManualMicActive = active
            val instance = activeInstance
            if (instance != null) {
                instance.handler.post {
                    if (active) {
                        instance.pauseFromExternalAudio(isTts = false)
                    } else {
                        instance.resumeAfterExternalAudio(delayMs = 450L)
                    }
                }
            } else if (_isRunning.value) {
                _listeningState.value = if (active) ListeningState.LISTENING else ListeningState.IDLE
            }
        }

        fun clearLastError() {
            _lastError.value = null
        }

        fun start(
            context: Context,
            languageCode: String,
            wakeWordEnabled: Boolean = true,
            soundFeedbackEnabled: Boolean = true
        ) {
            val intent = Intent(context, ContinuousListeningService::class.java).apply {
                putExtra(EXTRA_LANGUAGE_CODE, languageCode)
                putExtra(EXTRA_WAKE_WORD_ENABLED, wakeWordEnabled)
                putExtra(EXTRA_SOUND_FEEDBACK_ENABLED, soundFeedbackEnabled)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun updatePreferences(
            context: Context,
            languageCode: String,
            wakeWordEnabled: Boolean,
            soundFeedbackEnabled: Boolean
        ) {
            if (!_isRunning.value) return
            val intent = Intent(context, ContinuousListeningService::class.java).apply {
                action = ACTION_UPDATE_PREFS
                putExtra(EXTRA_LANGUAGE_CODE, languageCode)
                putExtra(EXTRA_WAKE_WORD_ENABLED, wakeWordEnabled)
                putExtra(EXTRA_SOUND_FEEDBACK_ENABLED, soundFeedbackEnabled)
            }
            context.startService(intent)
        }

        fun restart(
            context: Context,
            languageCode: String,
            wakeWordEnabled: Boolean = true,
            soundFeedbackEnabled: Boolean = true
        ) {
            val intent = Intent(context, ContinuousListeningService::class.java).apply {
                action = ACTION_RESTART
                putExtra(EXTRA_LANGUAGE_CODE, languageCode)
                putExtra(EXTRA_WAKE_WORD_ENABLED, wakeWordEnabled)
                putExtra(EXTRA_SOUND_FEEDBACK_ENABLED, soundFeedbackEnabled)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ContinuousListeningService::class.java))
        }
    }
}
