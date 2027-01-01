package com.jarvis.assistant.vision.hand

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** Sound packs for the air instrument. Everything is synthesized on the device; nothing is downloaded. */
enum class SoundPack(val label: String, val decay: Float, val seconds: Double, val bell: Boolean) {
    GUITAR("GUITAR", 0.996f, 2.2, false),
    HARP("HARP", 0.990f, 1.6, false),
    CHIME("CHIME", 0.9985f, 3.0, true)
}

/**
 * Karplus-Strong plucked string: a delay line filled with noise, averaged on every pass,
 * so the noise turns into a pitched, decaying tone.
 */
private class PluckVoice(freq: Double, private val amp: Float, decay: Float, sampleRate: Int, seconds: Double) {
    private val line = FloatArray(maxOf(2, (sampleRate / freq).roundToInt())) { Random.nextFloat() * 2f - 1f }
    private var index = 0
    private val feedback = decay * 0.5f
    private var remaining = (sampleRate * seconds).toInt()

    val finished: Boolean get() = remaining <= 0

    fun next(): Float {
        if (remaining <= 0) return 0f
        remaining--
        val current = line[index]
        val following = line[(index + 1) % line.size]
        line[index] = feedback * (current + following)
        index = (index + 1) % line.size
        return current * amp
    }
}

/**
 * Low-latency float PCM output on one AudioTrack. A mixer thread writes 10 ms blocks
 * and adds up every active pluck. Started only while the Vision tab is open.
 */
class GuitarSynth {
    private val voices = ConcurrentLinkedQueue<PluckVoice>()
    @Volatile private var running = false
    @Volatile private var track: AudioTrack? = null
    private var thread: Thread? = null

    val isReady: Boolean get() = track != null

    fun start(): Boolean {
        if (track != null) return true
        return runCatching {
            val minBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT
            )
            val out = AudioTrack(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
                maxOf(minBytes, BLOCK * 4 * 4),
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )
            out.play()
            track = out
            running = true
            thread = Thread({ mix(out) }, "jarvis-pluck-mixer").apply {
                isDaemon = true
                start()
            }
            true
        }.getOrDefault(false)
    }

    /** Plays one pluck. Pitch and loudness come from the hand; the pack decides the timbre. */
    fun pluck(freq: Double, amp: Float, pack: SoundPack) {
        if (!isReady) return
        voices.add(PluckVoice(freq, amp, pack.decay, SAMPLE_RATE, pack.seconds))
        if (pack.bell) {
            // A second, inharmonic partial gives the bell "ting-ting" character.
            voices.add(PluckVoice(freq * 2.76, amp * 0.35f, pack.decay, SAMPLE_RATE, pack.seconds * 0.6))
        }
        while (voices.size > MAX_VOICES) voices.poll()
    }

    fun stop() {
        running = false
        runCatching { thread?.join(400) }
        thread = null
        track?.let { runCatching { it.stop(); it.release() } }
        track = null
        voices.clear()
    }

    private fun mix(out: AudioTrack) {
        val block = FloatArray(BLOCK)
        while (running) {
            block.fill(0f)
            if (!voices.isEmpty()) {
                for (voice in voices) {
                    for (i in 0 until BLOCK) block[i] += voice.next()
                }
                voices.removeIf { it.finished }
            }
            for (i in 0 until BLOCK) block[i] = softClip(block[i] * MASTER_GAIN)
            val written = out.write(block, 0, BLOCK, AudioTrack.WRITE_BLOCKING)
            if (written < 0) break
        }
    }

    private fun softClip(x: Float): Float = x / (1f + abs(x))

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val BLOCK = 441
        const val MAX_VOICES = 24
        const val MASTER_GAIN = 0.6f
    }
}
