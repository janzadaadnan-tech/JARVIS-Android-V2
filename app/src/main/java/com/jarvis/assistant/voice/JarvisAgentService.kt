package com.jarvis.assistant.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.quickaccess.JarvisQuickAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Visible companion for the existing microphone foreground service.
 * It owns the optional floating voice orb; ContinuousListeningService remains the
 * single microphone owner so Android never sees two competing mic sessions.
 */
class JarvisAgentService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var orb: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val open = PendingIntent.getActivity(
            this, 8201, JarvisQuickAccess.buildLaunchIntent(this, JarvisQuickAccess.ACTION_VOICE_LISTEN),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 8202, Intent(this, JarvisAgentService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_jarvis)
            .setContentTitle("JARVIS Agent Active")
            .setContentText("Floating voice access is ready.")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Stop orb", stop)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        showOrbIfAllowed()
        scope.launch {
            ContinuousListeningService.listeningState.collect { state ->
                val label = when (state) {
                    ListeningState.WAKE_WORD_DETECTED, ListeningState.LISTENING -> "JARVIS • Listening..."
                    ListeningState.PROCESSING -> "JARVIS • Executing..."
                    ListeningState.RESPONDING -> "JARVIS • Done"
                    ListeningState.PERMISSION_REQUIRED -> "JARVIS • Mic permission needed"
                    ListeningState.ERROR -> "JARVIS • Listener issue"
                    else -> "JARVIS • Tap to speak"
                }
                orb?.text = label
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        showOrbIfAllowed()
        return START_STICKY
    }

    private fun showOrbIfAllowed() {
        if (!Settings.canDrawOverlays(this) || orb != null) return
        val manager = getSystemService(WINDOW_SERVICE) as? WindowManager ?: return
        val pill = TextView(this).apply {
            text = "JARVIS • Tap to speak"
            textSize = 12f
            setTextColor(0xFFEAF7FF.toInt())
            setPadding(18, 12, 18, 12)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 48f
                setColor(0xE61A3552.toInt())
                setStroke(2, 0xFF43C7FF.toInt())
            }
            elevation = 12f
            setOnClickListener {
                val launch = JarvisQuickAccess.buildLaunchIntent(this@JarvisAgentService, JarvisQuickAccess.ACTION_VOICE_LISTEN)
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(launch) }
            }
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 12
            y = 110
        }
        try {
            manager.addView(pill, params)
            windowManager = manager
            orb = pill
        } catch (_: Exception) {
            orb = null
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "JARVIS Agent", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Persistent status for the optional floating JARVIS voice orb."
                    setShowBadge(false)
                }
            )
        }
    }

    override fun onDestroy() {
        runCatching { orb?.let { windowManager?.removeView(it) } }
        orb = null
        windowManager = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_agent_overlay"
        private const val NOTIFICATION_ID = 8200
        private const val ACTION_STOP = "com.jarvis.assistant.STOP_AGENT_ORB"

        fun start(context: Context) {
            val intent = Intent(context, JarvisAgentService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, JarvisAgentService::class.java))
        }
    }
}
