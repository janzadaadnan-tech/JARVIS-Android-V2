package com.jarvis.assistant.screen_copilot

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Single-frame OCR helper. Caller must obtain MediaProjection consent and reject secure/blank frames. */
object ScreenCopilotOcr {
    suspend fun extractText(bitmap: Bitmap): Result<String> = suspendCancellableCoroutine { continuation ->
        if (bitmap.width <= 1 || bitmap.height <= 1) {
            continuation.resume(Result.failure(IllegalStateException("Yeh screen secure hai, capture allowed nahi")))
            return@suspendCancellableCoroutine
        }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                recognizer.close()
                if (continuation.isActive) continuation.resume(Result.success(result.text.trim()))
            }
            .addOnFailureListener { error ->
                recognizer.close()
                if (continuation.isActive) continuation.resume(Result.failure(error))
            }
    }
}
