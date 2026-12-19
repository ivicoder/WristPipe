package app.wristpipe.watch

import android.content.Context
import java.io.File
import java.security.MessageDigest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal data class WatchCacheEntry(
    val file: File,
    val completedAt: Long,
    val displayName: String,
    val sizeBytes: Long
)

/** Owns the complete temporary remote-audio cache lifecycle and observable state. */
internal class WatchCacheController(context: Context) {
    private val cacheDirectory = context.applicationContext.cacheDir
    val state = WatchCacheState()

    fun remoteFile(track: RemoteMusicTrack): File =
        File(cacheDirectory, CACHE_PREFIX + cacheKey(track.id) + "." + safeExtension(track.name))

    fun partialFile(trackId: String, trackName: String): File =
        File(cacheDirectory, remoteFile(RemoteMusicTrack(trackId, trackName, 0L)).name + ".part")

    fun finalizePartial(partial: File, trackId: String, trackName: String): File {
        val finalFile = remoteFile(RemoteMusicTrack(trackId, trackName, 0L))
        if (finalFile.exists() && !finalFile.delete()) {
            throw java.io.IOException("Impossibile sostituire il file temporaneo esistente.")
        }
        if (!partial.renameTo(finalFile)) {
            partial.copyTo(finalFile, overwrite = true)
            if (partial.exists() && !partial.delete()) {
                throw java.io.IOException("Impossibile completare il file temporaneo.")
            }
        }
        runCatching { metadataFile(finalFile).writeText(trackName, Charsets.UTF_8) }
        runCatching { completionFile(finalFile).writeText(System.currentTimeMillis().toString(), Charsets.UTF_8) }
        return finalFile
    }

    fun isAvailable(track: RemoteMusicTrack): Boolean {
        val file = remoteFile(track)
        return track.size > 0L && file.isFile && file.length() == track.size
    }

    fun isCompletedFile(file: File): Boolean = completionFile(file).isFile

    fun loadEntries(): List<WatchCacheEntry> =
        cacheDirectory.listFiles()?.asSequence()
            ?.filter { file ->
                file.isFile && file.name.startsWith(CACHE_PREFIX) &&
                    !file.name.endsWith(".part") && !file.name.endsWith(METADATA_SUFFIX) &&
                    !file.name.endsWith(COMPLETION_SUFFIX) && file.extension.lowercase() in AUDIO_EXTENSIONS
            }
            ?.map { file -> WatchCacheEntry(file, completedAt(file), readDisplayName(file), file.length()) }
            ?.sortedByDescending { it.completedAt }
            ?.toList()
            ?: emptyList()

    fun publishEntries(entries: List<WatchCacheEntry>) = state.replaceEntries(entries)

    fun deleteExpired(protectedFile: File?, protectActivePlayback: Boolean, now: Long = System.currentTimeMillis()): Int {
        var deleted = 0
        loadEntries().forEach { entry ->
            if (!(entry.file.absolutePath == protectedFile?.absolutePath && protectActivePlayback) &&
                now - entry.completedAt > CACHE_TTL_MS && delete(entry.file)) deleted++
        }
        return deleted
    }

    fun displayName(file: File): String = readDisplayName(file)

    fun delete(file: File): Boolean {
        val deleted = runCatching { file.delete() }.getOrDefault(false)
        runCatching { metadataFile(file).delete() }
        runCatching { completionFile(file).delete() }
        return deleted
    }

    fun copyToLibrary(source: File, trackName: String, libraryDirectory: File): File {
        require(source.isFile) { "Il file temporaneo non è più disponibile." }
        libraryDirectory.mkdirs()
        val safeName = File(trackName).name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "audio.mp3" }
        var destination = File(libraryDirectory, safeName)
        if (destination.exists()) destination = File(libraryDirectory, System.currentTimeMillis().toString() + "_" + safeName)
        source.copyTo(destination, overwrite = false)
        delete(source)
        return destination
    }

    fun clearAll(): Pair<Int, Long> {
        val files = loadEntries().map { it.file }
        val bytes = files.sumOf { it.length() }
        return files.count { delete(it) } to bytes
    }

    private fun metadataFile(file: File) = File(file.parentFile, file.name + METADATA_SUFFIX)
    private fun completionFile(file: File) = File(file.parentFile, file.name + COMPLETION_SUFFIX)

    private fun completedAt(file: File): Long {
        val recorded = runCatching { completionFile(file).readText(Charsets.UTF_8).trim().toLong() }.getOrDefault(0L)
        return recorded.takeIf { it > 0L } ?: file.lastModified()
    }

    private fun readDisplayName(file: File): String {
        val stored = runCatching {
            val metadata = metadataFile(file)
            if (metadata.exists()) metadata.readText(Charsets.UTF_8).trim() else ""
        }.getOrDefault("")
        return stored.takeIf { it.isNotBlank() }
            ?: file.name.removePrefix(CACHE_PREFIX).substringBeforeLast('.').take(12).let { "Audio temporaneo ($it)" }
    }

    private fun cacheKey(trackId: String): String =
        MessageDigest.getInstance("SHA-256").digest(trackId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun safeExtension(trackName: String): String =
        File(trackName).extension.lowercase().takeIf { it in AUDIO_EXTENSIONS } ?: "audio"

    companion object {
        const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L
        private const val CACHE_PREFIX = "wristpipe_remote_"
        private const val METADATA_SUFFIX = ".meta"
        private const val COMPLETION_SUFFIX = ".completed"
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "audio")
    }
}

internal class WatchCacheState {
    var entries by mutableStateOf<List<WatchCacheEntry>>(emptyList())
        private set
    val totalSizeBytes: Long get() = entries.sumOf { it.sizeBytes }
    fun replaceEntries(value: List<WatchCacheEntry>) { entries = value }
}
