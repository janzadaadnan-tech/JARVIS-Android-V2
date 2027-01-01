package com.jarvis.assistant.security.surveillance

import org.json.JSONObject
import java.net.URI

enum class CameraSource { PHONE_CAMERA, RTSP }

/** Non-secret camera configuration. Credentials are stored separately, see [CameraCredentials]. */
data class CameraConfig(
    val id: String,
    val name: String,
    val source: CameraSource,
    val rtspUrl: String? = null
) {
    init {
        require(id.isNotBlank()) { "camera id is required" }
        if (source == CameraSource.RTSP) require(!rtspUrl.isNullOrBlank()) { "RTSP camera needs a URL" }
    }
}

sealed class RtspUrlResult {
    data class Valid(val normalized: String) : RtspUrlResult()
    data class Invalid(val reason: String) : RtspUrlResult()
}

object RtspUrlValidator {
    fun validate(raw: String): RtspUrlResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return RtspUrlResult.Invalid("Camera URL is empty")
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return RtspUrlResult.Invalid("Camera URL format is invalid")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "rtsp" && scheme != "rtsps") {
            return RtspUrlResult.Invalid("URL must start with rtsp:// or rtsps://")
        }
        if (uri.host.isNullOrBlank()) return RtspUrlResult.Invalid("Camera host or IP is missing")
        if (uri.port != -1 && uri.port !in 1..65535) return RtspUrlResult.Invalid("Camera port is out of range")
        if (uri.userInfo != null) {
            return RtspUrlResult.Invalid("Do not put username or password in the URL; enter them in the credential fields")
        }
        return RtspUrlResult.Valid(trimmed)
    }
}

/** Camera login. Must only be persisted through SecureStore (Android Keystore backed). */
data class CameraCredentials(val username: String, val password: String) {
    fun serialize(): String = JSONObject().put("u", username).put("p", password).toString()

    companion object {
        fun storageKey(cameraId: String): String = "surveillance_camera_credentials_$cameraId"

        fun deserialize(raw: String): CameraCredentials? = runCatching {
            val json = JSONObject(raw)
            CameraCredentials(json.getString("u"), json.getString("p"))
        }.getOrNull()
    }
}
