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
import org.json.JSONObject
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
    fun onStatus(requestId: String, message: String, terminal: Boolean)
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
    private val remoteRequestHandler = Handler(Looper.getMainLooper())
    private var remoteRequestTimeout: Runnable? = null
    private var remoteRetryRunnable: Runnable? = null
    private var remoteChannelWatchdog: Runnable? = null
    private var remoteRetryCount = 0
    @Volatile private var remoteReceivedBytes = 0L
    private val temporaryCacheRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { WatchTemporaryCacheRepository(applicationContext) }

    private data class RemoteAudioRequest(
        val id: String,
        val trackId: String,
        val trackName: String,
        var expectedSize: Long
    )

    internal val currentRemoteRequestId: String? get() = activeRemoteRequest?.id
    internal val currentRemoteTrackId: String? get() = activeRemoteRequest?.trackId
    internal val currentRemoteTrackName: String? get() = activeRemoteRequest?.trackName
    internal val currentRemoteExpectedSize: Long get() = activeRemoteRequest?.expectedSize ?: 0L

    internal fun setRemoteAudioReceiveListener(listener: RemoteAudioReceiveListener?) {
        remoteAudioReceiveListener = listener
        val request = activeRemoteRequest
        val source = progressiveAudioDataSource
        if (listener != null && request != null && source != null) mainHandler.post {
            if (remoteAudioReceiveListener === listener && activeRemoteRequestId == request.id) {
                listener.onSourceReady(request.id, source)
                listener.onProgress(request.id, remoteReceivedBytes, request.expectedSize)
            }
        }
    }

    fun requestRemoteAudio(requestId: String, trackId: String, trackName: String, expectedSize: Long) {
        cancelRemoteAudioRequest()
        activeRemoteRequest = RemoteAudioRequest(requestId, trackId, trackName, expectedSize)
        activeRemoteRequestId = requestId
        remoteRetryCount = 0
        remoteReceivedBytes = 0L
        scheduleRemoteRequestTimeout(requestId)
        sendRemotePlayRequest(requestId, false)
    }

    fun updateRemotePlayReady(requestId: String, expectedSize: Long, offset: Long) {
        val request = activeRemoteRequest?.takeIf { it.id == requestId } ?: return
        request.expectedSize = expectedSize
        remoteReceivedBytes = offset.coerceAtLeast(0L)
        scheduleRemoteRequestTimeout(requestId)
    }

    fun handleRemotePlayFailure(requestId: String, message: String, retryable: Boolean) {
        if (activeRemoteRequestId != requestId) return
        if (retryable) scheduleRemoteRetry(requestId, message) else failRemoteRequest(requestId, message)
    }

    fun cancelRemoteAudioRequest() {
        val id = activeRemoteRequestId
        activeRemoteRequestId = null
        activeRemoteRequest = null
        clearRemoteRequestTimeout()
        cancelRemoteRetry()
        cancelRemoteChannelWatchdog()
        remoteReceivedBytes = 0L
        activeRemoteAudioChannel?.let { runCatching { Wearable.getChannelClient(applicationContext).close(it) } }
        activeRemoteAudioChannel = null
        if (id != null) WristPipeDiagnosticLog.append(this, "REMOTE_AUDIO_REQUEST_CANCELLED", "request=$id")
    }

    private fun scheduleRemoteRequestTimeout(id: String) {
        clearRemoteRequestTimeout()
        val r = Runnable { if (activeRemoteRequestId == id) scheduleRemoteRetry(id, "Il canale non ha risposto in tempo.") }
        remoteRequestTimeout = r
        remoteRequestHandler.postDelayed(r, REMOTE_REQUEST_TIMEOUT_MS)
    }
    private fun clearRemoteRequestTimeout() { remoteRequestTimeout?.let(remoteRequestHandler::removeCallbacks); remoteRequestTimeout = null }
    private fun cancelRemoteRetry() { remoteRetryRunnable?.let(remoteRequestHandler::removeCallbacks); remoteRetryRunnable = null }
    private fun cancelRemoteChannelWatchdog() { remoteChannelWatchdog?.let(remoteRequestHandler::removeCallbacks); remoteChannelWatchdog = null }

    private fun scheduleRemoteChannelWatchdog(id: String, observed: Long) {
        cancelRemoteChannelWatchdog()
        val r = Runnable {
            if (activeRemoteRequestId != id || activeRemoteAudioChannel == null) return@Runnable
            if (remoteReceivedBytes <= observed) {
                WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_STALLED", "request=$id bytes=$remoteReceivedBytes observed=$observed")
                activeRemoteAudioChannel?.let { runCatching { Wearable.getChannelClient(applicationContext).close(it) } }
                activeRemoteAudioChannel = null
                scheduleRemoteRetry(id, "Nessun dato ricevuto dal canale per 15 secondi.")
            } else scheduleRemoteChannelWatchdog(id, remoteReceivedBytes)
        }
        remoteChannelWatchdog = r
        remoteRequestHandler.postDelayed(r, REMOTE_CHANNEL_WATCHDOG_MS)
    }

    private fun sendRemotePlayRequest(id: String, retry: Boolean) {
        val request = activeRemoteRequest?.takeIf { it.id == id } ?: return
        Wearable.getNodeClient(applicationContext).connectedNodes.addOnSuccessListener { nodes ->
            if (activeRemoteRequestId != id) return@addOnSuccessListener
            if (nodes.isEmpty()) { scheduleRemoteRetry(id, "Telefono temporaneamente non collegato."); return@addOnSuccessListener }
            val payload = JSONObject().put("id", request.trackId).put("requestId", id)
                .apply { if (retry) { put("offset", remoteReceivedBytes); put("name", request.trackName) } }
                .toString().toByteArray(Charsets.UTF_8)
            Wearable.getMessageClient(applicationContext).sendMessage(nodes.first().id, REMOTE_PLAY_REQUEST_PATH, payload)
                .addOnSuccessListener {
                    if (activeRemoteRequestId == id) {
                        postRemoteStatus(id, if (retry) "Ricollegamento in corso dal byte $remoteReceivedBytes…" else "Avvio trasferimento audio temporaneo…")
                        scheduleRemoteRequestTimeout(id)
                    }
                }
                .addOnFailureListener { scheduleRemoteRetry(id, it.localizedMessage ?: "Invio richiesta audio fallito.") }
        }.addOnFailureListener { scheduleRemoteRetry(id, it.localizedMessage ?: "Telefono non raggiungibile.") }
    }

    private fun scheduleRemoteRetry(id: String, reason: String) {
        if (activeRemoteRequestId != id || remoteRetryRunnable != null) return
        if (remoteRetryCount >= MAX_REMOTE_RETRIES) { failRemoteRequest(id, reason); return }
        remoteRetryCount++
        val attempt = remoteRetryCount
        clearRemoteRequestTimeout()
        cancelRemoteChannelWatchdog()
        activeRemoteAudioChannel?.let { runCatching { Wearable.getChannelClient(applicationContext).close(it) } }
        activeRemoteAudioChannel = null
        val expected = activeRemoteRequest?.expectedSize ?: 0L
        val percent = if (expected > 0L) (remoteReceivedBytes * 100L / expected).toInt() else 0
        postRemoteStatus(id, "Collegamento interrotto. Riprendo dal $percent% (tentativo $attempt/$MAX_REMOTE_RETRIES)…")
        val r = Runnable { remoteRetryRunnable = null; if (activeRemoteRequestId == id) sendRemotePlayRequest(id, true) }
        remoteRetryRunnable = r
        remoteRequestHandler.postDelayed(r, REMOTE_RETRY_DELAY_MS)
    }

    private fun failRemoteRequest(id: String, reason: String) {
        if (activeRemoteRequestId != id) return
        clearRemoteRequestTimeout()
        cancelRemoteRetry()
        cancelRemoteChannelWatchdog()
        progressiveAudioDataSource?.fail(java.io.IOException(reason))
        val received = remoteReceivedBytes
        activeRemoteAudioChannel?.let { runCatching { Wearable.getChannelClient(applicationContext).close(it) } }
        activeRemoteAudioChannel = null
        activeRemoteRequestId = null
        activeRemoteRequest = null
        postRemoteAudioEvent { it.onFailed(id, reason, received) }
        postRemoteStatus(id, "Collegamento instabile: $reason. Ricevuti $received byte.", true)
    }

    private fun postRemoteStatus(id: String, message: String, terminal: Boolean = false) {
        mainHandler.post { remoteAudioReceiveListener?.onStatus(id, message, terminal) }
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
        clearRemoteRequestTimeout()
        cancelRemoteRetry()
        activeRemoteAudioChannel = channel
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
            val offsetAtStart = activeSource.availableBytes()
            remoteReceivedBytes = offsetAtStart
            scheduleRemoteChannelWatchdog(requestId, offsetAtStart)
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
                    remoteReceivedBytes = received
                    scheduleRemoteChannelWatchdog(requestId, received)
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
            clearRemoteRequestTimeout()
            cancelRemoteRetry()
            cancelRemoteChannelWatchdog()
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_COMPLETE",
                "request=$requestId received=$totalReceived expected=${request.expectedSize}")
            val finalCache = File(cacheDir, "wristpipe_remote_" + cacheKey + "." + safeExtension)
            if (finalCache.exists()) finalCache.delete()
            val partial = temp!!
            if (!partial.renameTo(finalCache)) {
                partial.copyTo(finalCache, overwrite = true)
                partial.delete()
            }
            runCatching { temporaryCacheRepository.metadataFile(finalCache).writeText(request.trackName, Charsets.UTF_8) }
            runCatching { temporaryCacheRepository.completionFile(finalCache).writeText(System.currentTimeMillis().toString(), Charsets.UTF_8) }
            activeRemoteRequestId = null
            activeRemoteRequest = null
            postRemoteAudioEvent { it.onCompleted(requestId, finalCache, totalReceived) }
        } catch (error: Exception) {
            val received = source?.availableBytes() ?: 0L
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_ERROR",
                "request=$requestId error=${error.javaClass.simpleName} message=${error.localizedMessage ?: "none"} received=$received")
            if (activeRemoteRequestId == requestId) {
                scheduleRemoteRetry(requestId, error.localizedMessage ?: "Canale audio interrotto.")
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
        remoteRequestHandler.removeCallbacksAndMessages(null)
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
        private const val REMOTE_REQUEST_TIMEOUT_MS = 20_000L
        private const val REMOTE_CHANNEL_WATCHDOG_MS = 15_000L
        private const val REMOTE_RETRY_DELAY_MS = 1_500L
        private const val MAX_REMOTE_RETRIES = 6
        private const val REMOTE_PLAY_REQUEST_PATH = "/wristpipe/remote/play/request"
        private const val CHANNEL_ID = "wristpipe_watch_playback"
        private const val NOTIFICATION_ID = 7321
        private const val REQUEST_OPEN_READER = 7322
        private const val EXTRA_OPEN_READER = "app.wristpipe.watch.OPEN_READER"
    }
}
