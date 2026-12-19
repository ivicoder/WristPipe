package app.wristpipe.watch

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Owns the Watch music library: filesystem discovery/deletion and its observable
 * selection state. Playback queue execution remains in WatchPlaybackService.
 */
internal class WatchLibraryController(context: Context) {
    val directory: File = File(context.applicationContext.filesDir, LIBRARY_DIRECTORY)
    val state = WatchLibraryState()

    fun loadTracks(): List<MusicTrack> {
        if (!directory.exists()) directory.mkdirs()
        return directory.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.extension.lowercase() in SUPPORTED_EXTENSIONS }
            ?.map(::MusicTrack)
            ?.sortedBy { it.name.lowercase() }
            ?.toList()
            ?: emptyList()
    }

    fun delete(track: MusicTrack): Boolean =
        runCatching { track.file.delete() }.getOrDefault(false)

    companion object {
        private const val LIBRARY_DIRECTORY = "music"
        private val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a")
    }
}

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
