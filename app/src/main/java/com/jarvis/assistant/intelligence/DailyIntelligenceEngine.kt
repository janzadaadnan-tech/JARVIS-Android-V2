package com.jarvis.assistant.intelligence

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.model.DeviceInfo
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.network.IntelSource
import com.jarvis.assistant.network.WeatherReport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CalendarEventSummary(
    val title: String,
    val startMillis: Long
)

data class DailyIntelligenceReport(
    val generatedAtMillis: Long,
    val weather: WeatherReport?,
    val headlines: String?,
    val sources: List<IntelSource>,
    val activeReminders: List<ReminderItem>,
    val upcomingCalendarEvents: List<CalendarEventSummary>,
    val calendarPermissionGranted: Boolean,
    val memoryCount: Int,
    val deviceInfo: DeviceInfo,
    val weatherNote: String? = null,
    val newsNote: String? = null
)

object DailyIntelligenceEngine {

    fun hasCalendarPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun readUpcomingEvents(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        windowHours: Int = 24,
        limit: Int = 6
    ): List<CalendarEventSummary> {
        if (!hasCalendarPermission(context)) return emptyList()
        val endMillis = nowMillis + windowHours * 3_600_000L
        return try {
            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, nowMillis)
            ContentUris.appendId(builder, endMillis)
            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN
            )
            val events = mutableListOf<CalendarEventSummary>()
            context.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                while (cursor.moveToNext() && events.size < limit) {
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx)?.trim().orEmpty() else ""
                    val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else 0L
                    if (title.isNotEmpty() && begin >= nowMillis) {
                        events.add(CalendarEventSummary(title, begin))
                    }
                }
            }
            events
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun formatReport(report: DailyIntelligenceReport): String = buildString {
        val timeFmt = SimpleDateFormat("EEE, MMM d • HH:mm", Locale.getDefault())
        append("Daily Intelligence Report (${timeFmt.format(Date(report.generatedAtMillis))})\n")

        append("\nDevice: ${report.deviceInfo.batteryPercent}% battery")
        if (report.deviceInfo.isCharging) append(" (charging)")
        append(" • ${report.deviceInfo.networkStatus}")
        append(" • ${String.format(Locale.US, "%.1f", report.deviceInfo.freeStorageGb)} GB free")
        append(" • ${report.memoryCount} saved memories")

        append("\n\nWeather: ")
        if (report.weather != null) {
            val w = report.weather
            append("${w.locationLabel} — ${w.temperatureC}°C (feels ${w.feelsLikeC}°C), ${w.condition}, humidity ${w.humidityPercent}%, wind ${w.windKph} km/h")
            if (w.highC != null && w.lowC != null) {
                append(", H ${w.highC}°C / L ${w.lowC}°C")
            }
            if (w.rainChancePercent != null) {
                append(", rain chance ${w.rainChancePercent}%")
            }
        } else {
            append(report.weatherNote ?: "Not fetched — set a city in Command Center for live Open-Meteo weather.")
        }

        val pending = report.activeReminders.filter { !it.isCompleted }.sortedBy { it.triggerAtMillis }.take(5)
        append("\n\nReminders (${pending.size} shown):")
        if (pending.isEmpty()) {
            append(" None active.")
        } else {
            val itemFmt = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
            pending.forEach { r ->
                append("\n• ${r.title} (${itemFmt.format(Date(r.triggerAtMillis))})")
            }
        }

        append("\n\nCalendar (next 24h): ")
        when {
            !report.calendarPermissionGranted -> append("Calendar permission not granted (optional).")
            report.upcomingCalendarEvents.isEmpty() -> append("No upcoming events found.")
            else -> {
                val calFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                report.upcomingCalendarEvents.forEach { ev ->
                    append("\n• ${ev.title} (${calFmt.format(Date(ev.startMillis))})")
                }
            }
        }

        if (!report.headlines.isNullOrBlank()) {
            append("\n\nBriefing Headlines:\n${report.headlines.trim()}")
        } else if (!report.newsNote.isNullOrBlank()) {
            append("\n\nBriefing Headlines: ${report.newsNote}")
        }

        val datedSources = report.sources.filter { it.url.startsWith("https://", ignoreCase = true) }.take(5)
        if (datedSources.isNotEmpty()) {
            append("\n\nSources:")
            datedSources.forEach { src ->
                val datePart = src.publishedAt?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                append("\n• ${src.title}$datePart — ${src.url}")
            }
        }
    }
}
