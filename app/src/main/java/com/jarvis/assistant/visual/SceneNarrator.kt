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
 * Plays scene narration that was synthesized by the existing ElevenLabs /tts route.
 * One clip plays at a time, audio focus is requested before playback, and focus loss pauses playback.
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

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            // Focus returning does not auto-resume: the user resumes narration explicitly.
        }
    }

    /** Saves the clip for [key] and starts it. Returns false when audio focus or the file could not be used. */
    fun playClip(key: String, mp3: ByteArray, onFinished: () -> Unit): Boolean {
        val file = File(appContext.cacheDir, "scene_narration_${key.filter { it.isLetterOrDigit() || it == '-' }}.mp3")
        return try {
            file.writeBytes(mp3)
            startFile(file, onFinished)
        } catch (e: IOException) {
            fail()
            false
        }
    }

    /** Replays a clip saved earlier by [playClip]. Returns false if it is no longer on disk. */
    fun replayClip(key: String, onFinished: () -> Unit): Boolean {
        val file = File(appContext.cacheDir, "scene_narration_${key.filter { it.isLetterOrDigit() || it == '-' }}.mp3")
        if (!file.exists()) return false
        return startFile(file, onFinished)
    }

    fun hasClip(key: String): Boolean =
        File(appContext.cacheDir, "scene_narration_${key.filter { it.isLetterOrDigit() || it == '-' }}.mp3").exists()

    fun pause() {
        val p = player ?: return
        if (_state.value != NarrationState.PLAYING) return
        runCatching { p.pause() }
        _state.value = NarrationState.PAUSED
    }

    fun resume(): Boolean {
        val p = player ?: return false
        if (_state.value != NarrationState.PAUSED) return false
        if (!requestFocus()) return false
        runCatching { p.start() }.onFailure { fail(); return false }
        _state.value = NarrationState.PLAYING
        return true
    }

    fun stop() {
        releasePlayer()
        abandonFocus()
        onClipFinished = null
        _state.value = NarrationState.IDLE
    }

    /** Frees the player and focus. Call when the owning ViewModel is cleared. */
    fun close() = stop()

    private fun startFile(file: File, onFinished: () -> Unit): Boolean {
        releasePlayer()
        if (!requestFocus()) {
            _state.value = NarrationState.FAILED
            return false
        }
        currentFile = file
        onClipFinished = onFinished
        return try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnPreparedListener { prepared ->
                prepared.start()
                _state.value = NarrationState.PLAYING
            }
            mp.setOnCompletionListener {
                val done = onClipFinished
                releasePlayer()
                abandonFocus()
                _state.value = NarrationState.IDLE
                done?.invoke()
            }
            mp.setOnErrorListener { _, _, _ ->
                fail()
                true
            }
            player = mp
            _state.value = NarrationState.LOADING
            mp.prepareAsync()
            true
        } catch (e: IOException) {
            fail()
            false
        } catch (e: IllegalStateException) {
            fail()
            false
        }
    }

    private fun fail() {
        releasePlayer()
        abandonFocus()
        _state.value = NarrationState.FAILED
    }

    private fun releasePlayer() {
        player?.let { p ->
            runCatching { p.setOnCompletionListener(null) }
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        player = null
    }

    private fun requestFocus(): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
        return granted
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
