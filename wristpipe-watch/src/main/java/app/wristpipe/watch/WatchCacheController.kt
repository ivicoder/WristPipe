package app.wristpipe.watch

import android.content.Context
import java.io.File
import java.security.MessageDigest
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private var refreshGeneration = 0L
    val state = WatchCacheState()

    fun refreshEntriesAsync(executor: Executor, onComplete: (() -> Unit)? = null) {
        val generation = ++refreshGeneration
        executor.execute {
            val entries = loadEntries()
            mainHandler.post {
                if (generation != refreshGeneration) return@post
                publishEntries(entries)
                onComplete?.invoke()
            }
        }
    }

    fun saveToLibraryAsync(
        source: File,
        trackName: String,
        libraryDirectory: File,
        executor: Executor,
        onComplete: (Result<File>) -> Unit
    ) {
        executor.execute {
            val result = runCatching { copyToLibrary(source, trackName, libraryDirectory) }
            mainHandler.post { onComplete(result) }
        }
    }

    fun deleteAsync(file: File, executor: Executor, onComplete: (Boolean) -> Unit) {
        executor.execute {
            val deleted = delete(file)
            mainHandler.post { onComplete(deleted) }
        }
    }

    fun clearAllAsync(
        executor: Executor,
        onComplete: (Result<Pair<Int, Long>>) -> Unit
    ) {
        val generation = ++refreshGeneration
        executor.execute {
            val result = runCatching { clearAll() }
            val entries = if (result.isSuccess) loadEntries() else null
            mainHandler.post {
                if (generation == refreshGeneration && entries != null) publishEntries(entries)
                onComplete(result)
            }
        }
    }

    fun remoteFile(track: RemoteMusicTrack): File =
        File(cacheDirectory, CACHE_PREFIX + cacheKey(track.id) + "." + safeExtension(track.name))

    fun partialFile(trackId: String, trackName: String): File =
        File(cacheDirectory, remoteFile(RemoteMusicTrack(trackId, trackName, 0L)).name + ".part")

    fun finalizePartial(partial: File, trackId: String, trackName: String): File {
        require(partial.isFile) { "Il trasferimento temporaneo non è disponibile." }
        val finalFile = remoteFile(RemoteMusicTrack(trackId, trackName, 0L))
        val backupFile = File(cacheDirectory, finalFile.name + BACKUP_SUFFIX)
        if (backupFile.exists() && !backupFile.delete()) {
            throw java.io.IOException("Impossibile rimuovere il backup temporaneo precedente.")
        }

        val hadPreviousFile = finalFile.exists()
        if (hadPreviousFile && !finalFile.renameTo(backupFile)) {
            throw java.io.IOException("Impossibile proteggere il file temporaneo esistente.")
        }
        try {
            if (!partial.renameTo(finalFile)) {
                partial.copyTo(finalFile, overwrite = false)
                if (!partial.delete()) {
                    throw java.io.IOException("Impossibile completare il file temporaneo.")
                }
            }
        } catch (error: Exception) {
            runCatching { finalFile.delete() }
            if (hadPreviousFile && !backupFile.renameTo(finalFile)) {
                error.addSuppressed(java.io.IOException("Impossibile ripristinare il file temporaneo precedente."))
            }
            throw error
        }

        runCatching { metadataFile(finalFile).writeText(trackName, Charsets.UTF_8) }
        runCatching { completionFile(finalFile).writeText(System.currentTimeMillis().toString(), Charsets.UTF_8) }
        if (backupFile.exists() && !backupFile.delete()) {
            // The new cache file is valid; a stale backup is removed by cache cleanup.
        }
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
        val entries = loadEntries()
        val knownFiles = entries.mapTo(HashSet()) { it.file.absolutePath }
        entries.forEach { entry ->
            if (!(entry.file.absolutePath == protectedFile?.absolutePath && protectActivePlayback) &&
                now - entry.completedAt > CACHE_TTL_MS && delete(entry.file)) deleted++
        }
        cacheDirectory.listFiles()?.forEach { artifact ->
            if (!artifact.isFile || !artifact.name.startsWith(CACHE_PREFIX)) return@forEach
            when {
                artifact.name.endsWith(PARTIAL_SUFFIX) &&
                    now - artifact.lastModified() > CACHE_TTL_MS -> runCatching { artifact.delete() }
                artifact.name.endsWith(METADATA_SUFFIX) || artifact.name.endsWith(COMPLETION_SUFFIX) -> {
                    val audioName = artifact.name.removeSuffix(METADATA_SUFFIX).removeSuffix(COMPLETION_SUFFIX)
                    if (File(cacheDirectory, audioName).absolutePath !in knownFiles) {
                        runCatching { artifact.delete() }
                    }
                }
                artifact.name.endsWith(BACKUP_SUFFIX) -> runCatching { artifact.delete() }
            }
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
        val entries = loadEntries()
        val bytes = entries.sumOf { it.sizeBytes }
        val deletedEntries = entries.count { delete(it.file) }
        cacheDirectory.listFiles()?.forEach { artifact ->
            if (artifact.isFile && artifact.name.startsWith(CACHE_PREFIX)) {
                runCatching { artifact.delete() }
            }
        }
        return deletedEntries to bytes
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
        private const val PARTIAL_SUFFIX = ".part"
        private const val BACKUP_SUFFIX = ".backup"
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "audio")
    }
}

internal class WatchCacheState {
    var entries by mutableStateOf<List<WatchCacheEntry>>(emptyList())
        private set
    val totalSizeBytes: Long get() = entries.sumOf { it.sizeBytes }
    fun replaceEntries(value: List<WatchCacheEntry>) { entries = value }
}
