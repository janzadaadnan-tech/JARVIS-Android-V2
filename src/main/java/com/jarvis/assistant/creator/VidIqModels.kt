package com.jarvis.assistant.creator

import org.json.JSONObject

/**
 * Authentication mode for the official vidIQ MCP server (https://mcp.vidiq.com/mcp).
 * API-key mode is strictly read-only — write/publish/edit/schedule tools are blocked.
 */
enum class VidIqAuthMode(val label: String) {
    NONE("Not Connected"),
    OAUTH("OAuth 2.0 (Browser)"),
    API_KEY_READ_ONLY("API Key (Read-Only)")
}

enum class VidIqConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    AUTHORIZING("Authorizing…"),
    CONNECTED("Connected (OAuth)"),
    READ_ONLY_CONNECTED("Connected (Read-Only API Key)"),
    ERROR("Connection Issue")
}

enum class McpToolCategory(val label: String) {
    ANALYTICS("Channel Analytics"),
    BALANCE("Credit Balance"),
    KEYWORDS("Keyword Research"),
    TRENDING("Trending Videos"),
    COMPETITORS("Competitor Research"),
    SEO("SEO & Title Scoring"),
    THUMBNAIL("Thumbnail Analysis"),
    COMMENTS("Comments Analysis"),
    TRANSCRIPT("Transcripts"),
    IDEAS("Content Ideas"),
    BOOKMARKS("Bookmarks"),
    MUTATION("Video Update / Publish"),
    OTHER("Other")
}

/**
 * Dynamically discovered tool returned by the official vidIQ MCP server via `tools/list`.
 * Never fabricated or hardcoded as imaginary tool names.
 */
data class McpToolInfo(
    val name: String,
    val description: String,
    val inputSchemaJson: String = "{}",
    val isWriteOperation: Boolean,
    val category: McpToolCategory
)

data class VidIqSessionStatus(
    val connectionState: VidIqConnectionState = VidIqConnectionState.DISCONNECTED,
    val authMode: VidIqAuthMode = VidIqAuthMode.NONE,
    val serverUrl: String = OFFICIAL_VIDIQ_MCP_URL,
    val sessionId: String? = null,
    val creditBalanceText: String? = null,
    val channelTitle: String? = null,
    val discoveredTools: List<McpToolInfo> = emptyList(),
    val lastToolOutput: String? = null,
    val lastToolName: String? = null,
    val lastError: String? = null,
    val useWorkerAdapter: Boolean = false,
    val connectedAtMillis: Long? = null
) {
    val isConnected: Boolean
        get() = connectionState == VidIqConnectionState.CONNECTED ||
            connectionState == VidIqConnectionState.READ_ONLY_CONNECTED

    val canMutateVideos: Boolean
        get() = connectionState == VidIqConnectionState.CONNECTED && authMode == VidIqAuthMode.OAUTH

    companion object {
        const val OFFICIAL_VIDIQ_MCP_URL = "https://mcp.vidiq.com/mcp"
        const val OAUTH_REDIRECT_URI = "jarvis://vidiq-callback"
    }
}

data class PendingCreatorMutation(
    val toolName: String,
    val humanTitle: String,
    val summary: String,
    val argumentsJson: String
)

data class CreatorVideoItem(
    val videoId: String,
    val title: String,
    val views: Long,
    val likes: Long,
    val comments: Long,
    val isShort: Boolean,
    val seoScore: Int?,
    val publishedLabel: String
)

data class KeywordInsight(
    val keyword: String,
    val volumeLabel: String,
    val competitionLabel: String,
    val score: Int?
)

data class YouTubeCreatorSnapshot(
    val isDemoPreview: Boolean = true,
    val dataSourceLabel: String = "DEMO / PUBLIC PREVIEW — Connect vidIQ or YouTube OAuth for real private analytics",
    val channelTitle: String = "Not Authorized Yet",
    val subscribers: Long? = null,
    val totalViews: Long? = null,
    val watchTimeHours: Double? = null,
    val trendSeries: List<Float> = emptyList(),
    val videos: List<CreatorVideoItem> = emptyList(),
    val keywords: List<KeywordInsight> = emptyList(),
    val liveReportText: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

enum class CreatorVoiceAction {
    OPEN_DASHBOARD,
    CONNECT_VIDIQ,
    GROWTH_REPORT,
    SEO_CHECK,
    COMPETITOR_TRENDING,
    KEYWORD_RESEARCH,
    PREPARE_UPLOAD
}

enum class CreatorTab(val label: String) {
    OVERVIEW("Overview"),
    VIDEOS("Videos & Shorts"),
    SEO("SEO & Keywords"),
    COMPETITORS("Competitors"),
    PUBLISH("Upload / Edit")
}

data class OAuthMetadata(
    val issuer: String,
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val registrationEndpoint: String? = null,
    val scopesSupported: List<String> = emptyList()
)

data class OAuthTokenBundle(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtMillis: Long? = null,
    val tokenType: String = "Bearer",
    val scope: String = "",
    val clientId: String = ""
)

sealed class McpCallResult {
    data class Success(
        val rawJson: JSONObject,
        val textSummary: String,
        val sessionId: String? = null
    ) : McpCallResult()

    data class Error(
        val message: String,
        val httpCode: Int = 0,
        val isUnauthorized: Boolean = false
    ) : McpCallResult()
}
