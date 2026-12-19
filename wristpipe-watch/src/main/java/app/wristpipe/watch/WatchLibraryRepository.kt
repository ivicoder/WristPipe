package app.wristpipe.watch

import android.content.Context
import java.io.File

/**
 * Owns the on-device music library filesystem.
 *
 * It centralizes discovery, ordering and file deletion so UI/navigation code
 * does not implement storage rules. Playback and transfer orchestration stay
 * with their existing owners.
 */
internal class WatchLibraryRepository(context: Context) {
    val directory: File = File(context.applicationContext.filesDir, LIBRARY_DIRECTORY)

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

    private companion object {
        const val LIBRARY_DIRECTORY = "music"
        val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a")
    }
}
