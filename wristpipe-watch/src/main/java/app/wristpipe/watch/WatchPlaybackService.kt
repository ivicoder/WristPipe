package app.wristpipe.watch

import app.wristpipe.WristPipeDiagnosticLog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Keeps the Watch playback session in the foreground while audio is playing or buffering.
 * The MediaPlayer remains controlled by MainActivity in this first migration step; the
 * foreground service protects the process while the Activity is stopped by the display.
 */
class WatchPlaybackService : Service() {

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Riproduzione WristPipe",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene attiva la riproduzione audio sullo smartwatch."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        WristPipeDiagnosticLog.append(this, "PLAYBACK_SERVICE_STARTED", "startId=$startId")
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        WristPipeDiagnosticLog.append(this, "PLAYBACK_SERVICE_STOPPED")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("WristPipe")
            .setContentText("Riproduzione audio attiva")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "wristpipe_watch_playback"
        private const val NOTIFICATION_ID = 7321
    }
}
