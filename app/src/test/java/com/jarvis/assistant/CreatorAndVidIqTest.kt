package com.jarvis.assistant

import com.jarvis.assistant.creator.McpToolCategory
import com.jarvis.assistant.creator.VidIqAuthMode
import com.jarvis.assistant.creator.VidIqConnectionState
import com.jarvis.assistant.creator.VidIqMcpClient
import com.jarvis.assistant.creator.VidIqOAuthManager
import com.jarvis.assistant.creator.VidIqSessionStatus
import com.jarvis.assistant.creator.YouTubeCreatorSnapshot
import com.jarvis.assistant.domain.NaturalCommandParser
import com.jarvis.assistant.domain.ParsedCommand
import com.jarvis.assistant.domain.SystemSettingType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreatorAndVidIqTest {

    // region OAuth 2.0 + PKCE Security Tests
    @Test
    fun pkceVerifierAndChallengeAreValidBase64UrlS256() {
        val verifier = VidIqOAuthManager.generateCodeVerifier()
        val challenge = VidIqOAuthManager.generateCodeChallenge(verifier)
        assertTrue(verifier.length >= 43)
        assertEquals(43, challenge.length)
        assertFalse(challenge.contains('='))
        assertFalse(challenge.contains('+'))
        assertFalse(challenge.contains('/'))
    }

    @Test
    fun constantTimeEqualsChecksExactMatch() {
        val state = VidIqOAuthManager.generateState()
        assertTrue(VidIqOAuthManager.constantTimeEquals(state, state))
        assertFalse(VidIqOAuthManager.constantTimeEquals(state, state.dropLast(1) + if (state.last() == 'a') 'b' else 'a'))
        assertFalse(VidIqOAuthManager.constantTimeEquals(state, state + "x"))
    }

    @Test
    fun oauthHostAllowlistRejectsHttpAndSpoofedDomains() {
        assertTrue(VidIqOAuthManager.isAllowedHttpsEndpoint("https://mcp.vidiq.com/mcp"))
        assertTrue(VidIqOAuthManager.isAllowedHttpsEndpoint("https://auth.vidiq.com/oauth/token"))
        assertTrue(VidIqOAuthManager.isAllowedHttpsEndpoint("https://vidiq.com/authorize"))
        assertFalse(VidIqOAuthManager.isAllowedHttpsEndpoint("http://mcp.vidiq.com/mcp"))
        assertFalse(VidIqOAuthManager.isAllowedHttpsEndpoint("https://vidiq.com.evil.com/token"))
        assertFalse(VidIqOAuthManager.isAllowedHttpsEndpoint("https://notvidiq.com/token"))
        assertFalse(VidIqOAuthManager.isAllowedHttpsEndpoint("javascript:alert(1)"))
    }

    @Test
    fun parseOAuthMetadataAndTokenResponse() {
        val metaJson = """
            {
              "issuer": "https://auth.vidiq.com",
              "authorization_endpoint": "https://auth.vidiq.com/authorize",
              "token_endpoint": "https://auth.vidiq.com/oauth/token",
              "registration_endpoint": "https://auth.vidiq.com/register",
              "scopes_supported": ["openid", "profile", "youtube.analytics"]
            }
        """.trimIndent()
        val meta = VidIqOAuthManager.parseOAuthMetadata(metaJson, "https://mcp.vidiq.com")
        assertEquals("https://auth.vidiq.com/authorize", meta.authorizationEndpoint)
        assertEquals("https://auth.vidiq.com/register", meta.registrationEndpoint)
        assertEquals(3, meta.scopesSupported.size)

        val tokenJson = """
            {
              "access_token": "tok_abc123",
              "refresh_token": "ref_xyz789",
              "expires_in": 3600,
              "token_type": "Bearer",
              "scope": "youtube.analytics"
            }
        """.trimIndent()
        val bundle = VidIqOAuthManager.parseTokenResponse(tokenJson, clientId = "client_1")
        assertEquals("tok_abc123", bundle.accessToken)
        assertEquals("ref_xyz789", bundle.refreshToken)
        assertEquals("client_1", bundle.clientId)
        assertNotNull(bundle.expiresAtMillis)
    }
    // endregion

    // region Remote MCP Protocol Parsing & Safety Tests
    @Test
    fun parseSseAndPlainJsonResponses() {
        val plain = """{"jsonrpc":"2.0","id":1,"result":{"ok":true}}"""
        val plainObj = VidIqMcpClient.parseSseOrJsonResponse(plain, "application/json")
        assertNotNull(plainObj)
        assertTrue(plainObj!!.getJSONObject("result").getBoolean("ok"))

        val sse = """
            event: message
            data: {"jsonrpc":"2.0","method":"notifications/progress","params":{"p":50}}

            event: message
            data: {"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"Balance: 120 credits"}]}}
        """.trimIndent()
        val sseObj = VidIqMcpClient.parseSseOrJsonResponse(sse, "text/event-stream; charset=utf-8")
        assertNotNull(sseObj)
        assertEquals("Balance: 120 credits", VidIqMcpClient.extractTextContent(sseObj!!))
    }

    @Test
    fun parseDiscoveredToolsAndClassifyWriteSafety() {
        val toolsResponse = JSONObject(
            """
            {
              "jsonrpc": "2.0",
              "id": 3,
              "result": {
                "tools": [
                  { "name": "vidiq_balance", "description": "Get current credit balance", "inputSchema": {"type":"object"} },
                  { "name": "vidiq_channel_analytics", "description": "Fetch channel analytics and growth metrics", "inputSchema": {"type":"object"} },
                  { "name": "vidiq_update_video_title", "description": "Update title for a YouTube video", "inputSchema": {"type":"object"} },
                  { "name": "keyword_research", "description": "Research keyword search volume", "inputSchema": {"type":"object"} }
                ]
              }
            }
            """.trimIndent()
        )
        val tools = VidIqMcpClient.parseDiscoveredTools(toolsResponse)
        assertEquals(4, tools.size)

        val balance = VidIqMcpClient.findBestTool(tools, McpToolCategory.BALANCE)
        assertNotNull(balance)
        assertFalse(balance!!.isWriteOperation)

        val analytics = VidIqMcpClient.findBestTool(tools, McpToolCategory.ANALYTICS)
        assertNotNull(analytics)
        assertFalse(analytics!!.isWriteOperation)

        val updateTool = tools.first { it.name == "vidiq_update_video_title" }
        assertTrue(updateTool.isWriteOperation)
        assertEquals(McpToolCategory.MUTATION, VidIqMcpClient.categorizeTool("publish_video_now", "Publish draft video"))

        assertNull(VidIqMcpClient.findBestTool(tools, McpToolCategory.THUMBNAIL))
    }

    @Test
    fun sessionStatusEnforcesReadOnlyModeInvariants() {
        val readOnly = VidIqSessionStatus(
            connectionState = VidIqConnectionState.READ_ONLY_CONNECTED,
            authMode = VidIqAuthMode.API_KEY_READ_ONLY
        )
        assertTrue(readOnly.isConnected)
        assertFalse(readOnly.canMutateVideos)

        val oauth = VidIqSessionStatus(
            connectionState = VidIqConnectionState.CONNECTED,
            authMode = VidIqAuthMode.OAUTH
        )
        assertTrue(oauth.isConnected)
        assertTrue(oauth.canMutateVideos)

        val demo = YouTubeCreatorSnapshot()
        assertTrue(demo.isDemoPreview)
        assertTrue(demo.dataSourceLabel.contains("DEMO", ignoreCase = true))
    }
    // endregion

    // region Multilingual Creator & vidIQ Voice Command Routing
    @Test
    fun allRequiredCreatorVoiceCommandsRouteCorrectly() {
        val cases = listOf(
            "JARVIS, vidIQ connect karo." to "CONNECT_VIDIQ",
            "JARVIS, connect vidIQ please" to "CONNECT_VIDIQ",
            "JARVIS, mere YouTube channel ki growth report dikhao." to "GROWTH_REPORT",
            "JARVIS, show my YouTube analytics" to "GROWTH_REPORT",
            "JARVIS, meri latest video ka SEO check karo." to "SEO_CHECK",
            "JARVIS, SEO analyze karo" to "SEO_CHECK",
            "JARVIS, mere competitors ki trending videos find karo." to "COMPETITOR_TRENDING",
            "JARVIS, meri video ke liye best keywords find karo." to "KEYWORD_RESEARCH",
            "JARVIS, meri video upload karne ki tayari karo." to "PREPARE_UPLOAD",
            "JARVIS, open Creator Command Center" to "OPEN_DASHBOARD"
        )
        for ((utterance, expectedKey) in cases) {
            val parsed = NaturalCommandParser.parse(utterance)
            assertTrue("Expected CreatorAction for \"$utterance\", got $parsed", parsed is ParsedCommand.CreatorAction)
            assertEquals("Wrong actionKey for \"$utterance\"", expectedKey, (parsed as ParsedCommand.CreatorAction).actionKey)
        }
    }

    @Test
    fun existingYouTubeAndSettingsCommandsDoNotRegress() {
        val openYt = NaturalCommandParser.parse("JARVIS, YouTube kholo.")
        assertTrue("Expected OpenApp/PlayOnYouTube for YouTube kholo, got $openYt", openYt is ParsedCommand.OpenApp || openYt is ParsedCommand.PlayOnYouTube)

        val camSettings = NaturalCommandParser.parse("camera settings open karo")
        assertEquals(ParsedCommand.OpenSetting(SystemSettingType.CAMERA), camSettings)
    }
    // endregion
}
