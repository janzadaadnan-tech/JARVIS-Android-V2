package com.jarvis.assistant.visual

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the card shows about the voice that was chosen. */
data class SpeechVoiceInfo(val label: String, val warning: String?)

/**
 * Speaks scene narration with the phone's free, on-device Android TextToSpeech engine.
 * No network and no API key. Prefers the Google engine and an installed Urdu, then Hindi, then English voice.
 *
 * Android TTS has no pause, so narration is spoken one sentence at a time. Pause stops after the
 * current sentence is cut off, and resume speaks that sentence again from its start.
 * A generation counter makes sure callbacks from stopped speech never move the state forward.
 */
class SceneSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())

    private var engine: TextToSpeech? = null
    private var engineReady = false
    private var triedGoogleEngine = false
    private var pendingStart: (() -> Unit)? = null
    private var voicesById: Map<String, Voice> = emptyMap()
    private var localesById: Map<String, Locale> = emptyMap()

    private var sentences: List<String> = emptyList()
    private var index = 0
    private var generation = 0
    private var onFinished: (() -> Unit)? = null
    private var focusRequest: AudioFocusRequest? = null

    private val _state = MutableStateFlow(NarrationState.IDLE)
    val state: StateFlow<NarrationState> = _state.asStateFlow()

    private val _voice = MutableStateFlow<SpeechVoiceInfo?>(null)
    val voice: StateFlow<SpeechVoiceInfo?> = _voice.asStateFlow()

    /** Readable reason for the last failure, or null. */
    var lastError: String? = null
        private set

    private val focusListener = android.media.AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            main.post {
                if (utteranceId != idFor(generation, index)) return@post
                index++
                speakCurrent()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            reportError(utteranceId)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            reportError(utteranceId)
        }

        private fun reportError(utteranceId: String?) {
            main.post {
                if (utteranceId != idFor(generation, index)) return@post
                fail("Android text-to-speech reported an error while speaking. Press Play scene to try again.")
            }
        }
    }

    /** Starts speaking [text] from the beginning. Progress and errors arrive through [state] and [lastError]. */
    fun speak(text: String, onDone: () -> Unit) {
        stopInternal()
        val parts = NarrationText.sentences(text)
        if (parts.isEmpty()) {
            fail("There is no narration text to speak for this scene.")
            return
        }
        sentences = parts
        index = 0
        onFinished = onDone
        lastError = null
        _state.value = NarrationState.LOADING
        ensureReady {
            if (sentences.isNotEmpty()) speakCurrent()
        }
    }

    fun pause() {
        if (_state.value != NarrationState.PLAYING) return
        generation++
        engine?.stop()
        abandonFocus()
        _state.value = NarrationState.PAUSED
    }

    fun resume() {
        if (_state.value != NarrationState.PAUSED) return
        speakCurrent()
    }

    fun stop() {
        stopInternal()
    }

    /** Releases the engine. Call when the owning ViewModel is cleared. */
    fun close() {
        stopInternal()
        pendingStart = null
        engine?.shutdown()
        engine = null
        engineReady = false
        triedGoogleEngine = false
    }

    private fun idFor(gen: Int, position: Int) = "scene-$gen-$position"

    private fun stopInternal() {
        generation++
        engine?.stop()
        abandonFocus()
        pendingStart = null
        sentences = emptyList()
        index = 0
        onFinished = null
        lastError = null
        _state.value = NarrationState.IDLE
    }

    private fun speakCurrent() {
        val tts = engine ?: return
        if (index >= sentences.size) {
            finish()
            return
        }
        if (!requestFocus()) {
            fail("Audio focus is held by another app, so narration cannot start. Stop the other audio and press Play scene again.")
            return
        }
        _state.value = NarrationState.PLAYING
        val result = tts.speak(sentences[index], TextToSpeech.QUEUE_FLUSH, null, idFor(generation, index))
        if (result == TextToSpeech.ERROR) {
            fail("Android text-to-speech could not speak this sentence. Check the text-to-speech engine in your phone settings.")
        }
    }

    private fun finish() {
        val done = onFinished
        generation++
        abandonFocus()
        onFinished = null
        sentences = emptyList()
        index = 0
        _state.value = NarrationState.IDLE
        done?.invoke()
    }

    private fun fail(reason: String) {
        generation++
        engine?.stop()
        abandonFocus()
        onFinished = null
        lastError = reason
        _state.value = NarrationState.FAILED
    }

    /** Creates the engine (Google first) and chooses a voice before running [action]. */
    private fun ensureReady(action: () -> Unit) {
        if (engineReady) {
            action()
            return
        }
        pendingStart = action
        if (engine == null) createEngine(useGoogle = true)
    }

    private fun createEngine(useGoogle: Boolean) {
        engine?.shutdown()
        engineReady = false
        val listener = TextToSpeech.OnInitListener { status -> onEngineInit(status) }
        engine = if (useGoogle && hasGoogleEngine()) {
            triedGoogleEngine = true
            TextToSpeech(appContext, listener, GOOGLE_ENGINE)
        } else {
            TextToSpeech(appContext, listener)
        }
    }

    private fun hasGoogleEngine(): Boolean = try {
        appContext.packageManager.getPackageInfo(GOOGLE_ENGINE, 0)
        true
    } catch (e: Exception) {
        false
    }

    private fun onEngineInit(status: Int) {
        main.post {
            val tts = engine
            if (status != TextToSpeech.SUCCESS || tts == null) {
                if (triedGoogleEngine && status != TextToSpeech.SUCCESS) {
                    // The Google engine failed to start; fall back to the phone's default engine.
                    triedGoogleEngine = false
                    createEngine(useGoogle = false)
                    return@post
                }
                engineFailed("Android text-to-speech engine could not start. Check the default text-to-speech engine in your phone settings.")
                return@post
            }
            tts.setOnUtteranceProgressListener(progress)
            val choice = chooseVoice(tts)
            when (choice) {
                is SpeechVoiceChoice.Chosen -> {
                    applyChoice(tts, choice)
                    engineReady = true
                    _voice.value = SpeechVoiceInfo(
                        label = "Voice: ${choice.option.id} (${if (choice.option.offline) "offline" else "may need network"})",
                        warning = choice.warning
                    )
                    val action = pendingStart
                    pendingStart = null
                    action?.invoke()
                }
                is SpeechVoiceChoice.MissingData -> {
                    _voice.value = null
                    engineFailed(choice.message)
                }
                SpeechVoiceChoice.None -> {
                    _voice.value = null
                    engineFailed("No Urdu, Hindi or English voice is available in the text-to-speech engine on this phone.")
                }
            }
        }
    }

    private fun engineFailed(message: String) {
        pendingStart = null
        fail(message)
    }

    /** Builds options from the engine's voice list, or from language probes when that list is not available. */
    private fun chooseVoice(tts: TextToSpeech): SpeechVoiceChoice {
        val voices: Set<Voice>? = try {
            tts.voices
        } catch (e: Exception) {
            null
        }
        if (!voices.isNullOrEmpty()) {
            val map = voices.associateBy { it.name }
            voicesById = map
            localesById = emptyMap()
            val options = voices.map { v ->
                SpeechVoiceOption(
                    id = v.name,
                    language = v.locale.language,
                    offline = !v.isNetworkConnectionRequired,
                    installed = v.features?.contains(NOT_INSTALLED_FEATURE) != true,
                    quality = v.quality
                )
            }
            return SpeechVoicePlanner.choose(options)
        }
        // No voice list on this engine: probe the languages directly.
        val probes = listOf(Locale("ur", "PK"), Locale("hi", "IN"), Locale.US)
        val locales = probes.associateBy { "locale:${it.toLanguageTag()}" }
        voicesById = emptyMap()
        localesById = locales
        val options = probes.map { locale ->
            val code = tts.isLanguageAvailable(locale)
            SpeechVoiceOption(
                id = "locale:${locale.toLanguageTag()}",
                language = locale.language,
                offline = true,
                installed = code >= TextToSpeech.LANG_AVAILABLE,
                quality = 0
            )
        }
        return SpeechVoicePlanner.choose(options)
    }

    private fun applyChoice(tts: TextToSpeech, choice: SpeechVoiceChoice.Chosen) {
        val voice = voicesById[choice.option.id]
        if (voice != null) {
            tts.voice = voice
            tts.language = voice.locale
        } else {
            localesById[choice.option.id]?.let { tts.language = it }
        }
    }

    private fun requestFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = request
            audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
    }

    private companion object {
        const val GOOGLE_ENGINE = "com.google.android.tts"
        const val NOT_INSTALLED_FEATURE = "notInstalled"
    }
}
