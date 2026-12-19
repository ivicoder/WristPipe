package app.wristpipe.watch

import android.content.Context
import com.google.android.gms.wearable.Wearable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owns the remote phone-library lifecycle: request throttling, Wearable request,
 * response validation/deduplication, observable tracks and persisted snapshot.
 * Playback and navigation remain owned by MainActivity/WatchPlaybackService.
 */
internal class WatchPhoneLibraryController(context: Context) {
    private val appContext = context.applicationContext
    val state = WatchPhoneLibraryState()
    private var lastRequestAt = 0L

    /** Returns false only when a non-forced request is still inside the throttle window. */
    fun request(force: Boolean = true, onStatus: (String) -> Unit = {}): Boolean {
        val now = System.currentTimeMillis()
        if (!force && now - lastRequestAt < REQUEST_MIN_INTERVAL_MS) return false
        onStatus("Richiedo libreria musicale del telefono…")

        Wearable.getNodeClient(appContext).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    onStatus("Telefono non collegato. Verifica Wear OS e Bluetooth.")
                    return@addOnSuccessListener
                }
                lastRequestAt = System.currentTimeMillis()
                Wearable.getMessageClient(appContext)
                    .sendMessage(nodes.first().id, REQUEST_PATH, byteArrayOf(1))
                    .addOnSuccessListener { onStatus("Richiesta libreria inviata al telefono.") }
                    .addOnFailureListener { error ->
                        onStatus("Richiesta libreria fallita: " + error.localizedMessage)
                    }
            }
            .addOnFailureListener { error ->
                onStatus("Telefono non raggiungibile: " + error.localizedMessage)
            }
        return true
    }

    /** Reads the last valid snapshot without publishing Compose state. */
    fun loadSnapshot(): List<RemoteMusicTrack> {
        val raw = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(SNAPSHOT_KEY, null)
            ?: return emptyList()
        return runCatching { parseTracks(raw.toByteArray(Charsets.UTF_8)) }.getOrDefault(emptyList())
    }

    /** A live response always wins over a snapshot loaded by background startup work. */
    fun restoreSnapshotIfEmpty(snapshot: List<RemoteMusicTrack>) {
        if (state.tracks.isEmpty() && snapshot.isNotEmpty()) state.replaceTracks(snapshot)
    }

    /** Validates, de-duplicates and atomically publishes/persists a phone response. */
    fun receive(data: ByteArray): List<RemoteMusicTrack> {
        val tracks = parseTracks(data)
        val serialized = JSONObject().put("tracks", JSONArray().apply {
            tracks.forEach { track ->
                put(JSONObject()
                    .put("id", track.id)
                    .put("name", track.name)
                    .put("size", track.size))
            }
        }).toString()
        appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(SNAPSHOT_KEY, serialized)
            .apply()
        state.replaceTracks(tracks)
        return tracks
    }

    private fun parseTracks(data: ByteArray): List<RemoteMusicTrack> {
        val root = JSONObject(String(data, Charsets.UTF_8))
        val array = root.optJSONArray("tracks") ?: JSONArray()
        val found = LinkedHashMap<String, RemoteMusicTrack>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").trim()
            val name = item.optString("name").trim()
            if (id.isBlank() || name.isBlank()) continue
            if (!found.containsKey(id)) {
                found[id] = RemoteMusicTrack(id, name, item.optLong("size"))
            }
        }
        return found.values.toList()
    }

    companion object {
        const val RESPONSE_PATH = "/wristpipe/remote/library/response"
        private const val REQUEST_PATH = "/wristpipe/remote/library/request"
        private const val PREFERENCES = "wristpipe_remote_library"
        private const val SNAPSHOT_KEY = "tracks"
        private const val REQUEST_MIN_INTERVAL_MS = 8_000L
    }
}
