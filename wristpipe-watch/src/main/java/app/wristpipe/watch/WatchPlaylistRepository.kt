package app.wristpipe.watch

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owns local playlist persistence and deterministic merge rules.
 * Wearable transport and playback remain in their respective coordinators.
 */
internal class WatchPlaylistRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    internal data class Snapshot(
        val playlists: List<JSONObject>,
        val deletedIds: List<String>
    ) {
        fun playlistsJson(): JSONArray = JSONArray().also { result ->
            playlists.forEach { result.put(it) }
        }

        fun deletedIdsJson(): JSONArray = JSONArray(deletedIds)
    }

    fun load(): Snapshot {
        val playlists = runCatching {
            val stored = JSONArray(preferences.getString(PLAYLISTS_KEY, "[]") ?: "[]")
            (0 until stored.length()).mapNotNull { stored.optJSONObject(it) }
        }.getOrDefault(emptyList())
        val deletedIds = runCatching {
            val stored = JSONArray(preferences.getString(DELETED_IDS_KEY, "[]") ?: "[]")
            (0 until stored.length()).mapNotNull { index ->
                stored.optString(index).takeIf { it.isNotBlank() }
            }.distinct()
        }.getOrDefault(emptyList())
        return Snapshot(playlists, deletedIds)
    }

    fun merge(incomingPlaylists: JSONArray, incomingDeletedIds: JSONArray): Snapshot {
        val current = load()
        val deleted = LinkedHashSet(current.deletedIds)
        for (index in 0 until incomingDeletedIds.length()) {
            incomingDeletedIds.optString(index).takeIf { it.isNotBlank() }?.let(deleted::add)
        }

        val merged = LinkedHashMap<String, JSONObject>()
        current.playlists.forEach { item ->
            val id = item.optString("id")
            if (id.isNotBlank() && id !in deleted) merged[id] = item
        }
        for (index in 0 until incomingPlaylists.length()) {
            val item = incomingPlaylists.optJSONObject(index) ?: continue
            val id = item.optString("id")
            if (id.isBlank() || id in deleted) continue
            val previous = merged[id]
            if (previous == null || revision(item) > revision(previous)) merged[id] = item
        }
        save(merged.values.toList(), deleted)
        return load()
    }

    fun upsert(playlist: JSONObject): Snapshot {
        val current = load()
        val id = playlist.optString("id")
        require(id.isNotBlank()) { "Playlist ID cannot be blank" }
        val byId = LinkedHashMap<String, JSONObject>()
        current.playlists.forEach { existing ->
            val existingId = existing.optString("id")
            if (existingId.isNotBlank()) byId[existingId] = existing
        }
        byId[id] = playlist
        val deleted = current.deletedIds.filterNot { it == id }
        save(byId.values.toList(), deleted)
        return load()
    }

    fun delete(id: String): Snapshot {
        require(id.isNotBlank()) { "Playlist ID cannot be blank" }
        val current = load()
        val remaining = current.playlists.filterNot { it.optString("id") == id }
        val deleted = LinkedHashSet(current.deletedIds).apply { add(id) }
        save(remaining, deleted)
        return load()
    }

    fun moveTrack(playlistId: String, from: Int, to: Int): Snapshot? {
        val current = load()
        val updated = current.playlists.map { item ->
            if (item.optString("id") != playlistId) return@map item
            val source = item.optJSONArray("tracks") ?: JSONArray()
            if (from !in 0 until source.length() || to !in 0 until source.length() || from == to) {
                return null
            }
            val ordered = (0 until source.length()).mapNotNull { source.optJSONObject(it) }.toMutableList()
            if (from !in ordered.indices || to !in ordered.indices) return null
            val moved = ordered.removeAt(from)
            ordered.add(to, moved)
            item.put("tracks", JSONArray(ordered))
            item.put("updatedAt", System.currentTimeMillis())
            item
        }
        if (updated.none { it.optString("id") == playlistId }) return null
        save(updated, current.deletedIds)
        return load()
    }

    fun payload(snapshot: Snapshot = load()): ByteArray =
        JSONObject()
            .put("version", 2)
            .put("playlists", snapshot.playlistsJson())
            .put("deletedIds", snapshot.deletedIdsJson())
            .toString()
            .toByteArray(Charsets.UTF_8)

    private fun save(playlists: List<JSONObject>, deletedIds: Collection<String>) {
        val playlistJson = JSONArray().also { result -> playlists.forEach(result::put) }
        val deletedJson = JSONArray(deletedIds)
        preferences.edit()
            .putString(PLAYLISTS_KEY, playlistJson.toString())
            .putString(DELETED_IDS_KEY, deletedJson.toString())
            .apply()
    }

    private fun revision(item: JSONObject): Long =
        item.optLong("updatedAt", item.optLong("createdAt", 0L))

    private companion object {
        const val PREFERENCES_NAME = "wristpipe_playlists"
        const val PLAYLISTS_KEY = "items"
        const val DELETED_IDS_KEY = "deleted_ids"
    }
}
