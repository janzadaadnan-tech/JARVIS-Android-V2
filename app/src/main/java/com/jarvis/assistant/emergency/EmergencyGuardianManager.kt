package com.jarvis.assistant.emergency
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import java.util.Date
/** Builds a transparent SOS draft; sending always requires a user-visible share action. */
class EmergencyGuardianManager(private val context: Context) {
    private val emergency = EmergencyManager(context)
    fun buildDraft(note: String = "Please contact me. I need help."): String {
        val location = emergency.getLastKnownLocationIfPermitted()
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val battery = if (level >= 0 && scale > 0) "${level * 100 / scale}%" else "unknown"
        val timestamp = DateFormat.format("yyyy-MM-dd HH:mm:ss", Date()).toString()
        return buildString {
            append("JARVIS EMERGENCY ALERT\n").append(note.trim().ifBlank { "I need help." })
            append("\nTime: ").append(timestamp).append("\nBattery: ").append(battery)
            if (location != null) append("\nLocation: ").append(location.mapsLink())
            else append("\nLocation: unavailable (permission or GPS unavailable)")
        }
    }
    fun shareDraft(note: String = "Please contact me. I need help.") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "Emergency alert")
            putExtra(Intent.EXTRA_TEXT, buildDraft(note)); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Choose how to share SOS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
