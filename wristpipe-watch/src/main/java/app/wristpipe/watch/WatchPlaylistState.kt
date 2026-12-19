package app.wristpipe.watch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * UI state for playlist browsing and editing.
 *
 * The playlist controller owns use-cases and synchronization; this class only
 * exposes observable Compose state. Playback remains owned by WatchPlaybackService.
 */
internal class WatchPlaylistState {
    var selectionEntries by mutableStateOf<Map<String, PlaylistSelectionEntry>>(emptyMap())
        private set
    val selection: Set<String>
        get() = selectionEntries.keys

    var nameInput by mutableStateOf("")
    var editingId by mutableStateOf<String?>(null)
    var playlists by mutableStateOf<List<JSONObject>>(emptyList())
        private set
    var pendingDeleteId by mutableStateOf<String?>(null)
    var expandedPlaylistId by mutableStateOf<String?>(null)
    var draggingTrackIndex by mutableStateOf<Int?>(null)
    var status by mutableStateOf("Seleziona brani dalle due librerie.")
    var shuffle by mutableStateOf(false)

    fun replacePlaylists(updated: List<JSONObject>) {
        playlists = updated
        if (pendingDeleteId != null && updated.none { it.optString("id") == pendingDeleteId }) {
            pendingDeleteId = null
        }
        if (expandedPlaylistId != null && updated.none { it.optString("id") == expandedPlaylistId }) {
            expandedPlaylistId = null
        }
    }

    fun replaceSelection(entries: Collection<PlaylistSelectionEntry>) {
        selectionEntries = entries.associateBy { it.key }
    }

    fun addSelection(entry: PlaylistSelectionEntry) {
        selectionEntries = selectionEntries + (entry.key to entry)
    }

    fun removeSelection(key: String) {
        selectionEntries = selectionEntries - key
    }

    fun clearSelection() {
        selectionEntries = emptyMap()
    }
}
