package com.jarvis.assistant.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.jarvis.assistant.network.BrainClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.sqrt

sealed class WhisperResult {
    data class Text(val text: String) : WhisperResult()
    data object NoSpeech : WhisperResult()
    data class Unavailable(val reason: String) : WhisperResult()
}

/**
 * Records one spoken command with AudioRecord (16 kHz, mono, 16-bit), stops after a pause,
 * and sends the clip to Groq Whisper through the Worker. Whisper handles Urdu script,
 * Roman Urdu, Hindi and English mixed speech. Any failure returns [WhisperResult.Unavailable],
 * so the caller can fall back to Android speech recognition.
 *
 * Silence detection is a simple energy threshold: the first 0.5 s sets the noise floor.
 */
class WhisperCapture(private val context: Context, private val workerBaseUrl: String) {

    suspend fun capture(onLevel: (Float) -> Unit = {}): WhisperResult = withContext(Dispatchers.IO) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return@withContext WhisperResult.Unavailable("microphone permission missing")
        if (!BrainClient.sttDeployed(workerBaseUrl)) return@withContext WhisperResult.Unavailable("speech service not deployed")

        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) return@withContext WhisperResult.Unavailable("audio format unsupported")
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minBuffer, 8_192)
            )
        } catch (t: Throwable) {
            return@withContext WhisperResult.Unavailable("microphone busy")
        }
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                return@withContext WhisperResult.Unavailable("microphone busy")
            }
            recorder.startRecording()
            val pcm = readUntilPauseOrTimeout(recorder, onLevel) ?: return@withContext WhisperResult.NoSpeech
            val wav = wrapWav(pcm)
            val text = BrainClient.transcribe(workerBaseUrl, wav)
                ?: return@withContext WhisperResult.Unavailable("speech service unreachable")
            if (text.isBlank()) WhisperResult.NoSpeech else WhisperResult.Text(text)
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    /** Returns the recorded PCM, or null when no real speech was heard. */
    private suspend fun readUntilPauseOrTimeout(
        recorder: AudioRecord,
        onLevel: (Float) -> Unit
    ): ByteArray? {
        val chunk = ByteArray(CHUNK_BYTES)
        val out = ByteArrayOutputStream()
        var elapsedMs = 0
        var speechMs = 0
        var silenceMs = 0
        var started = false
        var noiseSum = 0.0
        var noiseCount = 0
        val coroutine = currentCoroutineContext()
        while (coroutine.isActive) {
            val read = recorder.read(chunk, 0, chunk.size)
            if (read <= 0) break
            out.write(chunk, 0, read)
            val energy = rms(chunk, read)
            elapsedMs += CHUNK_MS
            if (elapsedMs <= NOISE_WINDOW_MS) {
                noiseSum += energy
                noiseCount++
            }
            val noiseFloor = if (noiseCount > 0) noiseSum / noiseCount else 0.0
            val threshold = max(MIN_THRESHOLD, noiseFloor * 3.0)
            onLevel((energy / (threshold * 2.0)).coerceIn(0.05, 1.0).toFloat())
            if (energy > threshold) {
                started = true
                speechMs += CHUNK_MS
                silenceMs = 0
            } else if (started) {
                silenceMs += CHUNK_MS
            }
            if (started && silenceMs >= END_SILENCE_MS) break
            if (!started && elapsedMs >= NO_SPEECH_TIMEOUT_MS) break
            if (elapsedMs >= MAX_RECORD_MS) break
        }
        return if (speechMs < MIN_SPEECH_MS) null else out.toByteArray()
    }

    private fun rms(buffer: ByteArray, length: Int): Double {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xff)).toShort().toInt()
            sum += sample.toDouble() * sample
            count++
            i += 2
        }
        return if (count == 0) 0.0 else sqrt(sum / count)
    }

    private fun wrapWav(pcm: ByteArray): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // mono
        header.putInt(SAMPLE_RATE)
        header.putInt(SAMPLE_RATE * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray())
        header.putInt(pcm.size)
        val out = ByteArrayOutputStream(44 + pcm.size)
        out.write(header.array())
        out.write(pcm)
        return out.toByteArray()
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_MS = 100
        private const val CHUNK_BYTES = SAMPLE_RATE / 1000 * CHUNK_MS * 2
        private const val NOISE_WINDOW_MS = 500
        private const val MIN_THRESHOLD = 450.0
        private const val END_SILENCE_MS = 900
        private const val NO_SPEECH_TIMEOUT_MS = 6_000
        private const val MAX_RECORD_MS = 8_000
        private const val MIN_SPEECH_MS = 300
    }
}
