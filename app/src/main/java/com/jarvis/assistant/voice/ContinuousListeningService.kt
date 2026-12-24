package com.jarvis.assistant.voice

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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-controlled, Android 14–compliant foreground service for Hands-Free "Jarvis" wake word.
 *
 * Privacy & battery design:
 * - Always displays a visible persistent microphone notification with a Stop action.
 * - Prefers on-device offline speech recognition while waiting for the wake word.
 * - Never streams microphone audio to the AI backend; only the user's command after
 *   "Jarvis" is detected gets emitted to the assistant.
 * - Uses cooldown debouncing and adaptive error backoff to avoid accidental triggers
 *   and excessive battery usage.
 * - Respects Android lock-screen and background-launch restrictions (posts a tap-to-open
 *   notification cue instead of bypassing lock screens).
 */
class ContinuousListeningService : Service() {

    private enum class ListenPhase {
        WAIT_FOR_WAKE_WORD,
        AWAIT_COMMAND
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var offlineWake: OfflineWakeWordDetector? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isStopping = false
    private var activeLanguageCode: String = "en-US"
    private var phase: ListenPhase = ListenPhase.WAIT_FOR_WAKE_WORD
    private var lastWakeMillis: Long = 0L
    private var lastPartialNotifyMillis: Long = 0L
    private var isRecognizing: Boolean = false
    private var consecutiveErrors: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            _lastError.value = "Microphone permission is required for Hands-Free Mode."
            stopSelf()
            return START_NOT_STICKY
        }

        activeLanguageCode = intent?.getStringExtra(EXTRA_LANGUAGE_CODE) ?: "en-US"
        handler.removeCallbacks(restartRunnable)
        handler.removeCallbacks(commandTimeoutRunnable)
        phase = ListenPhase.WAIT_FOR_WAKE_WORD
        consecutiveErrors = 0
        _lastError.value = null

        ensureChannel()
        val notification = buildNotification("Say \"Jarvis\" to activate hands-free")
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
            _lastError.value =
                "Android prevented starting Hands-Free Mode in the background. Open JARVIS and turn it on again."
            stopSelf()
            return START_NOT_STICKY
        }

        val alreadyRunning = _isRunning.value
        _isRunning.value = true
        _isAwakeForCommand.value = false
        isStopping = false
        if (alreadyRunning && isRecognizing) {
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
            isRecognizing = false
            scheduleRestart(400L)
        } else {
            startSession()
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        if (isStopping) return
        handler.post {
            // Idle wake-word wait uses on-device Vosk: no recognizer restarts, so no start-beep.
            if (phase == ListenPhase.WAIT_FOR_WAKE_WORD && startOfflineWake()) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                _lastError.value = "Speech recognition service isn't available on this device."
                stopSelf()
                return@post
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                _lastError.value = "Microphone permission was revoked."
                stopSelf()
                return@post
            }

            try {
                if (recognizer == null) {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext)
                    recognizer?.setRecognitionListener(listener)
                }

                val isWakeWait = phase == ListenPhase.WAIT_FOR_WAKE_WORD
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLanguageCode)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLanguageCode)
                    // Prefer on-device recognition for wake word AND commands, so voice works without internet
                    // when the phone has an offline speech pack installed.
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, isWakeWait)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                isRecognizing = true
                recognizer?.startListening(intent)
            } catch (_: Exception) {
                isRecognizing = false
                scheduleRestart(backoffDelayMs())
            }
        }
    }

    /** Starts the offline wake-word listener. Returns false if it cannot run (SpeechRecognizer fallback). */
    private fun startOfflineWake(): Boolean {
        if (isRecognizing) {
            // Mic can only be used by one recognizer at a time.
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
            isRecognizing = false
        }
        val detector = offlineWake ?: OfflineWakeWordDetector(applicationContext) {
            handler.post { onOfflineWakeHeard() }
        }.also { offlineWake = it }
        return detector.start()
    }

    private fun onOfflineWakeHeard() {
        if (isStopping || phase != ListenPhase.WAIT_FOR_WAKE_WORD) return
        val now = System.currentTimeMillis()
        if (!WakeWordDetector.shouldTrigger(now, lastWakeMillis)) {
            startSession()
            return
        }
        lastWakeMillis = now
        enterAwakeCommandMode()
        scheduleRestart(300L)
    }

    private fun backoffDelayMs(): Long {
        consecutiveErrors = (consecutiveErrors + 1).coerceAtMost(5)
        return when {
            consecutiveErrors <= 1 -> 1_100L
            consecutiveErrors == 2 -> 1_800L
            consecutiveErrors == 3 -> 2_800L
            else -> 4_500L
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isStopping) return
        handler.removeCallbacks(restartRunnable)
        handler.postDelayed(restartRunnable, delayMs)
    }

    private fun enterAwakeCommandMode() {
        phase = ListenPhase.AWAIT_COMMAND
        _isAwakeForCommand.value = true
        acquireShortWakeLock()
        updateNotification("Wake word heard — listening for your command…", alert = true)
        _wakeTriggered.tryEmit(Unit)
        handler.removeCallbacks(commandTimeoutRunnable)
        handler.postDelayed(commandTimeoutRunnable, COMMAND_TIMEOUT_MS)
    }

    private fun returnToWakeWait() {
        phase = ListenPhase.WAIT_FOR_WAKE_WORD
        _isAwakeForCommand.value = false
        handler.removeCallbacks(commandTimeoutRunnable)
        releaseWakeLock()
        updateNotification("Say \"Jarvis\" to activate hands-free", alert = false)
    }

    private val restartRunnable = Runnable { startSession() }

    private val commandTimeoutRunnable = Runnable {
        if (phase == ListenPhase.AWAIT_COMMAND) {
            returnToWakeWait()
            scheduleRestart(600L)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            consecutiveErrors = 0
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (phase != ListenPhase.WAIT_FOR_WAKE_WORD) return
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isEmpty()) return
            val now = System.currentTimeMillis()
            val detection = WakeWordDetector.detect(partial)
            if (detection.detected &&
                WakeWordDetector.shouldTrigger(now, lastWakeMillis) &&
                (now - lastPartialNotifyMillis) >= 2_500L
            ) {
                lastPartialNotifyMillis = now
                updateNotification("Heard \"Jarvis\"…", alert = false)
            }
        }

        override fun onError(error: Int) {
            isRecognizing = false
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                _lastError.value = "Microphone permission is required for Hands-Free Mode."
                stopSelf()
                return
            }
            if (phase == ListenPhase.AWAIT_COMMAND &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                returnToWakeWait()
            }
            val delay = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 2_000L else backoffDelayMs()
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            isRecognizing = false
            consecutiveErrors = 0
            val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()

            if (best.isEmpty()) {
                // Each recognizer start makes a system beep; keep restarts sparse while idle.
                scheduleRestart(IDLE_RESTART_MS)
                return
            }

            if (phase == ListenPhase.WAIT_FOR_WAKE_WORD) {
                val detection = WakeWordDetector.detect(best)
                val now = System.currentTimeMillis()
                if (detection.detected && WakeWordDetector.shouldTrigger(now, lastWakeMillis)) {
                    lastWakeMillis = now
                    if (detection.trailingCommand.isNotBlank()) {
                        // Inline command spoken right after "Jarvis"
                        acquireShortWakeLock()
                        _wakeTriggered.tryEmit(Unit)
                        dispatchCommand(detection.trailingCommand)
                        updateNotification("Running command…", alert = true)
                        handler.postDelayed({
                            releaseWakeLock()
                            if (!isStopping) {
                                updateNotification("Say \"Jarvis\" to activate hands-free", alert = false)
                            }
                        }, 2_500L)
                        scheduleRestart(1_800L)
                    } else {
                        enterAwakeCommandMode()
                        scheduleRestart(500L)
                    }
                } else {
                    // Ignore ambient speech without wake word; never send to backend!
                    scheduleRestart(IDLE_RESTART_MS)
                }
            } else {
                // We are awaiting the command right after the wake word
                val cleaned = WakeWordDetector.detect(best).let {
                    if (it.detected && it.trailingCommand.isNotBlank()) it.trailingCommand else best
                }
                dispatchCommand(cleaned)
                returnToWakeWait()
                scheduleRestart(1_800L)
            }
        }
    }

    private fun acquireShortWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:wake_word_hold")
                wakeLock?.setReferenceCounted(false)
            }
            wakeLock?.acquire(12_000L)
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

    /**
     * Foreground UI: hand the command to the ViewModel directly.
     * Background UI with "Display over other apps" granted: run it via the invisible launcher.
     * Otherwise Android blocks launching other apps, so post a tap-to-run notification.
     */
    private fun dispatchCommand(command: String) {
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
            .setContentText("Tap karein to ye command chalaye")
            .setContentIntent(tapPending)
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager.notify(COMMAND_NOTIFICATION_ID, notification)
    }

    private fun updateNotification(statusText: String, alert: Boolean) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(JarvisConfig.LISTENING_NOTIFICATION_ID, buildNotification(statusText, alert))
    }

    private fun buildNotification(statusText: String, alert: Boolean = false): Notification {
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
            .setContentTitle(if (alert) "JARVIS Awake" else "JARVIS Hands-Free Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.action_stop), stopPending)
            .build()
    }

    override fun onDestroy() {
        isStopping = true
        isRecognizing = false
        handler.removeCallbacksAndMessages(null)
        releaseWakeLock()
        try {
            recognizer?.cancel()
            recognizer?.destroy()
            recognizer = null
        } catch (_: Exception) {
        }
        offlineWake?.release()
        offlineWake = null
        _isRunning.value = false
        _isAwakeForCommand.value = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.jarvis.assistant.ACTION_STOP_LISTENING"
        const val EXTRA_LANGUAGE_CODE = "language_code"
        const val EXTRA_RUN_COMMAND = "com.jarvis.assistant.EXTRA_RUN_COMMAND"
        private const val COMMAND_NOTIFICATION_ID = 1002
        private const val COMMAND_REQUEST_CODE = 2
        private const val COMMAND_TIMEOUT_MS = 10_000L
        private const val IDLE_RESTART_MS = 2_500L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isAwakeForCommand = MutableStateFlow(false)
        val isAwakeForCommand: StateFlow<Boolean> = _isAwakeForCommand.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        private val _wakeTriggered = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val wakeTriggered: SharedFlow<Unit> = _wakeTriggered.asSharedFlow()

        private val _recognizedCommands = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val recognizedCommands: SharedFlow<String> = _recognizedCommands.asSharedFlow()

        fun clearLastError() {
            _lastError.value = null
        }

        fun start(context: Context, languageCode: String) {
            val intent = Intent(context, ContinuousListeningService::class.java).apply {
                putExtra(EXTRA_LANGUAGE_CODE, languageCode)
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
