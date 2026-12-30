package com.jarvis.assistant.voice

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RawRes
import java.io.File
import java.nio.ByteOrder

/** Where the audio that is being played comes from, so the same bytes can be decoded for lip-sync. */
sealed class LipSyncAudio {
    abstract val cacheKey: String

    class FromFile(val file: File) : LipSyncAudio() {
        override val cacheKey: String get() = "file:${file.absolutePath}:${file.length()}:${file.lastModified()}"
    }

    class FromRaw(@RawRes val resId: Int) : LipSyncAudio() {
        override val cacheKey: String get() = "raw:$resId"
    }
}

/**
 * Decodes a voice file (MP3 etc.) to PCM with MediaCodec and reduces it to a [SpeechEnvelope].
 * Runs on a background thread. Nothing is played and no extra permission is needed. Returns null
 * on any failure, in which case the mouth stays closed (it never falls back to fake talking).
 */
object AudioEnvelopeDecoder {
    private const val MAX_SECONDS = 60
    private const val TIMEOUT_MS = 20_000L
    private const val DEQUEUE_US = 5_000L

    fun decode(context: Context, audio: LipSyncAudio): SpeechEnvelope? = decode { extractor ->
        when (audio) {
            is LipSyncAudio.FromFile -> extractor.setDataSource(audio.file.absolutePath)
            is LipSyncAudio.FromRaw -> context.resources.openRawResourceFd(audio.resId).use { afd ->
                extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
        }
    }

    fun decode(configure: (MediaExtractor) -> Unit): SpeechEnvelope? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            configure(extractor)
            var format: MediaFormat? = null
            var track = -1
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    format = f
                    break
                }
            }
            if (track < 0 || format == null) return null
            extractor.selectTrack(track)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(format, null, null, 0)
            dec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var acc = EnvelopeAccumulator(sampleRate, channels)
            var scratch = ShortArray(8192)
            var total = 0L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS

            while (!outputDone && SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(DEQUEUE_US)
                    if (inIdx >= 0) {
                        val buf = dec.getInputBuffer(inIdx)
                        val size = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        if (size < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = dec.dequeueOutputBuffer(info, DEQUEUE_US)
                if (outIdx >= 0) {
                    val out = dec.getOutputBuffer(outIdx)
                    if (out != null && info.size > 0) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        val shorts = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val count = shorts.remaining()
                        if (scratch.size < count) scratch = ShortArray(count)
                        shorts.get(scratch, 0, count)
                        acc.push(scratch, count)
                        total += count
                    }
                    dec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    if (total > sampleRate.toLong() * channels * MAX_SECONDS) outputDone = true
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = dec.outputFormat
                    if (Build.VERSION.SDK_INT >= 24 && nf.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        nf.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT
                    ) {
                        return null // only 16-bit PCM is analysed
                    }
                    if (total == 0L) {
                        sampleRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        acc = EnvelopeAccumulator(sampleRate, channels)
                    }
                }
            }
            return acc.build().takeIf { it.level.isNotEmpty() }
        } catch (_: Exception) {
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
