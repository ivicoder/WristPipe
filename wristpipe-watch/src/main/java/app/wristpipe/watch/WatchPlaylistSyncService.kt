package app.wristpipe.watch

import app.wristpipe.WristPipeDiagnosticLog

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.google.android.gms.tasks.Tasks
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val WATCH_PLAYLIST_SYNC_PATH = "/wristpipe/playlist/sync"
private const val WATCH_PLAYLIST_REQUEST_PATH = "/wristpipe/playlist/request"
private const val WATCH_PLAYLIST_PREFS = "wristpipe_playlists"
private const val WATCH_PLAYLIST_KEY = "items"
private const val WATCH_PLAYLIST_DELETED_KEY = "deleted_ids"
private const val WATCH_LIBRARY_REQUEST_PATH = "/wristpipe/playlist/library/request"
private const val WATCH_LIBRARY_RESPONSE_PATH = "/wristpipe/playlist/library/response"

/** Keeps playlist synchronization available even when the Watch app UI is not open. */
class WatchPlaylistSyncService : WearableListenerService() {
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

    private fun playlistRevision(item: JSONObject): Long =
        item.optLong("updatedAt", item.optLong("createdAt", 0L))

    private fun mergePlaylists(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val incoming = root.optJSONArray("playlists") ?: return
            val prefs = getSharedPreferences(WATCH_PLAYLIST_PREFS, MODE_PRIVATE)
            val incomingDeleted = root.optJSONArray("deletedIds") ?: JSONArray()
            val deleted = LinkedHashSet<String>()
            val storedDeleted = JSONArray(prefs.getString(WATCH_PLAYLIST_DELETED_KEY, "[]") ?: "[]")
            for (i in 0 until storedDeleted.length()) storedDeleted.optString(i).takeIf { it.isNotBlank() }?.let { deleted.add(it) }
            for (i in 0 until incomingDeleted.length()) incomingDeleted.optString(i).takeIf { it.isNotBlank() }?.let { deleted.add(it) }
            val existing = JSONArray(prefs.getString(WATCH_PLAYLIST_KEY, "[]") ?: "[]")
            val merged = LinkedHashMap<String, JSONObject>()
            for (i in 0 until existing.length()) {
                existing.optJSONObject(i)?.let { if (it.optString("id") !in deleted) merged[it.optString("id")] = it }
            }
            for (i in 0 until incoming.length()) {
                incoming.optJSONObject(i)?.let { item ->
                    val id = item.optString("id")
                    if (id.isNotBlank() && id !in deleted) {
                        val previous = merged[id]
                        if (previous == null || playlistRevision(item) > playlistRevision(previous)) merged[id] = item
                    }
                }
            }
            val combined = JSONArray()
            merged.values.forEach { combined.put(it) }
            prefs.edit().putString(WATCH_PLAYLIST_KEY, combined.toString()).putString(WATCH_PLAYLIST_DELETED_KEY, JSONArray(deleted).toString()).apply()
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
        val raw = getSharedPreferences(WATCH_PLAYLIST_PREFS, MODE_PRIVATE)
            .getString(WATCH_PLAYLIST_KEY, "[]") ?: "[]"
        val deleted = JSONArray(getSharedPreferences(WATCH_PLAYLIST_PREFS, MODE_PRIVATE).getString(WATCH_PLAYLIST_DELETED_KEY, "[]") ?: "[]")
        val payload = JSONObject().put("version", 2).put("playlists", JSONArray(raw)).put("deletedIds", deleted)
            .toString().toByteArray(Charsets.UTF_8)
        Wearable.getMessageClient(this).sendMessage(nodeId, WATCH_PLAYLIST_SYNC_PATH, payload)
    }
}
