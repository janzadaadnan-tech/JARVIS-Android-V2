package com.jarvis.assistant.screen_copilot
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
/** One-shot on-device OCR for a frame captured with explicit MediaProjection consent. */
class ScreenOcrAnalyzer {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    suspend fun analyze(bitmap: Bitmap): String = suspendCancellableCoroutine { continuation ->
        if (bitmap.isRecycled || bitmap.width < 2 || bitmap.height < 2) {
            continuation.resume(""); return@suspendCancellableCoroutine
        }
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                if (continuation.isActive) {
                    val text = result.textBlocks.joinToString("\n") { block ->
                        block.lines.joinToString("\n") { line -> line.text }
                    }.trim()
                    continuation.resume(if (text.isBlank()) "No readable text found. The screen may be blank or secure." else text)
                }
            }
            .addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWithException(error) }
    }
    fun close() = recognizer.close()
}
