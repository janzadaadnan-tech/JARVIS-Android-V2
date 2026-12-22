package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.RawRes
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.model.VoicePlaybackSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class VoiceAssistantManager(
    private val context: Context,
    private val onRecognizedText: (String) -> Unit,
    private val onVoiceError: (String) -> Unit
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeSource = MutableStateFlow(VoicePlaybackSource.NONE)
    val activeSource: StateFlow<VoicePlaybackSource> = _activeSource.asStateFlow()

    private val _activeMessageId = MutableStateFlow<String?>(null)
    val activeMessageId: StateFlow<String?> = _activeMessageId.asStateFlow()

    private val _hasReplayableAudio = MutableStateFlow(true)
    val hasReplayableAudio: StateFlow<Boolean> = _hasReplayableAudio.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _ttsAvailabilityNote = MutableStateFlow<String?>(null)
    val ttsAvailabilityNote: StateFlow<String?> = _ttsAvailabilityNote.asStateFlow()

    private var activeLanguage: VoiceLanguage = VoiceLanguage.EN_US
    private var customVoiceEnabled: Boolean = true
    private var speechRate: Float = 1.0f
    private var speechPitch: Float = 1.0f

    // Track last played item for Play / Replay controls
    private var lastMessageId: String? = null
    private var lastText: String = CustomVoiceCatalog.WELCOME_TRANSCRIPT
    @RawRes
    private var lastRawResId: Int? = CustomVoiceCatalog.welcomeClip.rawResId

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                mainHandler.post { stopSpeaking() }
            }
        }
    }

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (_: Exception) {
            ttsReady = false
            _ttsAvailabilityNote.value = "Text-to-speech engine unavailable on this device."
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.setAudioAttributes(audioAttributes)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    mainHandler.post {
                        _isSpeaking.value = true
                        _activeSource.value = VoicePlaybackSource.SYSTEM_TTS
                    }
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (_activeSource.value == VoicePlaybackSource.SYSTEM_TTS) {
                            finishPlayback()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        if (_activeSource.value == VoicePlaybackSource.SYSTEM_TTS) {
                            finishPlayback()
                        }
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post {
                        if (_activeSource.value == VoicePlaybackSource.SYSTEM_TTS) {
                            finishPlayback()
                        }
                    }
                }
            })
            applyLanguageToTts(activeLanguage)
        } else {
            ttsReady = false
            _ttsAvailabilityNote.value = "Voice output could not be initialized."
        }
    }

    fun configureVoice(
        language: VoiceLanguage,
        rate: Float,
        pitch: Float,
        useCustomVoice: Boolean = customVoiceEnabled
    ) {
        activeLanguage = language
        speechRate = rate.coerceIn(0.6f, 1.6f)
        speechPitch = pitch.coerceIn(0.7f, 1.4f)
        customVoiceEnabled = useCustomVoice
        if (ttsReady) {
            tts?.setSpeechRate(speechRate)
            tts?.setPitch(speechPitch)
            applyLanguageToTts(language)
        }
        applyPlaybackParamsIfSupported()
    }

    private fun applyPlaybackParamsIfSupported() {
        val player = mediaPlayer ?: return
        try {
            if (player.isPlaying) {
                val params = PlaybackParams()
                    .setSpeed(speechRate.coerceIn(0.6f, 1.6f))
                    .setPitch(speechPitch.coerceIn(0.7f, 1.4f))
                player.playbackParams = params
            }
        } catch (_: Exception) {
            // Some OEM devices reject non-1.0 playbackParams on compressed MP3 streams
        }
    }

    private fun applyLanguageToTts(language: VoiceLanguage) {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(language.code)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            val baseResult = engine.setLanguage(Locale(locale.language))
            if (baseResult == TextToSpeech.LANG_MISSING_DATA || baseResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
                _ttsAvailabilityNote.value =
                    "${language.label} voice pack isn't installed on this device; using English fallback."
            } else {
                _ttsAvailabilityNote.value = null
            }
        } else {
            _ttsAvailabilityNote.value = null
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(language: VoiceLanguage = activeLanguage) {
        mainHandler.post {
            stopSpeaking()
            if (!isSpeechRecognitionAvailable()) {
                onVoiceError("Speech recognition service isn't available on this device.")
                return@post
            }
            activeLanguage = language
            _partialTranscript.value = ""
            _audioLevel.value = 0.08f

            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
                    speechRecognizer?.setRecognitionListener(recognitionListener)
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.code)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.code)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }

                _isListening.value = true
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                _isListening.value = false
                _audioLevel.value = 0f
                onVoiceError("Could not start microphone: ${e.localizedMessage ?: "Permission or service error"}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            _isListening.value = false
            _audioLevel.value = 0f
        }
    }

    /**
     * Plays a response using the matching local ElevenLabs MP3 when enabled and available,
     * falling back seamlessly to Android Text-to-Speech for all other dynamic AI responses.
     */
    fun speak(
        text: String,
        language: VoiceLanguage = activeLanguage,
        messageId: String? = null,
        clipKey: String? = null
    ) {
        val cleanText = text
            .replace(Regex("[*_`#]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanText.isEmpty() && clipKey == null) return

        val matchedClip = if (customVoiceEnabled) {
            CustomVoiceCatalog.clipByKey(clipKey) ?: CustomVoiceCatalog.findClipForText(cleanText)
        } else {
            null
        }

        lastMessageId = messageId
        lastText = cleanText
        lastRawResId = matchedClip?.rawResId
        _hasReplayableAudio.value = true

        if (matchedClip != null) {
            playRawClipInternal(
                rawResId = matchedClip.rawResId,
                messageId = messageId,
                fallbackText = cleanText,
                language = language
            )
        } else {
            speakWithTts(cleanText, language, messageId)
        }
    }

    fun playCustomClip(
        @RawRes rawResId: Int,
        labelText: String,
        messageId: String? = null
    ) {
        lastMessageId = messageId
        lastText = labelText
        lastRawResId = rawResId
        _hasReplayableAudio.value = true
        playRawClipInternal(
            rawResId = rawResId,
            messageId = messageId,
            fallbackText = labelText,
            language = activeLanguage
        )
    }

    fun replayLast() {
        val savedResId = lastRawResId
        if (customVoiceEnabled && savedResId != null) {
            playRawClipInternal(
                rawResId = savedResId,
                messageId = lastMessageId,
                fallbackText = lastText,
                language = activeLanguage
            )
        } else if (lastText.isNotBlank()) {
            speakWithTts(lastText, activeLanguage, lastMessageId)
        } else {
            playCustomClip(
                rawResId = CustomVoiceCatalog.welcomeClip.rawResId,
                labelText = CustomVoiceCatalog.WELCOME_TRANSCRIPT
            )
        }
    }

    private fun playRawClipInternal(
        @RawRes rawResId: Int,
        messageId: String?,
        fallbackText: String,
        language: VoiceLanguage
    ) {
        mainHandler.post {
            stopSpeakingInternal()
            requestAudioFocus()

            try {
                val afd = context.resources.openRawResourceFd(rawResId)
                if (afd == null) {
                    onVoiceError("Custom voice clip missing; falling back to Android TTS.")
                    speakWithTts(fallbackText, language, messageId)
                    return@post
                }

                val player = MediaPlayer()
                player.setAudioAttributes(audioAttributes)
                afd.use { descriptor ->
                    player.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
                }

                player.setOnCompletionListener {
                    mainHandler.post { finishPlayback() }
                }
                player.setOnErrorListener { _, _, _ ->
                    mainHandler.post {
                        releaseMediaPlayer()
                        _ttsAvailabilityNote.value = "MP3 playback failed; falling back to Android TTS."
                        speakWithTts(fallbackText, language, messageId)
                    }
                    true
                }

                player.prepare()
                mediaPlayer = player
                _activeMessageId.value = messageId
                _activeSource.value = VoicePlaybackSource.CUSTOM_MP3
                _isSpeaking.value = true
                _ttsAvailabilityNote.value = null
                player.start()
                applyPlaybackParamsIfSupported()
            } catch (_: Exception) {
                releaseMediaPlayer()
                _ttsAvailabilityNote.value = "Could not play custom MP3; using Android TTS fallback."
                speakWithTts(fallbackText, language, messageId)
            }
        }
    }

    private fun speakWithTts(text: String, language: VoiceLanguage, messageId: String?) {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || !ttsReady) {
            finishPlayback()
            return
        }

        mainHandler.post {
            stopSpeakingInternal()
            requestAudioFocus()
            try {
                applyLanguageToTts(language)
                tts?.setSpeechRate(speechRate)
                tts?.setPitch(speechPitch)
                _activeMessageId.value = messageId
                _activeSource.value = VoicePlaybackSource.SYSTEM_TTS
                val utteranceId = UUID.randomUUID().toString()
                tts?.speak(cleanText.take(1500), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            } catch (_: Exception) {
                finishPlayback()
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            stopSpeakingInternal()
        }
    }

    private fun stopSpeakingInternal() {
        releaseMediaPlayer()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        finishPlayback()
    }

    private fun finishPlayback() {
        releaseMediaPlayer()
        abandonAudioFocus()
        _isSpeaking.value = false
        _activeSource.value = VoicePlaybackSource.NONE
        _activeMessageId.value = null
    }

    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) player.stop()
                player.reset()
                player.release()
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(audioAttributes)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build()
                audioFocusRequest = req
                manager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(
                    audioFocusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(audioFocusChangeListener)
            }
        } catch (_: Exception) {
        }
    }

    fun destroy() {
        mainHandler.post {
            stopSpeakingInternal()
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
            }
            try {
                tts?.stop()
                tts?.shutdown()
                tts = null
            } catch (_: Exception) {
            }
            _isListening.value = false
            _audioLevel.value = 0f
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
            _audioLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _isListening.value = false
            _audioLevel.value = 0f
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _audioLevel.value = 0f
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Please try speaking again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice engine is busy. Please try again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic and speak clearly."
                SpeechRecognizer.ERROR_CLIENT -> return
                else -> "Voice input error (code $error)."
            }
            onVoiceError(message)
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _audioLevel.value = 0f
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            _partialTranscript.value = ""
            if (best.isNotEmpty()) {
                onRecognizedText(best)
            } else {
                onVoiceError("No speech recognized. Please try again.")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            _partialTranscript.value = matches?.firstOrNull().orEmpty()
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
