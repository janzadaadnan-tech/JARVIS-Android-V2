package com.jarvis.assistant.network

import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.control.ActionStep
import com.jarvis.assistant.control.SequencePlanner
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.model.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Result of the Worker planner: UI steps to run, or a chat intent for the normal chat path.
 * [replyText] is the short warm line to show (and speak when [speakReply] is true). It is empty for silent actions.
 */
data class BrainPlan(
    val intent: String,
    val mood: String,
    val needsClarification: Boolean,
    val steps: List<ActionStep>,
    val replyText: String = "",
    val speakReply: Boolean = false
)

/**
 * Talks to the Cloudflare Worker's `/plan` (Groq llama-3.3-70b, strict JSON) and `/stt`
 * (Groq whisper-large-v3-turbo) endpoints. Every call returns null on any failure, so the
 * app falls back to its local rules and to Android speech recognition.
 */
object BrainClient {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 20_000

    /** Worker base URL from the saved settings, or the default when none is saved. */
    fun baseUrl(savedWorkerUrl: String): String =
        JarvisConfig.resolveWorkerUrl(savedWorkerUrl.ifBlank { JarvisConfig.DEFAULT_WORKER_URL })

    suspend fun plan(
        workerBaseUrl: String,
        transcript: String,
        foregroundPackage: String?,
        recentTurns: List<ChatMessage>,
        rawTranscript: String = transcript,
        experienceContext: String = "",
        languageMode: String = "en"
    ): BrainPlan? = withContext(Dispatchers.IO) {
        val history = recentTurns
            .filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }
            .takeLast(10)
            .map { turn ->
                val role = if (turn.role == ChatRole.ASSISTANT) "assistant" else "user"
                """{"role":"$role","content":${jsonString(turn.content.take(400))}}"""
            }
        val payload = """{"transcript":${jsonString(transcript)},"raw":${jsonString(rawTranscript)},"foreground":${jsonString(foregroundPackage ?: "unknown")},"history":[${history.joinToString(",")}] ,"experience_context":${jsonString(experienceContext)},"language":${jsonString(languageMode)}}"""
        var response: Pair<Int, String>? = null
        for (attempt in 0..1) {
            response = postJson("$workerBaseUrl/plan", payload)
            val status = response?.first
            if (response != null && status != null && status !in setOf(408, 429, 500, 502, 503, 504)) break
            if (attempt == 0) delay(250L)
        }
        val (code, body) = response ?: return@withContext null
        if (code !in 200..299) return@withContext null
        val planText = runCatching { org.json.JSONObject(body).optString("plan", "") }.getOrDefault("")
        if (planText.isBlank()) return@withContext null
        SequencePlanner.parsePlan(planText)?.let { parsed ->
            BrainPlan(
                parsed.intent,
                parsed.mood,
                parsed.needsClarification,
                parsed.steps,
                parsed.replyText,
                parsed.speakReply
            )
        }
    }

    /** Sends one WAV clip to Whisper. Returns the transcript (may be blank), or null when the call failed. */
    suspend fun transcribe(workerBaseUrl: String, wav: ByteArray): String? = withContext(Dispatchers.IO) {
        val (code, body) = postMultipartAudio("$workerBaseUrl/stt", wav) ?: return@withContext null
        if (code !in 200..299) return@withContext null
        runCatching { org.json.JSONObject(body).optString("text", "").trim() }.getOrNull()
    }

    private const val PROBE_TTL_MS = 600_000L

    @Volatile private var sttProbe: Pair<String, Pair<Long, Boolean>>? = null

    /**
     * True when the Worker has the `/stt` route deployed. A GET on a POST-only route answers 405.
     * The answer is cached for ten minutes, so a missing deploy never costs a recording.
     */
    suspend fun sttDeployed(workerBaseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = sttProbe
        if (cached != null && cached.first == workerBaseUrl && now - cached.second.first < PROBE_TTL_MS) {
            return@withContext cached.second.second
        }
        val deployed = probeStt("$workerBaseUrl/stt")
        sttProbe = workerBaseUrl to (now to deployed)
        deployed
    }

    private fun probeStt(url: String): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            connection.responseCode == 405
        } catch (_: Throwable) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun postJson(url: String, payload: String): Pair<Int, String>? {
        val bytes = payload.toByteArray(Charsets.UTF_8)
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }
            connection.outputStream.use { it.write(bytes) }
            readResponse(connection)
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun postMultipartAudio(url: String, wav: ByteArray): Pair<Int, String>? {
        val boundary = "JarvisBoundary${System.currentTimeMillis()}"
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Accept", "application/json")
            }
            connection.outputStream.use { out ->
                val head = "--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"audio\"; filename=\"command.wav\"\r\n" +
                    "Content-Type: audio/wav\r\n\r\n"
                out.write(head.toByteArray(Charsets.UTF_8))
                out.write(wav)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
            readResponse(connection)
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun readResponse(connection: HttpURLConnection): Pair<Int, String> {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use { input ->
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
        }.orEmpty()
        return code to body
    }

    /** JSON string literal with escapes, so user text can never break the payload. */
    private fun jsonString(value: String): String {
        val escaped = buildString {
            value.forEach { c ->
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (c < ' ') append(String.format("\\u%04x", c.code)) else append(c)
                }
            }
        }
        return "\"$escaped\""
    }
}
