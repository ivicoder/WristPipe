package app.wristpipe.watch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Snapshot state for the local Watch library UI.
 *
 * Keeps the selected and pending-delete track aligned with refreshed file
 * instances without taking ownership of playback or storage operations.
 */
internal class WatchLibraryState {
    var tracks by mutableStateOf<List<MusicTrack>>(emptyList())
        private set

    var selectedTrack by mutableStateOf<MusicTrack?>(null)
        private set
    var pendingDelete by mutableStateOf<MusicTrack?>(null)
        private set

    fun selectForPlayback(track: MusicTrack) {
        selectedTrack = track
        pendingDelete = null
    }

    fun selectForDeletion(track: MusicTrack) {
        selectedTrack = track
        pendingDelete = track
    }

    fun clearSelection() {
        selectedTrack = null
        pendingDelete = null
    }

    fun replaceTracks(updatedTracks: List<MusicTrack>) {
        tracks = updatedTracks
        selectedTrack = selectedTrack?.let { selected ->
            updatedTracks.firstOrNull { it.file.absolutePath == selected.file.absolutePath }
        }
        pendingDelete = pendingDelete?.let { pending ->
            updatedTracks.firstOrNull { it.file.absolutePath == pending.file.absolutePath }
        }
        if (selectedTrack == null) pendingDelete = null
    }
}
