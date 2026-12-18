package app.wristpipe.watch

import app.wristpipe.WristPipeDiagnosticLog

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val WATCH_PLAYLIST_SYNC_PATH = "/wristpipe/playlist/sync"
private const val WATCH_PLAYLIST_REQUEST_PATH = "/wristpipe/playlist/request"
private const val WATCH_LIBRARY_REQUEST_PATH = "/wristpipe/playlist/library/request"
private const val WATCH_LIBRARY_RESPONSE_PATH = "/wristpipe/playlist/library/response"

/** Keeps playlist synchronization available even when the Watch app UI is not open. */
class WatchPlaylistSyncService : WearableListenerService() {
    private val playlistRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { WatchPlaylistRepository(applicationContext) }
    private val messageExecutor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(32))

    override fun onMessageReceived(event: MessageEvent) {
        val path = event.path
        val sourceNodeId = event.sourceNodeId
        val payload = event.data.copyOf()
        try {
            messageExecutor.execute { handleMessage(path, sourceNodeId, payload) }
        } catch (_: RejectedExecutionException) {
            WristPipeDiagnosticLog.append(this, "WATCH_MESSAGE_QUEUE_FULL", "path=$path source=$sourceNodeId")
        }
    }

    private fun handleMessage(path: String, sourceNodeId: String, data: ByteArray) {
        when (path) {
            "/wristpipe/diagnostics/watch/request" -> {
                WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_EXPORT_REQUEST_RECEIVED",
                    "source=$sourceNodeId requestBytes=${data.size}")
                try {
                    val response = WristPipeDiagnosticLog.read(this).toByteArray(Charsets.UTF_8)
                    WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_EXPORT_RESPONSE_PREPARED",
                        "destination=$sourceNodeId bytes=${response.size}")
                    Tasks.await(Wearable.getMessageClient(this).sendMessage(
                        sourceNodeId, "/wristpipe/diagnostics/watch/response", response
                    ), 8, TimeUnit.SECONDS)
                    WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_EXPORT_RESPONSE_SENT",
                        "destination=$sourceNodeId bytes=${response.size}")
                } catch (error: Exception) {
                    WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_EXPORT_RESPONSE_FAILED",
                        "error=${error.javaClass.simpleName} message=${error.localizedMessage ?: "none"}")
                }
            }
            WATCH_PLAYLIST_SYNC_PATH -> {
                mergePlaylists(data)
                sendPlaylists(sourceNodeId)
            }
            WATCH_PLAYLIST_REQUEST_PATH -> sendPlaylists(sourceNodeId)
            WATCH_LIBRARY_REQUEST_PATH -> sendWatchLibrary(sourceNodeId)
            else -> Unit
        }
    }

    override fun onDestroy() {
        messageExecutor.shutdown()
        WristPipeDiagnosticLog.append(this, "WATCH_MESSAGE_EXECUTOR_STOPPED", "queued=${messageExecutor.queue.size}")
        super.onDestroy()
    }

    private fun mergePlaylists(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val incoming = root.optJSONArray("playlists") ?: return
            playlistRepository.merge(
                incoming,
                root.optJSONArray("deletedIds") ?: org.json.JSONArray()
            )
        } catch (_: Exception) {
            // Keep the last valid local playlist set if a payload is malformed.
        }
    }

    private fun sendWatchLibrary(nodeId: String) {
        try {
            val library = java.io.File(filesDir, "music")
            val tracks = org.json.JSONArray()
            library.listFiles()?.filter { file ->
                file.isFile && file.extension.lowercase() in setOf("mp3", "m4a")
            }?.sortedBy { it.name.lowercase() }?.forEach { file ->
                tracks.put(JSONObject().put("id", file.name).put("name", file.name).put("size", file.length()))
            }
            val payload = JSONObject().put("version", 1).put("tracks", tracks)
                .toString().toByteArray(Charsets.UTF_8)
            Wearable.getMessageClient(this).sendMessage(nodeId, WATCH_LIBRARY_RESPONSE_PATH, payload)
        } catch (_: Exception) {
            // Keep the existing phone-side library view if the watch library cannot be read.
        }
    }

    private fun sendPlaylists(nodeId: String) {
        Wearable.getMessageClient(this).sendMessage(
            nodeId,
            WATCH_PLAYLIST_SYNC_PATH,
            playlistRepository.payload()
        )
    }
}
