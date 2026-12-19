package app.wristpipe.watch

import java.io.File
import java.util.Locale

/**
 * Applies the same filename normalization used when copying remote tracks
 * into the Watch library. Shared by library availability and playlist checks.
 */
internal fun canonicalLibraryName(name: String): String =
    File(name).name.trim()
        .replace(Regex("[^A-Za-z0-9._ -]"), "_")
        .lowercase(Locale.ROOT)
