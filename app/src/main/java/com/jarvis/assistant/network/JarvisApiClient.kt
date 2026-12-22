package com.jarvis.assistant.network

import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

sealed class ApiResult {
    data class Success(val reply: String) : ApiResult()
    data class Error(val message: String, val isOffline: Boolean = false) : ApiResult()
}

class JarvisApiClient {

    suspend fun sendChat(
        workerBaseUrl: String,
        history: List<ChatMessage>,
        memoryContext: String? = null
    ): ApiResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?: return@withContext ApiResult.Error("Invalid backend URL. HTTPS is required.")

        val payload = buildRequestPayload(history, memoryContext)
            ?: return@withContext ApiResult.Error("No valid messages to send.")

        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(safeBase + JarvisConfig.CHAT_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = JarvisConfig.CONNECT_TIMEOUT_MS
                readTimeout = JarvisConfig.READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }

            connection.outputStream.use { output ->
                output.write(payload.toByteArray(Charsets.UTF_8))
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
        } catch (_: SocketTimeoutException) {
            ApiResult.Error("JARVIS backend timed out. Please tap Retry.")
        } catch (e: Exception) {
            ApiResult.Error(
                "Unable to reach JARVIS backend: ${e.localizedMessage ?: "Network error"}",
                isOffline = true
            )
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun checkHealth(workerBaseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl) ?: return@withContext false
        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(safeBase + JarvisConfig.HEALTH_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 6_000
                useCaches = false
            }
            connection.responseCode in 200..299
        } catch (_: Exception) {
            false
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

            if (validMessages.isEmpty()) return null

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

        internal fun parseResponse(httpCode: Int, bodyText: String): ApiResult {
            val json = try {
                if (bodyText.isNotBlank()) JSONObject(bodyText) else null
            } catch (_: Exception) {
                null
            }

            if (httpCode in 200..299) {
                val reply = json?.optString("reply")?.trim()
                return if (!reply.isNullOrEmpty()) {
                    ApiResult.Success(reply)
                } else {
                    ApiResult.Error("Received an empty response from JARVIS backend.")
                }
            }

            val serverError = json?.optString("error")?.takeIf { it.isNotBlank() }
            return when (httpCode) {
                401 -> ApiResult.Error(serverError ?: "Backend authentication required.")
                429 -> ApiResult.Error(serverError ?: "Rate limit reached. Please wait a moment and retry.")
                504 -> ApiResult.Error(serverError ?: "AI service timed out. Please retry.")
                in 500..599 -> ApiResult.Error(serverError ?: "JARVIS AI service is temporarily unavailable.")
                else -> ApiResult.Error(serverError ?: "Request failed (HTTP $httpCode).")
            }
        }
    }
}
