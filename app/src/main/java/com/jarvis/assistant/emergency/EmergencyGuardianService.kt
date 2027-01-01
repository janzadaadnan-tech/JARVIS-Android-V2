package com.jarvis.assistant.emergency

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R

/**
 * User-started, visible Emergency Mode session. It deliberately does not open the camera or
 * microphone itself: capture must be initiated from a foreground UI with runtime permission
 * and clear recording indicators. The persistent notification makes the active session obvious.
 */
class EmergencyGuardianService : Service() {
    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "JARVIS Emergency Mode", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val open = PendingIntent.getActivity(this, 10, Intent(this, MainActivity::class.java), PendingFlags)
        val stop = PendingIntent.getService(this, 11, Intent(this, EmergencyGuardianService::class.java).setAction(ACTION_STOP), PendingFlags)
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_jarvis)
            .setContentTitle("JARVIS Emergency Mode Active")
            .setContentText("Visible SOS session is active. Tap to return to JARVIS.")
            .setContentIntent(open)
            .addAction(0, "End Emergency Mode", stop)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.jarvis.assistant.emergency.START"
        const val ACTION_STOP = "com.jarvis.assistant.emergency.STOP"
        private const val CHANNEL = "jarvis_emergency_mode"
        private const val NOTIFICATION_ID = 4401
        private val PendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
    }
}
