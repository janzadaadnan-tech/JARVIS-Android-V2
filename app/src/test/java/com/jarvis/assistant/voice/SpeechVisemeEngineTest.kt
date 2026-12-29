package com.jarvis.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechVisemeEngineTest {

    @Test
    fun wordToVisemesMapsEnglishDigraphsAndVowelsAccurately() {
        val hello = SpeechVisemeEngine.wordToVisemes("hello")
        assertTrue(hello.contains(Viseme.KK))
        assertTrue(hello.contains(Viseme.EE))
        assertTrue(hello.contains(Viseme.OO))

        val boss = SpeechVisemeEngine.wordToVisemes("boss")
        assertEquals(Viseme.PP, boss.first())
        assertTrue(boss.contains(Viseme.OO))
        assertEquals(Viseme.SS, boss.last())

        val she = SpeechVisemeEngine.wordToVisemes("she")
        assertEquals(Viseme.SS, she.first())
        assertEquals(Viseme.EE, she.last())

        val mama = SpeechVisemeEngine.wordToVisemes("mama")
        assertEquals(Viseme.PP, mama[0])
        assertEquals(Viseme.AA, mama[1])
    }

    @Test
    fun wordToVisemesSupportsUrduAndHindiScripts() {
        val urdu = SpeechVisemeEngine.wordToVisemes("سلام")
        assertTrue(urdu.isNotEmpty())
        assertEquals(Viseme.SS, urdu.first())
        assertEquals(Viseme.PP, urdu.last())

        val hindi = SpeechVisemeEngine.wordToVisemes("नमस्ते")
        assertTrue(hindi.isNotEmpty())
        assertTrue(hindi.contains(Viseme.DD))
        assertTrue(hindi.contains(Viseme.PP))
    }

    @Test
    fun textToVisemeTimelineSpansExactDurationAndIncludesPunctuationPauses() {
        val timeline = SpeechVisemeEngine.textToVisemeTimeline("Yes, Boss. I am listening.", 3000L)
        assertTrue(timeline.isNotEmpty())
        assertEquals(0L, timeline.first().startMs)
        assertEquals(3000L, timeline.last().endMs)
        assertTrue(timeline.any { it.viseme == Viseme.SIL })
        assertEquals(Viseme.SIL, SpeechVisemeEngine.sampleVisemeAt(timeline, -10L))
        assertEquals(Viseme.SIL, SpeechVisemeEngine.sampleVisemeAt(timeline, 3500L))
    }

    @Test
    fun audioTrackInterpolatesLinearlyBetweenFrames() {
        val track = SpeechAudioTrack(
            frameMs = 20,
            durationMs = 40L,
            rms = floatArrayOf(0f, 1f, 0f),
            low = floatArrayOf(0f, 0.5f, 0f),
            mid = floatArrayOf(0f, 0.8f, 0f),
            high = floatArrayOf(0f, 0.2f, 0f)
        )
        val mid = track.sampleAt(10L)
        assertEquals(0.5f, mid.rms, 0.01f)
        assertEquals(0.25f, mid.low, 0.01f)
        assertEquals(0.4f, mid.mid, 0.01f)
        assertEquals(0.1f, mid.high, 0.01f)
        assertEquals(0f, track.sampleAt(40L).rms, 0.01f)
    }

    @Test
    fun blendFrameClosesMouthWhenInactiveOrSilentAudio() {
        val openPrev = SpeechLipFrame(
            active = true,
            jawOpen = 0.85f,
            lipWidth = 0.3f,
            energy = 0.9f,
            viseme = Viseme.AA,
            source = LipSyncSource.AUDIO_ENVELOPE
        )

        var frame = openPrev
        repeat(20) {
            frame = SpeechVisemeEngine.blendFrame(
                active = false,
                audioSample = AudioBandSample(0.9f, 0.5f, 0.5f, 0.5f),
                visemeHint = Viseme.AA,
                prev = frame,
                dtSec = 0.02f,
                source = LipSyncSource.AUDIO_ENVELOPE
            )
        }
        assertFalse(frame.active)
        assertEquals(0f, frame.jawOpen, 0.01f)
        assertEquals(LipSyncSource.NONE, frame.source)

        // Active playback during a silent pause must also close the mouth
        var pauseFrame = openPrev
        repeat(20) {
            pauseFrame = SpeechVisemeEngine.blendFrame(
                active = true,
                audioSample = AudioBandSample.SILENCE,
                visemeHint = Viseme.AA,
                prev = pauseFrame,
                dtSec = 0.02f,
                source = LipSyncSource.AUDIO_ENVELOPE
            )
        }
        assertEquals(0f, pauseFrame.jawOpen, 0.01f)
        assertEquals(Viseme.SIL, pauseFrame.viseme)
    }

    @Test
    fun spectralEstimatorDifferentiatesOpenRoundedAndSibilantSounds() {
        assertEquals(Viseme.SIL, SpeechVisemeEngine.estimateSpectralViseme(0.01f, 0.5f, 0.5f, 0.5f))
        assertEquals(Viseme.SS, SpeechVisemeEngine.estimateSpectralViseme(0.5f, 0.1f, 0.2f, 0.8f))
        assertEquals(Viseme.OO, SpeechVisemeEngine.estimateSpectralViseme(0.5f, 0.8f, 0.2f, 0.1f))
        assertEquals(Viseme.AA, SpeechVisemeEngine.estimateSpectralViseme(0.7f, 0.3f, 0.7f, 0.15f))
    }

    @Test
    fun bilabialVisemeKeepsJawNearlyClosedAndCompressesLips() {
        val frame = SpeechVisemeEngine.blendFrame(
            active = true,
            audioSample = AudioBandSample(0.7f, 0.5f, 0.5f, 0.2f),
            visemeHint = Viseme.PP,
            prev = SpeechLipFrame.SILENT,
            dtSec = 0.05f,
            source = LipSyncSource.AUDIO_ENVELOPE
        )
        assertTrue(frame.lipClose > 0.5f)
        assertTrue(frame.jawOpen < 0.12f)
    }
}
