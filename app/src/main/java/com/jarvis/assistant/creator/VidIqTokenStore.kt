package com.jarvis.assistant.creator

import android.content.Context
import com.jarvis.assistant.data.security.SecureStore

/**
 * Hardware-backed encrypted credential store for vidIQ OAuth tokens and optional read-only API key.
 * Reuses the app's existing Android Keystore AES-256-GCM [SecureStore].
 * Never stores Google/vidIQ passwords and never logs secret values.
 */
class VidIqTokenStore(context: Context) {

    private val secureStore = SecureStore(context)

    fun isHardwareEncrypted(): Boolean = secureStore.isKeystoreActive()

    fun saveOAuthTokens(bundle: OAuthTokenBundle) {
        secureStore.putString(KEY_AUTH_MODE, VidIqAuthMode.OAUTH.name)
        secureStore.putString(KEY_ACCESS_TOKEN, bundle.accessToken)
        bundle.refreshToken?.takeIf { it.isNotBlank() }?.let { secureStore.putString(KEY_REFRESH_TOKEN, it) }
        bundle.expiresAtMillis?.let { secureStore.putString(KEY_EXPIRES_AT, it.toString()) }
        if (bundle.clientId.isNotBlank()) secureStore.putString(KEY_CLIENT_ID, bundle.clientId)
        if (bundle.scope.isNotBlank()) secureStore.putString(KEY_SCOPE, bundle.scope)
        secureStore.remove(KEY_API_KEY)
    }

    fun saveReadOnlyApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        require(trimmed.isNotEmpty()) { "API key cannot be empty." }
        secureStore.putString(KEY_AUTH_MODE, VidIqAuthMode.API_KEY_READ_ONLY.name)
        secureStore.putString(KEY_API_KEY, trimmed)
        secureStore.remove(KEY_ACCESS_TOKEN)
        secureStore.remove(KEY_REFRESH_TOKEN)
        secureStore.remove(KEY_EXPIRES_AT)
    }

    fun savePendingOAuthState(state: String, codeVerifier: String, clientId: String, tokenEndpoint: String) {
        secureStore.putString(KEY_PENDING_STATE, state)
        secureStore.putString(KEY_PENDING_VERIFIER, codeVerifier)
        secureStore.putString(KEY_PENDING_CLIENT_ID, clientId)
        secureStore.putString(KEY_PENDING_TOKEN_URL, tokenEndpoint)
    }

    data class PendingOAuth(
        val state: String,
        val codeVerifier: String,
        val clientId: String,
        val tokenEndpoint: String
    )

    fun loadPendingOAuth(): PendingOAuth? {
        val state = secureStore.getString(KEY_PENDING_STATE) ?: return null
        val verifier = secureStore.getString(KEY_PENDING_VERIFIER) ?: return null
        val clientId = secureStore.getString(KEY_PENDING_CLIENT_ID) ?: return null
        val tokenUrl = secureStore.getString(KEY_PENDING_TOKEN_URL) ?: return null
        return PendingOAuth(state, verifier, clientId, tokenUrl)
    }

    fun clearPendingOAuth() {
        secureStore.remove(KEY_PENDING_STATE)
        secureStore.remove(KEY_PENDING_VERIFIER)
        secureStore.remove(KEY_PENDING_CLIENT_ID)
        secureStore.remove(KEY_PENDING_TOKEN_URL)
    }

    fun loadAuthMode(): VidIqAuthMode {
        val raw = secureStore.getString(KEY_AUTH_MODE) ?: return VidIqAuthMode.NONE
        return runCatching { VidIqAuthMode.valueOf(raw) }.getOrDefault(VidIqAuthMode.NONE)
    }

    fun loadActiveBearerToken(): String? = when (loadAuthMode()) {
        VidIqAuthMode.OAUTH -> secureStore.getString(KEY_ACCESS_TOKEN)?.takeIf { it.isNotBlank() }
        VidIqAuthMode.API_KEY_READ_ONLY -> secureStore.getString(KEY_API_KEY)?.takeIf { it.isNotBlank() }
        VidIqAuthMode.NONE -> null
    }

    fun loadRefreshToken(): String? = secureStore.getString(KEY_REFRESH_TOKEN)?.takeIf { it.isNotBlank() }
    fun loadClientId(): String? = secureStore.getString(KEY_CLIENT_ID)?.takeIf { it.isNotBlank() }
    fun loadExpiresAtMillis(): Long? = secureStore.getString(KEY_EXPIRES_AT)?.toLongOrNull()

    fun saveSessionId(sessionId: String?) {
        if (sessionId.isNullOrBlank()) secureStore.remove(KEY_MCP_SESSION_ID)
        else secureStore.putString(KEY_MCP_SESSION_ID, sessionId)
    }

    fun loadSessionId(): String? = secureStore.getString(KEY_MCP_SESSION_ID)?.takeIf { it.isNotBlank() }

    fun disconnectAndClearAll() {
        listOf(
            KEY_AUTH_MODE, KEY_ACCESS_TOKEN, KEY_REFRESH_TOKEN, KEY_EXPIRES_AT,
            KEY_CLIENT_ID, KEY_SCOPE, KEY_API_KEY, KEY_MCP_SESSION_ID
        ).forEach { secureStore.remove(it) }
        clearPendingOAuth()
    }

    companion object {
        private const val KEY_AUTH_MODE = "vidiq_auth_mode"
        private const val KEY_ACCESS_TOKEN = "vidiq_oauth_access"
        private const val KEY_REFRESH_TOKEN = "vidiq_oauth_refresh"
        private const val KEY_EXPIRES_AT = "vidiq_oauth_expires_at"
        private const val KEY_CLIENT_ID = "vidiq_oauth_client_id"
        private const val KEY_SCOPE = "vidiq_oauth_scope"
        private const val KEY_API_KEY = "vidiq_readonly_api_key"
        private const val KEY_MCP_SESSION_ID = "vidiq_mcp_session_id"
        private const val KEY_PENDING_STATE = "vidiq_pending_state"
        private const val KEY_PENDING_VERIFIER = "vidiq_pending_verifier"
        private const val KEY_PENDING_CLIENT_ID = "vidiq_pending_client_id"
        private const val KEY_PENDING_TOKEN_URL = "vidiq_pending_token_url"
    }
}
