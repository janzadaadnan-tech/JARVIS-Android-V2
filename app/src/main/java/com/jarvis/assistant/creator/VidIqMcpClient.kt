package com.jarvis.assistant.creator

import com.jarvis.assistant.config.JarvisConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * Genuine remote MCP (Model Context Protocol) Streamable-HTTP client compatible with
 * vidIQ's official endpoint: https://mcp.vidiq.com/mcp
 *
 * Supports:
 * - JSON-RPC 2.0 over HTTP POST (`application/json` and SSE `text/event-stream` responses)
 * - `initialize` + `notifications/initialized` + `Mcp-Session-Id` tracking
 * - Dynamic `tools/list` discovery (NEVER invents imaginary tool names)
 * - Safe `tools/call` enforcing read-only mode when authenticated via API key
 * - Optional Cloudflare Worker `/creator/mcp` HTTPS adapter routing
 */
class VidIqMcpClient {

    private val rpcCounter = AtomicInteger(1)

    suspend fun initialize(
        endpointUrl: String,
        bearerToken: String?
    ): McpCallResult {
        val params = JSONObject().apply {
            put("protocolVersion", MCP_PROTOCOL_VERSION)
            put("capabilities", JSONObject())
            put("clientInfo", JSONObject().put("name", "JARVIS-Android").put("version", "3.1"))
        }
        val initRes = sendJsonRpc(endpointUrl, "initialize", params, bearerToken, sessionId = null, isNotification = false)
        if (initRes is McpCallResult.Success) {
            // Send MCP initialized notification (best-effort)
            sendJsonRpc(endpointUrl, "notifications/initialized", JSONObject(), bearerToken, initRes.sessionId, isNotification = true)
        }
        return initRes
    }

    suspend fun listTools(
        endpointUrl: String,
        bearerToken: String?,
        sessionId: String?
    ): Pair<List<McpToolInfo>, String?> {
        val res = sendJsonRpc(endpointUrl, "tools/list", JSONObject(), bearerToken, sessionId, isNotification = false)
        return when (res) {
            is McpCallResult.Success -> parseDiscoveredTools(res.rawJson) to null
            is McpCallResult.Error -> emptyList<McpToolInfo>() to res.message
        }
    }

    suspend fun callTool(
        endpointUrl: String,
        bearerToken: String?,
        sessionId: String?,
        tool: McpToolInfo,
        arguments: JSONObject,
        allowWriteOperations: Boolean
    ): McpCallResult {
        if (tool.isWriteOperation && !allowWriteOperations) {
            return McpCallResult.Error(
                "Blocked: \"${tool.name}\" is a write/edit/publish action. API-key mode is strictly read-only — connect via vidIQ OAuth to authorize mutations."
            )
        }
        val params = JSONObject().apply {
            put("name", tool.name)
            put("arguments", arguments)
        }
        return sendJsonRpc(endpointUrl, "tools/call", params, bearerToken, sessionId, isNotification = false)
    }

    suspend fun sendJsonRpc(
        endpointUrl: String,
        method: String,
        params: JSONObject,
        bearerToken: String?,
        sessionId: String?,
        isNotification: Boolean
    ): McpCallResult = withContext(Dispatchers.IO) {
        val safeUrl = JarvisConfig.normalizeHttpsUrl(endpointUrl)
            ?: return@withContext McpCallResult.Error("Invalid HTTPS MCP endpoint URL.")
        var conn: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                if (!isNotification) put("id", rpcCounter.getAndIncrement())
                put("method", method)
                put("params", params)
            }
            val bytes = payload.toString().toByteArray(Charsets.UTF_8)
            conn = (URL(safeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json, text/event-stream")
                if (!bearerToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
                if (!sessionId.isNullOrBlank()) {
                    setRequestProperty("Mcp-Session-Id", sessionId)
                }
            }
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }

            val code = conn.responseCode
            val returnedSession = conn.getHeaderField("Mcp-Session-Id")?.takeIf { it.isNotBlank() } ?: sessionId
            if (isNotification && code in 200..299) {
                return@withContext McpCallResult.Success(JSONObject(), "ok", returnedSession)
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawText = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code == 401 || code == 403) {
                return@withContext McpCallResult.Error(
                    "vidIQ authorization required or expired (HTTP $code). Reconnect via OAuth or verify your API key.",
                    httpCode = code,
                    isUnauthorized = true
                )
            }
            if (code !in 200..299) {
                val errMsg = runCatching { JSONObject(rawText).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "MCP endpoint returned HTTP $code."
                return@withContext McpCallResult.Error(errMsg, httpCode = code)
            }
            val contentType = conn.contentType.orEmpty()
            val json = parseSseOrJsonResponse(rawText, contentType)
                ?: return@withContext McpCallResult.Error("Unreadable MCP response format from server.")
            val rpcError = json.optJSONObject("error")
            if (rpcError != null) {
                return@withContext McpCallResult.Error(
                    rpcError.optString("message", "MCP JSON-RPC error (${rpcError.optInt("code")})."),
                    httpCode = code
                )
            }
            val summary = extractTextContent(json)
            McpCallResult.Success(json, summary, returnedSession)
        } catch (e: Exception) {
            McpCallResult.Error(e.localizedMessage ?: "Network error contacting MCP endpoint.")
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val MCP_PROTOCOL_VERSION = "2025-03-26"

        fun parseSseOrJsonResponse(rawBody: String, contentType: String): JSONObject? {
            val trimmed = rawBody.trim()
            if (trimmed.isEmpty()) return null
            if (!contentType.contains("text/event-stream", ignoreCase = true) && trimmed.startsWith("{")) {
                return runCatching { JSONObject(trimmed) }.getOrNull()
            }
            // Parse Server-Sent Events (`data: {...}`) picking the last JSON-RPC message containing result/error
            var lastValid: JSONObject? = null
            trimmed.lineSequence().forEach { line ->
                val l = line.trim()
                if (l.startsWith("data:")) {
                    val data = l.removePrefix("data:").trim()
                    if (data.startsWith("{")) {
                        runCatching { JSONObject(data) }.getOrNull()?.let { obj ->
                            lastValid = obj
                        }
                    }
                }
            }
            return lastValid ?: runCatching { JSONObject(trimmed) }.getOrNull()
        }

        fun parseDiscoveredTools(responseJson: JSONObject): List<McpToolInfo> {
            val result = responseJson.optJSONObject("result") ?: return emptyList()
            val toolsArr = result.optJSONArray("tools") ?: return emptyList()
            return buildList {
                for (i in 0 until toolsArr.length()) {
                    val obj = toolsArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty()) continue
                    val desc = obj.optString("description", "").trim()
                    val schema = obj.optJSONObject("inputSchema")?.toString() ?: "{}"
                    add(
                        McpToolInfo(
                            name = name,
                            description = desc,
                            inputSchemaJson = schema,
                            isWriteOperation = isWriteTool(name, desc),
                            category = categorizeTool(name, desc)
                        )
                    )
                }
            }
        }

        fun isWriteTool(name: String, description: String): Boolean {
            val text = "${name.lowercase()} ${description.lowercase()}"
            val writeTerms = listOf(
                "update", "edit", "modify", "publish", "upload", "schedule",
                "delete", "remove", "set_thumbnail", "replace", "write", "post_comment"
            )
            val safeReadOverrides = listOf("balance", "analytics", "search", "list", "get_", "read", "score", "analyze", "research")
            if (safeReadOverrides.any { name.lowercase().startsWith(it) || name.lowercase().endsWith(it) } &&
                !name.lowercase().contains("delete") && !name.lowercase().contains("update") && !name.lowercase().contains("remove")
            ) {
                return false
            }
            return writeTerms.any { text.contains(it) }
        }

        fun categorizeTool(name: String, description: String): McpToolCategory {
            val t = "${name.lowercase()} ${description.lowercase()}"
            return when {
                t.contains("balance") || t.contains("credit") -> McpToolCategory.BALANCE
                t.contains("analytic") || t.contains("growth") || t.contains("watch_time") || t.contains("retention") -> McpToolCategory.ANALYTICS
                t.contains("bookmark") -> McpToolCategory.BOOKMARKS
                t.contains("keyword") || t.contains("search_volume") -> McpToolCategory.KEYWORDS
                t.contains("outlier") || t.contains("competitor") -> McpToolCategory.COMPETITORS
                t.contains("trend") -> McpToolCategory.TRENDING
                t.contains("thumbnail") -> McpToolCategory.THUMBNAIL
                t.contains("comment") -> McpToolCategory.COMMENTS
                t.contains("transcript") || t.contains("caption") -> McpToolCategory.TRANSCRIPT
                t.contains("seo") || t.contains("title") || t.contains("tag") -> McpToolCategory.SEO
                t.contains("idea") -> McpToolCategory.IDEAS
                isWriteTool(name, description) -> McpToolCategory.MUTATION
                else -> McpToolCategory.OTHER
            }
        }

        fun findBestTool(tools: List<McpToolInfo>, category: McpToolCategory): McpToolInfo? =
            tools.firstOrNull { it.category == category }

        fun extractTextContent(responseJson: JSONObject): String {
            val result = responseJson.optJSONObject("result") ?: return responseJson.toString()
            val content = result.optJSONArray("content")
            if (content is JSONArray && content.length() > 0) {
                val texts = (0 until content.length()).mapNotNull { i ->
                    val item = content.optJSONObject(i) ?: return@mapNotNull null
                    item.optString("text").takeIf { it.isNotBlank() }
                }
                if (texts.isNotEmpty()) return texts.joinToString("\n\n")
            }
            return result.toString(2).take(4000)
        }
    }
}
