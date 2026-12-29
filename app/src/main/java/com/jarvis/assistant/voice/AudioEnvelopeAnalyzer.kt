package com.jarvis.assistant.voice

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.annotation.RawRes
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Decodes real playback MP3 audio (ElevenLabs, Azure Speech, or bundled greeting MP3) into a
 * compact 50 Hz [SpeechAudioTrack] containing normalized RMS loudness and 3-band spectral energy.
 *
 * Uses Android's built-in [MediaExtractor] + [MediaCodec]:
 * - Zero new dependencies
 * - Zero paid APIs
 * - Zero RECORD_AUDIO permission required for playback sync
 * - Always releases extractor/codec safely on completion or error
 */
object AudioEnvelopeAnalyzer {

    private const val TAG = "AudioEnvelopeAnalyzer"
    private const val FRAME_MS = 20 // 50 Hz envelope for crisp syllable sync
    private const val MAX_DURATION_US = 90_000_000L // Safety cap: 90s max decode per chunk
    private const val CODEC_TIMEOUT_US = 10_000L

    fun analyzeFile(file: File): SpeechAudioTrack? {
        if (!file.exists() || file.length() <= 0L) return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            decodeExtractor(extractor)
        } catch (e: Throwable) {
            Log.w(TAG, "Envelope decode skipped for file: ${e.localizedMessage}")
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun analyzeRawResource(context: Context, @RawRes rawResId: Int): SpeechAudioTrack? {
        val extractor = MediaExtractor()
        return try {
            val afd = context.resources.openRawResourceFd(rawResId) ?: return null
            afd.use { desc ->
                extractor.setDataSource(desc.fileDescriptor, desc.startOffset, desc.length)
            }
            decodeExtractor(extractor)
        } catch (e: Throwable) {
            Log.w(TAG, "Envelope decode skipped for raw res: ${e.localizedMessage}")
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun decodeExtractor(extractor: MediaExtractor): SpeechAudioTrack? {
        var audioTrackIndex = -1
        var format: MediaFormat? = null
        var mime: String? = null
        for (i in 0 until extractor.trackCount) {
            val candidate = extractor.getTrackFormat(i)
            val m = candidate.getString(MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("audio/")) {
                audioTrackIndex = i
                format = candidate
                mime = m
                break
            }
        }
        if (audioTrackIndex < 0 || format == null || mime == null) return null

        extractor.selectTrack(audioTrackIndex)
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        } else 1
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
            format.getLong(MediaFormat.KEY_DURATION).coerceAtMost(MAX_DURATION_US)
        } else 0L

        val codec = MediaCodec.createDecoderByType(mime)
        val frameSamples = (sampleRate * FRAME_MS) / 1000
        if (frameSamples <= 0) {
            codec.release()
            return null
        }

        // Single-pole IIR coefficients for lightweight 3-band speech formant separation:
        // Low < ~450 Hz (fundamental/rounded vowels), Mid 450-1800 Hz (F1/jaw), High > ~1800 Hz (fricatives/sibilants)
        val alphaLow = (1.0 - kotlin.math.exp(-2.0 * PI * 450.0 / sampleRate)).toFloat()
        val alphaMid = (1.0 - kotlin.math.exp(-2.0 * PI * 1800.0 / sampleRate)).toFloat()
        var lpLow = 0f
        var lpMid = 0f

        var sumSq = 0.0
        var sumLowSq = 0.0
        var sumMidSq = 0.0
        var sumHighSq = 0.0
        var countInFrame = 0

        val rmsList = ArrayList<Float>(if (durationUs > 0) ((durationUs / 1000L) / FRAME_MS + 16).toInt() else 256)
        val lowList = ArrayList<Float>(rmsList.size.coerceAtLeast(64))
        val midList = ArrayList<Float>(rmsList.size.coerceAtLeast(64))
        val highList = ArrayList<Float>(rmsList.size.coerceAtLeast(64))

        fun flushFrame() {
            if (countInFrame <= 0) return
            rmsList.add(sqrt(sumSq / countInFrame).toFloat())
            lowList.add(sqrt(sumLowSq / countInFrame).toFloat())
            midList.add(sqrt(sumMidSq / countInFrame).toFloat())
            highList.add(sqrt(sumHighSq / countInFrame).toFloat())
            sumSq = 0.0
            sumLowSq = 0.0
            sumMidSq = 0.0
            sumHighSq = 0.0
            countInFrame = 0
        }

        try {
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var decodedFramesTotal = 0L
            val maxSamplesTotal = (sampleRate.toLong() * (MAX_DURATION_US / 1_000_000L))

            while (!outputDone && decodedFramesTotal < maxSamplesTotal) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                if (pts > MAX_DURATION_US) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        outBuf.order(ByteOrder.LITTLE_ENDIAN)
                        val shortBuf = outBuf.asShortBuffer()
                        val remaining = shortBuf.remaining()
                        var i = 0
                        while (i + channels <= remaining) {
                            // Mix to mono normalized -1..1
                            var mono = 0f
                            for (c in 0 until channels) {
                                mono += shortBuf.get(i + c) / 32768f
                            }
                            mono /= channels.toFloat()

                            lpLow += alphaLow * (mono - lpLow)
                            lpMid += alphaMid * (mono - lpMid)
                            val bandLow = lpLow
                            val bandMid = lpMid - lpLow
                            val bandHigh = mono - lpMid

                            sumSq += (mono * mono).toDouble()
                            sumLowSq += (bandLow * bandLow).toDouble()
                            sumMidSq += (bandMid * bandMid).toDouble()
                            sumHighSq += (bandHigh * bandHigh).toDouble()
                            countInFrame++
                            decodedFramesTotal++

                            if (countInFrame >= frameSamples) {
                                flushFrame()
                            }
                            i += channels
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    // Brief exit guard for quirky decoders
                    break
                }
            }
            flushFrame()
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }

        if (rmsList.isEmpty()) return null

        // Normalize by 95th-ish peak so quiet and loud recordings both articulate expressively.
        val peak = rmsList.maxOrNull()?.takeIf { it > 0.01f } ?: return null
        val normScale = 1f / max(peak * 0.92f, 0.05f)
        val bandScale = 1f / max(
            max(
                lowList.maxOrNull() ?: 0f,
                max(midList.maxOrNull() ?: 0f, highList.maxOrNull() ?: 0f)
            ) * 0.90f,
            0.03f
        )

        val rmsOut = FloatArray(rmsList.size) { (rmsList[it] * normScale).coerceIn(0f, 1f) }
        val lowOut = FloatArray(lowList.size) { (lowList[it] * bandScale).coerceIn(0f, 1f) }
        val midOut = FloatArray(midList.size) { (midList[it] * bandScale).coerceIn(0f, 1f) }
        val highOut = FloatArray(highList.size) { (highList[it] * bandScale).coerceIn(0f, 1f) }

        val computedDurationMs = rmsOut.size.toLong() * FRAME_MS.toLong()
        return SpeechAudioTrack(
            frameMs = FRAME_MS,
            durationMs = if (durationUs > 0L) max(durationUs / 1000L, computedDurationMs) else computedDurationMs,
            rms = rmsOut,
            low = lowOut,
            mid = midOut,
            high = highOut
        )
    }
}
