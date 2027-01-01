package com.jarvis.assistant.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * A phone can have several speech recognition services. The default one is used first; if it reports
 * "insufficient permissions" although JARVIS holds the microphone permission, the next one is tried.
 */
object SpeechEngines {

    private val PREFERRED = listOf("com.google.android.googlequicksearchbox", "com.google.android.tts")

    /** 0 means the phone's default service; n means the n-th installed service. */
    @Volatile
    private var index = 0

    private fun installed(context: Context): List<ComponentName> = try {
        context.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .mapNotNull { info -> info.serviceInfo?.let { ComponentName(it.packageName, it.name) } }
            .sortedBy { PREFERRED.indexOf(it.packageName).let { rank -> if (rank < 0) PREFERRED.size else rank } }
    } catch (_: Exception) {
        emptyList()
    }

    fun create(context: Context): SpeechRecognizer {
        val engine = if (index == 0) null else installed(context).getOrNull(index - 1)
        return if (engine == null) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context, engine)
        }
    }

    /** Moves to the next service. Returns false, and starts over, once all have been tried. */
    fun switchToNext(context: Context): Boolean {
        if (index < installed(context).size) {
            index++
            return true
        }
        index = 0
        return false
    }

    /** Names of the installed services, shown to the user when none of them works. */
    fun installedNames(context: Context): String = installed(context)
        .map { engine ->
            try {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(engine.packageName, 0)).toString()
            } catch (_: Exception) {
                engine.packageName
            }
        }
        .distinct()
        .joinToString()
        .ifEmpty { "none found" }
}
