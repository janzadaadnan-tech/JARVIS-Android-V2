package com.jarvis.assistant.futuristic.geo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saved places in plain SharedPreferences. Locations are personal data but not secrets,
 * so they do not go through the Keystore-backed SecureStore.
 */
class SavedLocationStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<SavedLocation> = deserialize(prefs.getString(KEY_LOCATIONS, null))

    fun save(location: SavedLocation) {
        val updated = load().filterNot { it.id == location.id } + location
        prefs.edit().putString(KEY_LOCATIONS, serialize(updated)).apply()
    }

    fun remove(locationId: String) {
        val updated = load().filterNot { it.id == locationId }
        prefs.edit().putString(KEY_LOCATIONS, serialize(updated)).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_saved_locations"
        private const val KEY_LOCATIONS = "locations"

        fun serialize(locations: List<SavedLocation>): String {
            val array = JSONArray()
            locations.forEach { location ->
                array.put(
                    JSONObject()
                        .put("id", location.id)
                        .put("name", location.name)
                        .put("lat", location.lat)
                        .put("lon", location.lon)
                        .put("radiusM", location.radiusM)
                )
            }
            return array.toString()
        }

        /** Invalid entries are skipped instead of failing the whole list. */
        fun deserialize(raw: String?): List<SavedLocation> {
            if (raw.isNullOrBlank()) return emptyList()
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { json ->
                    runCatching {
                        SavedLocation(
                            id = json.getString("id"),
                            name = json.getString("name"),
                            lat = json.getDouble("lat"),
                            lon = json.getDouble("lon"),
                            radiusM = json.getDouble("radiusM")
                        )
                    }.getOrNull()
                }
            }
        }
    }
}
