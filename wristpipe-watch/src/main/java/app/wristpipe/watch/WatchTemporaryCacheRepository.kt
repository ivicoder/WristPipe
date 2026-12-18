package app.wristpipe.watch

import android.content.Context
import java.io.File
import java.security.MessageDigest

/** Owns temporary remote-audio cache paths and their sidecar metadata. */
internal class WatchTemporaryCacheRepository(context: Context) {
    private val cacheDirectory = context.applicationContext.cacheDir

    fun remoteFile(track: RemoteMusicTrack): File {
        val key = MessageDigest.getInstance("SHA-256")
            .digest(track.id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val extension = File(track.name).extension.lowercase().takeIf { it in AUDIO_EXTENSIONS } ?: "audio"
        return File(cacheDirectory, "wristpipe_remote_${key}.${extension}")
    }

    fun entries(): List<Pair<File, Long>> =
        cacheDirectory.listFiles()?.asSequence()
            ?.filter { file ->
                file.isFile &&
                    file.name.startsWith(CACHE_PREFIX) &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(METADATA_SUFFIX) &&
                    !file.name.endsWith(COMPLETION_SUFFIX) &&
                    file.extension.lowercase() in AUDIO_EXTENSIONS
            }
            ?.map { file -> file to completedAt(file) }
            ?.sortedByDescending { it.second }
            ?.toList()
            ?: emptyList()

    fun files(): List<File> = entries().map { it.first }

    fun metadataFile(file: File): File = File(file.parentFile, file.name + METADATA_SUFFIX)

    fun completionFile(file: File): File = File(file.parentFile, file.name + COMPLETION_SUFFIX)

    fun completedAt(file: File): Long {
        val recorded = runCatching { completionFile(file).readText(Charsets.UTF_8).trim().toLong() }
            .getOrDefault(0L)
        return recorded.takeIf { it > 0L } ?: file.lastModified()
    }

    fun readDisplayName(file: File): String {
        val storedName = runCatching {
            val metadata = metadataFile(file)
            if (metadata.exists()) metadata.readText(Charsets.UTF_8).trim() else ""
        }.getOrDefault("")
        return storedName.takeIf { it.isNotBlank() } ?: fallbackDisplayName(file)
    }

    fun delete(file: File): Boolean {
        val deleted = runCatching { file.delete() }.getOrDefault(false)
        runCatching { metadataFile(file).delete() }
        runCatching { completionFile(file).delete() }
        return deleted
    }

    fun deleteExpired(protectedPath: String?, protectActivePlayback: Boolean, now: Long, ttlMs: Long): Int {
        var deleted = 0
        entries().forEach { (file, completedAt) ->
            val protected = file.absolutePath == protectedPath && protectActivePlayback
            if (!protected && now - completedAt > ttlMs && delete(file)) deleted++
        }
        return deleted
    }

    fun copyToLibrary(source: File, trackName: String, libraryDirectory: File): File {
        require(source.exists()) { "Il file temporaneo non è più disponibile." }
        libraryDirectory.mkdirs()
        val safeName = File(trackName).name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .ifBlank { "audio.mp3" }
        var destination = File(libraryDirectory, safeName)
        if (destination.exists()) {
            destination = File(libraryDirectory, System.currentTimeMillis().toString() + "_" + safeName)
        }
        source.copyTo(destination, overwrite = false)
        delete(source)
        return destination
    }

    private fun fallbackDisplayName(file: File): String =
        file.name.removePrefix(CACHE_PREFIX).substringBeforeLast('.').take(12)
            .let { "Audio temporaneo ($it)" }

    private companion object {
        const val CACHE_PREFIX = "wristpipe_remote_"
        const val METADATA_SUFFIX = ".meta"
        const val COMPLETION_SUFFIX = ".completed"
        val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "audio")
    }
}
