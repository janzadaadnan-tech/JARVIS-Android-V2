package com.jarvis.assistant.security.surveillance

import org.json.JSONArray
import org.json.JSONObject

enum class SecurityEventType { MOTION, CAMERA_CONNECTED, CAMERA_DISCONNECTED, CAMERA_ERROR }

/** A recorded security event. Only events produced by real detection or real connection state are stored. */
data class SecurityEvent(
    val cameraId: String,
    val type: SecurityEventType,
    val timestampMs: Long,
    val detail: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("cameraId", cameraId)
        .put("type", type.name)
        .put("timestampMs", timestampMs)
        .put("detail", detail)

    companion object {
        fun fromJson(json: JSONObject): SecurityEvent? = runCatching {
            SecurityEvent(
                cameraId = json.getString("cameraId"),
                type = SecurityEventType.valueOf(json.getString("type")),
                timestampMs = json.getLong("timestampMs"),
                detail = json.optString("detail")
            )
        }.getOrNull()
    }
}

/** Bounded, newest-first event history. Persist with [serialize] (e.g. through SecureStore). */
class SecurityEventLog(private val maxEvents: Int = DEFAULT_MAX_EVENTS) {

    private val events = ArrayDeque<SecurityEvent>()

    init {
        require(maxEvents > 0) { "maxEvents must be positive" }
    }

    @Synchronized
    fun record(event: SecurityEvent) {
        events.addFirst(event)
        while (events.size > maxEvents) events.removeLast()
    }

    /** Newest event first. */
    @Synchronized
    fun snapshot(): List<SecurityEvent> = events.toList()

    @Synchronized
    fun serialize(): String {
        val array = JSONArray()
        events.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    companion object {
        const val DEFAULT_MAX_EVENTS = 500

        fun deserialize(raw: String, maxEvents: Int = DEFAULT_MAX_EVENTS): SecurityEventLog {
            val log = SecurityEventLog(maxEvents)
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return log
            val stored = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { SecurityEvent.fromJson(it) }
            }
            // Stored newest-first; re-record oldest-first so the in-memory order is preserved.
            stored.asReversed().forEach { log.record(it) }
            return log
        }
    }
}
