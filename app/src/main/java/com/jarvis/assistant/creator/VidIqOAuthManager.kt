package com.jarvis.assistant.creator

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Real OAuth 2.0 + PKCE (S256) discovery, Dynamic Client Registration (RFC 7591),
 * authorization URL builder, and token exchange / refresh manager for vidIQ's
 * official remote MCP server (`https://mcp.vidiq.com/mcp`).
 */
object VidIqOAuthManager {

    private val secureRandom = SecureRandom()
    private val ALLOWED_OAUTH_HOST_SUFFIXES = listOf("vidiq.com")

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return base64UrlNoPad(bytes)
    }

    fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPad(digest)
    }

    fun generateState(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return base64UrlNoPad(bytes)
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    fun isAllowedHttpsEndpoint(rawUrl: String): Boolean {
        val parsed = runCatching { URL(rawUrl) }.getOrNull() ?: return false
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host.lowercase()
        return ALLOWED_OAUTH_HOST_SUFFIXES.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }

    fun buildAuthorizationUrl(
        metadata: OAuthMetadata,
        clientId: String,
        redirectUri: String,
        codeChallenge: String,
        state: String,
        scope: String = metadata.scopesSupported.joinToString(" ").ifBlank { "openid profile" }
    ): String {
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        val sep = if (metadata.authorizationEndpoint.contains("?")) "&" else "?"
        return buildString {
            append(metadata.authorizationEndpoint)
            append(sep)
            append("response_type=code")
            append("&client_id=").append(enc(clientId))
            append("&redirect_uri=").append(enc(redirectUri))
            append("&code_challenge=").append(enc(codeChallenge))
            append("&code_challenge_method=S256")
            append("&state=").append(enc(state))
            if (scope.isNotBlank()) append("&scope=").append(enc(scope))
        }
    }

    /**
     * Discovers OAuth 2.0 metadata using RFC 9728 (`oauth-protected-resource`) and
     * RFC 8414 (`oauth-authorization-server`) on the official vidIQ MCP host.
     */
    suspend fun discoverOAuthMetadata(mcpServerUrl: String = VidIqSessionStatus.OFFICIAL_VIDIQ_MCP_URL): Result<OAuthMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = URL(mcpServerUrl)
                val origin = "${base.protocol}://${base.host}"
                val resourceMetaUrl = "$origin/.well-known/oauth-protected-resource"
                val authServerOrigin = runCatching {
                    val resText = httpGet(resourceMetaUrl)
                    val resJson = JSONObject(resText)
                    val arr = resJson.optJSONArray("authorization_servers")
                    arr?.optString(0)?.takeIf { it.startsWith("https://") } ?: origin
                }.getOrDefault(origin).trimEnd('/')

                val authMetaUrl = "$authServerOrigin/.well-known/oauth-authorization-server"
                val authText = runCatching { httpGet(authMetaUrl) }
                    .getOrElse { httpGet("$authServerOrigin/.well-known/openid-configuration") }
                parseOAuthMetadata(authText, authServerOrigin)
            }
        }

    fun parseOAuthMetadata(rawJson: String, fallbackIssuer: String): OAuthMetadata {
        val json = JSONObject(rawJson)
        val authEp = json.optString("authorization_endpoint")
        val tokenEp = json.optString("token_endpoint")
        require(authEp.startsWith("https://") && tokenEp.startsWith("https://")) {
            "OAuth metadata missing HTTPS authorization_endpoint or token_endpoint."
        }
        val scopes = buildList {
            val arr = json.optJSONArray("scopes_supported")
            if (arr != null) for (i in 0 until arr.length()) arr.optString(i).takeIf(String::isNotBlank)?.let(::add)
        }
        return OAuthMetadata(
            issuer = json.optString("issuer", fallbackIssuer),
            authorizationEndpoint = authEp,
            tokenEndpoint = tokenEp,
            registrationEndpoint = json.optString("registration_endpoint").takeIf { it.startsWith("https://") },
            scopesSupported = scopes
        )
    }

    /**
     * Attempts RFC 7591 Dynamic Client Registration for a public mobile PKCE client.
     */
    suspend fun registerPublicClient(registrationEndpoint: String, redirectUri: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(isAllowedHttpsEndpoint(registrationEndpoint)) {
                    "Refusing OAuth registration to non-vidIQ endpoint."
                }
                val payload = JSONObject().apply {
                    put("client_name", "JARVIS Android Creator Hub")
                    put("redirect_uris", JSONArray().put(redirectUri))
                    put("grant_types", JSONArray().put("authorization_code").put("refresh_token"))
                    put("response_types", JSONArray().put("code"))
                    put("token_endpoint_auth_method", "none")
                }
                val resp = httpPostJson(registrationEndpoint, payload)
                val obj = JSONObject(resp)
                val clientId = obj.optString("client_id")
                require(clientId.isNotBlank()) { "Dynamic client registration did not return a client_id." }
                clientId
            }
        }

    suspend fun exchangeCodeForTokens(
        tokenEndpoint: String,
        code: String,
        codeVerifier: String,
        clientId: String,
        redirectUri: String
    ): Result<OAuthTokenBundle> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAllowedHttpsEndpoint(tokenEndpoint)) {
                "Refusing OAuth token exchange with untrusted endpoint."
            }
            val form = buildFormBody(
                mapOf(
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to redirectUri,
                    "client_id" to clientId,
                    "code_verifier" to codeVerifier
                )
            )
            val resp = httpPostForm(tokenEndpoint, form)
            parseTokenResponse(resp, clientId)
        }
    }

    suspend fun refreshAccessToken(
        tokenEndpoint: String,
        refreshToken: String,
        clientId: String
    ): Result<OAuthTokenBundle> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAllowedHttpsEndpoint(tokenEndpoint)) {
                "Refusing OAuth token refresh with untrusted endpoint."
            }
            val form = buildFormBody(
                mapOf(
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                    "client_id" to clientId
                )
            )
            val resp = httpPostForm(tokenEndpoint, form)
            parseTokenResponse(resp, clientId, existingRefresh = refreshToken)
        }
    }

    fun parseTokenResponse(rawJson: String, clientId: String, existingRefresh: String? = null): OAuthTokenBundle {
        val obj = JSONObject(rawJson)
        val access = obj.optString("access_token")
        require(access.isNotBlank()) { obj.optString("error_description", "Token response did not contain access_token.") }
        val expiresInSec = obj.optLong("expires_in", 0L)
        return OAuthTokenBundle(
            accessToken = access,
            refreshToken = obj.optString("refresh_token").takeIf { it.isNotBlank() } ?: existingRefresh,
            expiresAtMillis = if (expiresInSec > 0L) System.currentTimeMillis() + expiresInSec * 1000L else null,
            tokenType = obj.optString("token_type", "Bearer"),
            scope = obj.optString("scope", ""),
            clientId = clientId
        )
    }

    private fun buildFormBody(params: Map<String, String>): String =
        params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }

    private fun base64UrlNoPad(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun httpGet(urlStr: String): String {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("HTTP $code from $urlStr: ${body.take(200)}")
            return body
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpPostJson(urlStr: String, json: JSONObject): String {
        var conn: HttpURLConnection? = null
        try {
            val bytes = json.toString().toByteArray(Charsets.UTF_8)
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("HTTP $code: ${body.take(220)}")
            return body
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpPostForm(urlStr: String, formBody: String): String {
        var conn: HttpURLConnection? = null
        try {
            val bytes = formBody.toByteArray(Charsets.UTF_8)
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Accept", "application/json")
            }
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("HTTP $code: ${body.take(220)}")
            return body
        } finally {
            conn?.disconnect()
        }
    }
}
