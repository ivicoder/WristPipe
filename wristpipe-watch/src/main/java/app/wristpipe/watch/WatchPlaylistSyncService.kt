package app.wristpipe.watch

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONArray
import org.json.JSONObject

private const val WATCH_PLAYLIST_SYNC_PATH = "/wristpipe/playlist/sync"
private const val WATCH_PLAYLIST_REQUEST_PATH = "/wristpipe/playlist/request"
private const val WATCH_PLAYLIST_PREFS = "wristpipe_playlists"
private const val WATCH_PLAYLIST_KEY = "items"

/** Keeps playlist synchronization available even when the Watch app UI is not open. */
class WatchPlaylistSyncService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WATCH_PLAYLIST_SYNC_PATH -> mergePlaylists(event.data)
            WATCH_PLAYLIST_REQUEST_PATH -> sendPlaylists(event.sourceNodeId)
            else -> super.onMessageReceived(event)
        }
    }

    private fun mergePlaylists(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val incoming = root.optJSONArray("playlists") ?: return
            val prefs = getSharedPreferences(WATCH_PLAYLIST_PREFS, MODE_PRIVATE)
            val existing = JSONArray(prefs.getString(WATCH_PLAYLIST_KEY, "[]") ?: "[]")
            val merged = LinkedHashMap<String, JSONObject>()
            for (i in 0 until existing.length()) {
                existing.optJSONObject(i)?.let { merged[it.optString("id")] = it }
            }
            for (i in 0 until incoming.length()) {
                incoming.optJSONObject(i)?.let { merged[it.optString("id")] = it }
            }
            val combined = JSONArray()
            merged.values.forEach { combined.put(it) }
            prefs.edit().putString(WATCH_PLAYLIST_KEY, combined.toString()).apply()
        } catch (_: Exception) {
            // Keep the last valid local playlist set if a payload is malformed.
        }
    }

    private fun sendPlaylists(nodeId: String) {
        val raw = getSharedPreferences(WATCH_PLAYLIST_PREFS, MODE_PRIVATE)
            .getString(WATCH_PLAYLIST_KEY, "[]") ?: "[]"
        val payload = JSONObject().put("version", 1).put("playlists", JSONArray(raw))
            .toString().toByteArray(Charsets.UTF_8)
        Wearable.getMessageClient(this).sendMessage(nodeId, WATCH_PLAYLIST_SYNC_PATH, payload)
    }
}
