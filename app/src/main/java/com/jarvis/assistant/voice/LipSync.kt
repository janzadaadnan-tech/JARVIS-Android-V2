package com.jarvis.assistant.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/*
 * Audio-driven lip-sync, pure Kotlin (no Android classes), so it is unit-testable.
 *
 * How it works:
 *  1. When a voice file starts playing, its audio is decoded in the background (AudioEnvelopeDecoder)
 *     into a SpeechEnvelope: loudness and a pitch-like "zero-crossing frequency" for every 20 ms.
 *  2. Every frame the face asks the tracker for a MouthTarget. The tracker reads the REAL playback
 *     position of the MediaPlayer and looks up the envelope at that position.
 *  3. When nothing is playing (or the player is paused or released) the target is a closed mouth.
 *
 * Limits: these are amplitude / spectral-proxy mouth shapes, NOT phoneme-accurate visemes.
 */

/** Mouth pose request. jaw 0 = closed .. 1 = wide open. width -1 = rounded/narrow .. +1 = spread. */
data class MouthTarget(val jaw: Float, val width: Float) {
    companion object {
        val CLOSED = MouthTarget(0f, 0f)
    }
}

enum class Viseme { CLOSED, SLIGHT, MEDIUM, WIDE, ROUND, SPREAD }

/**
 * Zero-crossing frequencies (Hz) that mark "low" (rounded vowels), "high" (spread vowels) and
 * "hissing" sounds for ONE clip. They are measured from the clip itself, so a deep male voice and a
 * bright female voice both use the full range of mouth shapes.
 */
class ZcrReference(val low: Float, val high: Float, val hiss: Float) {
    companion object {
        val DEFAULT = ZcrReference(low = 620f, high = 1700f, hiss = 3300f)
    }
}

class SpeechEnvelope(
    val frameMs: Int,
    val level: FloatArray,
    val zcrHz: FloatArray,
    val ref: ZcrReference = ZcrReference.DEFAULT
) {
    init {
        require(frameMs > 0) { "frameMs must be positive" }
        require(level.size == zcrHz.size) { "level and zcrHz must have the same length" }
    }

    val durationMs: Int get() = level.size * frameMs

    /** Loudness (0..1) at [positionMs], linearly interpolated. 0 outside the audio. */
    fun levelAt(positionMs: Int): Float = sample(level, positionMs)

    /** Zero-crossing frequency in Hz at [positionMs]. */
    fun zcrAt(positionMs: Int): Float = sample(zcrHz, positionMs)

    private fun sample(data: FloatArray, positionMs: Int): Float {
        if (positionMs < 0 || data.isEmpty() || positionMs >= durationMs) return 0f
        val pos = positionMs.toFloat() / frameMs
        val i = pos.toInt().coerceIn(0, data.size - 1)
        val j = (i + 1).coerceAtMost(data.size - 1)
        val frac = pos - i
        return data[i] + (data[j] - data[i]) * frac
    }
}

/**
 * Builds a [SpeechEnvelope] from 16-bit PCM pushed in any chunk size (interleaved when channels > 1).
 */
class EnvelopeAccumulator(private val sampleRate: Int, private val channels: Int, private val frameMs: Int = 20) {
    private val frameSamples = max(1, sampleRate * frameMs / 1000)
    private var rms = FloatArray(256)
    private var zcr = FloatArray(256)
    private var frames = 0

    private var chanIdx = 0
    private var chanSum = 0
    private var n = 0
    private var sumSq = 0.0
    private var crossings = 0
    private var prevSign = 0

    fun push(pcm: ShortArray, count: Int) {
        val ch = max(1, channels)
        for (k in 0 until count.coerceAtMost(pcm.size)) {
            chanSum += pcm[k].toInt()
            chanIdx++
            if (chanIdx == ch) {
                val mono = chanSum.toDouble() / ch
                chanIdx = 0
                chanSum = 0
                addMono(mono)
            }
        }
    }

    private fun addMono(v: Double) {
        sumSq += v * v
        val sign = if (v > 0.0) 1 else if (v < 0.0) -1 else prevSign
        if (prevSign != 0 && sign != prevSign) crossings++
        prevSign = sign
        n++
        if (n == frameSamples) flushFrame()
    }

    private fun flushFrame() {
        if (frames == rms.size) {
            rms = rms.copyOf(rms.size * 2)
            zcr = zcr.copyOf(zcr.size * 2)
        }
        rms[frames] = (sqrt(sumSq / n) / 32768.0).toFloat()
        val seconds = n.toDouble() / sampleRate
        zcr[frames] = (crossings / seconds / 2.0).toFloat()
        frames++
        n = 0
        sumSq = 0.0
        crossings = 0
    }

    /** Normalises loudness by the 95th percentile so quiet and loud voices both use the full range. */
    fun build(): SpeechEnvelope {
        val levels = FloatArray(frames)
        val zc = FloatArray(frames)
        if (frames > 0) {
            val sorted = rms.copyOf(frames).also { it.sort() }
            val p95 = sorted[((frames - 1) * 0.95f).toInt()]
            val scale = if (p95 < SILENCE_FLOOR) 0f else 1f / p95
            for (i in 0 until frames) {
                levels[i] = (rms[i] * scale).coerceIn(0f, 1f)
                zc[i] = zcr[i]
            }
        }
        return SpeechEnvelope(frameMs, levels, zc, referenceFrom(levels, zc))
    }

    /** 20th / 80th / 95th percentile of the zero-crossing frequency over the frames that carry speech. */
    private fun referenceFrom(levels: FloatArray, zc: FloatArray): ZcrReference {
        val voiced = ArrayList<Float>()
        for (i in levels.indices) if (levels[i] >= VisemeMapper.GATE) voiced.add(zc[i])
        if (voiced.size < MIN_VOICED_FRAMES) return ZcrReference.DEFAULT
        voiced.sort()
        fun pct(q: Float) = voiced[((voiced.size - 1) * q).toInt()]
        val low = pct(0.2f).coerceIn(150f, 900f)
        val high = pct(0.8f).coerceIn(low * 2f, 4000f)
        val hiss = pct(0.95f).coerceIn(high * 1.3f, 8000f)
        return ZcrReference(low, high, hiss)
    }

    companion object {
        /** Normalised RMS below this is treated as digital silence (0.002 = about -54 dBFS). */
        const val SILENCE_FLOOR = 0.002f
        private const val MIN_VOICED_FRAMES = 10
    }
}

object VisemeMapper {
    const val GATE = 0.08f

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Loudness -> jaw opening. Zero-crossing frequency (relative to the clip's [ref]) -> mouth shape:
     * low = rounded "oo/oh", middle = open "aa", high = spread "ee", very high = hissing sounds with
     * a small opening.
     */
    fun target(level: Float, zcrHz: Float, ref: ZcrReference = ZcrReference.DEFAULT): MouthTarget {
        if (level < GATE) return MouthTarget.CLOSED
        val open = ((level - GATE) / (1f - GATE)).coerceIn(0f, 1f).pow(0.75f)
        val round = 1f - smoothstep(ref.low * 0.8f, ref.low * 1.3f, zcrHz)
        val spread = smoothstep(ref.high * 0.7f, ref.high * 1.1f, zcrHz)
        val hiss = smoothstep(ref.hiss * 0.85f, ref.hiss * 1.2f, zcrHz)
        var jaw = open * (1f - 0.25f * round - 0.35f * spread)
        jaw += (min(jaw, 0.28f) - jaw) * hiss
        val width = (-round + spread) * 0.8f
        return MouthTarget(jaw.coerceIn(0f, 1f), width.coerceIn(-1f, 1f))
    }

    fun classify(t: MouthTarget): Viseme = when {
        t.jaw < 0.12f -> Viseme.CLOSED
        t.width <= -0.4f -> Viseme.ROUND
        t.width >= 0.4f -> Viseme.SPREAD
        t.jaw < 0.4f -> Viseme.SLIGHT
        t.jaw < 0.75f -> Viseme.MEDIUM
        else -> Viseme.WIDE
    }
}

/**
 * Text-driven timing for the Android system TTS fallback, which gives no audio to analyse.
 * The engine reports when each WORD starts (onRangeStart); the mouth shapes inside the word come
 * from its vowels. If the engine sends no word events, the mouth simply stays closed.
 */
object SyllablePlanner {
    class Pulse(val offsetMs: Int, val durationMs: Int, val jaw: Float, val width: Float)

    const val SYLLABLE_MS = 115
    private const val VOWELS = "aeiouAEIOU"

    fun plan(word: String): List<Pulse> {
        val result = ArrayList<Pulse>()
        var i = 0
        var syllable = 0
        while (i < word.length) {
            val c = word[i]
            if (c in VOWELS) {
                var j = i
                while (j + 1 < word.length && word[j + 1] in VOWELS) j++
                val (jaw, width) = when (c.lowercaseChar()) {
                    'a' -> 0.85f to 0.1f
                    'e', 'i' -> 0.4f to 0.7f
                    else -> 0.5f to -0.8f
                }
                result.add(Pulse(syllable * SYLLABLE_MS, SYLLABLE_MS - 15, jaw, width))
                syllable++
                i = j + 1
            } else {
                i++
            }
        }
        if (result.isEmpty() && word.any { it.isLetterOrDigit() }) {
            result.add(Pulse(0, 80, 0.25f, 0f))
        }
        return result
    }
}

/**
 * Joins the real playback position and the decoded envelope. Call [attach] when a player starts,
 * [detach] when it stops or is released, and [sample] once per frame from the UI.
 */
class LipSyncTracker(
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) {
    @Volatile private var positionSource: (() -> Int)? = null
    @Volatile private var envelope: SpeechEnvelope? = null
    @Volatile private var token = 0
    @Volatile private var pulseStartMs = 0L
    @Volatile private var pulses: List<SyllablePlanner.Pulse> = emptyList()
    @Volatile private var ttsActive = false
    private var decodeJob: Job? = null
    private val cache = object : LinkedHashMap<String, SpeechEnvelope>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SpeechEnvelope>?): Boolean = size > CACHE_SIZE
    }

    val isActive: Boolean get() = positionSource != null || ttsActive

    /**
     * Start following an audio player. [position] returns the playback position in ms, or a
     * negative number when the player is not playing. [decode] runs on a background thread.
     * Returns the token to use with [setEnvelope].
     */
    @Synchronized
    fun attach(position: () -> Int, cacheKey: String?, decode: (() -> SpeechEnvelope?)?): Int {
        resetLocked()
        val myToken = ++token
        positionSource = position
        val cached = cacheKey?.let { synchronized(cache) { cache[it] } }
        if (cached != null) {
            envelope = cached
        } else if (decode != null) {
            decodeJob = scope.launch {
                val env = runCatching { decode() }.getOrNull() ?: return@launch
                if (cacheKey != null) synchronized(cache) { cache[cacheKey] = env }
                setEnvelope(myToken, env)
            }
        }
        return myToken
    }

    /** Ignored when [forToken] is stale (the audio it belonged to has already stopped). */
    fun setEnvelope(forToken: Int, env: SpeechEnvelope) {
        if (forToken == token) envelope = env
    }

    @Synchronized
    fun detach() {
        resetLocked()
        token++
    }

    private fun resetLocked() {
        decodeJob?.cancel()
        decodeJob = null
        positionSource = null
        envelope = null
        ttsActive = false
        pulses = emptyList()
    }

    /** System-TTS fallback: a word has just started. */
    @Synchronized
    fun onTtsWord(word: String) {
        ttsActive = true
        positionSource = null
        envelope = null
        pulses = SyllablePlanner.plan(word)
        pulseStartMs = clockMs()
    }

    /** Current mouth request. Always closed when nothing is playing. */
    fun sample(): MouthTarget {
        val source = positionSource
        if (source != null) {
            val env = envelope ?: return MouthTarget.CLOSED
            val pos = runCatching { source() }.getOrDefault(-1)
            if (pos < 0) return MouthTarget.CLOSED
            return VisemeMapper.target(env.levelAt(pos), env.zcrAt(pos), env.ref)
        }
        if (ttsActive) {
            val t = (clockMs() - pulseStartMs).toInt()
            for (p in pulses) {
                if (t >= p.offsetMs && t < p.offsetMs + p.durationMs) {
                    val phase = (t - p.offsetMs).toFloat() / p.durationMs
                    val shape = 0.5f * (1f - cos(2f * PI.toFloat() * phase))
                    return MouthTarget(p.jaw * shape, p.width * shape)
                }
            }
        }
        return MouthTarget.CLOSED
    }

    private companion object {
        const val CACHE_SIZE = 6
    }
}
