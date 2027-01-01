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
    private val onFailed: ((String) -> Unit)? = null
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
        val worker = thread
        thread = null
        if (worker != null && worker !== Thread.currentThread()) {
            try {
                worker.join(WAIT_FOR_STOP_MS)
            } catch (_: InterruptedException) {
            }
        }
    }

    fun release() {
        stop()
        try {
            model?.close()
        } catch (_: Exception) {
        }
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
            onFailed?.invoke("Invalid AudioRecord buffer size ($minBuffer).")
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
        } catch (e: SecurityException) {
            running = false
            onFailed?.invoke("Microphone permission denied for offline wake word.")
            return
        } catch (e: Exception) {
            running = false
            onFailed?.invoke("Could not initialize AudioRecord: ${e.localizedMessage ?: "unknown error"}")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            running = false
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            onFailed?.invoke("AudioRecord failed to initialize (mic may be busy).")
            return
        }

        val recognizer = try {
            Recognizer(loadedModel, SAMPLE_RATE.toFloat(), WAKE_GRAMMAR)
        } catch (e: Exception) {
            running = false
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            onFailed?.invoke("Could not create Vosk recognizer: ${e.localizedMessage ?: "unknown error"}")
            return
        }

        val buffer = ByteArray(minBuffer)
        var woke = false
        var failedReason: String? = null
        var consecutiveReadErrors = 0
        try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                failedReason = "AudioRecord did not enter recording state."
            } else {
                while (running && !woke) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read < 0) {
                        consecutiveReadErrors++
                        if (consecutiveReadErrors >= MAX_CONSECUTIVE_READ_ERRORS) {
                            failedReason = "Microphone stream returned repeated errors ($read)."
                            break
                        }
                        Thread.sleep(40L)
                        continue
                    }
                    if (read == 0) {
                        Thread.sleep(15L)
                        continue
                    }
                    consecutiveReadErrors = 0
                    if (recognizer.acceptWaveForm(buffer, read)) {
                        val text = JSONObject(recognizer.result).optString("text")
                        if (containsWakeWord(text)) woke = true
                    } else {
                        val partial = JSONObject(recognizer.partialResult).optString("partial")
                        if (containsWakeWord(partial)) woke = true
                    }
                }
            }
        } catch (e: IllegalStateException) {
            failedReason = "AudioRecord failed during listening: ${e.localizedMessage ?: "state error"}"
        } catch (e: SecurityException) {
            failedReason = "Microphone permission revoked."
        } catch (e: Exception) {
            if (running) {
                failedReason = "Offline wake loop error: ${e.localizedMessage ?: e::class.java.simpleName}"
            }
        } finally {
            running = false
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } catch (_: IllegalStateException) {
            }
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            try {
                recognizer.close()
            } catch (_: Exception) {
            }
        }
        // Callbacks run after AudioRecord cleanup so the caller can safely start SpeechRecognizer.
        if (woke) {
            onWakeWord()
        } else if (failedReason != null) {
            onFailed?.invoke(failedReason)
        }
    }

    private fun containsWakeWord(text: String): Boolean {
        if (text.isBlank()) return false
        return WakeWordDetector.detect(text).detected || text.lowercase().contains(WAKE_WORD)
    }

    private fun loadModel(): Model? {
        val target = File(context.filesDir, MODEL_DIR)
        return try {
            if (!File(target, "am/final.mdl").exists()) {
                val assetChildren = context.assets.list(MODEL_DIR)
                if (assetChildren.isNullOrEmpty()) return null
                target.deleteRecursively()
                copyAssetDir(MODEL_DIR, target)
            }
            if (!File(target, "am/final.mdl").exists()) return null
            Model(target.absolutePath)
        } catch (_: Exception) {
            try {
                target.deleteRecursively()
            } catch (_: Exception) {
            }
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
        private const val WAKE_GRAMMAR = "[\"jarvis\", \"hey jarvis\", \"[unk]\"]"
        private const val WAIT_FOR_STOP_MS = 500L
        private const val MAX_CONSECUTIVE_READ_ERRORS = 20
    }
}
