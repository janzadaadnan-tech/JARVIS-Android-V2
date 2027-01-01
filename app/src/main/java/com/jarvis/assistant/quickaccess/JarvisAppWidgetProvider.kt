package com.jarvis.assistant.quickaccess

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.jarvis.assistant.R
import com.jarvis.assistant.data.repository.JarvisRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JarvisAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    companion object {
        private const val REQ_SPEAK = 3011
        private const val REQ_BRIEF = 3012
        private const val REQ_CONTROLS = 3013
        private const val REQ_ROOT = 3014

        fun refreshAll(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, JarvisAppWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                ids.forEach { updateWidget(context, manager, it) }
            } catch (_: Exception) {
                // Safe no-op if widget subsystem is unavailable
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_jarvis)

            val summary = try {
                val repo = JarvisRepository(context)
                val pending = repo.loadReminders()
                    .filter { !it.isCompleted }
                    .sortedBy { it.triggerAtMillis }
                if (pending.isEmpty()) {
                    "Ready • No pending tasks"
                } else {
                    val next = pending.first()
                    val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
                    "${pending.size} task${if (pending.size == 1) "" else "s"} • Next: ${next.title.take(22)} (${fmt.format(Date(next.triggerAtMillis))})"
                }
            } catch (_: Exception) {
                "Ready for voice commands"
            }

            views.setTextViewText(R.id.widget_status_text, summary)
            views.setOnClickPendingIntent(
                R.id.widget_root,
                createLaunchPendingIntent(context, REQ_ROOT, JarvisQuickAccess.ACTION_VOICE_LISTEN)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_speak,
                createLaunchPendingIntent(context, REQ_SPEAK, JarvisQuickAccess.ACTION_VOICE_LISTEN)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_brief,
                createLaunchPendingIntent(context, REQ_BRIEF, JarvisQuickAccess.ACTION_MORNING_BRIEFING)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_controls,
                createLaunchPendingIntent(context, REQ_CONTROLS, JarvisQuickAccess.ACTION_OPEN_CONTROLS)
            )

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun createLaunchPendingIntent(
            context: Context,
            requestCode: Int,
            action: String
        ): PendingIntent {
            val intent = JarvisQuickAccess.buildLaunchIntent(context, action)
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
