package com.jarvis.assistant

import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.network.JarvisApiClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisApiClientTest {

    @Test
    fun `normalizes valid HTTPS urls and rejects insecure HTTP`() {
        assertEquals(
            "https://jarvis-ai-backend.jarvisbackend.workers.dev",
            JarvisConfig.DEFAULT_WORKER_URL
        )
        assertEquals(
            "https://jarvis-ai-backend.jarvisbackend.workers.dev",
            JarvisConfig.normalizeHttpsUrl("https://jarvis-ai-backend.jarvisbackend.workers.dev/")
        )
        assertEquals(
            "https://jarvis-ai-backend.jarvisbackend.workers.dev",
            JarvisConfig.resolveWorkerUrl("https://jarvis-ai-backend.adnanjazada.workers.dev/")
        )
        assertEquals(
            "https://custom.example.com",
            JarvisConfig.resolveWorkerUrl("https://custom.example.com/")
        )
        assertNull(JarvisConfig.normalizeHttpsUrl("http://insecure.example.com"))
        assertNull(JarvisConfig.normalizeHttpsUrl("not-a-url"))
        assertNull(JarvisConfig.normalizeHttpsUrl(""))
    }

    @Test
    fun `builds bounded payload excluding error messages`() {
        val messages = (1..25).map { idx ->
            ChatMessage(
                role = if (idx % 2 == 0) ChatRole.ASSISTANT else ChatRole.USER,
                content = "Message $idx",
                isError = idx == 24
            )
        }
        val payload = JarvisApiClient.buildRequestPayload(messages, "Prefers concise replies")
        assertNotNull(payload)
        val json = JSONObject(payload!!)
        val array = json.getJSONArray("messages")
        assertEquals(20, array.length())
        assertEquals("Prefers concise replies", json.getString("memoryContext"))
        for (i in 0 until array.length()) {
            assertTrue(array.getJSONObject(i).getString("content") != "Message 24")
        }
    }

    @Test
    fun `parses success and error responses cleanly`() {
        val ok = JarvisApiClient.parseResponse(200, """{"reply":"Hello from JARVIS"}""")
        assertTrue(ok is ApiResult.Success)
        assertEquals("Hello from JARVIS", (ok as ApiResult.Success).reply)

        val empty = JarvisApiClient.parseResponse(200, """{"reply":""}""")
        assertTrue(empty is ApiResult.Error)

        val rateLimited = JarvisApiClient.parseResponse(429, """{"error":"Too many requests"}""")
        assertTrue(rateLimited is ApiResult.Error)
        assertEquals("Too many requests", (rateLimited as ApiResult.Error).message)

        val timeout = JarvisApiClient.parseResponse(504, "")
        assertTrue(timeout is ApiResult.Error)
        assertTrue((timeout as ApiResult.Error).message.contains("timed out", ignoreCase = true))

        val nullReply = JarvisApiClient.parseResponse(200, """{"reply":null}""")
        assertTrue(nullReply is ApiResult.Error)

        val upstream404 = JarvisApiClient.parseResponse(502, """{"error":"AI service request failed.","status":404}""")
        assertTrue(upstream404 is ApiResult.Error)
        assertTrue((upstream404 as ApiResult.Error).message.contains("404"))

        val upstream401 = JarvisApiClient.parseResponse(502, """{"error":"AI service request failed.","status":401}""")
        assertTrue(upstream401 is ApiResult.Error)
        assertTrue((upstream401 as ApiResult.Error).message.contains("401"))

        val routed = JarvisApiClient.parseResponse(
            200,
            """{"reply":"reasoned answer","provider":"gemini","model":"gemini-2.5-flash-lite","routeReason":"complex reasoning","latencyMs":321,"fallbackFrom":"groq"}"""
        ) as ApiResult.Success
        assertEquals("gemini", routed.provider)
        assertEquals("gemini-2.5-flash-lite", routed.model)
        assertEquals("complex reasoning", routed.routeReason)
        assertEquals(321L, routed.latencyMs)
        assertEquals("groq", routed.fallbackFrom)
    }

    @Test
    fun `strips accidental endpoint suffixes and rejects assistant-only payloads`() {
        assertEquals(
            "https://jarvis-ai-backend.jarvisbackend.workers.dev",
            JarvisConfig.resolveWorkerUrl("https://jarvis-ai-backend.jarvisbackend.workers.dev/chat")
        )
        assertEquals(
            "https://jarvis-ai-backend.jarvisbackend.workers.dev",
            JarvisConfig.resolveWorkerUrl("https://jarvis-ai-backend.jarvisbackend.workers.dev/health")
        )
        val assistantOnly = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "Hello"))
        assertNull(JarvisApiClient.buildRequestPayload(assistantOnly, null))

        val healthNullProvider = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"ok","configured":true,"ttsConfigured":true,"provider":null}"""
        )
        assertTrue(healthNullProvider.reachable)
        assertEquals("none", healthNullProvider.provider)
    }

    @Test
    fun `parses detailed health status errors and edge cases`() {
        val modernHealth = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"ok","service":"JARVIS AI Backend","configured":true,"provider":"gemini","ttsConfigured":true}"""
        )
        assertTrue(modernHealth.reachable)
        assertEquals(200, modernHealth.httpCode)
        assertEquals("ok", modernHealth.statusLabel)
        assertEquals("gemini", modernHealth.provider)
        assertTrue(modernHealth.chatConfigured)
        assertTrue(modernHealth.ttsConfigured)
        assertNull(modernHealth.errorMessage)

        val failedHealth = JarvisApiClient.parseHealthResponse(
            502,
            """{"error":"Upstream gateway failure"}"""
        )
        assertTrue(!failedHealth.reachable)
        assertEquals(502, failedHealth.httpCode)
        assertEquals("Upstream gateway failure", failedHealth.errorMessage)

        val embeddedError = JarvisApiClient.parseResponse(200, """{"error":"bad request"}""")
        assertTrue(embeddedError is ApiResult.Error)
        assertEquals("bad request", (embeddedError as ApiResult.Error).message)

        val nullTtsError = JarvisApiClient.parseTtsError(500, """{"error":null}""")
        assertTrue(!nullTtsError.message.equals("null", ignoreCase = true))
        assertTrue(nullTtsError.message.contains("500"))

        assertEquals(
            "https://jarvis-ai-backend.jarvisbackend.workers.dev",
            JarvisConfig.resolveWorkerUrl("https://jarvis-ai-backend.jarvisbackend.workers.dev/tts")
        )
    }

    @Test
    fun `preserves upstream 503 and model diagnostics for json and sse errors`() {
        val raw503 = JarvisApiClient.parseResponse(
            502,
            """{"error":"AI service request failed.","status":503}"""
        ) as ApiResult.Error
        assertTrue(!raw503.isOffline)
        assertTrue(raw503.message.contains("503"))
        assertTrue(raw503.message.contains("502"))
        assertTrue(raw503.message.contains("overloaded", ignoreCase = true))
        assertTrue(!raw503.message.contains("Offline reply", ignoreCase = true))

        val detailed503 = JarvisApiClient.parseResponse(
            502,
            """{"error":"Gemini model gemini-2.5-flash is temporarily overloaded (HTTP 503). Please retry shortly.","status":503,"model":"gemini-2.5-flash"}"""
        ) as ApiResult.Error
        assertTrue(!detailed503.isOffline)
        assertTrue(detailed503.message.contains("gemini-2.5-flash"))
        assertTrue(detailed503.message.contains("503"))

        val bare502 = JarvisApiClient.parseResponse(502, "") as ApiResult.Error
        assertTrue(!bare502.isOffline)
        assertTrue(bare502.message.contains("502"))

        val sseEvent = JarvisApiClient.parseSseDataLine(
            """data: {"error":"AI service request failed.","status":503,"model":"gemini-2.5-flash","done":true}"""
        )
        assertNotNull(sseEvent)
        assertEquals(503, sseEvent!!.status)
        assertEquals("gemini-2.5-flash", sseEvent.model)
        val sseMsg = JarvisApiClient.formatStreamError(sseEvent)
        assertTrue(sseMsg.contains("503"))
        assertTrue(sseMsg.contains("overloaded", ignoreCase = true))
        assertTrue(sseMsg.contains("gemini-2.5-flash"))

        val sse429 = JarvisApiClient.parseSseDataLine(
            """data: {"error":"AI provider is rate limited.","upstreamStatus":429,"done":true}"""
        )
        assertNotNull(sse429)
        assertEquals(429, sse429!!.status)
        assertTrue(JarvisApiClient.formatStreamError(sse429).contains("429"))

        val routedSse = JarvisApiClient.parseSseDataLine(
            """data: {"done":true,"reply":"done","provider":"gemini","model":"gemini-2.5-flash-lite","routeReason":"complex reasoning","latencyMs":321,"fallbackFrom":"groq"}"""
        )
        assertNotNull(routedSse)
        assertEquals("gemini", routedSse!!.provider)
        assertEquals("gemini-2.5-flash-lite", routedSse.model)
        assertEquals("complex reasoning", routedSse.routeReason)
        assertEquals(321L, routedSse.latencyMs)
        assertEquals("groq", routedSse.fallbackFrom)
    }
    @Test
    fun `parses live search provider cache and latency telemetry`() {
        val parsed = JarvisApiClient.parseIntelResponse(
            "search",
            200,
            """{"reply":"verified result","searchProvider":"gemini","cached":true,"latencyMs":4,"sources":[]}"""
        )
        assertTrue(parsed is com.jarvis.assistant.network.IntelResult.Search)
        val search = parsed as com.jarvis.assistant.network.IntelResult.Search
        assertEquals("gemini", search.provider)
        assertTrue(search.cached)
        assertEquals(4L, search.latencyMs)
    }

    @Test
    fun `parses last observed provider health without claiming unknown providers are healthy`() {
        val health = JarvisApiClient.parseHealthResponse(
            200,
            """{"status":"ok","configured":true,"ttsConfigured":true,"provider":"groq+gemini","lastObservedProviderHealth":{"groq":{"status":"healthy"},"gemini":{"status":"degraded"}}}"""
        )
        assertEquals("groq: healthy · gemini: degraded", health.providerHealthSummary)
    }

}
