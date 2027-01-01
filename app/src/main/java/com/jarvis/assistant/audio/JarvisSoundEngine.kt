package com.jarvis.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Procedural cinematic sci-fi UI sound synthesizer.
 * Zero copyrighted movie audio; generates crisp low-latency PCM tones via AudioTrack.
 * Never interrupts active ElevenLabs or Android TTS speech.
 */
object JarvisSoundEngine {
    private const val SAMPLE_RATE = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile var enabled: Boolean = true
    @Volatile var volume: Float = 0.65f
    @Volatile var isSpeechActive: Boolean = false
    private val isStartupPlaying = AtomicBoolean(false)

    fun configure(enabled: Boolean, volume: Float) {
        this.enabled = enabled
        this.volume = volume.coerceIn(0f, 1f)
    }

    fun playStartup() {
        if (!canPlay(allowDuringSpeech = false)) return
        if (!isStartupPlaying.compareAndSet(false, true)) return
        scope.launch {
            try {
                // Ascending harmonic power-up sweep + crisp reactor lock chord
                val durationMs = 1100
                val samples = synthesizeSweep(
                    durationMs = durationMs,
                    fStart = 110.0,
                    fEnd = 520.0,
                    secondaryMult = 1.5,
                    fadeInMs = 120,
                    fadeOutMs = 280,
                    gain = volume * 0.28f
                )
                playPcm(samples)

                val lockChord = synthesizeChord(
                    durationMs = 420,
                    freqs = doubleArrayOf(523.25, 783.99, 1046.5),
                    fadeInMs = 18,
                    fadeOutMs = 340,
                    gain = volume * 0.20f
                )
                playPcm(lockChord)
            } finally {
                isStartupPlaying.set(false)
            }
        }
    }

    fun playShutdown() {
        if (!canPlay(allowDuringSpeech = false)) return
        scope.launch {
            val samples = synthesizeSweep(
                durationMs = 620,
                fStart = 440.0,
                fEnd = 90.0,
                secondaryMult = 0.5,
                fadeInMs = 20,
                fadeOutMs = 300,
                gain = volume * 0.24f
            )
            playPcm(samples)
        }
    }

    fun playTap() {
        if (!canPlay(allowDuringSpeech = false)) return
        scope.launch {
            val samples = synthesizeTone(
                durationMs = 48,
                freqHz = 1180.0,
                fadeInMs = 4,
                fadeOutMs = 38,
                gain = volume * 0.12f
            )
            playPcm(samples)
        }
    }

    fun playActivate() {
        if (!canPlay(allowDuringSpeech = false)) return
        scope.launch {
            val samples = synthesizeSweep(
                durationMs = 160,
                fStart = 420.0,
                fEnd = 960.0,
                secondaryMult = 2.0,
                fadeInMs = 12,
                fadeOutMs = 95,
                gain = volume * 0.16f
            )
            playPcm(samples)
        }
    }

    fun playScan() {
        if (!canPlay(allowDuringSpeech = false)) return
        scope.launch {
            val samples = synthesizeSweep(
                durationMs = 260,
                fStart = 680.0,
                fEnd = 1480.0,
                secondaryMult = 1.25,
                fadeInMs = 14,
                fadeOutMs = 140,
                gain = volume * 0.16f
            )
            playPcm(samples)
        }
    }

    fun playNotification() {
        if (!canPlay(allowDuringSpeech = false)) return
        scope.launch {
            val p1 = synthesizeTone(95, 740.0, 8, 70, volume * 0.16f)
            val p2 = synthesizeTone(140, 1108.73, 8, 115, volume * 0.16f)
            playPcm(p1)
            playPcm(p2)
        }
    }

    private fun canPlay(allowDuringSpeech: Boolean): Boolean {
        if (!enabled || volume <= 0.01f) return false
        if (!allowDuringSpeech && isSpeechActive) return false
        return true
    }

    internal fun synthesizeTone(
        durationMs: Int,
        freqHz: Double,
        fadeInMs: Int,
        fadeOutMs: Int,
        gain: Float
    ): ShortArray {
        val totalSamples = (SAMPLE_RATE * durationMs) / 1000
        val fadeInSamples = ((SAMPLE_RATE * fadeInMs) / 1000).coerceAtLeast(1)
        val fadeOutSamples = ((SAMPLE_RATE * fadeOutMs) / 1000).coerceAtLeast(1)
        val out = ShortArray(totalSamples)
        val g = gain.coerceIn(0f, 0.8f)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = envelope(i, totalSamples, fadeInSamples, fadeOutSamples)
            val v = sin(2.0 * PI * freqHz * t) * env * g
            out[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    internal fun synthesizeSweep(
        durationMs: Int,
        fStart: Double,
        fEnd: Double,
        secondaryMult: Double,
        fadeInMs: Int,
        fadeOutMs: Int,
        gain: Float
    ): ShortArray {
        val totalSamples = (SAMPLE_RATE * durationMs) / 1000
        val fadeInSamples = ((SAMPLE_RATE * fadeInMs) / 1000).coerceAtLeast(1)
        val fadeOutSamples = ((SAMPLE_RATE * fadeOutMs) / 1000).coerceAtLeast(1)
        val out = ShortArray(totalSamples)
        val g = gain.coerceIn(0f, 0.8f)
        var phase1 = 0.0
        var phase2 = 0.0

        for (i in 0 until totalSamples) {
            val p = i.toDouble() / totalSamples.coerceAtLeast(1)
            val freq = fStart + (fEnd - fStart) * (p * p * 0.65 + p * 0.35)
            phase1 += 2.0 * PI * freq / SAMPLE_RATE
            phase2 += 2.0 * PI * (freq * secondaryMult) / SAMPLE_RATE
            val env = envelope(i, totalSamples, fadeInSamples, fadeOutSamples)
            val v = (sin(phase1) * 0.72 + sin(phase2) * 0.28) * env * g
            out[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    internal fun synthesizeChord(
        durationMs: Int,
        freqs: DoubleArray,
        fadeInMs: Int,
        fadeOutMs: Int,
        gain: Float
    ): ShortArray {
        val totalSamples = (SAMPLE_RATE * durationMs) / 1000
        val fadeInSamples = ((SAMPLE_RATE * fadeInMs) / 1000).coerceAtLeast(1)
        val fadeOutSamples = ((SAMPLE_RATE * fadeOutMs) / 1000).coerceAtLeast(1)
        val out = ShortArray(totalSamples)
        val g = gain.coerceIn(0f, 0.8f)
        val inv = 1.0 / freqs.size.coerceAtLeast(1)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = envelope(i, totalSamples, fadeInSamples, fadeOutSamples) * exp(-2.2 * (i.toDouble() / totalSamples))
            var sum = 0.0
            for (f in freqs) sum += sin(2.0 * PI * f * t)
            val v = sum * inv * env * g
            out[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun envelope(i: Int, total: Int, fadeIn: Int, fadeOut: Int): Double {
        val attack = if (i < fadeIn) i.toDouble() / fadeIn else 1.0
        val remaining = total - i
        val release = if (remaining < fadeOut) remaining.toDouble() / fadeOut else 1.0
        return (attack * release).coerceIn(0.0, 1.0)
    }

    private fun playPcm(samples: ShortArray) {
        if (samples.isEmpty()) return
        var track: AudioTrack? = null
        try {
            val byteLen = samples.size * 2
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(byteLen)
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(minBuf)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            val sleepMs = ((samples.size * 1000L) / SAMPLE_RATE) + 30L
            Thread.sleep(sleepMs)
        } catch (_: Throwable) {
            // Safely ignore audio unavailability on headless/test runtimes
        } finally {
            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) {
            }
        }
    }
}
