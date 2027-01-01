package com.jarvis.assistant.smarthome

import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.diagnostics.DiagnosticsLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class SmartHomeConfig(
    val serverUrl: String = "",
    val hasToken: Boolean = false
) {
    val isConfigured: Boolean
        get() = JarvisConfig.normalizeHttpsUrl(serverUrl) != null && hasToken
}

data class SmartHomeDevice(
    val entityId: String,
    val name: String,
    val domain: String,
    val state: String,
    val requiresConfirmation: Boolean = domain in SENSITIVE_DOMAINS
) {
    val isOn: Boolean
        get() = state.equals("on", ignoreCase = true) ||
            state.equals("open", ignoreCase = true) ||
            state.equals("unlocked", ignoreCase = true)

    companion object {
        val SUPPORTED_DOMAINS = setOf("light", "switch", "fan", "media_player", "lock", "cover", "climate")
        val SENSITIVE_DOMAINS = setOf("lock", "alarm_control_panel", "cover")
    }
}

sealed class SmartHomeResult<out T> {
    data class Success<T>(val data: T) : SmartHomeResult<T>()
    data class Error(val message: String) : SmartHomeResult<Nothing>()
}

interface SmartHomeProvider {
    suspend fun fetchDevices(serverUrl: String, token: String): SmartHomeResult<List<SmartHomeDevice>>
    suspend fun setDeviceState(
        serverUrl: String,
        token: String,
        device: SmartHomeDevice,
        turnOn: Boolean
    ): SmartHomeResult<String>
}

/**
 * Real Home Assistant REST API integration (HTTPS-only).
 * Stores no hardcoded URLs or tokens; credentials live strictly in Keystore-encrypted SecureStore.
 */
class HomeAssistantClient : SmartHomeProvider {

    override suspend fun fetchDevices(
        serverUrl: String,
        token: String
    ): SmartHomeResult<List<SmartHomeDevice>> = withContext(Dispatchers.IO) {
        val base = JarvisConfig.normalizeHttpsUrl(serverUrl)
            ?: return@withContext SmartHomeResult.Error("Home Assistant URL must use https://")
        val safeToken = token.trim()
        if (safeToken.isEmpty()) {
            return@withContext SmartHomeResult.Error("Enter your Home Assistant Long-Lived Access Token.")
        }

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$base/api/states")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                useCaches = false
                setRequestProperty("Authorization", "Bearer $safeToken")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) {
                return@withContext SmartHomeResult.Error(
                    if (code == 401 || code == 403) "Home Assistant rejected token (HTTP $code)."
                    else "Home Assistant returned HTTP $code."
                )
            }
            SmartHomeResult.Success(parseStatesJson(body))
        } catch (e: Exception) {
            DiagnosticsLog.record("SmartHome", e.localizedMessage ?: "Fetch failed")
            SmartHomeResult.Error("Could not reach Home Assistant: ${e.localizedMessage ?: "Network error"}")
        } finally {
            conn?.disconnect()
        }
    }

    override suspend fun setDeviceState(
        serverUrl: String,
        token: String,
        device: SmartHomeDevice,
        turnOn: Boolean
    ): SmartHomeResult<String> = withContext(Dispatchers.IO) {
        val base = JarvisConfig.normalizeHttpsUrl(serverUrl)
            ?: return@withContext SmartHomeResult.Error("Home Assistant URL must use https://")
        val safeToken = token.trim()
        if (safeToken.isEmpty()) {
            return@withContext SmartHomeResult.Error("Home Assistant token missing.")
        }
        val (serviceDomain, serviceName) = resolveService(device.domain, turnOn)
            ?: return@withContext SmartHomeResult.Error("Unsupported device type: ${device.domain}")

        var conn: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply { put("entity_id", device.entityId) }.toString()
            val bytes = payload.toByteArray(Charsets.UTF_8)
            val url = URL("$base/api/services/$serviceDomain/$serviceName")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Authorization", "Bearer $safeToken")
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(bytes); it.flush() }
            val code = conn.responseCode
            if (code in 200..299) {
                SmartHomeResult.Success("${device.name}: ${serviceName.replace('_', ' ')}")
            } else {
                SmartHomeResult.Error("Home Assistant returned HTTP $code for ${device.name}.")
            }
        } catch (e: Exception) {
            DiagnosticsLog.record("SmartHome", e.localizedMessage ?: "Service call failed")
            SmartHomeResult.Error("Could not control ${device.name}: ${e.localizedMessage ?: "Network error"}")
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        internal fun parseStatesJson(rawJson: String): List<SmartHomeDevice> {
            return try {
                val arr = JSONArray(rawJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val entityId = obj.optString("entity_id").trim()
                        val domain = entityId.substringBefore('.', "").lowercase()
                        if (domain !in SmartHomeDevice.SUPPORTED_DOMAINS) continue
                        val state = obj.optString("state").trim().ifEmpty { "unknown" }
                        val attrs = obj.optJSONObject("attributes")
                        val friendlyName = attrs?.optString("friendly_name")?.trim().orEmpty()
                            .ifEmpty { entityId }
                        add(
                            SmartHomeDevice(
                                entityId = entityId,
                                name = friendlyName,
                                domain = domain,
                                state = state,
                                requiresConfirmation = domain in SmartHomeDevice.SENSITIVE_DOMAINS
                            )
                        )
                    }
                }.sortedBy { it.name.lowercase() }.take(40)
            } catch (_: Exception) {
                emptyList()
            }
        }

        internal fun resolveService(domain: String, turnOn: Boolean): Pair<String, String>? =
            when (domain.lowercase()) {
                "light", "switch", "fan", "media_player", "climate" ->
                    domain.lowercase() to if (turnOn) "turn_on" else "turn_off"
                "lock" -> "lock" to if (turnOn) "unlock" else "lock"
                "cover" -> "cover" to if (turnOn) "open_cover" else "close_cover"
                else -> null
            }
    }
}
