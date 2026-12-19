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
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import java.io.BufferedInputStream
import java.io.File
import java.security.MessageDigest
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
internal interface RemoteAudioReceiveListener {
    fun onSourceReady(requestId: String, source: ProgressiveAudioDataSource)
    fun onProgress(requestId: String, receivedBytes: Long, expectedSize: Long)
    fun onCompleted(requestId: String, finalFile: File, totalReceived: Long)
    fun onFailed(requestId: String, message: String, receivedBytes: Long)
    fun onChannelClosed(requestId: String, channel: ChannelClient.Channel)
}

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
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var activeRemoteRequestId: String? = null
    @Volatile private var activeRemoteRequest: RemoteAudioRequest? = null
    @Volatile private var activeRemoteAudioChannel: ChannelClient.Channel? = null
    @Volatile private var remoteAudioReceiveListener: RemoteAudioReceiveListener? = null

    private data class RemoteAudioRequest(
        val id: String,
        val trackId: String,
        val trackName: String,
        val expectedSize: Long
    )

    internal fun setRemoteAudioReceiveListener(listener: RemoteAudioReceiveListener?) {
        remoteAudioReceiveListener = listener
    }

    fun beginRemoteAudioRequest(requestId: String, trackId: String, trackName: String, expectedSize: Long) {
        activeRemoteRequest = RemoteAudioRequest(requestId, trackId, trackName, expectedSize)
        activeRemoteRequestId = requestId
    }

    fun cancelRemoteAudioRequest() {
        activeRemoteRequestId = null
        activeRemoteRequest = null
        activeRemoteAudioChannel?.let { channel ->
            runCatching { Wearable.getChannelClient(applicationContext).close(channel) }
        }
        activeRemoteAudioChannel = null
    }

    internal fun receiveRemoteAudioChannel(channel: ChannelClient.Channel, requestId: String) {
        playbackIoExecutor.execute {
            receiveRemoteAudioChannelOnIo(channel, requestId)
        }
    }

    private fun postRemoteAudioEvent(event: (RemoteAudioReceiveListener) -> Unit) {
        mainHandler.post { remoteAudioReceiveListener?.let(event) }
    }

    private fun receiveRemoteAudioChannelOnIo(channel: ChannelClient.Channel, requestId: String) {
        val request = activeRemoteRequest?.takeIf { it.id == requestId }
        if (request == null || activeRemoteRequestId != requestId) {
            runCatching { Wearable.getChannelClient(applicationContext).close(channel) }
            return
        }
        var source: ProgressiveAudioDataSource? = null
        var temp: File? = null
        try {
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_BEGIN",
                "request=$requestId expected=${request.expectedSize}")
            val channelInput = Tasks.await(Wearable.getChannelClient(applicationContext).getInputStream(channel))
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_INPUT_OPEN", "request=$requestId")
            val safeExtension = File(request.trackName).extension.lowercase()
                .takeIf { it in setOf("mp3", "m4a") } ?: "audio"
            val cacheKey = MessageDigest.getInstance("SHA-256")
                .digest(request.trackId.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            temp = File(cacheDir, "wristpipe_remote_" + cacheKey + "." + safeExtension + ".part")
            val activeSource = synchronized(this) {
                progressiveAudioDataSource ?: run {
                    if (temp!!.exists()) temp!!.delete()
                    createProgressiveAudioDataSource(temp!!, request.expectedSize).also { source ->
                        postRemoteAudioEvent { it.onSourceReady(requestId, source) }
                    }
                }
            }
            source = activeSource
            activeRemoteAudioChannel = channel
            val offsetAtStart = activeSource.availableBytes()
            postRemoteAudioEvent { it.onProgress(requestId, offsetAtStart, request.expectedSize) }

            BufferedInputStream(channelInput, REMOTE_BUFFER_SIZE).use { input ->
                val buffer = ByteArray(REMOTE_BUFFER_SIZE)
                var lastReportedBytes = offsetAtStart
                var lastReportAt = SystemClock.elapsedRealtime()
                while (true) {
                    if (activeRemoteRequestId != requestId) throw java.io.IOException("Richiesta audio annullata.")
                    val count = input.read(buffer)
                    if (count < 0) break
                    activeSource.append(buffer, 0, count)
                    val received = activeSource.availableBytes()
                    val now = SystemClock.elapsedRealtime()
                    if (received - lastReportedBytes >= REMOTE_PROGRESS_BYTES || now - lastReportAt >= REMOTE_PROGRESS_INTERVAL_MS) {
                        postRemoteAudioEvent { it.onProgress(requestId, received, request.expectedSize) }
                        lastReportedBytes = received
                        lastReportAt = now
                    }
                }
            }
            if (activeRemoteRequestId != requestId) throw java.io.IOException("Richiesta audio annullata.")
            val totalReceived = activeSource.availableBytes()
            require(request.expectedSize <= 0L || totalReceived == request.expectedSize) {
                "Canale chiuso a " + totalReceived + " di " + request.expectedSize + " byte."
            }
            activeSource.finish()
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_COMPLETE",
                "request=$requestId received=$totalReceived expected=${request.expectedSize}")
            val finalCache = File(cacheDir, "wristpipe_remote_" + cacheKey + "." + safeExtension)
            if (finalCache.exists()) finalCache.delete()
            val partial = temp!!
            if (!partial.renameTo(finalCache)) {
                partial.copyTo(finalCache, overwrite = true)
                partial.delete()
            }
            activeRemoteRequestId = null
            activeRemoteRequest = null
            postRemoteAudioEvent { it.onCompleted(requestId, finalCache, totalReceived) }
        } catch (error: Exception) {
            val received = source?.availableBytes() ?: 0L
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_ERROR",
                "request=$requestId error=${error.javaClass.simpleName} message=${error.localizedMessage ?: "none"} received=$received")
            if (activeRemoteRequestId == requestId) {
                postRemoteAudioEvent { it.onFailed(requestId, error.localizedMessage ?: "Canale audio interrotto.", received) }
            } else {
                temp?.let { runCatching { it.delete() } }
            }
        } finally {
            if (activeRemoteAudioChannel === channel) activeRemoteAudioChannel = null
            runCatching { Wearable.getChannelClient(applicationContext).close(channel) }
            postRemoteAudioEvent { it.onChannelClosed(requestId, channel) }
        }
    }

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
        cancelRemoteAudioRequest()
        remoteAudioReceiveListener = null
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
        private const val REMOTE_BUFFER_SIZE = 512 * 1024
        private const val REMOTE_PROGRESS_BYTES = 1024L * 1024L
        private const val REMOTE_PROGRESS_INTERVAL_MS = 400L
        private const val CHANNEL_ID = "wristpipe_watch_playback"
        private const val NOTIFICATION_ID = 7321
        private const val REQUEST_OPEN_READER = 7322
        private const val EXTRA_OPEN_READER = "app.wristpipe.watch.OPEN_READER"
    }
}
