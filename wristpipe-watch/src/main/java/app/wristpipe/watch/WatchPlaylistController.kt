package app.wristpipe.watch

import android.content.Context
import com.google.android.gms.wearable.Wearable
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Owns playlist use-cases: selection rules, validation, CRUD, ordering and
 * propagation to the paired phone. Playback execution stays in WatchPlaybackService.
 */
internal class WatchPlaylistController(context: Context) {
    private val appContext = context.applicationContext
    private val repository = WatchPlaylistRepository(appContext)
    val state = WatchPlaylistState()

    fun load(): List<JSONObject> = repository.load().playlists

    fun refresh(): List<JSONObject> {
        val playlists = load()
        state.replacePlaylists(playlists)
        return playlists
    }

    fun clearSelection() = state.clearSelection()

    fun isDuplicateSelection(source: String, id: String, name: String): Boolean {
        val key = selectionKey(source, id)
        val normalized = normalizeName(name)
        return state.selectionEntries.values.any {
            it.key != key && normalizeName(it.name) == normalized
        }
    }

    fun setTrackSelected(source: String, id: String, name: String, size: Long, selected: Boolean) {
        require(source == "watch" || source == "phone") { "Unsupported playlist source." }
        val key = selectionKey(source, id)
        if (!selected) {
            state.removeSelection(key)
            return
        }
        if (isDuplicateSelection(source, id, name)) {
            state.status = "Brano non aggiunto: esiste già un file con lo stesso nome nella playlist."
            return
        }
        state.addSelection(PlaylistSelectionEntry(key, source, id, name, size))
    }

    fun beginEdit(playlist: JSONObject) {
        state.editingId = playlist.optString("id")
        state.nameInput = playlist.optString("name", "")
        state.shuffle = playlist.optString("mode", "linear") == "shuffle"
        val tracks = playlist.optJSONArray("tracks") ?: JSONArray()
        val restored = (0 until tracks.length()).mapNotNull { index ->
            val item = tracks.optJSONObject(index) ?: return@mapNotNull null
            val source = item.optString("source")
            val id = item.optString("id")
            if (source !in setOf("watch", "phone") || id.isBlank()) return@mapNotNull null
            val name = item.optString("name", id)
            PlaylistSelectionEntry(selectionKey(source, id), source, id, name, item.optLong("size"))
        }
        state.replaceSelection(restored)
        state.status = "Playlist caricata: modifica nome, ordine e brani."
    }

    fun selectedTracks(watchTracks: List<MusicTrack>, phoneTracks: List<RemoteMusicTrack>): List<PlaylistItem> {
        val selected = state.selection
        return buildList {
            watchTracks.forEach { track ->
                if (selectionKey("watch", track.name) in selected) {
                    add(PlaylistItem("watch", track.name, track.name, track.size))
                }
            }
            phoneTracks.forEach { track ->
                if (selectionKey("phone", track.id) in selected) {
                    add(PlaylistItem("phone", track.id, track.name, track.size))
                }
            }
        }
    }

    fun queueFor(playlist: JSONObject): List<PlaylistItem> {
        val tracks = playlist.optJSONArray("tracks") ?: JSONArray()
        return (0 until tracks.length()).mapNotNull { index ->
            tracks.optJSONObject(index)?.let { item ->
                PlaylistItem(item.optString("source"), item.optString("id"),
                    item.optString("name"), item.optLong("size"))
            }
        }
    }

    /** Returns false when validation or persistence fails; true once saved locally. */
    fun save(watchTracks: List<MusicTrack>, phoneTracks: List<RemoteMusicTrack>): Boolean {
        val selected = selectedTracks(watchTracks, phoneTracks)
        if (selected.isEmpty()) {
            state.status = "Seleziona almeno un brano."
            return false
        }
        if (selected.groupBy { normalizeName(it.name) }.any { it.key.isNotBlank() && it.value.size > 1 }) {
            state.status = "Playlist non salvata: rimuovi i brani con nomi duplicati."
            return false
        }
        return try {
            val existing = repository.load().playlists
            val entries = JSONArray().also { array ->
                selected.forEach { item ->
                    array.put(JSONObject().put("source", item.source).put("id", item.id)
                        .put("name", item.name).put("size", item.size))
                }
            }
            val now = System.currentTimeMillis()
            val targetId = state.editingId ?: UUID.randomUUID().toString()
            val previous = existing.firstOrNull { it.optString("id") == targetId }
            val name = state.nameInput.trim().ifBlank { "Playlist ${existing.size + 1}" }
            val updated = JSONObject().put("id", targetId).put("name", name)
                .put("createdAt", previous?.optLong("createdAt", now) ?: now)
                .put("updatedAt", now)
                .put("mode", if (state.shuffle) "shuffle" else "linear")
                .put("tracks", entries)
            val snapshot = repository.upsert(updated)
            refresh()
            state.clearSelection()
            state.nameInput = ""
            state.shuffle = false
            state.editingId = null
            sendSnapshot(snapshot) { result ->
                state.status = when (result) {
                    null -> "$name salvata e sincronizzata con il telefono."
                    "offline" -> "$name salvata sul Watch. Telefono non collegato."
                    else -> "$name salvata sul Watch; sincronizzazione fallita: $result"
                }
            }
            true
        } catch (error: Exception) {
            state.status = "Errore nel salvataggio playlist: ${error.localizedMessage}"
            false
        }
    }

    fun delete(playlist: JSONObject) {
        try {
            val snapshot = repository.delete(playlist.optString("id"))
            refresh()
            sendSnapshot(snapshot) { error ->
                state.status = when (error) {
                    null -> "Playlist eliminata e tombstone sincronizzato."
                    "offline" -> "Playlist eliminata sul Watch. Telefono non collegato."
                    else -> "Playlist eliminata sul Watch; sincronizzazione fallita: $error"
                }
            }
        } catch (error: Exception) {
            state.status = "Eliminazione playlist fallita: ${error.localizedMessage}"
        }
    }

    fun moveTrack(playlistId: String, from: Int, to: Int): Boolean {
        return try {
            val snapshot = repository.moveTrack(playlistId, from, to) ?: return false
            refresh()
            sendSnapshot(snapshot) { error ->
                if (error != null) state.status = "Riordino salvato sul Watch; sincronizzazione fallita: $error"
            }
            true
        } catch (error: Exception) {
            state.status = "Riordino non riuscito: ${error.localizedMessage}"
            false
        }
    }

    private fun sendSnapshot(snapshot: WatchPlaylistRepository.Snapshot, onResult: (String?) -> Unit) {
        val payload = repository.payload(snapshot)
        Wearable.getNodeClient(appContext).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    onResult("offline")
                    return@addOnSuccessListener
                }
                var remaining = nodes.size
                var firstError: String? = null
                nodes.forEach { node ->
                    Wearable.getMessageClient(appContext)
                        .sendMessage(node.id, PLAYLIST_SYNC_PATH, payload)
                        .addOnCompleteListener { task ->
                            if (!task.isSuccessful && firstError == null) {
                                firstError = task.exception?.localizedMessage ?: "Invio non riuscito."
                            }
                            remaining--
                            if (remaining == 0) onResult(firstError)
                        }
                }
            }
            .addOnFailureListener { error -> onResult(error.localizedMessage ?: "Telefono non raggiungibile.") }
    }

    private fun normalizeName(name: String): String =
        File(name).name.trim().replace(Regex("[^A-Za-z0-9._ -]"), "_").lowercase(Locale.ROOT)

    private fun selectionKey(source: String, id: String): String = "$source:$id"

    private companion object {
        const val PLAYLIST_SYNC_PATH = "/wristpipe/playlist/sync"
    }
}
