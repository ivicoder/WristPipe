package app.wristpipe.phone

import app.wristpipe.WristPipeDiagnosticLog

import android.net.Uri
import android.media.MediaMetadataRetriever
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import android.provider.DocumentsContract
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val SERVICE_BATTERY_REQUEST = "/wristpipe/status/battery/request"
private const val SERVICE_BATTERY_RESPONSE = "/wristpipe/status/battery/response"
private const val SERVICE_LIBRARY_REQUEST = "/wristpipe/remote/library/request"
private const val SERVICE_LIBRARY_RESPONSE = "/wristpipe/remote/library/response"
private const val SERVICE_PLAY_REQUEST = "/wristpipe/remote/play/request"
private const val SERVICE_PLAY_READY = "/wristpipe/remote/play/ready"
private const val SERVICE_PLAY_FAILED = "/wristpipe/remote/play/failed"
private const val SERVICE_CHANNEL_PREFIX = "/wristpipe/remote/play/data/"
private const val SERVICE_TREE_PREF = "phone_music_tree_uri"
private const val SERVICE_PLAYLIST_SYNC = "/wristpipe/playlist/sync"
private const val SERVICE_PLAYLIST_REQUEST = "/wristpipe/playlist/request"
private const val SERVICE_WATCH_LIBRARY_RESPONSE = "/wristpipe/playlist/library/response"
private const val SERVICE_WATCH_LIBRARY_KEY = "wristpipe_watch_library_json"
private const val SERVICE_PLAYLIST_DELETED_KEY = "wristpipe_playlist_deleted_ids"
private const val SERVICE_ACCEPT = "/wristpipe/transfer/accept"
private const val SERVICE_TRANSFER_STATUS = "/wristpipe/transfer/status"
private const val SERVICE_BUFFER_SIZE = 512 * 1024
private const val ACTION_KEEP_TRANSFER_ALIVE = "app.wristpipe.phone.KEEP_TRANSFER_ALIVE"

/** Handles Data Layer requests independently of the companion Activity lifecycle. */
class PhoneWearableListenerService : WearableListenerService() {
    private data class MusicDocument(val id: String, val name: String, val size: Long, val uri: Uri)
    private val activeRequests = ConcurrentHashMap.newKeySet<String>()
    private val pendingLibraryNodes = ConcurrentHashMap.newKeySet<String>()
    // Richieste leggere serializzate e limitate; trasferimenti audio su executor separato.
    private val requestExecutor = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(32),
        { runnable -> Thread(runnable, "WristPipePhoneRequests") },
        ThreadPoolExecutor.AbortPolicy()
    )
    private val transferExecutor = Executors.newFixedThreadPool(2)
    private var transferWakeLock: PowerManager.WakeLock? = null
    private val notificationId = 7314
    private val notificationChannelId = "wristpipe_audio_transfer"

    override fun onCreate() {
        super.onCreate()
        WristPipeDiagnosticLog.append(this, "PHONE_SERVICE_CREATE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                notificationChannelId,
                "Trasferimento audio WristPipe",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Mantiene attivo il trasferimento audio verso lo smartwatch." }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: android.content.Intent?, flags: Int, startId: Int): Int {
        WristPipeDiagnosticLog.append(this, "PHONE_SERVICE_START_COMMAND",
            "startId=$startId action=${intent?.action ?: "none"}")
        return START_NOT_STICKY
    }

    private fun keepTransferServiceStarted() {
        val intent = android.content.Intent(this, PhoneWearableListenerService::class.java)
            .setAction(ACTION_KEEP_TRANSFER_ALIVE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)
            WristPipeDiagnosticLog.append(this, "PHONE_SERVICE_START_REQUESTED")
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(this, "PHONE_SERVICE_START_FAILED",
                "error=${error.javaClass.simpleName} message=${error.localizedMessage ?: "none"}")
        }
    }

    private fun beginForegroundTransfer(trackName: String) {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, notificationChannelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("WristPipe · invio audio")
            .setContentText("Invio di $trackName allo smartwatch")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(notificationId, notification)
        }
        try {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (transferWakeLock?.isHeld != true) {
                transferWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WristPipe:AudioTransfer")
                    .apply { setReferenceCounted(false); acquire(10 * 60 * 1000L) }
            }
        } catch (_: Exception) { }
    }

    private fun endForegroundTransferIfIdle() {
        if (activeRequests.isEmpty()) {
            try { transferWakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
            transferWakeLock = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
            else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            WristPipeDiagnosticLog.append(this, "PHONE_TRANSFER_IDLE_STOP_REQUESTED")
            stopSelf()
        }
    }

    override fun onDestroy() {
        // Lo shutdown lascia terminare i task già accettati senza interrompere i trasferimenti.
        requestExecutor.shutdown()
        transferExecutor.shutdown()
        if (activeRequests.isEmpty()) {
            try { transferWakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
            transferWakeLock = null
        }
        WristPipeDiagnosticLog.append(this, "PHONE_SERVICE_DESTROY",
            "active=" + activeRequests.size + " requestQueued=" + requestExecutor.queue.size +
                " requestActive=" + requestExecutor.activeCount + " requestTerminated=" + requestExecutor.isTerminated +
                " transferShutdown=" + transferExecutor.isShutdown + " transferTerminated=" + transferExecutor.isTerminated)
        super.onDestroy()
    }

    override fun onMessageReceived(event: MessageEvent) {
        WristPipeDiagnosticLog.append(this, "PHONE_MESSAGE_RECEIVED", "path=${event.path} source=${event.sourceNodeId}")
        val nodeId = event.sourceNodeId
        when (event.path) {
            SERVICE_BATTERY_REQUEST -> enqueueControlRequest(event.path, nodeId, event.data) {
                handleBatteryRequest(nodeId)
            }
            "/wristpipe/diagnostics/watch/response" -> enqueueControlRequest(event.path, nodeId, event.data) { payload ->
                val content = String(payload, Charsets.UTF_8)
                WristPipeDiagnosticLog.append(this, "WATCH_DIAGNOSTIC_LOG_RECEIVED", "bytes=" + payload.size)
                getSharedPreferences("wristpipe_diagnostics", MODE_PRIVATE).edit()
                    .putString("watch_log", content).apply()
            }
            SERVICE_LIBRARY_REQUEST -> {
                if (!pendingLibraryNodes.add(nodeId)) {
                    WristPipeDiagnosticLog.append(this, "LIBRARY_REQUEST_DUPLICATE_COALESCED", "node=" + nodeId)
                } else {
                    val accepted = enqueueControlRequest(event.path, nodeId, event.data) {
                        try { sendRemoteLibrary(nodeId) }
                        finally { pendingLibraryNodes.remove(nodeId) }
                    }
                    if (!accepted) pendingLibraryNodes.remove(nodeId)
                }
            }
            SERVICE_PLAY_REQUEST -> {
                val payload = event.data.copyOf()
                keepTransferServiceStarted()
                beginForegroundTransfer("brano audio")
                transferExecutor.execute { sendRemoteTrack(nodeId, payload) }
            }
            SERVICE_PLAYLIST_SYNC -> enqueueControlRequest(event.path, nodeId, event.data) { payload ->
                savePlaylists(payload, nodeId)
            }
            SERVICE_PLAYLIST_REQUEST -> enqueueControlRequest(event.path, nodeId, event.data) {
                sendPlaylists(nodeId)
            }
            SERVICE_WATCH_LIBRARY_RESPONSE -> enqueueControlRequest(event.path, nodeId, event.data) { payload ->
                saveWatchLibrary(payload)
            }
            SERVICE_ACCEPT -> {
                val payload = event.data.copyOf()
                keepTransferServiceStarted()
                beginForegroundTransfer("file audio")
                transferExecutor.execute { sendOfflineTransfer(nodeId, payload) }
            }
            else -> super.onMessageReceived(event)
        }
    }

    private fun enqueueControlRequest(
        path: String,
        nodeId: String,
        data: ByteArray,
        handler: (ByteArray) -> Unit
    ): Boolean {
        val payload = data.copyOf()
        return try {
            requestExecutor.execute {
                WristPipeDiagnosticLog.append(this, "PHONE_REQUEST_PROCESSING_STARTED",
                    "path=" + path + " node=" + nodeId)
                try {
                    handler(payload)
                } catch (error: Exception) {
                    WristPipeDiagnosticLog.append(this, "PHONE_REQUEST_PROCESSING_FAILED",
                        "path=" + path + " node=" + nodeId + " error=" + error.javaClass.simpleName +
                            " message=" + (error.localizedMessage ?: "none"))
                } finally {
                    WristPipeDiagnosticLog.append(this, "PHONE_REQUEST_PROCESSING_FINISHED",
                        "path=" + path + " node=" + nodeId)
                }
            }
            WristPipeDiagnosticLog.append(this, "PHONE_REQUEST_QUEUED",
                "path=" + path + " node=" + nodeId + " queued=" + requestExecutor.queue.size)
            true
        } catch (_: RejectedExecutionException) {
            WristPipeDiagnosticLog.append(this, "PHONE_REQUEST_QUEUE_FULL",
                "path=" + path + " node=" + nodeId + " queued=" + requestExecutor.queue.size)
            false
        }
    }

    private fun handleBatteryRequest(nodeId: String) {
        WristPipeDiagnosticLog.append(this, "BATTERY_REQUEST_RECEIVED", "source=" + nodeId)
        val battery = registerReceiver(
            null,
            android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        )
        val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
        WristPipeDiagnosticLog.append(this, "BATTERY_VALUE_READ",
            "level=" + level + " scale=" + scale + " percent=" + percent)
        val response = JSONObject().put("level", percent).toString().toByteArray(Charsets.UTF_8)
        Wearable.getMessageClient(this).sendMessage(nodeId, SERVICE_BATTERY_RESPONSE, response)
            .addOnSuccessListener {
                WristPipeDiagnosticLog.append(this, "BATTERY_RESPONSE_SENT",
                    "destination=" + nodeId + " percent=" + percent + " bytes=" + response.size)
            }.addOnFailureListener { error ->
                WristPipeDiagnosticLog.append(this, "BATTERY_RESPONSE_SEND_FAILED",
                    "error=" + error.javaClass.simpleName)
            }
    }

    private fun sendOfflineTransfer(nodeId: String, data: ByteArray) {
        val accepted = try { JSONObject(String(data, Charsets.UTF_8)) } catch (_: Exception) { return }
        if (!accepted.optBoolean("accepted")) {
            getSharedPreferences("wristpipe_phone", MODE_PRIVATE).edit()
                .remove("pending_offline_transfer").apply()
            return
        }
        val prefs = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
        val pending = try { JSONObject(prefs.getString("pending_offline_transfer", null) ?: return) }
            catch (_: Exception) { return }
        val transferId = pending.optString("id")
        if (transferId.isBlank() || accepted.optString("id") != transferId) return
        val requestKey = "offline:" + transferId
        if (!activeRequests.add(requestKey)) return
        beginForegroundTransfer(pending.optString("name", "file audio"))
        var channel: com.google.android.gms.wearable.ChannelClient.Channel? = null
        try {
            val uri = Uri.parse(pending.getString("uri"))
            val expectedSize = pending.getLong("size")
            val client = Wearable.getChannelClient(this)
            channel = Tasks.await(client.openChannel(nodeId, "/wristpipe/transfer/data/" + transferId))
                ?: error("Impossibile aprire il canale di trasferimento.")
            val rawOutput = Tasks.await(client.getOutputStream(channel))
            BufferedOutputStream(rawOutput, SERVICE_BUFFER_SIZE).use { output ->
                contentResolver.openInputStream(uri).use { rawInput ->
                    val input = requireNotNull(rawInput) { "Il file originale non è più accessibile." }
                    BufferedInputStream(input, SERVICE_BUFFER_SIZE).use { source ->
                        val buffer = ByteArray(SERVICE_BUFFER_SIZE)
                        var sent = 0L
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            sent += count
                        }
                        output.flush()
                        require(sent == expectedSize) { "Trasferimento incompleto: $sent / $expectedSize byte." }
                    }
                }
            }
            prefs.edit().remove("pending_offline_transfer").apply()
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(notificationId, buildTransferNotification("File inviato: " + pending.optString("name")))
        } catch (error: Exception) {
            try { channel?.let { Wearable.getChannelClient(this).close(it) } } catch (_: Exception) { }
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(notificationId, buildTransferNotification(
                "Trasferimento non completato: " + (error.cause?.localizedMessage ?: error.localizedMessage)
            ))
        } finally {
            activeRequests.remove(requestKey)
            endForegroundTransferIfIdle()
        }
    }

    private fun buildTransferNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, notificationChannelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("WristPipe · trasferimento")
            .setContentText(message)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun playlistRevision(item: JSONObject): Long =
        item.optLong("updatedAt", item.optLong("createdAt", 0L))

    private fun savePlaylists(data: ByteArray, sourceNodeId: String) {
        try {
            val incoming = JSONObject(String(data, Charsets.UTF_8))
            val incomingArray = incoming.optJSONArray("playlists") ?: error("Formato playlist non valido.")
            val incomingDeleted = incoming.optJSONArray("deletedIds") ?: JSONArray()
            val prefs = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
            val oldRoot = try { JSONObject(prefs.getString("wristpipe_playlists_json", null) ?: "{}") }
                catch (_: Exception) { JSONObject() }
            val oldArray = oldRoot.optJSONArray("playlists") ?: JSONArray()
            val deleted = LinkedHashSet<String>()
            val storedDeleted = JSONArray(prefs.getString(SERVICE_PLAYLIST_DELETED_KEY, "[]") ?: "[]")
            for (i in 0 until storedDeleted.length()) storedDeleted.optString(i).takeIf { it.isNotBlank() }?.let { deleted.add(it) }
            for (i in 0 until incomingDeleted.length()) incomingDeleted.optString(i).takeIf { it.isNotBlank() }?.let { deleted.add(it) }

            val merged = LinkedHashMap<String, JSONObject>()
            for (i in 0 until oldArray.length()) {
                oldArray.optJSONObject(i)?.let { item ->
                    val id = item.optString("id")
                    if (id.isNotBlank() && id !in deleted) merged[id] = item
                }
            }
            for (i in 0 until incomingArray.length()) {
                incomingArray.optJSONObject(i)?.let { item ->
                    val id = item.optString("id")
                    if (id.isNotBlank() && id !in deleted) {
                        val previous = merged[id]
                        if (previous == null || playlistRevision(item) > playlistRevision(previous)) merged[id] = item
                    }
                }
            }
            val combined = JSONArray()
            merged.values.forEach { combined.put(it) }
            val root = JSONObject().put("version", 2).put("playlists", combined)
            prefs.edit()
                .putString("wristpipe_playlists_json", root.toString())
                .putString(SERVICE_PLAYLIST_DELETED_KEY, JSONArray(deleted).toString())
                .apply()
        } catch (_: Exception) {
            // Ignore malformed playlist payloads; local data remains intact.
        }
    }

    private fun sendPlaylists(nodeId: String) {
        val prefs = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
        val raw = prefs.getString("wristpipe_playlists_json", null)
        val root = try { JSONObject(raw ?: "{}") } catch (_: Exception) { JSONObject() }
        if (root.optJSONArray("playlists") == null) root.put("playlists", JSONArray())
        root.put("version", 2)
        root.put("deletedIds", JSONArray(prefs.getString(SERVICE_PLAYLIST_DELETED_KEY, "[]") ?: "[]"))
        Wearable.getMessageClient(this).sendMessage(nodeId, SERVICE_PLAYLIST_SYNC,
            root.toString().toByteArray(Charsets.UTF_8))
    }

    private fun saveWatchLibrary(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val tracks = root.optJSONArray("tracks") ?: JSONArray()
            val normalized = JSONObject().put("version", 1).put("tracks", tracks)
            getSharedPreferences("wristpipe_phone", MODE_PRIVATE).edit()
                .putString(SERVICE_WATCH_LIBRARY_KEY, normalized.toString())
                .apply()
        } catch (_: Exception) {
            // Preserve the last valid Watch library snapshot.
        }
    }

    private fun listPhoneMusic(): List<MusicDocument> {
        WristPipeDiagnosticLog.append(this, "LIBRARY_SCAN_BEGIN")
        val rawTree = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
            .getString(SERVICE_TREE_PREF, null)
        if (rawTree.isNullOrBlank()) {
            WristPipeDiagnosticLog.append(this, "LIBRARY_SCAN_NO_FOLDER_CONFIGURED")
            return emptyList()
        }
        return try {
            val tree = Uri.parse(rawTree)
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val found = mutableListOf<MusicDocument>()
            val cursor = contentResolver.query(childrenUri, projection, null, null, null)
            if (cursor == null) {
                WristPipeDiagnosticLog.append(this, "LIBRARY_SCAN_QUERY_NULL")
            } else {
                cursor.use {
                    val idCol = it.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val sizeCol = it.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val mimeCol = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    WristPipeDiagnosticLog.append(this, "LIBRARY_SCAN_COLUMNS",
                        "id=" + idCol + " name=" + nameCol + " size=" + sizeCol + " mime=" + mimeCol)
                    while (it.moveToNext() && found.size < 120) {
                        if (idCol < 0 || nameCol < 0) continue
                        val id = it.getString(idCol) ?: continue
                        val name = it.getString(nameCol) ?: continue
                        val mime = if (mimeCol >= 0) it.getString(mimeCol)?.lowercase() else null
                        val lower = name.lowercase()
                        val supported = lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
                            mime in setOf("audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/aac")
                        if (!supported) continue
                        val size = if (sizeCol >= 0 && !it.isNull(sizeCol)) it.getLong(sizeCol) else 0L
                        found.add(MusicDocument(id, name, size,
                            DocumentsContract.buildDocumentUriUsingTree(tree, id)))
                    }
                }
            }
            val sorted = found.sortedBy { it.name.lowercase() }
            WristPipeDiagnosticLog.append(this, "LIBRARY_SCAN_FINISHED",
                "found=" + sorted.size + " capped=" + (found.size >= 120))
            sorted
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(this, "LIBRARY_SCAN_FAILED",
                "error=" + error.javaClass.simpleName + " message=" + (error.localizedMessage ?: "none"))
            throw error
        }
    }

    private fun readAudioDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private fun sendRemoteLibrary(nodeId: String) {
        WristPipeDiagnosticLog.append(this, "LIBRARY_SEND_BEGIN", "node=" + nodeId)
        try {
            val tracks = listPhoneMusic()
            WristPipeDiagnosticLog.append(this, "LIBRARY_SEND_TRACKS_READY", "node=" + nodeId + " count=" + tracks.size)
            val array = JSONArray()
            tracks.forEach { track ->
                array.put(JSONObject().put("id", track.id).put("name", track.name).put("size", track.size))
            }
            val payload = JSONObject().put("version", 1).put("tracks", array)
                .toString().toByteArray(Charsets.UTF_8)
            WristPipeDiagnosticLog.append(this, "LIBRARY_SEND_MESSAGE_BEGIN",
                "node=" + nodeId + " bytes=" + payload.size + " tracks=" + tracks.size)
            Tasks.await(Wearable.getMessageClient(this).sendMessage(nodeId, SERVICE_LIBRARY_RESPONSE, payload))
            WristPipeDiagnosticLog.append(this, "LIBRARY_SEND_MESSAGE_SUCCESS",
                "node=" + nodeId + " bytes=" + payload.size + " tracks=" + tracks.size)
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(this, "LIBRARY_SEND_FAILED",
                "node=" + nodeId + " error=" + error.javaClass.simpleName +
                    " message=" + (error.localizedMessage ?: "none") +
                    " cause=" + (error.cause?.javaClass?.simpleName ?: "none"))
        } finally {
            WristPipeDiagnosticLog.append(this, "LIBRARY_SEND_FINISHED", "node=" + nodeId)
        }
    }

    private fun sendRemoteTrack(nodeId: String, data: ByteArray) {
        val request = try { JSONObject(String(data, Charsets.UTF_8)) } catch (_: Exception) { return }
        val documentId = request.optString("id")
        val requestId = request.optString("requestId")
        val offset = request.optLong("offset", 0L).coerceAtLeast(0L)
        if (documentId.isBlank() || requestId.isBlank()) return
        val requestKey = requestId
        if (!activeRequests.add(requestKey)) {
            WristPipeDiagnosticLog.append(this, "AUDIO_SEND_DUPLICATE_IGNORED", "request=" + requestId + " node=" + nodeId)
            return
        }
        WristPipeDiagnosticLog.append(this, "AUDIO_SEND_BEGIN",
            "request=$requestId node=$nodeId offset=$offset")
        var channel: com.google.android.gms.wearable.ChannelClient.Channel? = null
        try {
            val track = listPhoneMusic().firstOrNull { it.id == documentId }
                ?: error("Brano non trovato nella cartella collegata.")
            require(track.size > 0L && offset <= track.size) { "Posizione di ripresa non valida." }
            val durationMs = readAudioDurationMs(track.uri)
            val ready = JSONObject()
                .put("requestId", requestId)
                .put("name", track.name)
                .put("size", track.size)
                .put("durationMs", durationMs)
                .put("offset", offset)
                .toString().toByteArray(Charsets.UTF_8)
            Tasks.await(Wearable.getMessageClient(this).sendMessage(nodeId, SERVICE_PLAY_READY, ready))
            val client = Wearable.getChannelClient(this)
            channel = Tasks.await(client.openChannel(nodeId, SERVICE_CHANNEL_PREFIX + requestId))
                ?: error("Impossibile aprire il canale verso il Watch.")
            val rawOutput = Tasks.await(client.getOutputStream(channel))
            BufferedOutputStream(rawOutput, SERVICE_BUFFER_SIZE).use { output ->
                contentResolver.openInputStream(track.uri).use { rawInput ->
                    val input = requireNotNull(rawInput) { "Il telefono non riesce a leggere il file selezionato." }
                    BufferedInputStream(input, SERVICE_BUFFER_SIZE).use { source ->
                        var remaining = offset
                        while (remaining > 0L) {
                            val skipped = source.skip(remaining)
                            if (skipped > 0L) {
                                remaining -= skipped
                            } else {
                                val consumed = source.read()
                                if (consumed < 0) error("Impossibile raggiungere il punto di ripresa del file.")
                                remaining--
                            }
                        }
                        val buffer = ByteArray(SERVICE_BUFFER_SIZE)
                        var sent = offset
                        var lastLogged = sent
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            sent += count
                            if (sent - lastLogged >= 4L * 1024L * 1024L) {
                                WristPipeDiagnosticLog.append(this@PhoneWearableListenerService, "AUDIO_BYTES_SENT",
                                    "request=$requestId sent=$sent total=${track.size}")
                                lastLogged = sent
                            }
                        }
                        output.flush()
                        WristPipeDiagnosticLog.append(this@PhoneWearableListenerService, "AUDIO_SEND_COMPLETE",
                            "request=$requestId sent=$sent total=${track.size}")
                        require(sent == track.size) {
                            "Trasferimento incompleto: " + sent + " di " + track.size + " byte."
                        }
                    }
                }
            }
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(this, "AUDIO_SEND_ERROR",
                "request=$requestId sentNode=$nodeId error=${error.javaClass.simpleName} message=${error.localizedMessage ?: "none"}")
            try { channel?.let { Wearable.getChannelClient(this).close(it) } } catch (_: Exception) { }
            try {
                val failed = JSONObject()
                    .put("requestId", requestId)
                    .put("offset", offset)
                    .put("retryable", true)
                    .put("message", error.cause?.localizedMessage ?: error.localizedMessage ?: "Errore di trasferimento")
                    .toString().toByteArray(Charsets.UTF_8)
                Tasks.await(Wearable.getMessageClient(this).sendMessage(nodeId, SERVICE_PLAY_FAILED, failed))
            } catch (_: Exception) { }
        } finally {
            activeRequests.remove(requestKey)
            endForegroundTransferIfIdle()
        }
    }
}
