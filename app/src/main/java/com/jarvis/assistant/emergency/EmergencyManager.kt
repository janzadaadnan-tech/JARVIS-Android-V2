package com.jarvis.assistant.emergency

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.model.PhoneActionResult
import com.jarvis.assistant.data.security.SecureStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TrustedContact(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phoneNumber: String
)

data class EmergencyLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float
) {
    fun mapsLink(): String = "https://maps.google.com/?q=$latitude,$longitude"
}

/**
 * Explicit-authorization-only Emergency Assistant.
 * Never silently sends SMS or shares location — always prepares the message and waits for owner confirmation.
 */
class EmergencyManager(private val context: Context) {

    private val secureStore = SecureStore(context)

    fun loadTrustedContacts(): List<TrustedContact> {
        val raw = secureStore.getString(KEY_TRUSTED_CONTACTS) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name").trim()
                    val phone = obj.optString("phoneNumber").trim()
                    if (name.isNotEmpty() && phone.isNotEmpty()) {
                        add(
                            TrustedContact(
                                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                                name = name,
                                phoneNumber = phone
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveTrustedContacts(contacts: List<TrustedContact>) {
        val arr = JSONArray()
        contacts.take(5).forEach { contact ->
            arr.put(JSONObject().apply {
                put("id", contact.id)
                put("name", contact.name.take(60))
                put("phoneNumber", contact.phoneNumber.take(30))
            })
        }
        secureStore.putString(KEY_TRUSTED_CONTACTS, arr.toString())
    }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun getLastKnownLocationIfPermitted(): EmergencyLocation? {
        if (!hasLocationPermission()) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best?.let { EmergencyLocation(it.latitude, it.longitude, it.accuracy) }
    }

    fun buildSosMessage(
        customNote: String = "",
        includeLocation: Boolean = true,
        location: EmergencyLocation? = null
    ): String = buildString {
        append("EMERGENCY ALERT: I need help right now.")
        if (customNote.isNotBlank()) {
            append(" ")
            append(customNote.trim())
        }
        if (includeLocation && location != null) {
            append("\nMy last known location: ")
            append(location.mapsLink())
        }
    }

    fun openPreparedEmergencySms(contacts: List<TrustedContact>, messageBody: String): PhoneActionResult {
        if (contacts.isEmpty()) {
            return PhoneActionResult.Failed("No trusted emergency contacts configured yet.")
        }
        val recipientList = contacts.joinToString(";") { it.phoneNumber.replace(Regex("""[^\d+]"""), "") }
        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:$recipientList")
                putExtra("sms_body", messageBody)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            PhoneActionResult.Success("Emergency SMS drafted for ${contacts.joinToString { it.name }}. Tap Send in your SMS app.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not open SMS app: ${e.localizedMessage ?: "No SMS app found."}")
        }
    }

    fun dialPrimaryContact(contact: TrustedContact): PhoneActionResult {
        val cleanPhone = contact.phoneNumber.replace(Regex("""[^\d+]"""), "")
        if (cleanPhone.length < 3) {
            return PhoneActionResult.Failed("Saved emergency phone number for ${contact.name} is invalid.")
        }
        val canDirectCall = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        return try {
            val action = if (canDirectCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
            val intent = Intent(action, Uri.parse("tel:$cleanPhone")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val verb = if (canDirectCall) "Calling" else "Opening dialer for"
            PhoneActionResult.Success("$verb emergency contact ${contact.name}.")
        } catch (e: Exception) {
            PhoneActionResult.Failed("Could not start emergency call: ${e.localizedMessage ?: "Dialer unavailable."}")
        }
    }

    companion object {
        private const val KEY_TRUSTED_CONTACTS = "emergency_trusted_contacts"
    }
}
