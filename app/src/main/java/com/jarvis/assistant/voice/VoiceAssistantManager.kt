package com.jarvis.assistant.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.annotation.RawRes
import com.jarvis.assistant.data.model.VoiceLanguage
import com.jarvis.assistant.data.model.VoicePlaybackSource
import com.jarvis.assistant.diagnostics.DiagnosticsLog
import com.jarvis.assistant.network.TtsResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.abs

enum class VoiceSourcePlan {
    LOCAL_MP3,
    DYNAMIC_ELEVENLABS,
    SYSTEM_TTS
}

/**
 * Deterministic voice source selector so playback routing is transparent and testable.
 */
object VoiceSourceSelector {
    fun select(
        customVoiceEnabled: Boolean,
        hasMatchingLocalClip: Boolean,
        canAttemptDynamicTts: Boolean
    ): VoiceSourcePlan = when {
        !customVoiceEnabled -> VoiceSourcePlan.SYSTEM_TTS
        hasMatchingLocalClip -> VoiceSourcePlan.LOCAL_MP3
        canAttemptDynamicTts -> VoiceSourcePlan.DYNAMIC_ELEVENLABS
        else -> VoiceSourcePlan.SYSTEM_TTS
    }
}

/**
 * Splits long replies on sentence/whitespace boundaries so dynamic ElevenLabs TTS speaks the
 * entire response sequentially without silent truncation.
 */
object DynamicTtsChunker {
    fun chunk(text: String, maxChunkLen: Int): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val limit = maxChunkLen.coerceAtLeast(100)
        if (clean.length <= limit) return listOf(clean)
        val result = mutableListOf<String>()
        var start = 0
        while (start < clean.length) {
            var end = (start + limit).coerceAtMost(clean.length)
            if (end < clean.length) {
                val sentenceBoundary = clean.lastIndexOfAny(
                    charArrayOf('.', '?', '!', '؟', '۔', '।', '\n'),
                    startIndex = end
                )
                if (sentenceBoundary > start + limit / 3) {
                    end = sentenceBoundary + 1
                } else {
                    val spaceBoundary = clean.lastIndexOf(' ', startIndex = end)
                    if (spaceBoundary > start + limit / 3) {
                        end = spaceBoundary + 1
                    }
                }
            }
            val slice = clean.substring(start, end).trim()
            if (slice.isNotEmpty()) result.add(slice)
            start = end
        }
        return result.ifEmpty { listOf(clean.take(limit)) }
    }
}

class VoiceAssistantManager(
    private val context: Context,
    private val onRecognizedText: (String) -> Unit,
    private val onVoiceError: (String) -> Unit,
    private val dynamicTtsProvider: (suspend (text: String, languageCode: String) -> TtsResult)? = null,
    private val isDynamicTtsAvailable: () -> Boolean = { true },
    private val dynamicTtsStyledProvider: (suspend (text: String, languageCode: String, voiceStyle: String) -> TtsResult)? = null
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var dynamicTtsJob: Job? = null
    private val playbackGeneration = AtomicInteger(0)

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isSynthesizing = MutableStateFlow(false)
    val isSynthesizing: StateFlow<Boolean> = _isSynthesizing.asStateFlow()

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

    /** Real-time audio/viseme synchronized lip-sync frame for the talking AI face. */
    private val _speechLipFrame = MutableStateFlow(SpeechLipFrame.SILENT)
    val speechLipFrame: StateFlow<SpeechLipFrame> = _speechLipFrame.asStateFlow()

    private val _ttsAvailabilityNote = MutableStateFlow<String?>(null)
    val ttsAvailabilityNote: StateFlow<String?> = _ttsAvailabilityNote.asStateFlow()

    private val _lastVoiceTestResult = MutableStateFlow<String?>(null)
    val lastVoiceTestResult: StateFlow<String?> = _lastVoiceTestResult.asStateFlow()

    private var activeLanguage: VoiceLanguage = VoiceLanguage.EN_US
    private var lastDetectedLanguage: VoiceLanguage? = null
    private var customVoiceEnabled: Boolean = true
    private var preferFemaleVoice: Boolean = false
    private var speechRate: Float = 1.0f
    private var speechPitch: Float = 1.0f
    private var activeVoiceStyle: VoiceStyle = VoiceStyle.PROFESSIONAL
    private var autoToneEnabled: Boolean = true
    private var lastSpokenStyle: VoiceStyle = VoiceStyle.PROFESSIONAL
    private var activeTtsUtteranceId: String? = null
    private val activeTtsUtteranceIds = mutableSetOf<String>()
    private var lastTtsUtteranceId: String? = null
    // Lip-sync tracking state (read/written on mainHandler)
    private val ttsUtteranceTexts = HashMap<String, String>()
    @Volatile
    private var activeAudioTrack: SpeechAudioTrack? = null
    private var activeVisemeTimeline: List<VisemeKeyframe> = emptyList()
    private var activeLipSyncText: String = ""
    private var lipSyncJob: Job? = null
    private var lipSyncDecodeJob: Job? = null
    private var ttsRangeVisemes: List<VisemeKeyframe> = emptyList()
    private var ttsRangeStartMs: Long = 0L
    private var ttsWordRangeActive: Boolean = false
    private var lipSyncLastTickNanos: Long = 0L
    private var lipSyncGen: Int = -1
    @Volatile
    private var dynamicTtsCooldownUntilMs: Long = 0L
    private var pendingRecognitionFallbacks: ArrayDeque<String> = ArrayDeque()
    private var streamPlaybackGeneration: Int = -1
    private var streamUtteranceStarted: Boolean = false
    private var dynamicUnavailableReasonProvider: () -> String = {
        "ElevenLabs /tts is not configured or deployed on the Worker yet — using Android TTS fallback."
    }

    // Track last played item for Play / Replay controls
    private var lastMessageId: String? = null
    private var lastText: String = CustomVoiceCatalog.WELCOME_TRANSCRIPT
    @RawRes
    private var lastRawResId: Int? = CustomVoiceCatalog.welcomeClip.rawResId
    private var lastDynamicAudioFile: File? = null
    private var lastPlayedSource: VoicePlaybackSource = VoicePlaybackSource.CUSTOM_MP3

    // Route BOTH MediaPlayer (ElevenLabs/MP3) and Android TTS through USAGE_MEDIA (STREAM_MUSIC)
    // so volume tracks the phone's main Media Volume slider instead of a quiet OEM assistant bus.
    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }

    private fun currentMediaVolumePercent(): Int {
        val manager = audioManager ?: return 100
        return runCatching {
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
            ((current * 100f) / max).toInt().coerceIn(0, 100)
        }.getOrDefault(100)
    }

    private fun buildTtsAudioParams(): Bundle = Bundle().apply {
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
    }

    private fun attachLoudnessBoost(player: MediaPlayer) {
        releaseLoudnessEnhancer()
        val sessionId = runCatching { player.audioSessionId }.getOrDefault(0)
        if (sessionId <= 0) return
        runCatching {
            LoudnessEnhancer(sessionId).apply {
                setTargetGain(TARGET_LOUDNESS_GAIN_MB)
                enabled = true
            }
        }.onSuccess { enhancer ->
            loudnessEnhancer = enhancer
        }.onFailure { err ->
            Log.w(LOG_TAG, "LoudnessEnhancer unavailable on this device: ${err.message}")
        }
    }

    private fun releaseLoudnessEnhancer() {
        try {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        } finally {
            loudnessEnhancer = null
        }
    }

    private fun logVoiceDiag(event: String) {
        val volPct = currentMediaVolumePercent()
        val msg = "$event [mediaVol=${volPct}%, stream=STREAM_MUSIC, usage=USAGE_MEDIA]"
        Log.d(LOG_TAG, msg)
        DiagnosticsLog.record("VOICE", msg)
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
                        if (utteranceId != null && (utteranceId == activeTtsUtteranceId || utteranceId in activeTtsUtteranceIds)) {
                            _isSpeaking.value = true
                            _activeSource.value = VoicePlaybackSource.SYSTEM_TTS
                            val text = ttsUtteranceTexts[utteranceId].orEmpty()
                            startTtsLipSync(text, playbackGeneration.get())
                        }
                    }
                }

                override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                    mainHandler.post {
                        if (utteranceId != null &&
                            _activeSource.value == VoicePlaybackSource.SYSTEM_TTS &&
                            (utteranceId == activeTtsUtteranceId || utteranceId in activeTtsUtteranceIds)
                        ) {
                            val fullText = ttsUtteranceTexts[utteranceId].orEmpty()
                            if (start in 0..fullText.length && end in start..fullText.length) {
                                val word = fullText.substring(start, end)
                                onTtsWordRange(word)
                            }
                        }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (utteranceId != null &&
                            (utteranceId == lastTtsUtteranceId || utteranceId == activeTtsUtteranceId) &&
                            _activeSource.value == VoicePlaybackSource.SYSTEM_TTS
                        ) {
                            finishPlayback()
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        if (utteranceId != null &&
                            (utteranceId == lastTtsUtteranceId || utteranceId == activeTtsUtteranceId) &&
                            _activeSource.value == VoicePlaybackSource.SYSTEM_TTS
                        ) {
                            finishPlayback()
                        }
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    mainHandler.post {
                        if (utteranceId != null &&
                            (utteranceId == lastTtsUtteranceId || utteranceId == activeTtsUtteranceId) &&
                            _activeSource.value == VoicePlaybackSource.SYSTEM_TTS
                        ) {
                            finishPlayback()
                        }
                    }
                }
            })
            applyLanguageToTts(activeLanguage)
        } else {
            ttsReady = false
            _ttsAvailabilityNote.value = "Android TTS fallback could not be initialized."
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

    fun setDynamicUnavailableReasonProvider(provider: () -> String) {
        dynamicUnavailableReasonProvider = provider
    }

    fun setLastDetectedLanguage(language: VoiceLanguage?) {
        lastDetectedLanguage = language
    }

    fun resetDynamicTtsCooldown() {
        dynamicTtsCooldownUntilMs = 0L
    }

    fun isDynamicTtsCoolingDown(): Boolean =
        System.currentTimeMillis() < dynamicTtsCooldownUntilMs

    /**
     * Returns true only when the user disabled ElevenLabs dynamic voice so local Android TTS
     * can stream sentence-by-sentence immediately. When ElevenLabs is enabled, normal AI chat
     * replies must always attempt ElevenLabs /tts first and only fall back on genuine failure.
     */
    fun canStreamWithInstantTts(): Boolean = ttsReady && !customVoiceEnabled

    fun setVoiceStyle(style: VoiceStyle, autoDetect: Boolean = autoToneEnabled) {
        activeVoiceStyle = style
        autoToneEnabled = autoDetect
        lastSpokenStyle = style
    }

    /**
     * Switches between classic JARVIS voice (male/default) and a female assistant voice
     * using installed Android TTS voices matched to the active locale (en/ur/hi).
     */
    fun setVoiceGender(isFemale: Boolean) {
        preferFemaleVoice = isFemale
        if (isFemale) {
            customVoiceEnabled = false
        }
        if (ttsReady) {
            applyLanguageToTts(activeLanguage)
            val pitchTarget = if (isFemale) speechPitch.coerceAtLeast(1.08f) else speechPitch
            tts?.setPitch(pitchTarget)
        }
        _ttsAvailabilityNote.value = if (isFemale) {
            "Female assistant voice mode active (device voice availability depends on installed TTS packs)."
        } else {
            null
        }
    }

    fun isFemaleVoiceEnabled(): Boolean = preferFemaleVoice

    private fun resolveStyleForText(text: String): VoiceStyle =
        if (autoToneEnabled) VoiceToneEngine.detectStyleForText(text, activeVoiceStyle) else activeVoiceStyle

    private fun applyPlaybackParamsIfSupported(isNaturalCloudVoice: Boolean = false) {
        // Never let automatic tone multipliers distort or speed up ElevenLabs / recorded MP3 voices
        // when the user kept their speed and pitch sliders at the default 1.0x.
        val userAdjustedSpeed = abs(speechRate - 1.0f) > 0.05f
        val userAdjustedPitch = abs(speechPitch - 1.0f) > 0.05f
        if (isNaturalCloudVoice && !userAdjustedSpeed && !userAdjustedPitch) return

        val effRate = if (isNaturalCloudVoice) speechRate else VoiceToneEngine.effectiveRate(speechRate, lastSpokenStyle)
        val effPitch = if (isNaturalCloudVoice) speechPitch else VoiceToneEngine.effectivePitch(speechPitch, lastSpokenStyle)
        if (abs(effRate - 1.0f) <= 0.05f && abs(effPitch - 1.0f) <= 0.05f) return
        val player = mediaPlayer ?: return
        try {
            if (player.isPlaying) {
                val params = PlaybackParams()
                    .setSpeed(effRate)
                    .setPitch(effPitch)
                player.playbackParams = params
            }
        } catch (_: Exception) {
            // Some OEM devices reject non-1.0 playbackParams on compressed MP3 streams
        }
    }

    private fun applyLanguageToTts(language: VoiceLanguage, textForScript: String = "") {
        val engine = tts ?: return
        val candidates = if (textForScript.isNotBlank()) {
            LanguageDetector.resolveTtsLocaleChain(textForScript, language)
        } else {
            val tag = LanguageDetector.speechRecognizerTag(language, lastDetectedLanguage)
            listOf(
                Locale.forLanguageTag(tag),
                Locale.forLanguageTag(tag.substringBefore('-')),
                Locale.forLanguageTag("en-IN"),
                Locale.US
            )
        }

        for (candidate in candidates) {
            val result = try {
                engine.setLanguage(candidate)
            } catch (_: Exception) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                if (preferFemaleVoice) {
                    val voices = runCatching { engine.voices }.getOrNull().orEmpty()
                    val localeMatch = voices.filter { v ->
                        v.locale.language.equals(candidate.language, ignoreCase = true) && !v.isNetworkConnectionRequired
                    }
                    val femaleVoice = localeMatch.firstOrNull { v ->
                        val n = v.name.lowercase(Locale.US)
                        n.contains("female") || n.contains("-sfg") || n.contains("-iom") ||
                            n.contains("-iog") || n.contains("-hif") || n.contains("-urpf") ||
                            n.contains("tpf") || n.contains("rjs")
                    } ?: localeMatch.firstOrNull()
                    if (femaleVoice != null) {
                        runCatching { engine.voice = femaleVoice }
                    }
                }
                if (candidate.language == "ur" || candidate.language == "hi") {
                    _ttsAvailabilityNote.value = null
                }
                return
            }
        }

        try {
            engine.setLanguage(Locale.US)
        } catch (_: Exception) {
        }
        if (language == VoiceLanguage.UR_PK || language == VoiceLanguage.HI_IN) {
            _ttsAvailabilityNote.value =
                "${language.label} voice pack isn't installed on this device; using closest available voice."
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
            val primaryTag = LanguageDetector.speechRecognizerTag(language, lastDetectedLanguage)
            pendingRecognitionFallbacks = ArrayDeque(LanguageDetector.speechRecognizerFallbackTags(primaryTag))
            _partialTranscript.value = ""
            _audioLevel.value = 0.08f
            startRecognizerWithTag(primaryTag)
        }
    }

    private fun startRecognizerWithTag(languageTag: String) {
        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechEngines.create(context.applicationContext)
                speechRecognizer?.setRecognitionListener(recognitionListener)
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                // Tighter silence thresholds drastically cut post-speech lag (saves ~1.5-2.5s per turn).
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 400L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 750L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_100L)
            }

            requestAudioFocus()
            _isListening.value = true
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            abandonAudioFocus()
            _isListening.value = false
            _audioLevel.value = 0f
            onVoiceError("Could not start microphone: ${e.localizedMessage ?: "Permission or service error"}")
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            abandonAudioFocus()
            _isListening.value = false
            _audioLevel.value = 0f
        }
    }

    /**
     * Routes spoken responses across:
     * 1) Local bundled ElevenLabs MP3 (jarvis_voice.mp3) for matching greeting clips,
     * 2) Dynamic ElevenLabs TTS via Cloudflare Worker POST /tts for arbitrary AI replies,
     * 3) Android Text-to-Speech when disabled or when ElevenLabs playback is genuinely unavailable.
     */
    fun speak(
        text: String,
        language: VoiceLanguage = activeLanguage,
        messageId: String? = null,
        clipKey: String? = null,
        notifyFallback: Boolean = false,
        allowLocalClipMatch: Boolean = true
    ) {
        val cleanText = text
            .replace(Regex("[*_`#]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanText.isEmpty() && clipKey == null) return

        val matchedClip = if (customVoiceEnabled) {
            CustomVoiceCatalog.clipByKey(clipKey)
                ?: if (allowLocalClipMatch) CustomVoiceCatalog.findClipForText(cleanText) else null
        } else {
            null
        }

        val resolvedStyle = resolveStyleForText(cleanText)
        lastSpokenStyle = resolvedStyle
        val canAttemptDynamic = (dynamicTtsStyledProvider != null || dynamicTtsProvider != null) &&
            isDynamicTtsAvailable() &&
            !isDynamicTtsCoolingDown()
        val plan = VoiceSourceSelector.select(
            customVoiceEnabled = customVoiceEnabled,
            hasMatchingLocalClip = matchedClip != null,
            canAttemptDynamicTts = canAttemptDynamic
        )

        lastMessageId = messageId
        lastText = cleanText
        lastRawResId = matchedClip?.rawResId
        if (plan != VoiceSourcePlan.DYNAMIC_ELEVENLABS) {
            lastDynamicAudioFile = null
        }
        _hasReplayableAudio.value = true

        when (plan) {
            VoiceSourcePlan.LOCAL_MP3 -> {
                val clip = matchedClip ?: return
                lastPlayedSource = VoicePlaybackSource.CUSTOM_MP3
                playRawClipInternal(
                    rawResId = clip.rawResId,
                    messageId = messageId,
                    fallbackText = cleanText,
                    language = language,
                    notifyFallback = notifyFallback
                )
            }
            VoiceSourcePlan.DYNAMIC_ELEVENLABS -> {
                synthesizeAndPlayDynamic(
                    text = cleanText,
                    language = language,
                    messageId = messageId,
                    notifyFallback = notifyFallback
                )
            }
            VoiceSourcePlan.SYSTEM_TTS -> {
                lastPlayedSource = VoicePlaybackSource.SYSTEM_TTS
                if (customVoiceEnabled && matchedClip == null) {
                    val reason = if (isDynamicTtsCoolingDown()) {
                        "Using instant Android TTS (cloud voice temporarily unavailable)."
                    } else {
                        dynamicUnavailableReasonProvider()
                    }
                    _ttsAvailabilityNote.value = reason
                    _lastVoiceTestResult.value = "Android TTS fallback (${currentMediaVolumePercent()}% media vol): $reason"
                    logVoiceDiag("Direct fallback -> Android TTS: $reason")
                    if (notifyFallback && !isDynamicTtsCoolingDown()) onVoiceError(reason)
                } else if (!customVoiceEnabled) {
                    _ttsAvailabilityNote.value = null
                    _lastVoiceTestResult.value = "Android TTS (ElevenLabs disabled, ${currentMediaVolumePercent()}% media vol)"
                }
                speakWithTts(cleanText, language, messageId)
            }
        }
    }

    /**
     * Begins a low-latency streaming Android TTS utterance session.
     * Call [enqueueStreamSentence] as each sentence arrives from SSE streaming.
     */
    fun beginStreamingSpeech(messageId: String?, language: VoiceLanguage) {
        if (!ttsReady) return
        val gen = playbackGeneration.incrementAndGet()
        streamPlaybackGeneration = gen
        streamUtteranceStarted = false
        lastMessageId = messageId
        lastRawResId = null
        lastDynamicAudioFile = null
        lastPlayedSource = VoicePlaybackSource.SYSTEM_TTS
        _hasReplayableAudio.value = true
        mainHandler.post {
            if (playbackGeneration.get() != gen) return@post
            stopSpeakingInternal(bumpGeneration = false)
            requestAudioFocus()
            _activeMessageId.value = messageId
            _activeSource.value = VoicePlaybackSource.SYSTEM_TTS
            _ttsAvailabilityNote.value = if (customVoiceEnabled && isDynamicTtsCoolingDown()) {
                "Using instant Android TTS (cloud voice temporarily unavailable)."
            } else {
                null
            }
        }
    }

    /**
     * Queues a single completed sentence for immediate playback during SSE streaming.
     * Uses script detection on the sentence itself so Urdu/Hindi/Roman Urdu speak accurately.
     */
    fun enqueueStreamSentence(sentence: String, language: VoiceLanguage, messageId: String?) {
        val clean = sentence
            .replace(Regex("[*_`#]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isEmpty() || !ttsReady) return
        val expectedGen = streamPlaybackGeneration
        mainHandler.post {
            if (expectedGen == -1 || playbackGeneration.get() != expectedGen) return@post
            try {
                val style = resolveStyleForText(clean)
                lastSpokenStyle = style
                if (!streamUtteranceStarted) {
                    lastText = clean
                } else {
                    lastText = (lastText + " " + clean).trim()
                }
                applyLanguageToTts(language, clean)
                tts?.setSpeechRate(VoiceToneEngine.effectiveRate(speechRate, style))
                tts?.setPitch(VoiceToneEngine.effectivePitch(speechPitch, style))
                _activeMessageId.value = messageId
                _activeSource.value = VoicePlaybackSource.SYSTEM_TTS
                val utteranceId = UUID.randomUUID().toString()
                val queueMode = if (!streamUtteranceStarted) {
                    activeTtsUtteranceIds.clear()
                    TextToSpeech.QUEUE_FLUSH
                } else {
                    TextToSpeech.QUEUE_ADD
                }
                activeTtsUtteranceIds.add(utteranceId)
                activeTtsUtteranceId = utteranceId
                lastTtsUtteranceId = utteranceId
                streamUtteranceStarted = true
                tts?.speak(clean, queueMode, buildTtsAudioParams(), utteranceId)
            } catch (_: Exception) {
                finishPlayback()
            }
        }
    }

    /**
     * Always plays a bundled raw MP3 clip directly (used by the Settings preview button).
     */
    fun playCustomClip(
        @RawRes rawResId: Int,
        labelText: String,
        messageId: String? = null
    ) {
        lastMessageId = messageId
        lastText = labelText
        lastRawResId = rawResId
        lastDynamicAudioFile = null
        lastPlayedSource = VoicePlaybackSource.CUSTOM_MP3
        _hasReplayableAudio.value = true
        playRawClipInternal(
            rawResId = rawResId,
            messageId = messageId,
            fallbackText = labelText,
            language = activeLanguage,
            notifyFallback = true
        )
    }

    /**
     * Speaks with on-device Android TTS only. It makes no cloud call, so it is used when the cloud
     * voice is skipped (offline, not configured, or recently failed) for the launch greeting.
     */
    fun speakWithSystemTtsOnly(text: String, messageId: String? = null) {
        speakWithTts(text, activeLanguage, messageId)
    }

    /**
     * Plays an MP3 that is already saved on the device (the cached launch greeting), through the same
     * player as dynamic replies. A cached file never calls the cloud. A file that cannot be played is deleted
     * so the next launch can fetch a fresh copy.
     */
    fun playCachedAudioFile(file: java.io.File, labelText: String, messageId: String? = null) {
        if (!file.exists() || file.length() == 0L) return
        lastMessageId = messageId
        lastText = labelText
        lastRawResId = null
        lastDynamicAudioFile = null
        lastPlayedSource = VoicePlaybackSource.ELEVENLABS_TTS
        _hasReplayableAudio.value = true
        val gen = playbackGeneration.incrementAndGet()
        _lastVoiceTestResult.value = "Playing cached launch greeting"
        ioScope.launch {
            playFileAndAwaitCompletion(
                file = file,
                source = VoicePlaybackSource.ELEVENLABS_TTS,
                messageId = messageId,
                gen = gen,
                infoNote = null,
                finishOnComplete = true,
                onPlaybackError = { file.delete() }
            )
        }
    }

    fun replayLast() {
        val savedResId = lastRawResId
        val savedDynamic = lastDynamicAudioFile
        when {
            customVoiceEnabled && savedResId != null && lastPlayedSource == VoicePlaybackSource.CUSTOM_MP3 -> {
                playRawClipInternal(
                    rawResId = savedResId,
                    messageId = lastMessageId,
                    fallbackText = lastText,
                    language = activeLanguage,
                    notifyFallback = true
                )
            }
            customVoiceEnabled && savedDynamic != null && savedDynamic.exists() && savedDynamic.length() > 0L -> {
                val gen = playbackGeneration.incrementAndGet()
                playFileInternal(
                    file = savedDynamic,
                    source = VoicePlaybackSource.ELEVENLABS_TTS,
                    messageId = lastMessageId,
                    fallbackText = lastText,
                    language = activeLanguage,
                    gen = gen,
                    notifyFallback = true
                )
            }
            lastText.isNotBlank() -> {
                speak(
                    text = lastText,
                    language = activeLanguage,
                    messageId = lastMessageId,
                    clipKey = if (savedResId == CustomVoiceCatalog.welcomeClip.rawResId) {
                        CustomVoiceCatalog.WELCOME_CLIP_KEY
                    } else null,
                    notifyFallback = true
                )
            }
            else -> {
                playCustomClip(
                    rawResId = CustomVoiceCatalog.welcomeClip.rawResId,
                    labelText = CustomVoiceCatalog.WELCOME_TRANSCRIPT
                )
            }
        }
    }

    private fun synthesizeAndPlayDynamic(
        text: String,
        language: VoiceLanguage,
        messageId: String?,
        notifyFallback: Boolean
    ) {
        val styledProvider = dynamicTtsStyledProvider
        val plainProvider = dynamicTtsProvider
        if (styledProvider == null && plainProvider == null) {
            val reason = dynamicUnavailableReasonProvider()
            _ttsAvailabilityNote.value = reason
            if (notifyFallback) onVoiceError(reason)
            speakWithTts(text, language, messageId)
            return
        }
        val gen = playbackGeneration.incrementAndGet()
        val styleForUtterance = lastSpokenStyle
        val fallbackTriggered = AtomicBoolean(false)
        dynamicTtsJob?.cancel()
        dynamicTtsJob = null
        mainHandler.post {
            if (playbackGeneration.get() != gen) return@post
            stopSpeakingInternal(bumpGeneration = false, cancelDynamicJob = false)
            _isSynthesizing.value = true
            _activeMessageId.value = messageId
            _ttsAvailabilityNote.value = "Generating ElevenLabs voice (${styleForUtterance.label})…"
        }

        val chunks = DynamicTtsChunker.chunk(
            text = text,
            maxChunkLen = com.jarvis.assistant.config.JarvisConfig.MAX_TTS_TEXT_LENGTH
        )
        if (chunks.isEmpty()) {
            mainHandler.post {
                if (playbackGeneration.get() == gen) finishPlayback()
            }
            return
        }
        val isSingleChunk = chunks.size == 1

        fun triggerSingleFallback(remainingText: String, reason: String) {
            if (playbackGeneration.get() != gen) return
            if (!fallbackTriggered.compareAndSet(false, true)) return
            _isSynthesizing.value = false
            lastDynamicAudioFile = null
            lastPlayedSource = VoicePlaybackSource.SYSTEM_TTS
            _ttsAvailabilityNote.value = reason
            _lastVoiceTestResult.value = "Android TTS fallback (${currentMediaVolumePercent()}% media vol): $reason"
            logVoiceDiag("ElevenLabs failed -> Android TTS fallback: $reason")
            if (notifyFallback) onVoiceError(reason)
            speakWithTts(remainingText, language, messageId)
        }

        dynamicTtsJob = ioScope.launch {
            val previousSaved = lastDynamicAudioFile
            for (index in chunks.indices) {
                if (playbackGeneration.get() != gen) return@launch
                val chunkText = chunks[index]
                val chunkLangCode = when (language) {
                    VoiceLanguage.AUTO, VoiceLanguage.ROMAN_URDU -> LanguageDetector.ttsLanguageCode(chunkText, language)
                    else -> language.code
                }
                val result = if (styledProvider != null) {
                    styledProvider(chunkText, chunkLangCode, styleForUtterance.apiValue)
                } else {
                    plainProvider!!(chunkText, chunkLangCode)
                }
                if (playbackGeneration.get() != gen) return@launch

                when (result) {
                    is TtsResult.Success -> {
                        val tempFile = try {
                            val file = File(context.cacheDir, "jarvis_tts_${gen}_${index}.mp3")
                            file.writeBytes(result.audioBytes)
                            file
                        } catch (_: Exception) {
                            null
                        }
                        if (tempFile == null || tempFile.length() == 0L) {
                            tempFile?.delete()
                            val remaining = chunks.drop(index).joinToString(" ")
                            withContext(Dispatchers.Main) {
                                triggerSingleFallback(
                                    remainingText = remaining,
                                    reason = "Could not cache ElevenLabs audio; using Android TTS fallback."
                                )
                            }
                            return@launch
                        }

                        val sourceNote = if (result.voiceSource == "azure-speech") {
                            "Cloud voice served by Azure Speech fallback."
                        } else {
                            null
                        }
                        val isLastChunk = index == chunks.lastIndex
                        withContext(Dispatchers.Main) {
                            if (playbackGeneration.get() != gen) {
                                tempFile.delete()
                                return@withContext
                            }
                            _isSynthesizing.value = false
                            lastPlayedSource = VoicePlaybackSource.ELEVENLABS_TTS
                            val label = if (result.voiceSource == "azure-speech") "Azure Speech fallback" else "ElevenLabs Adam"
                            _lastVoiceTestResult.value = "Playing $label (${result.audioBytes.size} bytes, ${currentMediaVolumePercent()}% media vol)"
                            logVoiceDiag("TTS playback ready: $label (${result.audioBytes.size} bytes)")
                            if (isSingleChunk) {
                                lastDynamicAudioFile = tempFile
                                if (previousSaved != null && previousSaved.absolutePath != tempFile.absolutePath) {
                                    previousSaved.delete()
                                }
                            } else if (index == 0) {
                                lastDynamicAudioFile = null
                                previousSaved?.delete()
                            }
                        }

                        val playedOk = playFileAndAwaitCompletion(
                            file = tempFile,
                            source = VoicePlaybackSource.ELEVENLABS_TTS,
                            messageId = messageId,
                            gen = gen,
                            infoNote = sourceNote,
                            spokenText = chunkText,
                            finishOnComplete = isLastChunk,
                            onPlaybackError = { errorMsg ->
                                if (!isSingleChunk) tempFile.delete()
                                val remaining = chunks.drop(index).joinToString(" ")
                                triggerSingleFallback(remainingText = remaining, reason = errorMsg)
                            }
                        )
                        if (!isSingleChunk) {
                            tempFile.delete()
                        }
                        if (!playedOk || playbackGeneration.get() != gen) {
                            return@launch
                        }
                    }
                    is TtsResult.Error -> {
                        if (result.notConfigured) {
                            dynamicTtsCooldownUntilMs = System.currentTimeMillis() + DYNAMIC_TTS_COOLDOWN_MS
                        }
                        val remaining = chunks.drop(index).joinToString(" ")
                        withContext(Dispatchers.Main) {
                            triggerSingleFallback(remainingText = remaining, reason = result.message)
                        }
                        return@launch
                    }
                }
            }
        }
    }

    private suspend fun playFileAndAwaitCompletion(
        file: File,
        source: VoicePlaybackSource,
        messageId: String?,
        gen: Int,
        infoNote: String?,
        spokenText: String = "",
        finishOnComplete: Boolean,
        onPlaybackError: (String) -> Unit
    ): Boolean = suspendCancellableCoroutine { cont ->
        mainHandler.post {
            if (playbackGeneration.get() != gen || !cont.isActive) {
                if (cont.isActive) cont.resume(false)
                return@post
            }
            stopSpeakingInternal(bumpGeneration = false, cancelDynamicJob = false)
            requestAudioFocus()
            prepareMediaPlayerEnvelope(file = file, rawResId = null, gen = gen)
            try {
                val player = MediaPlayer()
                player.setAudioAttributes(audioAttributes)
                player.setVolume(1.0f, 1.0f)
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener {
                    mainHandler.post {
                        if (playbackGeneration.get() == gen) {
                            if (finishOnComplete) {
                                finishPlayback()
                            } else {
                                stopLipSync()
                                releaseMediaPlayer()
                            }
                        }
                        if (cont.isActive) cont.resume(playbackGeneration.get() == gen)
                    }
                }
                player.setOnErrorListener { _, what, extra ->
                    mainHandler.post {
                        if (playbackGeneration.get() == gen) {
                            stopLipSync()
                            releaseMediaPlayer()
                            if (source == VoicePlaybackSource.ELEVENLABS_TTS) lastDynamicAudioFile = null
                            onPlaybackError("${source.label} playback error ($what/$extra); using Android TTS fallback.")
                        }
                        if (cont.isActive) cont.resume(false)
                    }
                    true
                }
                player.setOnPreparedListener { mp ->
                    mainHandler.post {
                        if (playbackGeneration.get() != gen || !cont.isActive) {
                            try {
                                mp.release()
                            } catch (_: Exception) {
                            }
                            if (cont.isActive) cont.resume(false)
                            return@post
                        }
                        _activeMessageId.value = messageId
                        _activeSource.value = source
                        _isSpeaking.value = true
                        _ttsAvailabilityNote.value = infoNote
                        mp.setVolume(1.0f, 1.0f)
                        attachLoudnessBoost(mp)
                        mp.start()
                        applyPlaybackParamsIfSupported(isNaturalCloudVoice = true)
                        startMediaPlayerLipSync(mp, spokenText, gen)
                        logVoiceDiag("MediaPlayer started (${source.label}, dur=${mp.duration}ms, gain=+${TARGET_LOUDNESS_GAIN_MB}mB)")
                    }
                }
                mediaPlayer = player
                _activeMessageId.value = messageId
                _activeSource.value = source
                player.prepareAsync()
            } catch (e: Exception) {
                stopLipSync()
                releaseMediaPlayer()
                if (source == VoicePlaybackSource.ELEVENLABS_TTS) lastDynamicAudioFile = null
                onPlaybackError("${source.label} playback failed (${e.localizedMessage ?: "decoder error"}); using Android TTS fallback.")
                if (cont.isActive) cont.resume(false)
            }
        }
        cont.invokeOnCancellation {
            mainHandler.post {
                if (playbackGeneration.get() == gen) {
                    stopLipSync()
                    releaseMediaPlayer()
                }
            }
        }
    }

    private fun playRawClipInternal(
        @RawRes rawResId: Int,
        messageId: String?,
        fallbackText: String,
        language: VoiceLanguage,
        notifyFallback: Boolean
    ) {
        val gen = playbackGeneration.incrementAndGet()
        mainHandler.post {
            if (playbackGeneration.get() != gen) return@post
            stopSpeakingInternal(bumpGeneration = false)
            requestAudioFocus()

            try {
                val afd = try {
                    context.resources.openRawResourceFd(rawResId)
                } catch (_: Exception) {
                    null
                }

                if (afd != null) {
                    prepareMediaPlayerEnvelope(file = null, rawResId = rawResId, gen = gen)
                    val player = MediaPlayer()
                    player.setAudioAttributes(audioAttributes)
                    player.setVolume(1.0f, 1.0f)
                    afd.use { descriptor ->
                        player.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
                    }
                    startMediaPlayer(
                        player = player,
                        source = VoicePlaybackSource.CUSTOM_MP3,
                        messageId = messageId,
                        fallbackText = fallbackText,
                        language = language,
                        gen = gen,
                        notifyFallback = notifyFallback
                    )
                } else {
                    val cacheCopy = copyRawResourceToCache(rawResId)
                    if (cacheCopy != null) {
                        playFileInternal(
                            file = cacheCopy,
                            source = VoicePlaybackSource.CUSTOM_MP3,
                            messageId = messageId,
                            fallbackText = fallbackText,
                            language = language,
                            gen = gen,
                            notifyFallback = notifyFallback
                        )
                    } else {
                        val note = "Custom MP3 resource could not be opened; using Android TTS fallback."
                        _ttsAvailabilityNote.value = note
                        if (notifyFallback) onVoiceError(note)
                        speakWithTts(fallbackText, language, messageId)
                    }
                }
            } catch (e: Exception) {
                releaseMediaPlayer()
                val note = "Custom MP3 playback failed (${e.localizedMessage ?: "MediaPlayer error"}); using Android TTS fallback."
                _ttsAvailabilityNote.value = note
                if (notifyFallback) onVoiceError(note)
                speakWithTts(fallbackText, language, messageId)
            }
        }
    }

    private fun copyRawResourceToCache(@RawRes rawResId: Int): File? {
        return try {
            val outFile = File(context.cacheDir, "jarvis_raw_${rawResId}.mp3")
            if (!outFile.exists() || outFile.length() == 0L) {
                context.resources.openRawResource(rawResId).use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
            outFile.takeIf { it.exists() && it.length() > 0L }
        } catch (_: Exception) {
            null
        }
    }

    private fun playFileInternal(
        file: File,
        source: VoicePlaybackSource,
        messageId: String?,
        fallbackText: String,
        language: VoiceLanguage,
        gen: Int,
        notifyFallback: Boolean,
        infoNote: String? = null
    ) {
        mainHandler.post {
            if (playbackGeneration.get() != gen) return@post
            stopSpeakingInternal(
                bumpGeneration = false,
                cancelDynamicJob = (source != VoicePlaybackSource.ELEVENLABS_TTS)
            )
            requestAudioFocus()
            prepareMediaPlayerEnvelope(file = file, rawResId = null, gen = gen)
            try {
                val player = MediaPlayer()
                player.setAudioAttributes(audioAttributes)
                player.setVolume(1.0f, 1.0f)
                player.setDataSource(file.absolutePath)
                startMediaPlayer(
                    player = player,
                    source = source,
                    messageId = messageId,
                    fallbackText = fallbackText,
                    language = language,
                    gen = gen,
                    notifyFallback = notifyFallback,
                    infoNote = infoNote
                )
            } catch (e: Exception) {
                releaseMediaPlayer()
                if (source == VoicePlaybackSource.ELEVENLABS_TTS) lastDynamicAudioFile = null
                val note = "${source.label} playback failed (${e.localizedMessage ?: "decoder error"}); using Android TTS fallback."
                _ttsAvailabilityNote.value = note
                if (notifyFallback) onVoiceError(note)
                speakWithTts(fallbackText, language, messageId)
            }
        }
    }

    private fun startMediaPlayer(
        player: MediaPlayer,
        source: VoicePlaybackSource,
        messageId: String?,
        fallbackText: String,
        language: VoiceLanguage,
        gen: Int,
        notifyFallback: Boolean,
        infoNote: String? = null
    ) {
        player.setOnCompletionListener {
            mainHandler.post {
                if (playbackGeneration.get() == gen) finishPlayback()
            }
        }
        player.setOnErrorListener { _, what, extra ->
            mainHandler.post {
                if (playbackGeneration.get() != gen) return@post
                releaseMediaPlayer()
                if (source == VoicePlaybackSource.ELEVENLABS_TTS) lastDynamicAudioFile = null
                val note = "${source.label} playback error ($what/$extra); using Android TTS fallback."
                _ttsAvailabilityNote.value = note
                if (notifyFallback) onVoiceError(note)
                speakWithTts(fallbackText, language, messageId)
            }
            true
        }
        player.setOnPreparedListener { mp ->
            mainHandler.post {
                if (playbackGeneration.get() != gen) {
                    try {
                        mp.release()
                    } catch (_: Exception) {
                    }
                    return@post
                }
                _activeMessageId.value = messageId
                _activeSource.value = source
                _isSpeaking.value = true
                _ttsAvailabilityNote.value = infoNote
                if (source == VoicePlaybackSource.CUSTOM_MP3) {
                    _lastVoiceTestResult.value = "Playing local greeting MP3 (jarvis_voice.mp3, ${currentMediaVolumePercent()}% media vol)"
                }
                mp.setVolume(1.0f, 1.0f)
                attachLoudnessBoost(mp)
                mp.start()
                applyPlaybackParamsIfSupported(isNaturalCloudVoice = true)
                startMediaPlayerLipSync(mp, fallbackText, gen)
                logVoiceDiag("MediaPlayer started (${source.label}, dur=${mp.duration}ms, gain=+${TARGET_LOUDNESS_GAIN_MB}mB)")
            }
        }
        mediaPlayer = player
        _activeMessageId.value = messageId
        _activeSource.value = source
        player.prepareAsync()
    }

    private fun speakWithTts(text: String, language: VoiceLanguage, messageId: String?) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            finishPlayback()
            return
        }
        if (!ttsReady) {
            _ttsAvailabilityNote.value = "Android TTS engine is not ready yet. Please try again in a moment."
            finishPlayback()
            return
        }

        val gen = playbackGeneration.incrementAndGet()
        mainHandler.post {
            if (playbackGeneration.get() != gen) return@post
            stopSpeakingInternal(bumpGeneration = false)
            requestAudioFocus()
            try {
                applyLanguageToTts(language, cleanText)
                val ttsRate = if (abs(speechRate - 1.0f) <= 0.05f) 1.0f else speechRate
                tts?.setSpeechRate(ttsRate)
                tts?.setPitch(speechPitch)
                _activeMessageId.value = messageId
                _activeSource.value = VoicePlaybackSource.SYSTEM_TTS
                val maxLen = TextToSpeech.getMaxSpeechInputLength().coerceIn(500, 3500)
                val chunks = chunkTextForTts(cleanText, maxLen)
                val params = buildTtsAudioParams()
                activeTtsUtteranceIds.clear()
                ttsUtteranceTexts.clear()
                logVoiceDiag("Android TTS speak (rate=${ttsRate}, chunks=${chunks.size})")
                chunks.forEachIndexed { index, chunk ->
                    val utteranceId = UUID.randomUUID().toString()
                    activeTtsUtteranceIds.add(utteranceId)
                    ttsUtteranceTexts[utteranceId] = chunk
                    activeTtsUtteranceId = utteranceId
                    if (index == chunks.lastIndex) {
                        lastTtsUtteranceId = utteranceId
                    }
                    val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    tts?.speak(chunk, queueMode, params, utteranceId)
                }
            } catch (_: Exception) {
                finishPlayback()
            }
        }
    }

    private fun chunkTextForTts(text: String, maxChunkLen: Int): List<String> {
        if (text.length <= maxChunkLen) return listOf(text)
        val result = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = (start + maxChunkLen).coerceAtMost(text.length)
            if (end < text.length) {
                val boundary = text.lastIndexOfAny(charArrayOf('.', '?', '!', '।', '۔', ' '), startIndex = end)
                if (boundary > start + maxChunkLen / 2) {
                    end = boundary + 1
                }
            }
            val slice = text.substring(start, end).trim()
            if (slice.isNotEmpty()) result.add(slice)
            start = end
        }
        return result.ifEmpty { listOf(text.take(maxChunkLen)) }
    }

    fun stopSpeaking() {
        playbackGeneration.incrementAndGet()
        mainHandler.post {
            stopSpeakingInternal(bumpGeneration = false)
        }
    }

    private fun stopSpeakingInternal(bumpGeneration: Boolean = true, cancelDynamicJob: Boolean = true) {
        if (bumpGeneration) playbackGeneration.incrementAndGet()
        if (cancelDynamicJob) {
            streamPlaybackGeneration = -1
            streamUtteranceStarted = false
            dynamicTtsJob?.cancel()
            dynamicTtsJob = null
        }
        _isSynthesizing.value = false
        stopLipSync()
        releaseMediaPlayer()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        finishPlayback()
    }

    private fun finishPlayback() {
        stopLipSync()
        activeTtsUtteranceId = null
        activeTtsUtteranceIds.clear()
        ttsUtteranceTexts.clear()
        lastTtsUtteranceId = null
        releaseMediaPlayer()
        abandonAudioFocus()
        _isSynthesizing.value = false
        _isSpeaking.value = false
        _activeSource.value = VoicePlaybackSource.NONE
        _activeMessageId.value = null
    }

    // ---- Real-time audio & viseme lip-sync helpers (non-invasive telemetry) ----

    private fun prepareMediaPlayerEnvelope(file: File?, @RawRes rawResId: Int?, gen: Int) {
        lipSyncDecodeJob?.cancel()
        activeAudioTrack = null
        lipSyncDecodeJob = ioScope.launch(Dispatchers.Default) {
            val decoded = when {
                file != null -> AudioEnvelopeAnalyzer.analyzeFile(file)
                rawResId != null -> AudioEnvelopeAnalyzer.analyzeRawResource(context, rawResId)
                else -> null
            }
            if (playbackGeneration.get() == gen && decoded != null) {
                activeAudioTrack = decoded
            }
        }
    }

    private fun startMediaPlayerLipSync(player: MediaPlayer, spokenText: String, gen: Int) {
        lipSyncJob?.cancel()
        lipSyncGen = gen
        activeLipSyncText = spokenText
        val durationMs = runCatching { player.duration.toLong() }.getOrDefault(0L).coerceAtLeast(500L)
        activeVisemeTimeline = if (spokenText.isNotBlank()) {
            SpeechVisemeEngine.textToVisemeTimeline(spokenText, durationMs)
        } else {
            emptyList()
        }
        lipSyncLastTickNanos = System.nanoTime()

        lipSyncJob = ioScope.launch(Dispatchers.Main.immediate) {
            var prev = SpeechLipFrame.SILENT
            while (isActive && playbackGeneration.get() == gen) {
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (!playing) {
                    delay(16L)
                    continue
                }
                val nowNanos = System.nanoTime()
                val dtSec = ((nowNanos - lipSyncLastTickNanos) / 1_000_000_000f).coerceIn(0.008f, 0.06f)
                lipSyncLastTickNanos = nowNanos

                val posMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                val track = activeAudioTrack
                val audioSample = track?.sampleAt(posMs)
                val visemeHint = if (activeVisemeTimeline.isNotEmpty()) {
                    SpeechVisemeEngine.sampleVisemeAt(activeVisemeTimeline, posMs)
                } else null
                val source = if (audioSample != null) LipSyncSource.AUDIO_ENVELOPE else LipSyncSource.PLAYBACK_TIMELINE
                val next = SpeechVisemeEngine.blendFrame(
                    active = true,
                    audioSample = audioSample,
                    visemeHint = visemeHint,
                    prev = prev,
                    dtSec = dtSec,
                    source = source
                )
                prev = next
                _speechLipFrame.value = next
                delay(16L)
            }
            if (lipSyncGen == gen) {
                _speechLipFrame.value = SpeechLipFrame.SILENT
            }
        }
    }

    private fun startTtsLipSync(spokenText: String, gen: Int) {
        lipSyncJob?.cancel()
        lipSyncDecodeJob?.cancel()
        activeAudioTrack = null
        lipSyncGen = gen
        activeLipSyncText = spokenText
        ttsWordRangeActive = false
        ttsRangeVisemes = emptyList()
        // Estimate fallback duration strictly bounded to onStart..onDone lifecycle (~145ms per word adjusted by rate).
        val wordCount = spokenText.trim().split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
        val estimatedMs = ((wordCount * 360L) / speechRate.coerceIn(0.6f, 1.6f)).toLong().coerceAtLeast(450L)
        activeVisemeTimeline = SpeechVisemeEngine.textToVisemeTimeline(spokenText, estimatedMs)
        val chunkStartMs = android.os.SystemClock.elapsedRealtime()
        lipSyncLastTickNanos = System.nanoTime()

        lipSyncJob = ioScope.launch(Dispatchers.Main.immediate) {
            var prev = SpeechLipFrame.SILENT
            while (isActive && playbackGeneration.get() == gen && _isSpeaking.value) {
                val nowNanos = System.nanoTime()
                val dtSec = ((nowNanos - lipSyncLastTickNanos) / 1_000_000_000f).coerceIn(0.008f, 0.06f)
                lipSyncLastTickNanos = nowNanos
                val nowMs = android.os.SystemClock.elapsedRealtime()

                val visemeHint: Viseme
                val source: LipSyncSource
                if (ttsWordRangeActive && ttsRangeVisemes.isNotEmpty()) {
                    val wordElapsed = (nowMs - ttsRangeStartMs).coerceAtLeast(0L)
                    visemeHint = SpeechVisemeEngine.sampleVisemeAt(ttsRangeVisemes, wordElapsed)
                    source = LipSyncSource.TTS_RANGE
                } else {
                    val elapsed = (nowMs - chunkStartMs).coerceAtLeast(0L)
                    visemeHint = SpeechVisemeEngine.sampleVisemeAt(activeVisemeTimeline, elapsed)
                    source = LipSyncSource.PLAYBACK_TIMELINE
                }
                val next = SpeechVisemeEngine.blendFrame(
                    active = true,
                    audioSample = null,
                    visemeHint = visemeHint,
                    prev = prev,
                    dtSec = dtSec,
                    source = source
                )
                prev = next
                _speechLipFrame.value = next
                delay(16L)
            }
            if (lipSyncGen == gen) {
                _speechLipFrame.value = SpeechLipFrame.SILENT
            }
        }
    }

    private fun onTtsWordRange(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        ttsWordRangeActive = true
        ttsRangeStartMs = android.os.SystemClock.elapsedRealtime()
        val estWordMs = ((clean.length * 68L).coerceIn(130L, 620L) / speechRate.coerceIn(0.6f, 1.6f)).toLong().coerceAtLeast(110L)
        ttsRangeVisemes = SpeechVisemeEngine.textToVisemeTimeline(clean, estWordMs)
    }

    private fun stopLipSync() {
        lipSyncJob?.cancel()
        lipSyncJob = null
        lipSyncDecodeJob?.cancel()
        lipSyncDecodeJob = null
        activeAudioTrack = null
        activeVisemeTimeline = emptyList()
        ttsRangeVisemes = emptyList()
        ttsWordRangeActive = false
        lipSyncGen = -1
        _speechLipFrame.value = SpeechLipFrame.SILENT
    }

    private fun releaseMediaPlayer() {
        releaseLoudnessEnhancer()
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
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(audioAttributes)
                    .setWillPauseWhenDucked(false)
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
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                logVoiceDiag("AudioFocus not granted (code=$result)")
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
        playbackGeneration.incrementAndGet()
        ioScope.cancel()
        mainHandler.post {
            stopSpeakingInternal(bumpGeneration = false)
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
            runCatching {
                context.cacheDir.listFiles { f -> f.name.startsWith("jarvis_tts_") && f.name.endsWith(".mp3") }
                    ?.forEach { it.delete() }
            }
            lastDynamicAudioFile = null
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
            // If Android ASR doesn't support/have data for ur-PK or hi-IN (codes 12 / 13), retry
            // automatically with fallback tag instead of crashing or showing "Voice input error (code 12)."
            if ((error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE) &&
                pendingRecognitionFallbacks.isNotEmpty()
            ) {
                val nextTag = pendingRecognitionFallbacks.removeFirst()
                mainHandler.post {
                    try {
                        speechRecognizer?.cancel()
                        speechRecognizer?.destroy()
                    } catch (_: Exception) {
                    } finally {
                        speechRecognizer = null
                    }
                    startRecognizerWithTag(nextTag)
                }
                return
            }

            _isListening.value = false
            _audioLevel.value = 0f
            abandonAudioFocus()
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
                try {
                    speechRecognizer?.cancel()
                    speechRecognizer?.destroy()
                } catch (_: Exception) {
                } finally {
                    speechRecognizer = null
                }
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    speechRecognizer?.destroy()
                } catch (_: Exception) {
                } finally {
                    speechRecognizer = null
                }
                onVoiceError(
                    if (SpeechEngines.switchToNext(context.applicationContext)) {
                        "That speech service refused. Switched to another one, tap the mic again."
                    } else {
                        "No speech service could use the microphone. Installed: " +
                            SpeechEngines.installedNames(context.applicationContext)
                    }
                )
                return
            }
            // Every language tag failed in this speech service: try the next service.
            if ((error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE) &&
                SpeechEngines.switchToNext(context.applicationContext)
            ) {
                try {
                    speechRecognizer?.destroy()
                } catch (_: Exception) {
                } finally {
                    speechRecognizer = null
                }
                mainHandler.post { startListening(activeLanguage) }
                return
            }
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Please try speaking again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice engine was busy. Tap the mic to try again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic and speak clearly."
                ERROR_LANGUAGE_NOT_SUPPORTED -> "${activeLanguage.label} speech recognition isn't supported on this device."
                ERROR_LANGUAGE_UNAVAILABLE -> "${activeLanguage.label} voice pack isn't downloaded on this device. Install it in Google Speech Services or switch to Auto."
                SpeechRecognizer.ERROR_CLIENT -> return
                else -> "Voice input error (code $error)."
            }
            onVoiceError(message)
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _audioLevel.value = 0f
            abandonAudioFocus()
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

    companion object {
        private const val LOG_TAG = "JarvisVoice"
        // Clean +6 dB loudness boost via Android LoudnessEnhancer so speech stays loud and crisp.
        private const val TARGET_LOUDNESS_GAIN_MB = 600
        private const val DYNAMIC_TTS_COOLDOWN_MS: Long = 60_000L
        // SpeechRecognizer constants added in API 31 (use literals to stay clean on minSdk 23).
        private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        private const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
