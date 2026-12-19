package app.wristpipe.watch

import app.wristpipe.WristPipeDiagnosticLog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.MediaPlayer
import android.media.AudioManager
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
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
 * Owns playback, audio focus, player callbacks and remote-audio reception.
 * The Activity is a UI client and never owns the MediaPlayer or its lifecycle.
 */
internal data class WatchPlaybackSnapshot(val prepared:Boolean,val playing:Boolean,val positionMs:Int,val durationMs:Int,val buffering:Boolean,val currentName:String?)
internal interface WatchPlaybackStateListener {
    fun onPlaybackStateChanged(snapshot: WatchPlaybackSnapshot)
    fun onPlaybackError(message: String)
    fun onQueueChanged(items: List<PlaylistItem>, index: Int)
    fun onQueueStatus(message: String)
    fun onQueueFinished()
}

internal interface RemoteAudioReceiveListener {
    fun onSourceReady(requestId: String, source: ProgressiveAudioDataSource)
    fun onProgress(requestId: String, receivedBytes: Long, expectedSize: Long)
    fun onCompleted(requestId: String, finalFile: File, totalReceived: Long)
    fun onFailed(requestId: String, message: String, receivedBytes: Long)
    fun onChannelClosed(requestId: String, channel: ChannelClient.Channel)
    fun onStatus(requestId: String, message: String, terminal: Boolean)
    fun onRemoteTrackSelected(requestId: String?, trackId: String, trackName: String, expectedSize: Long, cachedFile: File?)
}

internal interface IncomingTransferListener {
    fun onIncomingOffer(incoming: IncomingOffer)
    fun onIncomingOfferError(message: String)
    fun onIncomingTransferStatus(message: String)
    fun onIncomingTransferCompleted(incoming: IncomingOffer, file: File, sha256: String)
    fun onIncomingTransferFailed(message: String)
}

class WatchPlaybackService : Service() {
    inner class LocalBinder : Binder() {
        fun service(): WatchPlaybackService = this@WatchPlaybackService
    }

    internal val playbackSnapshot: WatchPlaybackSnapshot get() = snapshotPlayback()
    private val binder = LocalBinder()
    // Channel reads can outlive an Activity recreation while playback remains active.
    private val playbackIoExecutor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "wristpipe-playback-io").apply { isDaemon = true }
    }
    private val incomingTransferExecutor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "wristpipe-incoming-transfer").apply { isDaemon = true }
    }
    private lateinit var audioFocusController: WatchAudioFocusController
    private var playbackStateListener: WatchPlaybackStateListener? = null
    // Canonical playback queue: it survives Activity recreation with the player.
    private var playbackQueue: List<PlaylistItem> = emptyList()
    private var playbackQueueIndex = -1
    private var queueStartPaused = false
    private var playbackMode = LibraryPlaybackMode.NORMAL
    private var shufflePlayback = false
    private var consecutiveQueueFailures = 0
    private var queueFailurePending = false
    private var mediaPlayer: MediaPlayer? = null
    private var playerPrepared = false
    private var playerPlaying = false
    private var playerBuffering = false
    private var resumeAfterFocusGain = false
    private var pauseWhenPrepared = false
    private var currentPlaybackName: String? = null
    private var fallbackDurationMs = 0
    private var playbackPositionMs = 0
    private var playbackDurationMs = 0
    private var progressiveBufferingListener: ((Boolean) -> Unit)? = null
    private var progressiveAudioDataSource: ProgressiveAudioDataSource? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var activeRemoteRequestId: String? = null
    @Volatile private var activeRemoteRequest: RemoteAudioRequest? = null
    @Volatile private var activeRemoteAudioChannel: ChannelClient.Channel? = null
    @Volatile private var remoteAudioReceiveListener: RemoteAudioReceiveListener? = null
    @Volatile private var incomingTransferListener: IncomingTransferListener? = null
    @Volatile private var pendingIncomingOffer: IncomingOffer? = null
    @Volatile private var acceptedIncomingOfferId: String? = null
    private val incomingTransferRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        WatchIncomingTransferRepository(applicationContext)
    }
    private val remoteRequestHandler = Handler(Looper.getMainLooper())
    private var remoteRequestTimeout: Runnable? = null
    private var remoteRetryRunnable: Runnable? = null
    private var remoteChannelWatchdog: Runnable? = null
    private var remoteRetryCount = 0
    @Volatile private var remoteReceivedBytes = 0L
    private val temporaryCacheRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { WatchTemporaryCacheRepository(applicationContext) }
    private var remoteChannelCallbackRegistered = false
    private var remoteMessageListenerRegistered = false

    private val remoteChannelCallback = object : ChannelClient.ChannelCallback() {
        override fun onChannelOpened(channel: ChannelClient.Channel) {
            when {
                channel.path.startsWith(REMOTE_CHANNEL_PREFIX) -> {
                    val requestId = channel.path.removePrefix(REMOTE_CHANNEL_PREFIX)
                    WristPipeDiagnosticLog.append(this@WatchPlaybackService, "SERVICE_REMOTE_CHANNEL_OPENED", "request=$requestId")
                    runCatching { receiveRemoteAudioChannel(channel, requestId) }
                        .onFailure { error ->
                            WristPipeDiagnosticLog.append(this@WatchPlaybackService, "SERVICE_REMOTE_CHANNEL_REJECTED",
                                "request=$requestId error=${error.javaClass.simpleName}")
                            runCatching { Wearable.getChannelClient(applicationContext).close(channel) }
                        }
                }
                channel.path.startsWith(INCOMING_CHANNEL_PREFIX) -> {
                    val transferId = channel.path.removePrefix(INCOMING_CHANNEL_PREFIX)
                    val incoming = pendingIncomingOffer?.takeIf {
                        it.id == transferId && acceptedIncomingOfferId == transferId
                    }
                    if (incoming == null) {
                        WristPipeDiagnosticLog.append(this@WatchPlaybackService, "SERVICE_INCOMING_CHANNEL_REJECTED", "transfer=$transferId")
                        runCatching { Wearable.getChannelClient(applicationContext).close(channel) }
                    } else receiveIncomingTransferChannel(channel, incoming)
                }
            }
        }
    }

    private val remoteMessageListener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            REMOTE_PLAY_READY_PATH -> receiveRemotePlayReady(event.data)
            REMOTE_PLAY_FAILED_PATH -> receiveRemotePlayFailure(event.data)
            INCOMING_OFFER_PATH -> receiveIncomingOffer(event.data, event.sourceNodeId)
        }
    }

    private data class RemoteAudioRequest(
        val id: String,
        val trackId: String,
        val trackName: String,
        var expectedSize: Long,
        var durationMs: Int = 0,
        var startPaused: Boolean = false
    )

    internal val currentRemoteRequestId: String? get() = activeRemoteRequest?.id
    internal val currentRemoteTrackName: String? get() = activeRemoteRequest?.trackName
    internal val currentRemoteExpectedSize: Long get() = activeRemoteRequest?.expectedSize ?: 0L

    internal fun setIncomingTransferListener(listener: IncomingTransferListener?) {
        incomingTransferListener = listener
        val pending = pendingIncomingOffer
        if (listener != null && pending != null) mainHandler.post {
            if (incomingTransferListener === listener && pendingIncomingOffer?.id == pending.id) {
                listener.onIncomingOffer(pending)
            }
        }
    }

    internal fun acceptIncomingTransfer(incoming: IncomingOffer) {
        if (pendingIncomingOffer?.id != incoming.id) {
            mainHandler.post { incomingTransferListener?.onIncomingTransferFailed("Offerta di trasferimento non più valida.") }
            return
        }
        mainHandler.post { incomingTransferListener?.onIncomingTransferStatus("Invio accettazione…") }
        incomingTransferRepository.sendDecision(incoming)
            .addOnSuccessListener {
                acceptedIncomingOfferId = incoming.id
                mainHandler.post {
                    incomingTransferListener?.onIncomingTransferStatus("Audio accettato. Attendo il canale dal telefono…")
                }
            }
            .addOnFailureListener { error ->
                mainHandler.post {
                    incomingTransferListener?.onIncomingTransferStatus("Accettazione non inviata: ${error.localizedMessage}")
                }
            }
    }

    internal fun rejectIncomingTransfer(incoming: IncomingOffer) {
        if (pendingIncomingOffer?.id != incoming.id) return
        incomingTransferRepository.rejectDecision(incoming)
            .addOnSuccessListener {
                pendingIncomingOffer = null
                acceptedIncomingOfferId = null
                mainHandler.post {
                    stopForegroundPlaybackIfIdle()
                    incomingTransferListener?.onIncomingTransferStatus("Trasferimento rifiutato.")
                }
            }
            .addOnFailureListener { error ->
                mainHandler.post {
                    incomingTransferListener?.onIncomingTransferStatus("Rifiuto non inviato: ${error.localizedMessage}")
                }
            }
    }

    private fun receiveIncomingOffer(data: ByteArray, sourceNodeId: String) {
        try {
            val incoming = incomingTransferRepository.parseOffer(data, sourceNodeId)
            pendingIncomingOffer = incoming
            acceptedIncomingOfferId = null
            mainHandler.post { incomingTransferListener?.onIncomingOffer(incoming) }
        } catch (error: Exception) {
            val message = if (error is org.json.JSONException) {
                "Richiesta di trasferimento non valida."
            } else {
                "Richiesta rifiutata: metadati MP3 non validi."
            }
            WristPipeDiagnosticLog.append(this, "INCOMING_OFFER_REJECTED", "reason=${error.javaClass.simpleName}")
            mainHandler.post { incomingTransferListener?.onIncomingOfferError(message) }
        }
    }

    private fun receiveIncomingTransferChannel(channel: ChannelClient.Channel, incoming: IncomingOffer) {
        mainHandler.post { incomingTransferListener?.onIncomingTransferStatus("Ricezione di ${incoming.name}…") }
        try {
            incomingTransferExecutor.execute {
                try {
                    val received = incomingTransferRepository.receive(channel, incoming)
                    if (pendingIncomingOffer?.id == incoming.id) {
                        pendingIncomingOffer = null
                        acceptedIncomingOfferId = null
                    }
                    mainHandler.post {
                        stopForegroundPlaybackIfIdle()
                        incomingTransferListener?.onIncomingTransferCompleted(incoming, received.file, received.sha256)
                    }
                } catch (error: Exception) {
                    if (pendingIncomingOffer?.id == incoming.id) acceptedIncomingOfferId = null
                    val reason = error.cause?.localizedMessage ?: error.localizedMessage ?: "Errore sconosciuto."
                    WristPipeDiagnosticLog.append(this, "SERVICE_INCOMING_TRANSFER_FAILED",
                        "transfer=${incoming.id} error=${error.javaClass.simpleName} reason=$reason")
                    mainHandler.post {
                        stopForegroundPlaybackIfIdle()
                        incomingTransferListener?.onIncomingTransferFailed(reason)
                    }
                }
            }
        } catch (error: java.util.concurrent.RejectedExecutionException) {
            runCatching { Wearable.getChannelClient(applicationContext).close(channel) }
            mainHandler.post { incomingTransferListener?.onIncomingTransferFailed("Servizio di trasferimento in chiusura.") }
        }
    }

    internal fun setPlaybackStateListener(listener: WatchPlaybackStateListener?) {
        playbackStateListener = listener
        listener?.let { target ->
            mainHandler.post {
                if (playbackStateListener !== target) return@post
                target.onPlaybackStateChanged(snapshotPlayback())
                target.onQueueChanged(playbackQueue, playbackQueueIndex)
            }
        }
    }

    internal fun setPlaybackQueue(
        items: List<PlaylistItem>,
        shuffle: Boolean = false,
        startPaused: Boolean = false,
        mode: LibraryPlaybackMode = LibraryPlaybackMode.NORMAL,
        startIndex: Int = 0
    ) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Playback queue must be changed on the main thread." }
        val validItems = items.filter { it.source == "watch" || it.source == "phone" }
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
        playbackMode = mode
        shufflePlayback = shuffle
        consecutiveQueueFailures = 0
        queueFailurePending = false
        val safeIndex = startIndex.coerceIn(0, (validItems.size - 1).coerceAtLeast(0))
        playbackQueue = if (shuffle && validItems.isNotEmpty()) {
            listOf(validItems[safeIndex]) + validItems.filterIndexed { index, _ -> index != safeIndex }.shuffled()
        } else validItems.toList()
        playbackQueueIndex = when {
            playbackQueue.isEmpty() -> -1
            shuffle -> 0
            else -> safeIndex
        }
        queueStartPaused = startPaused
        publishQueueState()
        if (playbackQueueIndex >= 0) startCurrentQueueItem()
        else finishPlaybackQueue()
    }

    internal fun setShuffleEnabled(enabled: Boolean) {
        if (shufflePlayback == enabled) return
        shufflePlayback = enabled
        if (enabled && playbackQueueIndex in playbackQueue.indices) {
            val prefix = playbackQueue.take(playbackQueueIndex + 1)
            playbackQueue = prefix + playbackQueue.drop(playbackQueueIndex + 1).shuffled()
            publishQueueState()
        }
    }

    internal fun restartQueue(startPaused: Boolean = true): Boolean {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Playback queue must be changed on the main thread." }
        if (playbackQueue.isEmpty()) return false
        playbackQueueIndex = 0
        queueFailurePending = false
        consecutiveQueueFailures = 0
        queueStartPaused = startPaused
        publishQueueState()
        startCurrentQueueItem()
        return true
    }

    internal fun skipNext(): Boolean {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Playback queue must be changed on the main thread." }
        if (playbackQueueIndex !in playbackQueue.indices || playbackQueueIndex >= playbackQueue.lastIndex) return false
        moveQueueIndex(1, completed = false)
        return true
    }

    internal fun skipPrevious(): Boolean {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Playback queue must be changed on the main thread." }
        if (playbackQueueIndex !in playbackQueue.indices || playbackQueueIndex <= 0) return false
        moveQueueIndex(-1, completed = false)
        return true
    }

    private fun moveQueueIndex(step: Int, completed: Boolean) {
        if (playbackQueueIndex !in playbackQueue.indices) return
        val next = playbackQueueIndex + step
        if (next !in playbackQueue.indices) {
            if (completed && playbackMode == LibraryPlaybackMode.LOOP) {
                playbackQueueIndex = 0
            } else if (completed) {
                finishPlaybackQueue()
                return
            } else return
        } else {
            playbackQueueIndex = next
        }
        queueStartPaused = false
        publishQueueState()
        startCurrentQueueItem()
    }

    private fun advancePlaybackQueueOnCompletion() {
        if (playbackMode == LibraryPlaybackMode.SINGLE) {
            finishPlaybackQueue()
            return
        }
        moveQueueIndex(1, completed = true)
    }

    private fun skipUnplayableQueueItem() {
        consecutiveQueueFailures++
        if (consecutiveQueueFailures >= playbackQueue.size || playbackMode == LibraryPlaybackMode.SINGLE) {
            finishPlaybackQueue()
            return
        }
        val next = playbackQueueIndex + 1
        if (next >= playbackQueue.size) {
            if (playbackMode == LibraryPlaybackMode.LOOP) playbackQueueIndex = 0
            else {
                finishPlaybackQueue()
                return
            }
        } else playbackQueueIndex = next
        publishQueueState()
        startCurrentQueueItem()
    }

    /**
     * Handles failures from MediaPlayer in one place. Queue failures advance asynchronously
     * so a synchronous prepare/start failure cannot recurse through the entire queue.
     */
    private fun handlePlaybackFailure(message: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { handlePlaybackFailure(message) }
            return
        }
        if (queueFailurePending) return

        val failedQueue = playbackQueue
        val failedIndex = playbackQueueIndex
        val hasQueueItem = failedIndex in failedQueue.indices

        releaseCurrentPlayer(true)
        releaseProgressiveAudioDataSource()
        currentPlaybackName = null
        fallbackDurationMs = 0
        playbackPositionMs = 0
        playbackDurationMs = 0
        publishPlaybackState()

        if (!hasQueueItem) {
            playbackStateListener?.onPlaybackError(message)
            return
        }

        queueFailurePending = true
        playbackStateListener?.onQueueStatus("$message Passo al brano successivo.")
        mainHandler.post {
            if (playbackQueue === failedQueue && playbackQueueIndex == failedIndex) {
                queueFailurePending = false
                skipUnplayableQueueItem()
            } else {
                queueFailurePending = false
            }
        }
    }

    private fun startCurrentQueueItem() {
        val item = playbackQueue.getOrNull(playbackQueueIndex) ?: return
        val startPaused = queueStartPaused
        queueStartPaused = false
        releasePlayback(preserveQueue = true)

        val localDirectory = File(filesDir, "music")
        val audioFiles = localDirectory.listFiles()?.filter {
            it.isFile && it.extension.lowercase() in setOf("mp3", "m4a")
        }.orEmpty()
        fun normalized(name: String): String = File(name).name.trim()
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .lowercase(java.util.Locale.ROOT)

        val localFile = if (item.source == "watch") {
            audioFiles.firstOrNull { it.name == item.id || it.name == item.name }
                ?: audioFiles.firstOrNull { normalized(it.name) == normalized(item.id) || normalized(it.name) == normalized(item.name) }
        } else {
            audioFiles.firstOrNull { normalized(it.name) == normalized(item.name) }
        }

        if (localFile != null) {
            if (!requestAudioFocus()) {
                playbackStateListener?.onQueueStatus("Impossibile ottenere il controllo audio per ${item.name}.")
                skipUnplayableQueueItem()
                return
            }
            playFile(localFile, item.name, startPaused)
            return
        }

        if (item.source == "watch") {
            playbackStateListener?.onQueueStatus("Brano non trovato sul Watch: ${item.name}. Passo al successivo.")
            skipUnplayableQueueItem()
            return
        }

        val remoteTrack = RemoteMusicTrack(item.id, item.name, item.size)
        val cachedFile = temporaryCacheRepository.remoteFile(remoteTrack)
        if (cachedFile.isFile && item.size > 0L && cachedFile.length() == item.size) {
            val listener = remoteAudioReceiveListener
            if (listener != null) mainHandler.post {
                if (remoteAudioReceiveListener === listener) {
                    listener.onRemoteTrackSelected(null, item.id, item.name, item.size, cachedFile)
                }
            }
            if (!requestAudioFocus()) {
                playbackStateListener?.onQueueStatus("Impossibile ottenere il controllo audio per ${item.name}.")
                skipUnplayableQueueItem()
                return
            }
            playFile(cachedFile, item.name, startPaused)
            return
        }

        if (!requestAudioFocus()) {
            playbackStateListener?.onQueueStatus("Impossibile ottenere il controllo audio per ${item.name}.")
            skipUnplayableQueueItem()
            return
        }
        requestRemoteAudio(java.util.UUID.randomUUID().toString(), item.id, item.name, item.size, startPaused)
    }

    private fun publishQueueState() {
        val items = playbackQueue
        val index = playbackQueueIndex
        mainHandler.post { playbackStateListener?.onQueueChanged(items, index) }
    }

    private fun finishPlaybackQueue() {
        playbackQueue = emptyList()
        playbackQueueIndex = -1
        queueStartPaused = false
        playbackMode = LibraryPlaybackMode.NORMAL
        shufflePlayback = false
        consecutiveQueueFailures = 0
        queueFailurePending = false
        releasePlayback(preserveQueue = true)
        publishQueueState()
        stopForegroundPlaybackIfIdle()
        mainHandler.post { playbackStateListener?.onQueueFinished() }
    }

    /** Stops the media foreground state only after playback and accepted transfers are idle. */
    private fun stopForegroundPlaybackIfIdle() {
        if (playbackQueue.isNotEmpty() || acceptedIncomingOfferId != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        // A bound Activity keeps the service instance alive; this only clears its started state.
        stopSelf()
        WristPipeDiagnosticLog.append(this, "PLAYBACK_FOREGROUND_STOPPED", "queueEmpty=true incomingTransferActive=false")
    }

    private fun snapshotPlayback() = WatchPlaybackSnapshot(playerPrepared, playerPlaying, playbackPositionMs, playbackDurationMs, playerBuffering, currentPlaybackName)
    private fun publishPlaybackState() { val state = snapshotPlayback(); mainHandler.post { playbackStateListener?.onPlaybackStateChanged(state) } }
    fun requestAudioFocus(): Boolean = audioFocusController.request()

    fun playFile(file: File, displayName: String, startPaused: Boolean = false) {
        preparePlayback(displayName, startPaused, 0) { it.setDataSource(file.absolutePath) }
    }
    internal fun playProgressiveAudio(source: ProgressiveAudioDataSource, displayName: String, durationFallbackMs: Int = 0, startPaused: Boolean = false) {
        preparePlayback(displayName, startPaused, durationFallbackMs) { it.setDataSource(source) }
    }
    private fun preparePlayback(displayName: String, startPaused: Boolean, durationFallbackMs: Int, setDataSource: (MediaPlayer) -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "MediaPlayer must be controlled on the main thread." }
        releaseCurrentPlayer(false)
        currentPlaybackName = displayName
        fallbackDurationMs = durationFallbackMs.coerceAtLeast(0)
        resumeAfterFocusGain = false
        pauseWhenPrepared = startPaused
        playbackPositionMs = 0
        playbackDurationMs = fallbackDurationMs
        val player = MediaPlayer().apply {
            setAudioAttributes(audioFocusController.audioAttributes)
            setWakeMode(applicationContext, android.os.PowerManager.PARTIAL_WAKE_LOCK)
        }
        mediaPlayer = player
        try {
            player.setOnInfoListener { source, what, extra ->
                if (mediaPlayer !== source) return@setOnInfoListener false
                when (what) {
                    MediaPlayer.MEDIA_INFO_BUFFERING_START -> playerBuffering = true
                    MediaPlayer.MEDIA_INFO_BUFFERING_END -> playerBuffering = false
                }
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START || what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                    WristPipeDiagnosticLog.append(this, "MEDIAPLAYER_INFO", "what=$what extra=$extra buffering=$playerBuffering")
                    publishPlaybackState()
                    true
                } else false
            }
            player.setOnPreparedListener { ready ->
                if (mediaPlayer !== ready) return@setOnPreparedListener
                playerPrepared = true
                consecutiveQueueFailures = 0
                playerBuffering = false
                playbackDurationMs = runCatching { ready.duration.coerceAtLeast(0) }.getOrDefault(0).takeIf { it > 0 } ?: fallbackDurationMs
                playbackPositionMs = 0
                WristPipeDiagnosticLog.append(this, "MEDIAPLAYER_PREPARED", "name=$displayName duration=$playbackDurationMs")
                if (pauseWhenPrepared) { pauseWhenPrepared = false; resumeAfterFocusGain = false; publishPlaybackState() }
                else startPreparedPlayback()
            }
            player.setOnCompletionListener { completed ->
                if (mediaPlayer !== completed) return@setOnCompletionListener
                playerPlaying = false
                playerPrepared = false
                playbackPositionMs = playbackDurationMs
                publishPlaybackState()
                if (playbackQueueIndex in playbackQueue.indices) {
                    advancePlaybackQueueOnCompletion()
                }
            }
            player.setOnErrorListener { failed, what, extra ->
                if (mediaPlayer !== failed) return@setOnErrorListener true
                playbackPositionMs = runCatching { failed.currentPosition.coerceAtLeast(0) }.getOrDefault(playbackPositionMs)
                WristPipeDiagnosticLog.append(this, "MEDIAPLAYER_ERROR", "name=$displayName what=$what extra=$extra pos=$playbackPositionMs bytes=$remoteReceivedBytes")
                if (activeRemoteRequestId != null && progressiveAudioDataSource != null) {
                    releaseCurrentPlayer(false)
                    handleRemotePlayFailure(activeRemoteRequestId!!, "Il lettore remoto ha interrotto la lettura.", true)
                } else {
                    handlePlaybackFailure("Errore lettore audio ($what/$extra).")
                }
                true
            }
            setDataSource(player)
            player.prepareAsync()
            publishPlaybackState()
        } catch (error: Exception) {
            handlePlaybackFailure("Impossibile avviare la riproduzione: ${error.localizedMessage ?: "errore"}")
        }
    }
    private fun startPreparedPlayback() {
        val player = mediaPlayer ?: return
        if (!playerPrepared) return
        if (!audioFocusController.isHeld && !audioFocusController.request()) {
            resumeAfterFocusGain = true
            playerPlaying = false
            publishPlaybackState()
            return
        }
        try {
            player.start()
            playerPlaying = true
            resumeAfterFocusGain = false
            updatePlaybackProgress()
        } catch (error: Exception) {
            playerPlaying = false
            handlePlaybackFailure("Impossibile avviare la riproduzione: ${error.localizedMessage ?: "errore"}")
        }
        publishPlaybackState()
    }
    private fun handleAudioFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> if (resumeAfterFocusGain && playerPrepared) startPreparedPlayback()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                resumeAfterFocusGain = playerPlaying || (mediaPlayer != null && !playerPrepared)
                if (playerPlaying) runCatching { mediaPlayer?.pause() }
                playerPlaying = false
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeAfterFocusGain = false
                if (playerPlaying) runCatching { mediaPlayer?.pause() }
                playerPlaying = false
            }
        }
        publishPlaybackState()
    }
    fun togglePlayback() {
        val player = mediaPlayer ?: return
        if (!playerPrepared) return
        if (playerPlaying) {
            runCatching { player.pause() }
            updatePlaybackProgress()
            playerPlaying = false
            resumeAfterFocusGain = false
        } else startPreparedPlayback()
        publishPlaybackState()
    }
    fun pausePlayback() {
        if (playerPlaying) runCatching { mediaPlayer?.pause() }
        playerPlaying = false
        resumeAfterFocusGain = false
        updatePlaybackProgress()
        publishPlaybackState()
    }
    fun seekTo(positionMs: Int) {
        val player = mediaPlayer ?: return
        if (!playerPrepared) return
        val limit = playbackDurationMs.takeIf { it > 0 } ?: Int.MAX_VALUE
        runCatching { player.seekTo(positionMs.coerceIn(0, limit)) }
        updatePlaybackProgress()
        publishPlaybackState()
    }
    fun refreshPlaybackProgress() { updatePlaybackProgress(); publishPlaybackState() }
    private fun updatePlaybackProgress() {
        val player = mediaPlayer ?: return
        if (!playerPrepared) return
        val duration = runCatching { player.duration.coerceAtLeast(0) }.getOrDefault(0).takeIf { it > 0 } ?: fallbackDurationMs.takeIf { it > 0 } ?: playbackDurationMs
        val position = runCatching { player.currentPosition.coerceAtLeast(0) }.getOrDefault(playbackPositionMs)
        playbackPositionMs = if (duration > 0) position.coerceIn(0, duration) else position
        if (duration > 0) playbackDurationMs = duration
    }
    fun releasePlayback(preserveQueue: Boolean = false) {
        cancelRemoteAudioRequest()
        releaseCurrentPlayer(true)
        releaseProgressiveAudioDataSource()
        if (!preserveQueue) {
            playbackQueue = emptyList()
            playbackQueueIndex = -1
            queueStartPaused = false
            publishQueueState()
        }
        currentPlaybackName = null
        fallbackDurationMs = 0
        playbackPositionMs = 0
        playbackDurationMs = 0
        publishPlaybackState()
    }
    private fun releaseCurrentPlayer(abandonFocus: Boolean) {
        val old = mediaPlayer
        mediaPlayer = null
        playerPrepared = false
        playerPlaying = false
        playerBuffering = false
        pauseWhenPrepared = false
        if (old != null) runCatching { old.release() }
        if (abandonFocus) { resumeAfterFocusGain = false; audioFocusController.abandon() }
    }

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

    fun requestRemoteAudio(requestId: String, trackId: String, trackName: String, expectedSize: Long, startPaused: Boolean = false) {
        cancelRemoteAudioRequest()
        activeRemoteRequest = RemoteAudioRequest(requestId, trackId, trackName, expectedSize, startPaused = startPaused)
        activeRemoteRequestId = requestId
        val listener = remoteAudioReceiveListener
        if (listener != null) mainHandler.post {
            if (remoteAudioReceiveListener === listener && activeRemoteRequestId == requestId) {
                listener.onRemoteTrackSelected(requestId, trackId, trackName, expectedSize, null)
            }
        }
        activeRemoteRequestId = requestId
        remoteRetryCount = 0
        remoteReceivedBytes = 0L
        scheduleRemoteRequestTimeout(requestId)
        sendRemotePlayRequest(requestId, false)
    }

    fun updateRemotePlayReady(requestId: String, expectedSize: Long, offset: Long, durationMs: Int = 0) {
        val request = activeRemoteRequest?.takeIf { it.id == requestId } ?: return
        request.expectedSize = expectedSize
        request.durationMs = durationMs.coerceAtLeast(0)
        remoteReceivedBytes = offset.coerceAtLeast(0L)
        scheduleRemoteRequestTimeout(requestId)
    }

    fun handleRemotePlayFailure(requestId: String, message: String, retryable: Boolean) {
        if (activeRemoteRequestId != requestId) return
        if (retryable) scheduleRemoteRetry(requestId, message) else failRemoteRequest(requestId, message)
    }

    internal fun receiveRemotePlayReady(data: ByteArray) {
        try {
            val response = JSONObject(String(data, Charsets.UTF_8))
            val id = response.optString("requestId")
            val request = activeRemoteRequest?.takeIf { it.id == id } ?: return
            request.expectedSize = response.optLong("size", request.expectedSize).coerceAtLeast(0L)
            request.durationMs = response.optLong("durationMs", 0L)
                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            remoteReceivedBytes = response.optLong("offset", remoteReceivedBytes).coerceAtLeast(0L)
            scheduleRemoteRequestTimeout(id)
            postRemoteAudioEvent { it.onProgress(id, remoteReceivedBytes, request.expectedSize) }
            postRemoteStatus(id, "Ricezione audio: " +
                (if (request.expectedSize > 0L) (remoteReceivedBytes * 100L / request.expectedSize).toInt() else 0) +
                "% · " + response.optString("name", request.trackName))
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(this, "REMOTE_PLAY_READY_PARSE_FAILED", error.javaClass.simpleName)
        }
    }

    internal fun receiveRemotePlayFailure(data: ByteArray) {
        try {
            val response = JSONObject(String(data, Charsets.UTF_8))
            val id = response.optString("requestId")
            if (activeRemoteRequestId != id) return
            handleRemotePlayFailure(
                id,
                response.optString("message", "errore dal telefono"),
                response.optBoolean("retryable", true)
            )
        } catch (error: Exception) {
            val id = activeRemoteRequestId ?: return
            postRemoteStatus(id, "Il telefono ha segnalato un errore durante la richiesta audio.")
            WristPipeDiagnosticLog.append(this, "REMOTE_PLAY_FAILURE_PARSE_FAILED", error.javaClass.simpleName)
        }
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
        val failedRequest = activeRemoteRequest?.takeIf { it.id == id }
        clearRemoteRequestTimeout()
        cancelRemoteRetry()
        cancelRemoteChannelWatchdog()
        val received = remoteReceivedBytes
        activeRemoteAudioChannel?.let { runCatching { Wearable.getChannelClient(applicationContext).close(it) } }
        activeRemoteAudioChannel = null
        activeRemoteRequestId = null
        activeRemoteRequest = null
        postRemoteAudioEvent { it.onFailed(id, reason, received) }
        postRemoteStatus(id, "Collegamento instabile: $reason. Ricevuti $received byte.", true)

        // A terminal request may advance the queue only if it still belongs to
        // the currently selected Phone item. A missing/stale request must never
        // skip an unrelated item that has since become current.
        mainHandler.post {
            val current = playbackQueue.getOrNull(playbackQueueIndex)
            if (failedRequest != null && current?.source == "phone" && current.id == failedRequest.trackId) {
                handlePlaybackFailure("Impossibile ricevere ${failedRequest.trackName}: $reason.")
            } else {
                WristPipeDiagnosticLog.append(
                    this,
                    "REMOTE_FAILURE_QUEUE_MISMATCH",
                    "request=$id requestTrack=${failedRequest?.trackId ?: "none"} currentTrack=${current?.id ?: "none"}"
                )
            }
        }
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
            mainHandler.post { if (activeRemoteRequestId == requestId && mediaPlayer == null) playProgressiveAudio(activeSource, request.trackName, request.durationMs, request.startPaused) }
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
            mainHandler.post {
                progressiveBufferingListener?.invoke(buffering)
                playerBuffering = buffering
                publishPlaybackState()
            }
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
        audioFocusController = WatchAudioFocusController(applicationContext, ::handleAudioFocusChange)
        Wearable.getChannelClient(applicationContext).registerChannelCallback(remoteChannelCallback)
            .addOnSuccessListener { remoteChannelCallbackRegistered = true }
            .addOnFailureListener { error ->
                WristPipeDiagnosticLog.append(this, "SERVICE_REMOTE_CHANNEL_LISTENER_FAILED", error.javaClass.simpleName)
            }
        Wearable.getMessageClient(applicationContext).addListener(remoteMessageListener)
            .addOnSuccessListener { remoteMessageListenerRegistered = true }
            .addOnFailureListener { error ->
                WristPipeDiagnosticLog.append(this, "SERVICE_REMOTE_MESSAGE_LISTENER_FAILED", error.javaClass.simpleName)
            }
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
        if (remoteChannelCallbackRegistered) {
            Wearable.getChannelClient(applicationContext).unregisterChannelCallback(remoteChannelCallback)
            remoteChannelCallbackRegistered = false
        }
        if (remoteMessageListenerRegistered) {
            Wearable.getMessageClient(applicationContext).removeListener(remoteMessageListener)
            remoteMessageListenerRegistered = false
        }
        remoteRequestHandler.removeCallbacksAndMessages(null)
        remoteAudioReceiveListener = null
        playbackQueue = emptyList()
        playbackQueueIndex = -1
        queueStartPaused = false
        playbackMode = LibraryPlaybackMode.NORMAL
        shufflePlayback = false
        consecutiveQueueFailures = 0
        playbackIoExecutor.shutdownNow()
        incomingTransferExecutor.shutdownNow()
        incomingTransferListener = null
        pendingIncomingOffer = null
        acceptedIncomingOfferId = null
        setProgressiveBufferingListener(null)
        releaseProgressiveAudioDataSource()
        releaseCurrentPlayer(true)
        audioFocusController.abandon()
        playbackStateListener = null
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
        private const val REMOTE_PLAY_READY_PATH = "/wristpipe/remote/play/ready"
        private const val REMOTE_PLAY_FAILED_PATH = "/wristpipe/remote/play/failed"
        private const val REMOTE_CHANNEL_PREFIX = "/wristpipe/remote/play/data/"
        private const val INCOMING_OFFER_PATH = "/wristpipe/transfer/offer"
        private const val INCOMING_CHANNEL_PREFIX = "/wristpipe/transfer/data/"
        private const val CHANNEL_ID = "wristpipe_watch_playback"
        private const val NOTIFICATION_ID = 7321
        private const val REQUEST_OPEN_READER = 7322
        private const val EXTRA_OPEN_READER = "app.wristpipe.watch.OPEN_READER"
    }
}
