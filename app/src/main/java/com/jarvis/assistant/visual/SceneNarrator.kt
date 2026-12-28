package com.jarvis.assistant.visual

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Plays scene narration synthesized by the Worker's ElevenLabs /tts route.
 * One clip plays at a time. Audio focus is requested first, and focus loss pauses playback.
 * Every failure sets [lastError] with a readable reason, and a clip that cannot be played is deleted from the cache.
 */
class SceneNarrator(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var currentFile: File? = null
    private var onClipFinished: (() -> Unit)? = null

    private val _state = MutableStateFlow(NarrationState.IDLE)
    val state: StateFlow<NarrationState> = _state.asStateFlow()

    /** Readable reason for the last failure, or null when there is none. */
    var lastError: String? = null
        private set

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            // Focus returning does not auto-resume: the user resumes narration explicitly.
        }
    }

    /**
     * Saves the clip under [key] and starts it.
     * Returns true only when the clip is prepared and playing. Otherwise [lastError] says why.
     */
    fun playClip(key: String, mp3: ByteArray, onFinished: () -> Unit): Boolean {
        val file = fileFor(key)
        return try {
            file.writeBytes(mp3)
            startFile(file, onFinished)
        } catch (e: IOException) {
            fail("Narration audio could not be saved to the phone cache (${e.message ?: "I/O error"}).")
            false
        }
    }

    /** Replays a clip saved earlier. Returns false when it is missing or cannot be played. */
    fun replayClip(key: String, onFinished: () -> Unit): Boolean {
        val file = fileFor(key)
        if (!file.exists()) return false
        return startFile(file, onFinished)
    }

    fun hasClip(key: String): Boolean = fileFor(key).exists()

    fun pause() {
        val p = player ?: return
        if (_state.value != NarrationState.PLAYING) return
        runCatching { p.pause() }
        _state.value = NarrationState.PAUSED
    }

    fun resume(): Boolean {
        val p = player ?: return false
        if (_state.value != NarrationState.PAUSED) return false
        if (!requestFocus()) {
            fail("Audio focus is held by another app, so narration cannot resume. Press Resume again when the other audio stops.")
            return false
        }
        return try {
            p.start()
            _state.value = NarrationState.PLAYING
            true
        } catch (e: IllegalStateException) {
            fail("Narration could not resume on this phone.")
            false
        }
    }

    fun stop() {
        releasePlayer()
        abandonFocus()
        onClipFinished = null
        lastError = null
        _state.value = NarrationState.IDLE
    }

    /** Frees the player and focus. Call when the owning ViewModel is cleared. */
    fun close() = stop()

    private fun fileFor(key: String): File =
        File(appContext.cacheDir, "scene_narration_${key.filter { it.isLetterOrDigit() || it == '-' }}.mp3")

    /** Prepares the local file synchronously (it is a small cached clip), then starts it. */
    private fun startFile(file: File, onFinished: () -> Unit): Boolean {
        releasePlayer()
        lastError = null
        if (!requestFocus()) {
            fail("Audio focus is held by another app, so narration cannot start. Stop the other audio and press Play scene again.")
            return false
        }
        currentFile = file
        onClipFinished = onFinished
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener {
                val done = onClipFinished
                releasePlayer()
                abandonFocus()
                onClipFinished = null
                _state.value = NarrationState.IDLE
                done?.invoke()
            }
            mp.setOnErrorListener { _, what, extra ->
                fail(
                    "Android could not play the narration (error $what/$extra). " +
                        "The saved clip was removed, so press Play scene again to fetch it.",
                    badFile = file
                )
                true
            }
            _state.value = NarrationState.LOADING
            mp.prepare()
            player = mp
            mp.start()
            _state.value = NarrationState.PLAYING
            true
        } catch (e: IOException) {
            runCatching { mp.release() }
            fail("The saved narration file is unreadable. It was removed, so press Play scene again to fetch it.", badFile = file)
            false
        } catch (e: IllegalStateException) {
            runCatching { mp.release() }
            fail("The saved narration file could not be played. It was removed, so press Play scene again to fetch it.", badFile = file)
            false
        }
    }

    private fun fail(reason: String, badFile: File? = null) {
        releasePlayer()
        abandonFocus()
        onClipFinished = null
        badFile?.let { runCatching { it.delete() } }
        lastError = reason
        _state.value = NarrationState.FAILED
    }

    private fun releasePlayer() {
        player?.let { p ->
            runCatching { p.setOnCompletionListener(null) }
            runCatching { p.setOnErrorListener(null) }
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        player = null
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
}
