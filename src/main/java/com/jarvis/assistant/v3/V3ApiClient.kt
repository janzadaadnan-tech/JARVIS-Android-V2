package com.jarvis.assistant.v3

import android.util.Base64
import com.jarvis.assistant.config.JarvisConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class V3HttpResult(
    val ok: Boolean,
    val httpCode: Int,
    val body: String,
    val latencyMs: Long,
    val error: String? = null
)

/**
 * Real HTTPS client for V3 Cloudflare Worker endpoints (/v3/council, /v3/image, /v3/video,
 * /v3/model3d, /v3/status) with strict timeouts, zero hardcoded keys, and honest status reporting.
 * Never fabricates generated images, videos, or 3D meshes when upstream providers are absent.
 */
class V3ApiClient {

    suspend fun postJson(
        workerBaseUrl: String,
        path: String,
        payload: JSONObject,
        timeoutMs: Int = 35_000
    ): V3HttpResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext V3HttpResult(false, 0, "", 0L, "Invalid HTTPS Worker URL.")

        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            val url = URL(safeBase.trimEnd('/') + path)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = JarvisConfig.CONNECT_TIMEOUT_MS
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }
            val bytes = payload.toString().toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            val latency = System.currentTimeMillis() - start
            if (code in 200..299) {
                V3HttpResult(true, code, text, latency)
            } else {
                val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "Backend returned HTTP $code for $path"
                V3HttpResult(false, code, text, latency, msg)
            }
        } catch (e: Exception) {
            V3HttpResult(
                ok = false,
                httpCode = 0,
                body = "",
                latencyMs = System.currentTimeMillis() - start,
                error = e.localizedMessage ?: "Network error contacting $path"
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun getJson(
        workerBaseUrl: String,
        path: String,
        timeoutMs: Int = 12_000
    ): V3HttpResult = withContext(Dispatchers.IO) {
        val safeBase = JarvisConfig.normalizeHttpsUrl(workerBaseUrl)
            ?.let { JarvisConfig.resolveWorkerUrl(it) }
            ?: return@withContext V3HttpResult(false, 0, "", 0L, "Invalid HTTPS Worker URL.")
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            val url = URL(safeBase.trimEnd('/') + path)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = JarvisConfig.CONNECT_TIMEOUT_MS
                readTimeout = timeoutMs
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            val latency = System.currentTimeMillis() - start
            if (code in 200..299) V3HttpResult(true, code, text, latency)
            else V3HttpResult(false, code, text, latency, "HTTP $code from $path")
        } catch (e: Exception) {
            V3HttpResult(false, 0, "", System.currentTimeMillis() - start, e.localizedMessage ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun fetchRouterCapabilities(workerBaseUrl: String): List<RouterProviderStatus> {
        val res = getJson(workerBaseUrl, "/v3/status")
        val json = if (res.ok) runCatching { JSONObject(res.body) }.getOrNull() else null
        val fallbackHealth = if (json == null) getJson(workerBaseUrl, "/health") else null
        val hJson = fallbackHealth?.takeIf { it.ok }?.let { runCatching { JSONObject(it.body) }.getOrNull() }

        val chatProvider = json?.optString("chatProvider")?.ifBlank { null }
            ?: hJson?.optString("provider")?.ifBlank { null } ?: "none"
        val visionOk = json?.optBoolean("visionConfigured", false) ?: hJson?.optBoolean("visionConfigured", false) ?: false
        val ttsOk = json?.optBoolean("ttsConfigured", false) ?: hJson?.optBoolean("ttsConfigured", false) ?: false
        val imgOk = json?.optBoolean("imageConfigured", false) ?: false
        val vidOk = json?.optBoolean("videoConfigured", false) ?: false
        val model3dOk = json?.optBoolean("model3dConfigured", false) ?: false
        val latency = res.latencyMs.takeIf { res.ok } ?: fallbackHealth?.latencyMs ?: 0L

        return listOf(
            RouterProviderStatus(ModelTaskDomain.REASONING, chatProvider, "gemini", chatProvider != "none", latency, note = if (res.ok) "V3 Worker online" else "Deploy Worker v3.0 for full routing"),
            RouterProviderStatus(ModelTaskDomain.CODING, chatProvider, "gemini", chatProvider != "none", latency),
            RouterProviderStatus(ModelTaskDomain.VISION, if (visionOk) "gemini-vision" else "none", "none", visionOk, latency),
            RouterProviderStatus(ModelTaskDomain.VOICE, if (ttsOk) "elevenlabs/azure" else "android-tts", "android-tts", true, latency, note = if (ttsOk) "Cloud TTS active" else "Using Android TTS fallback"),
            RouterProviderStatus(ModelTaskDomain.IMAGE_GEN, if (imgOk) json?.optString("imageProvider", "external") ?: "external" else "not-configured", "none", imgOk, latency, note = if (imgOk) "Ready" else "Requires Worker image API key (HF/OpenAI/Replicate/Imagen)"),
            RouterProviderStatus(ModelTaskDomain.VIDEO_GEN, if (vidOk) json?.optString("videoProvider", "external") ?: "external" else "storyboard-only", "gemini-storyboard", vidOk, latency, note = if (vidOk) "Real render enabled" else "Storyboard/script works; MP4 render requires external API key"),
            RouterProviderStatus(ModelTaskDomain.RESEARCH, "gemini+rss", "rss-fallback", true, latency, note = if (model3dOk) "3D reconstruction key active" else "Real web/RSS active; photo-to-3D cloud key not set")
        )
    }

    suspend fun generateImage(
        workerBaseUrl: String,
        prompt: String,
        style: String,
        aspectRatio: String,
        editSourceBase64: String? = null
    ): GeneratedImageResult {
        val payload = JSONObject().apply {
            put("prompt", prompt)
            put("style", style)
            put("aspectRatio", aspectRatio)
            if (!editSourceBase64.isNullOrBlank()) put("imageBase64", editSourceBase64)
        }
        val res = postJson(workerBaseUrl, "/v3/image", payload, timeoutMs = 45_000)
        if (!res.ok) {
            return GeneratedImageResult(
                prompt = prompt,
                style = style,
                aspectRatio = aspectRatio,
                mimeType = "image/png",
                imageBytes = null,
                provider = "unavailable",
                error = when (res.httpCode) {
                    404 -> "Worker v3.0 /v3/image endpoint is not deployed yet. Deploy worker/index.js v3.0 and add IMAGE_API_KEY (Cloudflare Workers AI / HuggingFace / OpenAI / Replicate)."
                    501 -> res.error ?: "Image provider API key is not configured on the Cloudflare Worker."
                    else -> res.error ?: "Image generation failed."
                }
            )
        }
        return runCatching {
            val obj = JSONObject(res.body)
            val b64 = obj.optString("imageBase64")
            val mime = obj.optString("mimeType", "image/png")
            val provider = obj.optString("provider", "backend")
            if (b64.isBlank()) {
                GeneratedImageResult(prompt = prompt, style = style, aspectRatio = aspectRatio, mimeType = mime, imageBytes = null, provider = provider, error = "Backend returned no image bytes.")
            } else {
                GeneratedImageResult(prompt = prompt, style = style, aspectRatio = aspectRatio, mimeType = mime, imageBytes = Base64.decode(b64, Base64.DEFAULT), provider = provider)
            }
        }.getOrElse {
            GeneratedImageResult(prompt = prompt, style = style, aspectRatio = aspectRatio, mimeType = "image/png", imageBytes = null, provider = "error", error = "Malformed image response.")
        }
    }

    suspend fun requestPhotoTo3D(
        workerBaseUrl: String,
        imageBase64List: List<String>,
        objectName: String
    ): Result<String> {
        val payload = JSONObject().apply {
            put("name", objectName)
            put("images", JSONArray().apply { imageBase64List.forEach { put(it) } })
        }
        val res = postJson(workerBaseUrl, "/v3/model3d", payload, timeoutMs = 60_000)
        if (!res.ok) {
            val msg = when (res.httpCode) {
                404 -> "Worker v3.0 /v3/model3d is not deployed yet. Deploy worker/index.js v3.0 and configure a real 3D reconstruction secret (e.g., MESHY_API_KEY or TRIPO_API_KEY)."
                501 -> res.error ?: "Photo-to-3D reconstruction API key is not configured on the Worker."
                else -> res.error ?: "3D reconstruction request failed."
            }
            return Result.failure(IllegalStateException(msg))
        }
        return Result.success(res.body)
    }

    suspend fun requestVideoRender(
        workerBaseUrl: String,
        prompt: String,
        script: String
    ): Result<String> {
        val payload = JSONObject().apply {
            put("prompt", prompt)
            put("script", script)
        }
        val res = postJson(workerBaseUrl, "/v3/video", payload, timeoutMs = 60_000)
        if (!res.ok) {
            val msg = when (res.httpCode) {
                404 -> "Worker v3.0 /v3/video endpoint not deployed yet. Storyboard/script/subtitles are generated; real MP4 rendering needs VIDEO_API_KEY configured on Cloudflare."
                501 -> res.error ?: "Video rendering provider API key is not configured on Cloudflare Worker."
                else -> res.error ?: "Video generation request failed."
            }
            return Result.failure(IllegalStateException(msg))
        }
        val url = runCatching { JSONObject(res.body).optString("videoUrl") }.getOrNull().orEmpty()
        return if (url.startsWith("https://")) Result.success(url)
        else Result.failure(IllegalStateException("Provider did not return a playable HTTPS video URL."))
    }

    suspend fun pingRoboticsEndpoint(endpointUrl: String): V3HttpResult = withContext(Dispatchers.IO) {
        val safe = JarvisConfig.normalizeHttpsUrl(endpointUrl)
            ?: return@withContext V3HttpResult(false, 0, "", 0L, "HTTPS endpoint required for robotics adapter.")
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(safe).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 6_000
            }
            val code = conn.responseCode
            V3HttpResult(code in 200..299, code, "", System.currentTimeMillis() - start, if (code in 200..299) null else "HTTP $code")
        } catch (e: Exception) {
            V3HttpResult(false, 0, "", System.currentTimeMillis() - start, e.localizedMessage ?: "Unreachable")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun sendRoboticsCommand(endpointUrl: String, command: String): V3HttpResult = withContext(Dispatchers.IO) {
        val safe = JarvisConfig.normalizeHttpsUrl(endpointUrl)
            ?: return@withContext V3HttpResult(false, 0, "", 0L, "HTTPS endpoint required.")
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            val payload = JSONObject().put("command", command).toString().toByteArray(Charsets.UTF_8)
            conn = (URL(safe).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } }.orEmpty()
            V3HttpResult(code in 200..299, code, text, System.currentTimeMillis() - start, if (code in 200..299) null else "HTTP $code")
        } catch (e: Exception) {
            V3HttpResult(false, 0, "", System.currentTimeMillis() - start, e.localizedMessage ?: "Failed")
        } finally {
            conn?.disconnect()
        }
    }
}
