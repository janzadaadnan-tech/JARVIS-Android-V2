package com.jarvis.assistant.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class LipSyncTest {

    private fun sine(freq: Double, rate: Int, seconds: Double, amp: Double): ShortArray =
        ShortArray((rate * seconds).toInt()) { i -> (amp * 32767.0 * sin(2.0 * PI * freq * i / rate)).toInt().toShort() }

    private fun constantEnvelope(level: Float, zcrHz: Float, ms: Int = 1000): SpeechEnvelope {
        val frames = ms / 20
        return SpeechEnvelope(20, FloatArray(frames) { level }, FloatArray(frames) { zcrHz })
    }

    private fun tracker(clock: () -> Long = { 0L }) =
        LipSyncTracker(clockMs = clock, scope = CoroutineScope(Dispatchers.Unconfined))

    // ---- envelope ----

    @Test
    fun loudToneGivesFullLevelAndMatchingZeroCrossingFrequency() {
        val acc = EnvelopeAccumulator(16000, 1)
        val pcm = sine(440.0, 16000, 0.5, 0.5)
        acc.push(pcm, pcm.size)
        val env = acc.build()
        assertEquals(25, env.level.size)
        assertTrue(env.level.all { it > 0.9f })
        assertEquals(440f, env.zcrAt(100), 40f)
    }

    @Test
    fun silenceGivesAllZeroLevels() {
        val acc = EnvelopeAccumulator(16000, 1)
        acc.push(ShortArray(16000), 16000)
        assertTrue(acc.build().level.all { it == 0f })
    }

    @Test
    fun stereoInterleavedAudioIsMixedToMono() {
        val mono = sine(300.0, 16000, 0.5, 0.4)
        val stereo = ShortArray(mono.size * 2) { mono[it / 2] }
        val acc = EnvelopeAccumulator(16000, 2)
        acc.push(stereo, stereo.size)
        val env = acc.build()
        assertEquals(25, env.level.size)
        assertEquals(300f, env.zcrAt(100), 40f)
    }

    @Test
    fun pushingInSmallChunksGivesTheSameEnvelope() {
        val pcm = sine(500.0, 16000, 0.4, 0.3)
        val whole = EnvelopeAccumulator(16000, 1).also { it.push(pcm, pcm.size) }.build()
        val chunked = EnvelopeAccumulator(16000, 1).also { acc ->
            var i = 0
            while (i < pcm.size) {
                val n = minOf(7, pcm.size - i)
                acc.push(pcm.copyOfRange(i, i + n), n)
                i += n
            }
        }.build()
        assertTrue(whole.level.contentEquals(chunked.level))
    }

    @Test
    fun quietAndLoudPartsAreNormalisedAgainstTheLoudPart() {
        val quiet = sine(400.0, 16000, 0.5, 0.01)
        val loud = sine(400.0, 16000, 0.5, 0.1)
        val acc = EnvelopeAccumulator(16000, 1)
        acc.push(quiet, quiet.size)
        acc.push(loud, loud.size)
        val env = acc.build()
        assertTrue(env.levelAt(100) < 0.2f)
        assertTrue(env.levelAt(750) > 0.9f)
    }

    @Test
    fun envelopeIsZeroOutsideTheAudio() {
        val env = constantEnvelope(1f, 1000f, 1000)
        assertEquals(0f, env.levelAt(-1), 0f)
        assertEquals(0f, env.levelAt(1000), 0f)
        assertEquals(0f, env.levelAt(5000), 0f)
        assertEquals(1f, env.levelAt(500), 1e-6f)
    }

    @Test
    fun zeroCrossingReferenceIsMeasuredFromTheClipItself() {
        val low = sine(250.0, 16000, 1.0, 0.3)
        val high = sine(1500.0, 16000, 1.0, 0.3)
        val acc = EnvelopeAccumulator(16000, 1)
        acc.push(low, low.size)
        acc.push(high, high.size)
        val ref = acc.build().ref
        assertTrue("low=${ref.low}", ref.low < 400f)
        assertTrue("high=${ref.high}", ref.high > 1200f)
        assertTrue(ref.hiss >= ref.high * 1.3f)
        // with that reference the clip's own low and high sounds get rounded and spread mouths
        assertEquals(Viseme.ROUND, VisemeMapper.classify(VisemeMapper.target(1f, ref.low * 0.7f, ref)))
        assertEquals(Viseme.SPREAD, VisemeMapper.classify(VisemeMapper.target(1f, ref.high * 1.2f, ref)))
    }

    @Test
    fun veryShortOrSilentClipsFallBackToTheDefaultReference() {
        val acc = EnvelopeAccumulator(16000, 1)
        val pcm = sine(440.0, 16000, 0.1, 0.3)
        acc.push(pcm, pcm.size)
        assertEquals(ZcrReference.DEFAULT.low, acc.build().ref.low, 0f)
    }

    // ---- mouth shapes ----

    @Test
    fun silenceAndQuietNoiseKeepTheMouthClosed() {
        assertEquals(MouthTarget.CLOSED, VisemeMapper.target(0f, 1000f))
        assertEquals(MouthTarget.CLOSED, VisemeMapper.target(0.05f, 3000f))
    }

    @Test
    fun loudnessSelectsClosedSlightMediumAndWideOpenings() {
        assertEquals(Viseme.CLOSED, VisemeMapper.classify(VisemeMapper.target(0.02f, 1000f)))
        assertEquals(Viseme.SLIGHT, VisemeMapper.classify(VisemeMapper.target(0.3f, 1000f)))
        assertEquals(Viseme.MEDIUM, VisemeMapper.classify(VisemeMapper.target(0.5f, 1000f)))
        assertEquals(Viseme.WIDE, VisemeMapper.classify(VisemeMapper.target(1f, 1000f)))
    }

    @Test
    fun lowFrequencySoundsRoundTheMouthAndHighOnesSpreadIt() {
        assertEquals(Viseme.ROUND, VisemeMapper.classify(VisemeMapper.target(1f, 300f)))
        assertEquals(Viseme.SPREAD, VisemeMapper.classify(VisemeMapper.target(1f, 2000f)))
    }

    @Test
    fun hissingSoundsOnlyOpenTheJawALittle() {
        assertTrue(VisemeMapper.target(1f, 5000f).jaw <= 0.29f)
    }

    @Test
    fun jawGrowsWithLoudnessAtAFixedFrequency() {
        var last = -1f
        for (level in listOf(0.1f, 0.3f, 0.5f, 0.8f, 1f)) {
            val jaw = VisemeMapper.target(level, 1000f).jaw
            assertTrue(jaw > last)
            last = jaw
        }
    }

    // ---- tracker: follows real playback and stops with it ----

    @Test
    fun trackerFollowsPlaybackPositionAndClosesWhenAudioStops() {
        val t = tracker()
        var pos = 500
        val token = t.attach(position = { pos }, cacheKey = null, decode = null)
        assertEquals("no envelope yet -> closed", MouthTarget.CLOSED, t.sample())

        t.setEnvelope(token, constantEnvelope(1f, 1000f))
        assertEquals(Viseme.WIDE, VisemeMapper.classify(t.sample()))
        assertTrue(t.isActive)

        pos = -1 // player paused or not playing
        assertEquals(MouthTarget.CLOSED, t.sample())

        pos = 5000 // past the end of the audio
        assertEquals(MouthTarget.CLOSED, t.sample())

        pos = 500
        t.detach() // playback stopped or released
        assertEquals(MouthTarget.CLOSED, t.sample())
        assertFalse(t.isActive)
    }

    @Test
    fun staleDecodeResultIsIgnoredAfterDetach() {
        val t = tracker()
        val oldToken = t.attach(position = { 100 }, cacheKey = null, decode = null)
        t.detach()
        t.attach(position = { 100 }, cacheKey = null, decode = null)
        t.setEnvelope(oldToken, constantEnvelope(1f, 1000f))
        assertEquals(MouthTarget.CLOSED, t.sample())
    }

    @Test
    fun decodedEnvelopeIsCachedPerAudioKey() {
        val t = tracker()
        var decodes = 0
        val decode = { decodes++; constantEnvelope(1f, 1000f) }
        t.attach(position = { 100 }, cacheKey = "k", decode = decode)
        assertEquals(Viseme.WIDE, VisemeMapper.classify(t.sample()))
        t.detach()
        t.attach(position = { 100 }, cacheKey = "k", decode = decode)
        assertEquals(Viseme.WIDE, VisemeMapper.classify(t.sample()))
        assertEquals(1, decodes)
    }

    @Test
    fun failedDecodeLeavesTheMouthClosedInsteadOfFakeTalking() {
        val t = tracker()
        t.attach(position = { 100 }, cacheKey = null, decode = { null })
        assertEquals(MouthTarget.CLOSED, t.sample())
        t.attach(position = { 100 }, cacheKey = null, decode = { throw IllegalStateException("codec") })
        assertEquals(MouthTarget.CLOSED, t.sample())
    }

    // ---- system TTS fallback ----

    @Test
    fun syllablePlannerUsesVowelsForShapes() {
        val salam = SyllablePlanner.plan("salam")
        assertEquals(2, salam.size)
        assertEquals(0, salam[0].offsetMs)
        assertEquals(SyllablePlanner.SYLLABLE_MS, salam[1].offsetMs)
        assertTrue(salam[0].jaw > 0.8f)
        assertTrue(SyllablePlanner.plan("bhi")[0].width > 0.5f)
        assertTrue(SyllablePlanner.plan("ooo")[0].width < -0.5f)
    }

    @Test
    fun syllablePlannerHandlesWordsWithoutVowelsAndPunctuation() {
        assertEquals(1, SyllablePlanner.plan("hmm").size)
        assertTrue(SyllablePlanner.plan("...").isEmpty())
        assertTrue(SyllablePlanner.plan("").isEmpty())
    }

    @Test
    fun ttsWordPulsesMoveTheMouthOnlyInsideTheWordWindow() {
        var now = 1000L
        val t = tracker { now }
        t.onTtsWord("salam")
        now = 1050L // middle of the first vowel
        assertTrue(t.sample().jaw > 0.7f)
        now = 1108L // gap between the two syllables
        assertEquals(MouthTarget.CLOSED, t.sample())
        now = 1400L // word finished, no new word event
        assertEquals(MouthTarget.CLOSED, t.sample())
        now = 1050L
        t.detach()
        assertEquals(MouthTarget.CLOSED, t.sample())
        assertFalse(t.isActive)
    }
}
