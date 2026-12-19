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
    var pendingDelete by mutableStateOf<MusicTrack?>(null)

    fun replaceTracks(updatedTracks: List<MusicTrack>) {
        tracks = updatedTracks
        selectedTrack?.let { selected ->
            selectedTrack = updatedTracks.firstOrNull { it.name == selected.name }
            if (selectedTrack == null) pendingDelete = null
        }
    }
}
