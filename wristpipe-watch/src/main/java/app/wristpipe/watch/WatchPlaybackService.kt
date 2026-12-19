package app.wristpipe.watch

import app.wristpipe.WristPipeDiagnosticLog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import androidx.core.app.NotificationCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status

/**
 * Process-scoped owner of the platform MediaPlayer session.
 *
 * The Activity binds for access to the session. Playback callbacks and remote
 * stream orchestration are migrated into this service in the following steps.
 */
class WatchPlaybackService : Service() {
    inner class LocalBinder : Binder() {
        fun service(): WatchPlaybackService = this@WatchPlaybackService
    }

    private val binder = LocalBinder()
    // Channel reads can outlive an Activity recreation while playback remains active.
    private val playbackIoExecutor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "wristpipe-playback-io").apply { isDaemon = true }
    }

    internal fun executePlaybackIo(task: () -> Unit) {
        playbackIoExecutor.execute(task)
    }
    internal lateinit var playbackSession: WatchPlaybackSession
        private set
    internal lateinit var audioFocusController: WatchAudioFocusController
        private set
    private var audioFocusChangeListener: ((Int) -> Unit)? = null
    private var progressiveBufferingListener: ((Boolean) -> Unit)? = null
    private var progressiveAudioDataSource: ProgressiveAudioDataSource? = null

    fun setAudioFocusChangeListener(listener: ((Int) -> Unit)?) {
        audioFocusChangeListener = listener
    }

    fun setProgressiveBufferingListener(listener: ((Boolean) -> Unit)?) {
        progressiveBufferingListener = listener
    }

    @Synchronized
    internal fun createProgressiveAudioDataSource(
        file: java.io.File,
        expectedSize: Long
    ): ProgressiveAudioDataSource {
        progressiveAudioDataSource?.close()
        return ProgressiveAudioDataSource(file, expectedSize) { buffering ->
            progressiveBufferingListener?.invoke(buffering)
        }.also { progressiveAudioDataSource = it }
    }

    @Synchronized
    internal fun releaseProgressiveAudioDataSource(source: ProgressiveAudioDataSource? = null) {
        val owned = progressiveAudioDataSource
        if (source == null || owned === source) progressiveAudioDataSource = null
        (if (source == null) owned else source)?.close()
    }

    override fun onCreate() {
        super.onCreate()
        audioFocusController = WatchAudioFocusController(applicationContext) { change ->
            audioFocusChangeListener?.invoke(change)
        }
        playbackSession = WatchPlaybackSession(
            WatchMediaPlayerFactory(applicationContext, audioFocusController.audioAttributes)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Riproduzione WristPipe",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene accessibile la riproduzione audio sullo smartwatch."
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
        WristPipeDiagnosticLog.append(this, "PLAYBACK_SERVICE_STARTED", "startId=$startId ongoingActivity=true")
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        playbackIoExecutor.shutdownNow()
        setProgressiveBufferingListener(null)
        releaseProgressiveAudioDataSource()
        audioFocusController.abandon()
        playbackSession.release()
        WristPipeDiagnosticLog.append(this, "PLAYBACK_SERVICE_STOPPED")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun buildNotification(): Notification {
        val openReaderIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_READER, true)
        }
        val openReaderPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_READER,
            openReaderIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("WristPipe")
            .setContentText("Riproduzione audio attiva · Tocca per aprire il lettore")
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setContentIntent(openReaderPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)

        val ongoingActivity = OngoingActivity.Builder(this, NOTIFICATION_ID, builder)
            .setTouchIntent(openReaderPendingIntent)
            .setStatus(
                Status.Builder()
                    .addTemplate("Riproduzione audio attiva")
                    .build()
            )
            .build()
        ongoingActivity.apply(this)
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "wristpipe_watch_playback"
        private const val NOTIFICATION_ID = 7321
        private const val REQUEST_OPEN_READER = 7322
        private const val EXTRA_OPEN_READER = "app.wristpipe.watch.OPEN_READER"
    }
}
