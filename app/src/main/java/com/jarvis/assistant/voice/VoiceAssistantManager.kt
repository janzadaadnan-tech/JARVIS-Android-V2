package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.jarvis.assistant.data.model.VoiceLanguage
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
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _ttsAvailabilityNote = MutableStateFlow<String?>(null)
    val ttsAvailabilityNote: StateFlow<String?> = _ttsAvailabilityNote.asStateFlow()

    private var activeLanguage: VoiceLanguage = VoiceLanguage.EN_US
    private var speechRate: Float = 1.0f
    private var speechPitch: Float = 1.0f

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
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    mainHandler.post { _isSpeaking.value = true }
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post { _isSpeaking.value = false }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post { _isSpeaking.value = false }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post { _isSpeaking.value = false }
                }
            })
            applyLanguageToTts(activeLanguage)
        } else {
            ttsReady = false
            _ttsAvailabilityNote.value = "Voice output could not be initialized."
        }
    }

    fun configureVoice(language: VoiceLanguage, rate: Float, pitch: Float) {
        activeLanguage = language
        speechRate = rate.coerceIn(0.6f, 1.6f)
        speechPitch = pitch.coerceIn(0.7f, 1.4f)
        if (ttsReady) {
            tts?.setSpeechRate(speechRate)
            tts?.setPitch(speechPitch)
            applyLanguageToTts(language)
        }
    }

    private fun applyLanguageToTts(language: VoiceLanguage) {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(language.code)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Try language without region, then fallback to English without crashing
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
                // Ignore if recognizer was not active
            }
            _isListening.value = false
            _audioLevel.value = 0f
        }
    }

    fun speak(text: String, language: VoiceLanguage = activeLanguage) {
        val cleanText = text
            .replace(Regex("[*_`#]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanText.isEmpty() || !ttsReady) return

        mainHandler.post {
            try {
                applyLanguageToTts(language)
                tts?.setSpeechRate(speechRate)
                tts?.setPitch(speechPitch)
                val utteranceId = UUID.randomUUID().toString()
                tts?.speak(cleanText.take(1500), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            } catch (_: Exception) {
                _isSpeaking.value = false
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            try {
                tts?.stop()
            } catch (_: Exception) {
                // Safe no-op
            }
            _isSpeaking.value = false
        }
    }

    fun destroy() {
        mainHandler.post {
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
            _isSpeaking.value = false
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
            // Normalize typical SpeechRecognizer rmsdB range (-2..10) into 0f..1f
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
                SpeechRecognizer.ERROR_CLIENT -> return // User cancelled cleanly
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
