package app.wristpipe.watch

import java.io.File

internal data class IncomingOffer(
    val id: String,
    val name: String,
    val size: Long,
    val sha256: String,
    val sourceNodeId: String
)

internal data class RemoteMusicTrack(val id: String, val name: String, val size: Long)
internal data class PlaylistItem(val source: String, val id: String, val name: String, val size: Long)
internal data class PlaylistSelectionEntry(
    val key: String,
    val source: String,
    val id: String,
    val name: String,
    val size: Long
)

internal data class MusicTrack(val file: File) {
    val name: String get() = file.name
    val size: Long get() = file.length()
}

internal enum class LibraryPlaybackMode { NORMAL, SINGLE, LOOP }

