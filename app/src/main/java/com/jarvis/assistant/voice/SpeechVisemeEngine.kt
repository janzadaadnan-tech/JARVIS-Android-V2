package com.jarvis.assistant.voice

import kotlin.math.abs
import kotlin.math.exp

/**
 * Standard facial articulation viseme set for real-time lip-sync.
 * Each viseme defines normalized target rig values consumed by the 2D facial mesh.
 */
enum class Viseme(
    val jawOpen: Float,
    val lipWidth: Float,
    val lipRound: Float,
    val lipClose: Float,
    val teethVisible: Float,
    val browAccent: Float
) {
    /** Relaxed / silent rest pose. */
    SIL(jawOpen = 0f, lipWidth = 0f, lipRound = 0f, lipClose = 0.15f, teethVisible = 0f, browAccent = 0f),

    /** Bilabials: p, b, m — lips compress together cleanly. */
    PP(jawOpen = 0.02f, lipWidth = -0.10f, lipRound = 0.05f, lipClose = 0.95f, teethVisible = 0f, browAccent = 0.05f),

    /** Labiodentals: f, v — lower lip tucks slightly toward upper teeth. */
    FF(jawOpen = 0.16f, lipWidth = 0.10f, lipRound = 0f, lipClose = 0.35f, teethVisible = 0.55f, browAccent = 0.05f),

    /** Dentals: th, dh — slight open gap showing teeth. */
    TH(jawOpen = 0.24f, lipWidth = 0.12f, lipRound = 0f, lipClose = 0.10f, teethVisible = 0.45f, browAccent = 0.05f),

    /** Alveolars: t, d, n, l, r — crisp small opening. */
    DD(jawOpen = 0.28f, lipWidth = 0.10f, lipRound = 0f, lipClose = 0.05f, teethVisible = 0.38f, browAccent = 0.06f),

    /** Velars: k, g, h, ng — moderate open jaw. */
    KK(jawOpen = 0.42f, lipWidth = 0.05f, lipRound = 0.08f, lipClose = 0f, teethVisible = 0.25f, browAccent = 0.08f),

    /** Sibilants / affricates: s, z, sh, ch, j — tight wide slit with teeth glint. */
    SS(jawOpen = 0.18f, lipWidth = 0.28f, lipRound = 0f, lipClose = 0.20f, teethVisible = 0.65f, browAccent = 0.06f),

    /** Open vowels: a, ah, aa — wide jaw drop. */
    AA(jawOpen = 0.88f, lipWidth = 0.08f, lipRound = 0.08f, lipClose = 0f, teethVisible = 0.42f, browAccent = 0.18f),

    /** Front spread vowels: e, i, ee, y — smile-like horizontal spread. */
    EE(jawOpen = 0.48f, lipWidth = 0.42f, lipRound = 0f, lipClose = 0f, teethVisible = 0.58f, browAccent = 0.14f),

    /** Back rounded vowels: o, u, w, oo — pinched rounded opening. */
    OO(jawOpen = 0.58f, lipWidth = -0.36f, lipRound = 0.85f, lipClose = 0f, teethVisible = 0.12f, browAccent = 0.15f)
}

/** Indicates what real signal is currently driving the lip-sync engine. */
enum class LipSyncSource {
    /** Not speaking — mouth rests closed. */
    NONE,
    /** Driven by real decoded MP3 PCM energy + spectral bands + aligned visemes. */
    AUDIO_ENVELOPE,
    /** Driven by real Android TTS word-range callbacks (onRangeStart). */
    TTS_RANGE,
    /** Fallback text-viseme timeline strictly bound to active playback duration. */
    PLAYBACK_TIMELINE
}

/** Real-time normalized lip-sync frame emitted by [VoiceAssistantManager]. */
data class SpeechLipFrame(
    val active: Boolean = false,
    val jawOpen: Float = 0f,
    val lipWidth: Float = 0f,
    val lipRound: Float = 0f,
    val lipClose: Float = 0f,
    val teethVisible: Float = 0f,
    val energy: Float = 0f,
    val browAccent: Float = 0f,
    val viseme: Viseme = Viseme.SIL,
    val source: LipSyncSource = LipSyncSource.NONE
) {
    companion object {
        val SILENT = SpeechLipFrame()
    }
}

/** One sampled slice of decoded audio loudness and 3-band spectral energy. */
data class AudioBandSample(
    val rms: Float,
    val low: Float,
    val mid: Float,
    val high: Float
) {
    companion object {
        val SILENCE = AudioBandSample(0f, 0f, 0f, 0f)
    }
}

/**
 * Compact 50 Hz envelope decoded from actual MP3 playback audio via MediaExtractor + MediaCodec.
 * Indexed directly by `mediaPlayer.currentPosition` for tight audio-visual sync without RECORD_AUDIO.
 */
class SpeechAudioTrack(
    val frameMs: Int,
    val durationMs: Long,
    val rms: FloatArray,
    val low: FloatArray,
    val mid: FloatArray,
    val high: FloatArray
) {
    val frameCount: Int get() = rms.size

    fun sampleAt(positionMs: Long): AudioBandSample {
        if (rms.isEmpty() || frameMs <= 0) return AudioBandSample.SILENCE
        val clamped = positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L)).toFloat()
        val fIndex = clamped / frameMs.toFloat()
        val i0 = fIndex.toInt().coerceIn(0, rms.lastIndex)
        val i1 = (i0 + 1).coerceIn(0, rms.lastIndex)
        val frac = (fIndex - i0).coerceIn(0f, 1f)
        return AudioBandSample(
            rms = lerp(rms[i0], rms[i1], frac),
            low = lerp(low[i0], low[i1], frac),
            mid = lerp(mid[i0], mid[i1], frac),
            high = lerp(high[i0], high[i1], frac)
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/** Timed viseme keyframe in milliseconds relative to utterance/track start. */
data class VisemeKeyframe(
    val startMs: Long,
    val endMs: Long,
    val viseme: Viseme
)

/**
 * Pure Kotlin viseme scheduler, spectral estimator, and spring-damped lip-sync blender.
 * Works across English, Roman Urdu, Urdu script, and Hindi Devanagari.
 */
object SpeechVisemeEngine {

    private const val SILENCE_RMS_THRESHOLD = 0.045f

    /** Converts a spoken word into an ordered sequence of articulation visemes. */
    fun wordToVisemes(rawWord: String): List<Viseme> {
        val word = rawWord.lowercase().trim().filter { it.isLetter() }
        if (word.isEmpty()) return emptyList()

        val result = mutableListOf<Viseme>()
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val next = word.getOrNull(i + 1)
            val viseme = when {
                // English / Roman Urdu digraphs
                ch == 's' && next == 'h' -> { i++; Viseme.SS }
                ch == 'c' && next == 'h' -> { i++; Viseme.SS }
                ch == 't' && next == 'h' -> { i++; Viseme.TH }
                ch == 'p' && next == 'h' -> { i++; Viseme.FF }
                ch == 'k' && next == 'h' -> { i++; Viseme.KK }
                ch == 'g' && next == 'h' -> { i++; Viseme.KK }
                ch == 'o' && (next == 'o' || next == 'u' || next == 'w') -> { i++; Viseme.OO }
                ch == 'e' && (next == 'e' || next == 'a' || next == 'i') -> { i++; Viseme.EE }
                ch == 'a' && next == 'a' -> { i++; Viseme.AA }
                ch == 'a' && next == 'i' -> { i++; Viseme.EE }
                ch == 'a' && next == 'u' -> { i++; Viseme.OO }
                // Latin letters
                ch == 'p' || ch == 'b' || ch == 'm' -> Viseme.PP
                ch == 'f' || ch == 'v' -> Viseme.FF
                ch == 's' || ch == 'z' || ch == 'c' || ch == 'x' || ch == 'j' -> Viseme.SS
                ch == 't' || ch == 'd' || ch == 'n' || ch == 'l' || ch == 'r' -> Viseme.DD
                ch == 'k' || ch == 'g' || ch == 'q' || ch == 'h' -> Viseme.KK
                ch == 'a' -> Viseme.AA
                ch == 'e' || ch == 'i' || ch == 'y' -> Viseme.EE
                ch == 'o' || ch == 'u' || ch == 'w' -> Viseme.OO
                // Urdu / Arabic script approximations
                ch in "بپم" -> Viseme.PP
                ch in "فو" -> if (ch == 'ف') Viseme.FF else Viseme.OO
                ch in "سشزژصضچج" -> Viseme.SS
                ch in "تٹدڈنلرڑطظثذ" -> Viseme.DD
                ch in "کگقخغحہھ" -> Viseme.KK
                ch in "اآ" -> Viseme.AA
                ch in "یئے" -> Viseme.EE
                // Hindi Devanagari approximations
                ch in "पफबभम" -> if (ch == 'फ') Viseme.FF else Viseme.PP
                ch in "व" -> Viseme.FF
                ch in "सशषचछजझ" -> Viseme.SS
                ch in "तथदधनटठडढणलर" -> Viseme.DD
                ch in "कखगघङह" -> Viseme.KK
                ch in "अआा" -> Viseme.AA
                ch in "इईिीएऐेै" -> Viseme.EE
                ch in "उऊुूओऔोौ" -> Viseme.OO
                else -> Viseme.AA
            }
            // Collapse triple duplicates while keeping natural vowel-consonant rhythm
            if (result.lastOrNull() != viseme) {
                result += viseme
            }
            i++
        }
        return result
    }

    /**
     * Generates a timed viseme sequence spanning [durationMs] for [text].
     * Respects punctuation pauses (`.` `,` `?` `!` `;` `۔` `।`) so the mouth closes naturally at breaths.
     */
    fun textToVisemeTimeline(text: String, durationMs: Long): List<VisemeKeyframe> {
        val clean = text.trim()
        if (clean.isEmpty() || durationMs <= 0L) return emptyList()

        data class WeightedViseme(val viseme: Viseme, val weight: Float)
        val tokens = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        val weighted = mutableListOf<WeightedViseme>()

        tokens.forEachIndexed { idx, token ->
            val wordVisemes = wordToVisemes(token)
            if (wordVisemes.isEmpty()) {
                weighted += WeightedViseme(Viseme.SIL, 1.0f)
            } else {
                wordVisemes.forEach { v ->
                    val w = when (v) {
                        Viseme.AA, Viseme.EE, Viseme.OO -> 1.35f
                        Viseme.SIL -> 1.1f
                        Viseme.PP, Viseme.FF -> 0.72f
                        else -> 0.85f
                    }
                    weighted += WeightedViseme(v, w)
                }
            }
            // tokens are filtered with isNotBlank(), so last() is non-null here.
            val lastChar = token.last()
            when {
                lastChar in ".?!۔।" -> weighted += WeightedViseme(Viseme.SIL, 3.0f)
                lastChar in ",;:" -> weighted += WeightedViseme(Viseme.SIL, 1.7f)
                idx < tokens.lastIndex -> weighted += WeightedViseme(Viseme.SIL, 0.35f)
            }
        }

        val totalWeight = weighted.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        val timeline = mutableListOf<VisemeKeyframe>()
        var cursorMs = 0f
        weighted.forEachIndexed { idx, item ->
            val span = (item.weight / totalWeight) * durationMs.toFloat()
            val start = cursorMs.toLong()
            val end = if (idx == weighted.lastIndex) durationMs else (cursorMs + span).toLong().coerceAtLeast(start + 1L)
            timeline += VisemeKeyframe(start, end, item.viseme)
            cursorMs += span
        }
        return timeline
    }

    /** Samples the active viseme from [timeline] at [positionMs]. */
    fun sampleVisemeAt(timeline: List<VisemeKeyframe>, positionMs: Long): Viseme {
        if (timeline.isEmpty() || positionMs < 0L) return Viseme.SIL
        // Binary search for fast O(log n) 60fps lookup
        var lo = 0
        var hi = timeline.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val kf = timeline[mid]
            when {
                positionMs < kf.startMs -> hi = mid - 1
                positionMs >= kf.endMs -> lo = mid + 1
                else -> return kf.viseme
            }
        }
        return Viseme.SIL
    }

    /**
     * Infers a plausible viseme directly from real audio spectral energy bands when no text is available.
     * - High-band dominant -> sibilant / fricative (`SS` / `EE`)
     * - Low-band dominant  -> rounded / back vowel (`OO`)
     * - Mid-band dominant  -> open jaw vowel (`AA`)
     * - Near silence       -> closed rest (`SIL`)
     */
    fun estimateSpectralViseme(rms: Float, low: Float, mid: Float, high: Float): Viseme {
        if (rms < SILENCE_RMS_THRESHOLD) return Viseme.SIL
        val sum = (low + mid + high).coerceAtLeast(1e-4f)
        val lowR = low / sum
        val midR = mid / sum
        val highR = high / sum
        return when {
            highR > 0.42f -> Viseme.SS
            rms > 0.42f && midR >= lowR -> Viseme.AA
            lowR > 0.50f && highR < 0.22f -> Viseme.OO
            highR > 0.28f && midR > 0.30f -> Viseme.EE
            rms < 0.14f -> Viseme.PP
            else -> Viseme.DD
        }
    }

    /**
     * Blends a real audio sample + viseme cue into a smooth, lifelike [SpeechLipFrame].
     * Strictly closes the mouth when [active] is false or when real audio energy drops to silence.
     */
    fun blendFrame(
        active: Boolean,
        audioSample: AudioBandSample?,
        visemeHint: Viseme?,
        prev: SpeechLipFrame,
        dtSec: Float,
        source: LipSyncSource
    ): SpeechLipFrame {
        if (!active) {
            return dampToward(prev, SpeechLipFrame.SILENT, dtSec, attackRate = 24f, releaseRate = 18f, active = false, source = LipSyncSource.NONE)
        }

        val target: SpeechLipFrame = if (audioSample != null) {
            val rms = audioSample.rms.coerceIn(0f, 1f)
            if (rms < SILENCE_RMS_THRESHOLD) {
                SpeechLipFrame(
                    active = true,
                    jawOpen = 0f,
                    lipWidth = 0f,
                    lipRound = 0f,
                    lipClose = 0.28f,
                    teethVisible = 0f,
                    energy = rms,
                    browAccent = 0f,
                    viseme = Viseme.SIL,
                    source = source
                )
            } else {
                val chosen = if (visemeHint != null && visemeHint != Viseme.SIL) {
                    visemeHint
                } else {
                    estimateSpectralViseme(rms, audioSample.low, audioSample.mid, audioSample.high)
                }
                // Drive jaw amplitude primarily by REAL audio loudness shaped by the viseme's articulation factor.
                val loudness = ((rms - SILENCE_RMS_THRESHOLD) / (1f - SILENCE_RMS_THRESHOLD)).coerceIn(0f, 1f)
                val shapedEnergy = Math.pow(loudness.toDouble(), 0.78).toFloat().coerceIn(0f, 1f)
                val jaw = (shapedEnergy * (0.38f + 0.62f * chosen.jawOpen) + 0.08f * audioSample.mid).coerceIn(0f, 1f)
                val teeth = (chosen.teethVisible * shapedEnergy + audioSample.high * 0.18f).coerceIn(0f, 1f)
                SpeechLipFrame(
                    active = true,
                    jawOpen = if (chosen == Viseme.PP) (jaw * 0.12f) else jaw,
                    lipWidth = chosen.lipWidth * (0.45f + 0.55f * shapedEnergy),
                    lipRound = chosen.lipRound * (0.50f + 0.50f * shapedEnergy),
                    lipClose = if (chosen == Viseme.PP) (0.75f + 0.25f * shapedEnergy) else chosen.lipClose * (1f - shapedEnergy * 0.4f),
                    teethVisible = if (chosen == Viseme.PP) 0f else teeth,
                    energy = shapedEnergy,
                    browAccent = (chosen.browAccent + shapedEnergy * 0.22f).coerceIn(0f, 0.55f),
                    viseme = chosen,
                    source = source
                )
            }
        } else {
            val v = visemeHint ?: Viseme.SIL
            val isSilent = v == Viseme.SIL
            SpeechLipFrame(
                active = true,
                jawOpen = v.jawOpen * 0.85f,
                lipWidth = v.lipWidth,
                lipRound = v.lipRound,
                lipClose = v.lipClose,
                teethVisible = v.teethVisible * 0.85f,
                energy = if (isSilent) 0f else (0.28f + 0.55f * v.jawOpen).coerceIn(0f, 1f),
                browAccent = v.browAccent,
                viseme = v,
                source = source
            )
        }

        // Fast attack on syllables/plosives, natural smoother release on decay.
        return dampToward(prev, target, dtSec, attackRate = 26f, releaseRate = 14f, active = true, source = source)
    }

    private fun dampToward(
        prev: SpeechLipFrame,
        target: SpeechLipFrame,
        dtSec: Float,
        attackRate: Float,
        releaseRate: Float,
        active: Boolean,
        source: LipSyncSource
    ): SpeechLipFrame {
        val dt = dtSec.coerceIn(0.001f, 0.08f)
        fun smooth(current: Float, desired: Float): Float {
            val rate = if (abs(desired) > abs(current)) attackRate else releaseRate
            val alpha = (1f - exp(-rate * dt)).coerceIn(0f, 1f)
            val next = current + (desired - current) * alpha
            return if (abs(next) < 0.004f && abs(desired) < 0.004f) 0f else next
        }
        return SpeechLipFrame(
            active = active,
            jawOpen = smooth(prev.jawOpen, target.jawOpen).coerceIn(0f, 1f),
            lipWidth = smooth(prev.lipWidth, target.lipWidth).coerceIn(-1f, 1f),
            lipRound = smooth(prev.lipRound, target.lipRound).coerceIn(0f, 1f),
            lipClose = smooth(prev.lipClose, target.lipClose).coerceIn(0f, 1f),
            teethVisible = smooth(prev.teethVisible, target.teethVisible).coerceIn(0f, 1f),
            energy = smooth(prev.energy, target.energy).coerceIn(0f, 1f),
            browAccent = smooth(prev.browAccent, target.browAccent).coerceIn(0f, 1f),
            viseme = target.viseme,
            source = source
        )
    }
}
