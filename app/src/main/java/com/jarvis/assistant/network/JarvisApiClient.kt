package com.jarvis.assistant.network

import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

sealed class ApiResult {
    data class Success(val reply: String) : ApiResult()
    data class Error(val message: String, val isOffline: Boolean = false) : ApiResult()
}

data class HealthStatus(
    val reachable: Boolean,
    val chatConfigured: Boolean = false,
    val ttsConfigured: Boolean = false,
    val provider: String = "none",
    val isLegacyHealthFormat: Boolean = false
)

sealed class TtsResult {
    data class Success(val audioBytes: ByteArray) : TtsResult()
    data class Error(val message: String, val notConfigured: Boolean = false) : TtsResult()
}

class JarvisApiClient {

    suspend fun sendChat(
        workerBaseUrl: String,
        history: List<ChatMessage>,
        memoryContext: String? = null
    ): ApiResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext ApiResult.Error("Invalid backend URL. HTTPS is required.")

        val payload = buildRequestPayload(history, memoryContext)
            ?: return@withContext ApiResult.Error("No valid messages to send.")
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)

        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(safeBase + JarvisConfig.CHAT_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = JarvisConfig.CONNECT_TIMEOUT_MS
                readTimeout = JarvisConfig.READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payloadBytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }

            connection.outputStream.use { output ->
                output.write(payloadBytes)
                output.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bodyText = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()

            parseResponse(code, bodyText)
        } catch (_: UnknownHostException) {
            ApiResult.Error(
                "No internet connection or backend unreachable. Check your connection and retry.",
                isOffline = true
            )
        } catch (_: ConnectException) {
            ApiResult.Error(
                "Could not connect to JARVIS backend. Check your internet connection and retry.",
                isOffline = true
            )
        } catch (_: NoRouteToHostException) {
            ApiResult.Error(
                "Network route to JARVIS backend unavailable. Check your internet connection and retry.",
                isOffline = true
            )
        } catch (_: SocketTimeoutException) {
            ApiResult.Error("JARVIS backend timed out. Please tap Retry.")
        } catch (e: Exception) {
            ApiResult.Error(
                "Unable to reach JARVIS backend: ${e.localizedMessage ?: "Network error"}",
                isOffline = false
            )
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun synthesizeSpeech(
        workerBaseUrl: String,
        text: String,
        languageCode: String
    ): TtsResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?: return@withContext TtsResult.Error("Invalid backend URL. HTTPS is required.")

        val payload = buildTtsPayload(text, languageCode)
            ?: return@withContext TtsResult.Error("No text available for voice synthesis.")

        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(safeBase + JarvisConfig.TTS_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 22_000
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "audio/mpeg")
            }

            connection.outputStream.use { output ->
                output.write(payload.toByteArray(Charsets.UTF_8))
                output.flush()
            }

            val code = connection.responseCode
            if (code in 200..299) {
                val contentType = connection.contentType?.lowercase().orEmpty()
                if (!contentType.contains("audio/") && !contentType.contains("octet-stream")) {
                    return@withContext TtsResult.Error("Backend returned unexpected format instead of MP3 audio.")
                }
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                connection.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > JarvisConfig.MAX_TTS_AUDIO_BYTES) {
                            return@withContext TtsResult.Error("Voice audio exceeded safe size limit.")
                        }
                        output.write(buffer, 0, read)
                    }
                }
                val bytes = output.toByteArray()
                val looksLikeJson = bytes.isNotEmpty() && (bytes[0] == '{'.code.toByte() || bytes[0] == '<'.code.toByte())
                val looksLikeMp3 = bytes.size >= 3 && (
                    (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
                        ((bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0)
                    )
                return@withContext when {
                    bytes.isEmpty() -> TtsResult.Error("Received empty audio from ElevenLabs Worker endpoint.")
                    looksLikeJson || (!contentType.contains("audio/") && !looksLikeMp3) ->
                        TtsResult.Error("Backend returned unexpected data instead of MP3 audio. Make sure the latest worker/index.js is deployed.")
                    else -> TtsResult.Success(bytes)
                }
            }

            val errorText = connection.errorStream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            parseTtsError(code, errorText)
        } catch (_: UnknownHostException) {
            TtsResult.Error("Offline — cannot reach ElevenLabs voice endpoint.")
        } catch (_: SocketTimeoutException) {
            TtsResult.Error("ElevenLabs voice synthesis timed out.")
        } catch (e: Exception) {
            TtsResult.Error("Could not synthesize ElevenLabs voice: ${e.localizedMessage ?: "Network error"}")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun checkHealth(workerBaseUrl: String): Boolean = checkHealthDetailed(workerBaseUrl).reachable

    suspend fun checkHealthDetailed(workerBaseUrl: String): HealthStatus = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?: return@withContext HealthStatus(reachable = false)
        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(safeBase + JarvisConfig.HEALTH_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 6_000
                useCaches = false
            }
            val code = connection.responseCode
            val body = if (code in 200..299) {
                connection.inputStream?.use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
                }.orEmpty()
            } else {
                ""
            }
            parseHealthResponse(code, body)
        } catch (_: Exception) {
            HealthStatus(reachable = false)
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        internal fun buildRequestPayload(
            history: List<ChatMessage>,
            memoryContext: String?
        ): String? {
            val validMessages = history
                .filter { !it.isError && it.content.isNotBlank() }
                .takeLast(JarvisConfig.MAX_HISTORY_MESSAGES)

            if (validMessages.isEmpty() || validMessages.none { it.role == ChatRole.USER }) return null

            val messagesArray = JSONArray()
            validMessages.forEach { msg ->
                val safeRole = if (msg.role == ChatRole.ASSISTANT) "assistant" else "user"
                val safeContent = msg.content.trim().take(JarvisConfig.MAX_MESSAGE_LENGTH)
                messagesArray.put(JSONObject().apply {
                    put("role", safeRole)
                    put("content", safeContent)
                })
            }

            return JSONObject().apply {
                put("messages", messagesArray)
                val safeContext = memoryContext?.trim()?.take(JarvisConfig.MAX_MEMORY_CONTEXT_LENGTH)
                if (!safeContext.isNullOrEmpty()) {
                    put("memoryContext", safeContext)
                }
            }.toString()
        }

        internal fun buildTtsPayload(text: String, languageCode: String): String? {
            val clean = text.trim().take(JarvisConfig.MAX_TTS_TEXT_LENGTH)
            if (clean.isEmpty()) return null
            val shortLang = languageCode.trim().take(2).lowercase()
            return JSONObject().apply {
                put("text", clean)
                if (shortLang in setOf("en", "ur", "hi")) {
                    put("languageCode", shortLang)
                }
            }.toString()
        }

        internal fun parseHealthResponse(httpCode: Int, bodyText: String): HealthStatus {
            if (httpCode !in 200..299) return HealthStatus(reachable = false)
            return try {
                val json = if (bodyText.isNotBlank()) JSONObject(bodyText) else null
                val hasModernSchema = json != null && json.has("ttsConfigured") && json.has("configured")
                val providerValue = if (json != null && !json.isNull("provider")) {
                    json.optString("provider", "none").takeIf { it.isNotBlank() } ?: "none"
                } else {
                    "none"
                }
                HealthStatus(
                    reachable = true,
                    chatConfigured = json?.optBoolean("configured", true) ?: true,
                    ttsConfigured = json?.optBoolean("ttsConfigured", false) ?: false,
                    provider = providerValue,
                    isLegacyHealthFormat = !hasModernSchema
                )
            } catch (_: Exception) {
                HealthStatus(
                    reachable = true,
                    chatConfigured = true,
                    ttsConfigured = false,
                    provider = "none",
                    isLegacyHealthFormat = true
                )
            }
        }

        internal fun parseTtsError(httpCode: Int, bodyText: String): TtsResult.Error {
            val json = try {
                if (bodyText.isNotBlank()) JSONObject(bodyText) else null
            } catch (_: Exception) {
                null
            }
            val serverMsg = json?.optString("error")?.takeIf { it.isNotBlank() }
            return when (httpCode) {
                404 -> TtsResult.Error(
                    "Your Cloudflare Worker doesn't have the /tts endpoint deployed yet — using Android TTS fallback.",
                    notConfigured = true
                )
                503 -> TtsResult.Error(
                    serverMsg ?: "ElevenLabs dynamic TTS isn't configured on the Worker yet — using Android TTS fallback.",
                    notConfigured = true
                )
                429 -> TtsResult.Error(serverMsg ?: "ElevenLabs rate limit reached — using Android TTS fallback.")
                504 -> TtsResult.Error(serverMsg ?: "ElevenLabs TTS timed out — using Android TTS fallback.")
                else -> TtsResult.Error(serverMsg ?: "ElevenLabs TTS failed (HTTP $httpCode) — using Android TTS fallback.")
            }
        }

        internal fun parseResponse(httpCode: Int, bodyText: String): ApiResult {
            val json = try {
                if (bodyText.isNotBlank()) JSONObject(bodyText) else null
            } catch (_: Exception) {
                null
            }

            if (httpCode in 200..299) {
                val reply = if (json != null && !json.isNull("reply")) {
                    json.optString("reply").trim()
                } else {
                    ""
                }
                return if (reply.isNotEmpty()) {
                    ApiResult.Success(reply)
                } else {
                    ApiResult.Error("Received an empty response from JARVIS backend.")
                }
            }

            val serverError = if (json != null && !json.isNull("error")) {
                json.optString("error").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val upstreamStatus = if (json != null && json.has("status") && !json.isNull("status")) {
                json.optInt("status", 0).takeIf { it > 0 }
            } else {
                null
            }
            return when {
                httpCode == 401 -> ApiResult.Error(serverError ?: "Backend authentication required.")
                httpCode == 404 -> ApiResult.Error(serverError ?: "Chat endpoint (/chat) not found on the backend.")
                httpCode == 429 || upstreamStatus == 429 ->
                    ApiResult.Error(serverError ?: "Rate limit reached. Please wait a moment and retry.")
                httpCode == 504 -> ApiResult.Error(serverError ?: "AI service timed out. Please retry.")
                upstreamStatus == 404 ->
                    ApiResult.Error("AI model was not found (upstream 404). Update GEMINI_MODEL on your Cloudflare Worker or deploy the latest worker/index.js.")
                upstreamStatus == 401 || upstreamStatus == 403 ->
                    ApiResult.Error("AI provider rejected credentials (upstream $upstreamStatus). Verify your Worker API key secret.")
                httpCode in 500..599 ->
                    ApiResult.Error(serverError ?: "JARVIS AI service is temporarily unavailable.")
                else -> ApiResult.Error(serverError ?: "Request failed (HTTP $httpCode).")
            }
        }
    }
}
