package com.jarvis.assistant.network

import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.diagnostics.DiagnosticsLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import javax.net.ssl.SSLException

sealed class ApiResult {
    data class Success(
        val reply: String,
        val provider: String? = null,
        val model: String? = null,
        val routeReason: String? = null,
        val latencyMs: Long? = null,
        val fallbackFrom: String? = null
    ) : ApiResult()
    data class Error(val message: String, val isOffline: Boolean = false) : ApiResult()
}

data class HealthStatus(
    val reachable: Boolean,
    val chatConfigured: Boolean = false,
    val ttsConfigured: Boolean = false,
    val provider: String = "none",
    val isLegacyHealthFormat: Boolean = false,
    val httpCode: Int = 0,
    val statusLabel: String? = null,
    val errorMessage: String? = null,
    val visionConfigured: Boolean = false,
    val weatherConfigured: Boolean = false,
    val searchConfigured: Boolean = false,
    val workerVersion: String? = null,
    val latencyMs: Long = 0L,
    val providerHealthSummary: String? = null
)

sealed class TtsResult {
    data class Success(
        val audioBytes: ByteArray,
        val voiceSource: String = "elevenlabs-dynamic"
    ) : TtsResult()
    data class Error(val message: String, val notConfigured: Boolean = false) : TtsResult()
}

data class IntelSource(
    val title: String,
    val url: String,
    val publishedAt: String? = null
)

data class WeatherReport(
    val locationLabel: String,
    val temperatureC: Double,
    val feelsLikeC: Double,
    val humidityPercent: Int,
    val windKph: Double,
    val highC: Double?,
    val lowC: Double?,
    val rainChancePercent: Int?,
    val condition: String,
    val sourceUrl: String? = null
)

sealed class VisionResult {
    data class Success(val analysis: String, val model: String? = null) : VisionResult()
    data class Error(val message: String, val endpointMissing: Boolean = false) : VisionResult()
}

sealed class IntelResult {
    data class Weather(val weather: WeatherReport, val summary: String, val sources: List<IntelSource>) : IntelResult()
    data class Search(
        val answer: String,
        val sources: List<IntelSource>,
        val provider: String? = null,
        val cached: Boolean = false,
        val latencyMs: Long? = null
    ) : IntelResult()
    data class Briefing(
        val weather: WeatherReport?,
        val headlines: String,
        val sources: List<IntelSource>,
        val generatedAt: String? = null,
        val weatherError: String? = null,
        val newsError: String? = null
    ) : IntelResult()
    data class Error(val message: String, val endpointMissing: Boolean = false) : IntelResult()
}

class JarvisApiClient {

    suspend fun sendChat(
        workerBaseUrl: String,
        history: List<ChatMessage>,
        memoryContext: String? = null,
        language: String? = null,
        fastVoice: Boolean = false,
        readTimeoutMs: Int = JarvisConfig.READ_TIMEOUT_MS
    ): ApiResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext ApiResult.Error("Invalid backend URL. HTTPS is required.")

        val payload = buildRequestPayload(
            history = history,
            memoryContext = memoryContext,
            language = language,
            stream = false,
            fastVoice = fastVoice
        ) ?: return@withContext ApiResult.Error("No valid messages to send.")
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)

        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(safeBase + JarvisConfig.CHAT_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = JarvisConfig.CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payloadBytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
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

            val parsed = parseResponse(code, bodyText)
            if (parsed is ApiResult.Error) {
                DiagnosticsLog.record("Chat", "HTTP $code: ${parsed.message}")
            }
            parsed
        } catch (e: UnknownHostException) {
            DiagnosticsLog.record("Chat", "[DNS] ${e.localizedMessage ?: "unknown host"}")
            ApiResult.Error(
                "No internet connection or backend host not found [DNS] on /chat.",
                isOffline = true
            )
        } catch (e: ConnectException) {
            DiagnosticsLog.record("Chat", "[Connect] ${e.localizedMessage ?: "refused"}")
            ApiResult.Error(
                "Could not connect to JARVIS backend [Connect] on /chat.",
                isOffline = true
            )
        } catch (e: NoRouteToHostException) {
            DiagnosticsLog.record("Chat", "[NoRoute] ${e.localizedMessage ?: "unreachable"}")
            ApiResult.Error(
                "Network route to JARVIS backend unavailable [NoRoute] on /chat.",
                isOffline = true
            )
        } catch (_: SocketTimeoutException) {
            DiagnosticsLog.record("Chat", "[Timeout] POST /chat exceeded ${readTimeoutMs}ms")
            ApiResult.Error(
                "JARVIS backend timed out [Timeout] waiting for /chat response (${readTimeoutMs / 1000}s). Please tap Retry.",
                isOffline = false
            )
        } catch (e: SSLException) {
            DiagnosticsLog.record("Chat", "[SSL] ${e.localizedMessage ?: "TLS"}")
            ApiResult.Error(
                "Secure SSL connection failed [SSL] (${e.localizedMessage ?: "check phone date & time or proxy"}).",
                isOffline = false
            )
        } catch (e: Exception) {
            DiagnosticsLog.record("Chat", e.localizedMessage ?: e::class.java.simpleName)
            ApiResult.Error(
                "Request to /chat failed: ${e.localizedMessage ?: e::class.java.simpleName}",
                isOffline = false
            )
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Requests a streaming SSE reply from Worker POST /chat (with stream=true & fastVoice=true).
     * Calls [onDelta] immediately as each chunk arrives so the UI and Android TTS can begin
     * responding in ~2–4 seconds instead of waiting for the entire response.
     * Seamlessly falls back to non-stream POST /chat if streaming fails before emitting text.
     */
    suspend fun sendChatStream(
        workerBaseUrl: String,
        history: List<ChatMessage>,
        memoryContext: String? = null,
        language: String? = null,
        fastVoice: Boolean = true,
        onDelta: (String) -> Unit
    ): ApiResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext ApiResult.Error("Invalid backend URL. HTTPS is required.")

        val payload = buildRequestPayload(
            history = history,
            memoryContext = memoryContext,
            language = language,
            stream = true,
            fastVoice = fastVoice
        ) ?: return@withContext ApiResult.Error("No valid messages to send.")
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)

        val startedAtMs = System.currentTimeMillis()
        var emittedAnyDelta = false
        var shouldRetryNonStream = false
        var connection: HttpURLConnection? = null
        val primaryResult: ApiResult = try {
            val endpoint = URL(safeBase + JarvisConfig.CHAT_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = JarvisConfig.CONNECT_TIMEOUT_MS
                readTimeout = JarvisConfig.READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payloadBytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "text/event-stream, application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }

            connection.outputStream.use { output ->
                output.write(payloadBytes)
                output.flush()
            }

            val code = connection.responseCode
            val contentType = connection.contentType?.lowercase().orEmpty()
            if (code in 200..299 && contentType.contains("text/event-stream")) {
                val full = StringBuilder()
                var streamErrorEvent: SseEvent? = null
                var streamCompletionEvent: SseEvent? = null
                BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val event = parseSseDataLine(trimmed) ?: continue
                        if (event.done) streamCompletionEvent = event
                        if (event.error != null) {
                            streamErrorEvent = event
                            break
                        }
                        if (!event.delta.isNullOrEmpty()) {
                            emittedAnyDelta = true
                            full.append(event.delta)
                            onDelta(event.delta)
                        }
                        if (event.done && full.isEmpty() && !event.reply.isNullOrBlank()) {
                            emittedAnyDelta = true
                            full.append(event.reply)
                            onDelta(event.reply)
                        }
                    }
                }
                val finalReply = full.toString().trim()
                when {
                    streamErrorEvent != null -> {
                        val errMsg = formatStreamError(streamErrorEvent!!)
                        DiagnosticsLog.record("ChatStream", "SSE error: $errMsg")
                        shouldRetryNonStream = !emittedAnyDelta
                        ApiResult.Error(errMsg, isOffline = false)
                    }
                    finalReply.isNotEmpty() && streamCompletionEvent?.done == true -> ApiResult.Success(
                        reply = finalReply,
                        provider = streamCompletionEvent!!.provider,
                        model = streamCompletionEvent!!.model,
                        routeReason = streamCompletionEvent!!.routeReason,
                        latencyMs = streamCompletionEvent!!.latencyMs,
                        fallbackFrom = streamCompletionEvent!!.fallbackFrom
                    )
                    finalReply.isNotEmpty() -> {
                        DiagnosticsLog.record("ChatStream", "SSE ended before a completion event")
                        shouldRetryNonStream = !emittedAnyDelta
                        ApiResult.Error("Streaming response ended before completion.", isOffline = false)
                    }
                    else -> {
                        DiagnosticsLog.record("ChatStream", "Empty SSE response")
                        shouldRetryNonStream = true
                        ApiResult.Error("Received an empty streaming response from /chat.", isOffline = false)
                    }
                }
            } else {
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val bodyText = stream?.use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
                }.orEmpty()
                val parsed = parseResponse(code, bodyText)
                if (parsed is ApiResult.Error) {
                    DiagnosticsLog.record("ChatStream", "HTTP $code: ${parsed.message}")
                    if (code in setOf(500, 502, 503, 504)) {
                        shouldRetryNonStream = true
                    }
                }
                parsed
            }
        } catch (e: UnknownHostException) {
            DiagnosticsLog.record("ChatStream", "[DNS] ${e.localizedMessage ?: "unknown host"}")
            ApiResult.Error(
                "No internet connection or backend host not found [DNS] on /chat.",
                isOffline = true
            )
        } catch (e: ConnectException) {
            DiagnosticsLog.record("ChatStream", "[Connect] ${e.localizedMessage ?: "refused"}")
            ApiResult.Error(
                "Could not connect to JARVIS backend [Connect] on /chat.",
                isOffline = true
            )
        } catch (e: NoRouteToHostException) {
            DiagnosticsLog.record("ChatStream", "[NoRoute] ${e.localizedMessage ?: "unreachable"}")
            ApiResult.Error(
                "Network route to JARVIS backend unavailable [NoRoute] on /chat.",
                isOffline = true
            )
        } catch (_: SocketTimeoutException) {
            DiagnosticsLog.record("ChatStream", "[Timeout] SSE /chat exceeded ${JarvisConfig.READ_TIMEOUT_MS}ms")
            shouldRetryNonStream = !emittedAnyDelta
            ApiResult.Error(
                "JARVIS backend timed out [Timeout] waiting for /chat stream (${JarvisConfig.READ_TIMEOUT_MS / 1000}s). Please tap Retry.",
                isOffline = false
            )
        } catch (e: SSLException) {
            DiagnosticsLog.record("ChatStream", "[SSL] ${e.localizedMessage ?: "TLS"}")
            ApiResult.Error(
                "Secure SSL connection failed [SSL] (${e.localizedMessage ?: "check phone date & time or proxy"}).",
                isOffline = false
            )
        } catch (e: Exception) {
            DiagnosticsLog.record("ChatStream", e.localizedMessage ?: e::class.java.simpleName)
            ApiResult.Error(
                "Request to /chat failed: ${e.localizedMessage ?: e::class.java.simpleName}",
                isOffline = false
            )
        } finally {
            connection?.disconnect()
        }

        if (primaryResult is ApiResult.Success || emittedAnyDelta || !shouldRetryNonStream) {
            return@withContext primaryResult
        }

        val elapsedMs = System.currentTimeMillis() - startedAtMs
        if (elapsedMs < 15_000L) {
            delay(400L)
        }
        val fallbackTimeoutMs = if (elapsedMs < 15_000L) 18_000 else 12_000
        DiagnosticsLog.record("ChatStream", "Retrying once via non-stream POST /chat (${fallbackTimeoutMs}ms)")
        val fallbackResult = sendChat(
            workerBaseUrl = safeBase,
            history = history,
            memoryContext = memoryContext,
            language = language,
            fastVoice = fastVoice,
            readTimeoutMs = fallbackTimeoutMs
        )
        if (fallbackResult is ApiResult.Success) {
            return@withContext fallbackResult
        }
        val primaryErr = primaryResult as ApiResult.Error
        val fallbackErr = fallbackResult as ApiResult.Error
        // Preserve upstream HTTP/model diagnostics if the non-stream retry only hit a timeout.
        return@withContext if (
            !fallbackErr.isOffline &&
            fallbackErr.message.contains("[Timeout]") &&
            !primaryErr.message.contains("[Timeout]")
        ) {
            primaryErr
        } else {
            fallbackErr
        }
    }

    suspend fun synthesizeSpeech(
        workerBaseUrl: String,
        text: String,
        languageCode: String,
        voiceStyle: String = "professional"
    ): TtsResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext TtsResult.Error("Invalid backend URL. HTTPS is required.")

        val payload = buildTtsPayload(text, languageCode, voiceStyle)
            ?: return@withContext TtsResult.Error("No text available for voice synthesis.")
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)

        var connection: HttpURLConnection? = null
        try {
            val endpoint = URL(safeBase + JarvisConfig.TTS_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = JarvisConfig.TTS_CONNECT_TIMEOUT_MS
                readTimeout = JarvisConfig.TTS_READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payloadBytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "audio/mpeg")
                setRequestProperty("User-Agent", USER_AGENT)
            }

            connection.outputStream.use { output ->
                output.write(payloadBytes)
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
                val voiceSource = connection.getHeaderField("X-Voice-Source")
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "elevenlabs-dynamic"
                return@withContext when {
                    bytes.isEmpty() -> TtsResult.Error("Received empty audio from ElevenLabs Worker endpoint.")
                    looksLikeJson || (!contentType.contains("audio/") && !looksLikeMp3) ->
                        TtsResult.Error("Backend returned unexpected data instead of MP3 audio. Make sure the latest worker/index.js is deployed.")
                    else -> {
                        DiagnosticsLog.record("TTS", "Synthesized ${bytes.size} bytes via $voiceSource")
                        TtsResult.Success(bytes, voiceSource)
                    }
                }
            }

            val errorText = connection.errorStream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            val parsedError = parseTtsError(code, errorText)
            DiagnosticsLog.record("TTS", "HTTP $code: ${parsedError.message}")
            parsedError
        } catch (_: UnknownHostException) {
            TtsResult.Error("Offline — cannot reach ElevenLabs voice endpoint.")
        } catch (_: SocketTimeoutException) {
            TtsResult.Error("ElevenLabs voice synthesis timed out.")
        } catch (e: SSLException) {
            TtsResult.Error("Secure SSL error reaching voice endpoint (${e.localizedMessage ?: "TLS error"}). ")
        } catch (e: Exception) {
            TtsResult.Error("Could not synthesize ElevenLabs voice: ${e.localizedMessage ?: "Network error"}")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun checkHealth(workerBaseUrl: String): Boolean = checkHealthDetailed(workerBaseUrl).reachable

    suspend fun checkHealthDetailed(workerBaseUrl: String): HealthStatus = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext HealthStatus(
                reachable = false,
                errorMessage = "Invalid backend URL. HTTPS is required."
            )
        var connection: HttpURLConnection? = null
        val startedAt = System.currentTimeMillis()
        try {
            val endpoint = URL(safeBase + JarvisConfig.HEALTH_ENDPOINT)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            parseHealthResponse(code, body).copy(latencyMs = latency)
        } catch (_: UnknownHostException) {
            DiagnosticsLog.record("Health", "DNS lookup failed")
            HealthStatus(
                reachable = false,
                errorMessage = "DNS lookup failed — check your internet connection or Worker URL."
            )
        } catch (_: ConnectException) {
            DiagnosticsLog.record("Health", "Connection failed")
            HealthStatus(
                reachable = false,
                errorMessage = "Could not connect to backend server. Check your internet connection."
            )
        } catch (_: NoRouteToHostException) {
            DiagnosticsLog.record("Health", "No route to host")
            HealthStatus(
                reachable = false,
                errorMessage = "No network route to backend server. Check Wi-Fi, mobile data, or VPN."
            )
        } catch (_: SocketTimeoutException) {
            DiagnosticsLog.record("Health", "Health check timed out")
            HealthStatus(
                reachable = false,
                errorMessage = "Connection timed out waiting for /health response."
            )
        } catch (e: SSLException) {
            DiagnosticsLog.record("Health", "SSL error: ${e.localizedMessage ?: "TLS"}")
            HealthStatus(
                reachable = false,
                errorMessage = "SSL handshake failed (${e.localizedMessage ?: "verify phone date & time"})."
            )
        } catch (e: Exception) {
            DiagnosticsLog.record("Health", e.localizedMessage ?: e::class.java.simpleName)
            HealthStatus(
                reachable = false,
                errorMessage = "Connection check failed: ${e.localizedMessage ?: e::class.java.simpleName}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun analyzeVision(
        workerBaseUrl: String,
        imageBase64: String,
        mimeType: String = "image/jpeg",
        prompt: String = "Describe what you see clearly and concisely.",
        source: String = "camera"
    ): VisionResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext VisionResult.Error("Invalid backend URL. HTTPS is required.")

        if (imageBase64.isBlank()) {
            return@withContext VisionResult.Error("No image data captured to analyze.")
        }
        if (imageBase64.length > JarvisConfig.MAX_VISION_BASE64_CHARS) {
            return@withContext VisionResult.Error("Captured image is too large for vision analysis.")
        }

        val payload = JSONObject().apply {
            put("imageBase64", imageBase64)
            put("mimeType", mimeType)
            put("prompt", prompt.trim().take(1_200))
            put("source", if (source == "screen") "screen" else "camera")
        }.toString()

        val (code, body, err) = postJson(
            url = safeBase + JarvisConfig.VISION_ENDPOINT,
            payload = payload,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 45_000,
            component = "Vision"
        )
        if (err != null) return@withContext VisionResult.Error(err)
        parseVisionResponse(code, body)
    }

    suspend fun fetchWeather(
        workerBaseUrl: String,
        city: String
    ): IntelResult = withContext(Dispatchers.IO) {
        val safeCity = city.trim().take(80)
        if (safeCity.isEmpty()) {
            return@withContext IntelResult.Error("Enter a city name first for live weather.")
        }
        val payload = JSONObject().apply {
            put("mode", "weather")
            put("location", safeCity)
        }.toString()
        executeIntelPost(workerBaseUrl, payload, "weather")
    }

    suspend fun runLiveSearch(
        workerBaseUrl: String,
        query: String
    ): IntelResult = withContext(Dispatchers.IO) {
        val safeQuery = query.trim().take(400)
        if (safeQuery.isEmpty()) {
            return@withContext IntelResult.Error("Enter a search question first.")
        }
        val payload = JSONObject().apply {
            put("mode", "search")
            put("query", safeQuery)
        }.toString()
        executeIntelPost(workerBaseUrl, payload, "search")
    }

    suspend fun fetchDailyBriefing(
        workerBaseUrl: String,
        city: String? = null,
        topic: String = "world and technology news"
    ): IntelResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("mode", "briefing")
            if (!city.isNullOrBlank()) put("location", city.trim().take(80))
            put("query", topic.trim().take(160))
        }.toString()
        executeIntelPost(workerBaseUrl, payload, "briefing")
    }

    private fun executeIntelPost(workerBaseUrl: String, payload: String, mode: String): IntelResult {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return IntelResult.Error("Invalid backend URL. HTTPS is required.")
        val (code, body, err) = postJson(
            url = safeBase + JarvisConfig.INTEL_ENDPOINT,
            payload = payload,
            connectTimeoutMs = 15_000,
            readTimeoutMs = 40_000,
            component = "Intel:$mode"
        )
        if (err != null) return IntelResult.Error(err)
        return parseIntelResponse(mode, code, body)
    }

    private fun postJson(
        url: String,
        payload: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        component: String
    ): Triple<Int, String, String?> {
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)
        var connection: HttpURLConnection? = null
        return try {
            val endpoint = URL(url)
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payloadBytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            connection.outputStream.use { output ->
                output.write(payloadBytes)
                output.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            Triple(code, body, null)
        } catch (_: UnknownHostException) {
            DiagnosticsLog.record(component, "Offline / DNS lookup failed")
            Triple(0, "", "No internet connection or backend unreachable.")
        } catch (_: ConnectException) {
            DiagnosticsLog.record(component, "Connection refused")
            Triple(0, "", "Could not connect to JARVIS backend.")
        } catch (_: NoRouteToHostException) {
            DiagnosticsLog.record(component, "No route to host")
            Triple(0, "", "Network route to JARVIS backend unavailable.")
        } catch (_: SocketTimeoutException) {
            DiagnosticsLog.record(component, "Request timed out")
            Triple(0, "", "JARVIS backend timed out. Please retry.")
        } catch (e: SSLException) {
            DiagnosticsLog.record(component, "SSL error: ${e.localizedMessage ?: "TLS"}")
            Triple(0, "", "Secure SSL connection failed (${e.localizedMessage ?: "TLS error"}). ")
        } catch (e: Exception) {
            DiagnosticsLog.record(component, e.localizedMessage ?: e::class.java.simpleName)
            Triple(0, "", "Request failed: ${e.localizedMessage ?: "Network error"}")
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val USER_AGENT = "JARVIS-Android-V2"

        internal data class SseEvent(
            val delta: String? = null,
            val reply: String? = null,
            val error: String? = null,
            val done: Boolean = false,
            val status: Int? = null,
            val model: String? = null,
            val provider: String? = null,
            val routeReason: String? = null,
            val latencyMs: Long? = null,
            val fallbackFrom: String? = null
        )

        internal fun parseSseDataLine(line: String): SseEvent? {
            val raw = line.trim().removePrefix("data:").trim()
            if (raw.isEmpty()) return null
            if (raw == "[DONE]") return SseEvent(done = true)
            val json = try {
                JSONObject(raw)
            } catch (_: Exception) {
                return null
            }
            val provider = json.takeIf { !it.isNull("provider") }
                ?.optString("provider")?.trim()?.takeIf { it.isNotEmpty() }
            val routeReason = json.takeIf { !it.isNull("routeReason") }
                ?.optString("routeReason")?.trim()?.takeIf { it.isNotEmpty() }
            val latencyMs = json.takeIf { it.has("latencyMs") && !it.isNull("latencyMs") }
                ?.optLong("latencyMs", -1L)?.takeIf { it >= 0L }
            val fallbackFrom = json.takeIf { !it.isNull("fallbackFrom") }
                ?.optString("fallbackFrom")?.trim()?.takeIf { it.isNotEmpty() }
            val model = json.takeIf { !it.isNull("model") }
                ?.optString("model")?.trim()?.takeIf { it.isNotEmpty() }
            val err = json.takeIf { !it.isNull("error") }
                ?.optString("error")?.trim()?.takeIf { it.isNotEmpty() }
            if (err != null) {
                val status = json.takeIf { it.has("status") && !it.isNull("status") }
                    ?.optInt("status", 0)?.takeIf { it > 0 }
                    ?: json.takeIf { it.has("upstreamStatus") && !it.isNull("upstreamStatus") }
                        ?.optInt("upstreamStatus", 0)?.takeIf { it > 0 }
                return SseEvent(
                    error = err,
                    done = true,
                    status = status,
                    model = model,
                    provider = provider,
                    routeReason = routeReason,
                    latencyMs = latencyMs,
                    fallbackFrom = fallbackFrom
                )
            }
            val delta = json.takeIf { !it.isNull("delta") }?.optString("delta")?.takeIf { it.isNotEmpty() }
            val reply = json.takeIf { !it.isNull("reply") }?.optString("reply")?.trim()?.takeIf { it.isNotEmpty() }
            return SseEvent(
                delta = delta,
                reply = reply,
                done = json.optBoolean("done", false),
                model = model,
                provider = provider,
                routeReason = routeReason,
                latencyMs = latencyMs,
                fallbackFrom = fallbackFrom
            )
        }

        internal fun formatStreamError(event: SseEvent): String {
            val base = event.error?.trim().orEmpty().ifEmpty { "AI streaming failed." }
            return formatUpstreamErrorMessage(
                serverError = base,
                httpCode = null,
                upstreamStatus = event.status,
                model = event.model
            )
        }

        private fun formatUpstreamErrorMessage(
            serverError: String?,
            httpCode: Int?,
            upstreamStatus: Int?,
            model: String?
        ): String {
            val base = serverError?.trim()?.takeIf { it.isNotEmpty() }
            val modelSuffix = model?.takeIf { it.isNotBlank() && (base == null || !base.contains(it)) }
                ?.let { " [$it]" }
                .orEmpty()
            val codeTag = when {
                httpCode != null && upstreamStatus != null && upstreamStatus != httpCode ->
                    "HTTP $httpCode • upstream $upstreamStatus"
                upstreamStatus != null -> "upstream HTTP $upstreamStatus"
                httpCode != null -> "HTTP $httpCode"
                else -> null
            }
            return when {
                httpCode == 401 -> base ?: "Backend authentication required (HTTP 401)."
                httpCode == 404 -> base ?: "Chat endpoint (/chat) not found on the backend (HTTP 404)."
                upstreamStatus == 404 ->
                    "AI model was not found (upstream 404)$modelSuffix. Update GEMINI_MODEL on your Cloudflare Worker or deploy the latest worker/index.js."
                upstreamStatus == 401 || upstreamStatus == 403 ->
                    "AI provider rejected credentials (upstream $upstreamStatus)$modelSuffix. Verify your Worker API key secret."
                upstreamStatus == 429 ->
                    if (base != null) {
                        if (base.contains("429")) "$base$modelSuffix" else "$base ($codeTag)$modelSuffix"
                    } else {
                        "AI provider is rate limited ($codeTag)$modelSuffix. Please wait a moment and retry."
                    }
                httpCode == 429 ->
                    base ?: "Rate limit reached. Please wait a moment and retry."
                upstreamStatus == 503 -> {
                    val hint = if (base != null && base.contains("overload", ignoreCase = true)) "" else " — Gemini model temporarily overloaded"
                    val core = base ?: "AI service temporarily unavailable"
                    if (core.contains("503") && core.contains("overload", ignoreCase = true)) {
                        "$core$modelSuffix"
                    } else {
                        "$core ($codeTag$hint)$modelSuffix. Please retry shortly."
                    }
                }
                httpCode == 504 || upstreamStatus == 504 ->
                    if (base != null) {
                        if (base.contains("504")) "$base$modelSuffix" else "$base ($codeTag)$modelSuffix"
                    } else {
                        "AI service timed out${codeTag?.let { " ($it)" }.orEmpty()}$modelSuffix. Please retry."
                    }
                upstreamStatus != null && upstreamStatus >= 500 -> {
                    val core = base ?: "JARVIS AI service is temporarily unavailable"
                    if (core.contains(upstreamStatus.toString())) "$core$modelSuffix" else "$core ($codeTag)$modelSuffix"
                }
                httpCode != null && httpCode in 500..599 -> {
                    val core = base ?: "JARVIS AI service is temporarily unavailable"
                    if (core.contains(httpCode.toString())) "$core$modelSuffix" else "$core (HTTP $httpCode)$modelSuffix"
                }
                else -> base ?: "Request failed${httpCode?.let { " (HTTP $it)" }.orEmpty()}."
            }
        }

        internal fun buildRequestPayload(
            history: List<ChatMessage>,
            memoryContext: String?,
            language: String? = null,
            stream: Boolean = false,
            fastVoice: Boolean = false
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
                val safeLang = language?.trim()?.lowercase()?.takeIf {
                    it in setOf("en", "ur", "hi", "roman-ur", "auto")
                }
                if (safeLang != null) {
                    put("language", safeLang)
                }
                if (stream) {
                    put("stream", true)
                }
                if (fastVoice) {
                    put("fastVoice", true)
                }
            }.toString()
        }

        internal fun buildTtsPayload(
            text: String,
            languageCode: String,
            voiceStyle: String = "professional"
        ): String? {
            val clean = text.trim().take(JarvisConfig.MAX_TTS_TEXT_LENGTH)
            if (clean.isEmpty()) return null
            val shortLang = languageCode.trim().take(2).lowercase()
            val normalizedStyle = voiceStyle.trim().lowercase()
                .takeIf { it in setOf("calm", "friendly", "professional", "serious") }
                ?: "professional"
            return JSONObject().apply {
                put("text", clean)
                if (shortLang in setOf("en", "ur", "hi")) {
                    put("languageCode", shortLang)
                }
                put("voiceStyle", normalizedStyle)
            }.toString()
        }

        internal fun parseHealthResponse(httpCode: Int, bodyText: String): HealthStatus {
            if (httpCode !in 200..299) {
                val serverError = try {
                    if (bodyText.isNotBlank()) {
                        val json = JSONObject(bodyText)
                        if (!json.isNull("error")) json.optString("error").trim().takeIf { it.isNotEmpty() } else null
                    } else null
                } catch (_: Exception) {
                    null
                }
                return HealthStatus(
                    reachable = false,
                    httpCode = httpCode,
                    errorMessage = serverError ?: "Backend /health returned HTTP $httpCode."
                )
            }
            return try {
                val json = if (bodyText.isNotBlank()) JSONObject(bodyText) else null
                val hasModernSchema = json != null && json.has("ttsConfigured") && json.has("configured")
                val providerValue = if (json != null && !json.isNull("provider")) {
                    json.optString("provider", "none").takeIf { it.isNotBlank() } ?: "none"
                } else {
                    "none"
                }
                val statusLabel = if (json != null && !json.isNull("status")) {
                    json.optString("status").trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                val versionValue = if (json != null && !json.isNull("version")) {
                    json.optString("version").trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                val providerHealthSummary = json?.optJSONObject("lastObservedProviderHealth")?.let { health ->
                    val entries = mutableListOf<String>()
                    val keys = mutableListOf<String>()
                    val iterator = health.keys()
                    while (iterator.hasNext()) keys.add(iterator.next())
                    keys.sortBy { key -> when (key) { "groq" -> 0; "gemini" -> 1; else -> 2 } }
                    keys.forEach { key ->
                        val status = health.optJSONObject(key)?.optString("status")?.takeIf { it.isNotBlank() } ?: "unknown"
                        entries.add("$key: $status")
                    }
                    entries.joinToString(" · ").takeIf { it.isNotBlank() }
                }
                HealthStatus(
                    reachable = true,
                    chatConfigured = json?.optBoolean("configured", true) ?: true,
                    ttsConfigured = json?.optBoolean("ttsConfigured", false) ?: false,
                    provider = providerValue,
                    isLegacyHealthFormat = !hasModernSchema,
                    httpCode = httpCode,
                    statusLabel = statusLabel,
                    visionConfigured = json?.optBoolean("visionConfigured", false) ?: false,
                    weatherConfigured = json?.optBoolean("weatherConfigured", false) ?: false,
                    searchConfigured = json?.optBoolean("searchConfigured", false) ?: false,
                    workerVersion = versionValue,
                    providerHealthSummary = providerHealthSummary
                )
            } catch (_: Exception) {
                HealthStatus(
                    reachable = true,
                    chatConfigured = true,
                    ttsConfigured = false,
                    provider = "none",
                    isLegacyHealthFormat = true,
                    httpCode = httpCode
                )
            }
        }

        internal fun parseVisionResponse(httpCode: Int, bodyText: String): VisionResult {
            val json = try {
                if (bodyText.isNotBlank()) JSONObject(bodyText) else null
            } catch (_: Exception) {
                null
            }
            if (httpCode == 404) {
                return VisionResult.Error(
                    "Deploy the latest worker/index.js to enable /vision camera & screen understanding.",
                    endpointMissing = true
                )
            }
            if (httpCode !in 200..299) {
                val err = json?.takeIf { !it.isNull("error") }?.optString("error")?.trim()?.takeIf { it.isNotEmpty() }
                return VisionResult.Error(err ?: "Vision analysis failed (HTTP $httpCode).")
            }
            val reply = json?.takeIf { !it.isNull("reply") }?.optString("reply")?.trim().orEmpty()
            if (reply.isEmpty()) {
                return VisionResult.Error("Vision backend returned an empty analysis.")
            }
            val model = json?.takeIf { !it.isNull("model") }?.optString("model")?.trim()?.takeIf { it.isNotEmpty() }
            return VisionResult.Success(reply, model)
        }

        internal fun parseIntelResponse(mode: String, httpCode: Int, bodyText: String): IntelResult {
            val json = try {
                if (bodyText.isNotBlank()) JSONObject(bodyText) else null
            } catch (_: Exception) {
                null
            }
            if (httpCode == 404) {
                return IntelResult.Error(
                    "Deploy the latest worker/index.js to enable live /intel weather, search & briefing.",
                    endpointMissing = true
                )
            }
            if (httpCode !in 200..299) {
                val err = json?.takeIf { !it.isNull("error") }?.optString("error")?.trim()?.takeIf { it.isNotEmpty() }
                return IntelResult.Error(err ?: "Live intelligence request failed (HTTP $httpCode).")
            }
            if (json == null) {
                return IntelResult.Error("Received empty intelligence response.")
            }

            val sources = parseSources(json.optJSONArray("sources"))
            return when (mode) {
                "weather" -> {
                    val weatherObj = json.optJSONObject("weather")
                        ?: return IntelResult.Error("Weather data missing from response.")
                    val report = parseWeatherObject(weatherObj)
                        ?: return IntelResult.Error("Incomplete weather data returned.")
                    val summary = json.optString("reply").trim().ifEmpty {
                        "${report.locationLabel}: ${report.temperatureC}°C, ${report.condition}"
                    }
                    IntelResult.Weather(report, summary, sources)
                }
                "briefing" -> {
                    val weather = json.optJSONObject("weather")?.let { parseWeatherObject(it) }
                    val headlines = json.takeIf { !it.isNull("headlines") }?.optString("headlines")?.trim().orEmpty()
                        .ifEmpty { json.takeIf { !it.isNull("news") }?.optString("news")?.trim().orEmpty() }
                        .ifEmpty { json.takeIf { !it.isNull("reply") }?.optString("reply")?.trim().orEmpty() }
                    val generatedAt = json.takeIf { !it.isNull("generatedAt") }
                        ?.optString("generatedAt")?.trim()?.takeIf { it.isNotEmpty() }
                    val weatherError = json.takeIf { !it.isNull("weatherError") }
                        ?.optString("weatherError")?.trim()?.takeIf { it.isNotEmpty() }
                    val newsError = json.takeIf { !it.isNull("newsError") }
                        ?.optString("newsError")?.trim()?.takeIf { it.isNotEmpty() }
                    IntelResult.Briefing(weather, headlines, sources, generatedAt, weatherError, newsError)
                }
                else -> {
                    val answer = json.optString("reply").trim()
                    if (answer.isEmpty()) {
                        IntelResult.Error("Live search returned an empty answer.")
                    } else {
                        val provider = json.optString("searchProvider").trim().takeIf { it.isNotEmpty() && it != "null" }
                        val cached = json.optBoolean("cached", false)
                        val latency = json.takeIf { it.has("latencyMs") && !it.isNull("latencyMs") }
                            ?.optLong("latencyMs", -1L)?.takeIf { it >= 0L }
                        IntelResult.Search(answer, sources, provider, cached, latency)
                    }
                }
            }
        }

        private fun parseSources(array: JSONArray?): List<IntelSource> {
            if (array == null) return emptyList()
            val out = mutableListOf<IntelSource>()
            val seen = mutableSetOf<String>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (!url.startsWith("https://", ignoreCase = true)) continue
                if (!seen.add(url.lowercase())) continue
                val title = obj.optString("title").trim().ifEmpty { url }
                val publishedAt = obj.takeIf { !it.isNull("publishedAt") }
                    ?.optString("publishedAt")?.trim()?.takeIf { it.isNotEmpty() }
                out.add(IntelSource(title = title.take(120), url = url, publishedAt = publishedAt))
            }
            return out
        }

        private fun parseWeatherObject(obj: JSONObject): WeatherReport? {
            val location = obj.optString("location").trim()
            if (location.isEmpty() || !obj.has("temperatureC")) return null
            val sourceUrl = (obj.takeIf { !it.isNull("sourceUrl") }?.optString("sourceUrl")
                ?: obj.takeIf { !it.isNull("source") }?.optString("source"))
                ?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
            return WeatherReport(
                locationLabel = location,
                temperatureC = obj.optDouble("temperatureC", 0.0),
                feelsLikeC = obj.optDouble("feelsLikeC", obj.optDouble("temperatureC", 0.0)),
                humidityPercent = obj.optInt("humidityPercent", 0),
                windKph = obj.optDouble("windKph", 0.0),
                highC = if (obj.has("highC") && !obj.isNull("highC")) obj.optDouble("highC") else null,
                lowC = if (obj.has("lowC") && !obj.isNull("lowC")) obj.optDouble("lowC") else null,
                rainChancePercent = if (obj.has("rainChancePercent") && !obj.isNull("rainChancePercent")) obj.optInt("rainChancePercent") else null,
                condition = obj.optString("condition").trim().ifEmpty { "Unknown" },
                sourceUrl = sourceUrl
            )
        }

        internal fun parseTtsError(httpCode: Int, bodyText: String): TtsResult.Error {
            val json = try {
                if (bodyText.isNotBlank()) JSONObject(bodyText) else null
            } catch (_: Exception) {
                null
            }
            val serverMsg = if (json != null && !json.isNull("error")) {
                json.optString("error").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val upstreamStatus = if (json != null && json.has("status") && !json.isNull("status")) {
                json.optInt("status", 0).takeIf { it > 0 }
            } else {
                null
            }
            val errorCode = if (json != null && !json.isNull("code")) {
                json.optString("code").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            return when {
                httpCode == 404 -> TtsResult.Error(
                    "Your Cloudflare Worker doesn't have the /tts endpoint deployed yet — using Android TTS fallback.",
                    notConfigured = true
                )
                httpCode == 503 -> TtsResult.Error(
                    serverMsg ?: "ElevenLabs dynamic TTS isn't configured on the Worker yet — using Android TTS fallback.",
                    notConfigured = true
                )
                errorCode == "api_key_id_used_as_api_key" -> TtsResult.Error(
                    "Cloudflare secret ELEVENLABS_API_KEY holds an API key ID instead of an 'sk_' API key secret — using Android TTS fallback.",
                    notConfigured = true
                )
                httpCode == 401 || httpCode == 403 || upstreamStatus == 401 || upstreamStatus == 403 -> TtsResult.Error(
                    serverMsg ?: "ElevenLabs API key was rejected or lacks text-to-speech permission — using Android TTS fallback.",
                    notConfigured = true
                )
                httpCode == 402 || upstreamStatus == 402 -> {
                    val msg = when {
                        serverMsg == null ->
                            "ElevenLabs quota exhausted / paid plan required (HTTP 402) — using instant Android TTS fallback."
                        serverMsg.contains("402") -> serverMsg
                        else -> "ElevenLabs HTTP 402: $serverMsg"
                    }
                    TtsResult.Error(msg, notConfigured = true)
                }
                httpCode == 429 || upstreamStatus == 429 -> TtsResult.Error(
                    serverMsg ?: "ElevenLabs rate limit reached — using Android TTS fallback."
                )
                httpCode == 504 -> TtsResult.Error(
                    serverMsg ?: "ElevenLabs TTS timed out — using Android TTS fallback."
                )
                else -> TtsResult.Error(
                    serverMsg ?: "ElevenLabs TTS failed (HTTP $httpCode) — using Android TTS fallback."
                )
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
                val embeddedError = if (json != null && !json.isNull("error")) {
                    json.optString("error").trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                return when {
                    reply.isNotEmpty() -> ApiResult.Success(
                        reply = reply,
                        provider = json?.optString("provider")?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
                        model = json?.optString("model")?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
                        routeReason = json?.optString("routeReason")?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
                        latencyMs = json?.takeIf { it.has("latencyMs") && !it.isNull("latencyMs") }
                            ?.optLong("latencyMs", -1L)?.takeIf { it >= 0L },
                        fallbackFrom = json?.optString("fallbackFrom")?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                    )
                    embeddedError != null -> ApiResult.Error(embeddedError)
                    else -> ApiResult.Error("Received an empty response from JARVIS backend.")
                }
            }

            val serverError = if (json != null && !json.isNull("error")) {
                json.optString("error").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val upstreamStatus = if (json != null && json.has("status") && !json.isNull("status")) {
                json.optInt("status", 0).takeIf { it > 0 }
            } else if (json != null && json.has("upstreamStatus") && !json.isNull("upstreamStatus")) {
                json.optInt("upstreamStatus", 0).takeIf { it > 0 }
            } else {
                null
            }
            val model = if (json != null && !json.isNull("model")) {
                json.optString("model").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            return ApiResult.Error(
                message = formatUpstreamErrorMessage(
                    serverError = serverError,
                    httpCode = httpCode,
                    upstreamStatus = upstreamStatus,
                    model = model
                ),
                isOffline = false
            )
        }
    }
}
