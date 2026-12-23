package com.jarvis.assistant.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

/**
 * Listens for the wake word "Jarvis" fully on-device with Vosk.
 * Unlike SpeechRecognizer, it does not restart per utterance, so the system
 * start-beep does not repeat while waiting for the wake word.
 *
 * The model is bundled at assets/vosk-model-en (fetched in CI, not committed).
 */
class OfflineWakeWordDetector(
    private val context: Context,
    private val onWakeWord: () -> Unit,
) {
    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var model: Model? = null

    fun start(): Boolean {
        if (running) return true
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val loaded = model ?: loadModel()?.also { model = it } ?: return false
        running = true
        thread = Thread({ listenLoop(loaded) }, "jarvis-wake-word").apply { start() }
        return true
    }

    fun stop() {
        running = false
        thread?.join(WAIT_FOR_STOP_MS)
        thread = null
    }

    fun release() {
        stop()
        model?.close()
        model = null
    }

    private fun listenLoop(loadedModel: Model) {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            running = false
            return
        }
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2
            )
        } catch (_: SecurityException) {
            running = false
            return
        }
        val recognizer = Recognizer(loadedModel, SAMPLE_RATE.toFloat(), WAKE_GRAMMAR)
        val buffer = ByteArray(minBuffer)
        var woke = false
        try {
            recorder.startRecording()
            while (running && !woke) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue
                if (recognizer.acceptWaveForm(buffer, read)) {
                    val text = JSONObject(recognizer.result).optString("text")
                    woke = text.contains(WAKE_WORD)
                } else {
                    val partial = JSONObject(recognizer.partialResult).optString("partial")
                    if (partial.contains(WAKE_WORD)) woke = true
                }
            }
        } finally {
            running = false
            try {
                recorder.stop()
            } catch (_: IllegalStateException) {
                // Recorder never started; nothing to stop.
            }
            recorder.release()
            recognizer.close()
        }
        // Callback runs after cleanup, so the caller can safely call stop() from it.
        if (woke) onWakeWord()
    }

    private fun loadModel(): Model? {
        val target = File(context.filesDir, MODEL_DIR)
        if (!File(target, "am/final.mdl").exists()) {
            copyAssetDir(MODEL_DIR, target)
        }
        return try {
            Model(target.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    private fun copyAssetDir(assetPath: String, dest: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            return
        }
        dest.mkdirs()
        children.forEach { child -> copyAssetDir("$assetPath/$child", File(dest, child)) }
    }

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val MODEL_DIR = "vosk-model-en"
        private const val WAKE_WORD = "jarvis"
        private const val WAKE_GRAMMAR = "[\"jarvis\", \"[unk]\"]"
        private const val WAIT_FOR_STOP_MS = 1_500L
    }
}
