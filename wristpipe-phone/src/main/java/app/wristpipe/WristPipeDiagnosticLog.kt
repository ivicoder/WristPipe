package app.wristpipe

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small bounded diagnostic journal used only while investigating Watch/Phone issues. */
object WristPipeDiagnosticLog {
    private const val FILE_NAME = "wristpipe_diagnostics.log"
    private const val MAX_BYTES = 256 * 1024
    private const val KEEP_BYTES = 192 * 1024

    @Synchronized
    fun append(context: Context, event: String, details: String = "") {
        try {
            val file = File(context.filesDir, FILE_NAME)
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val safeEvent = event.replace('\n', ' ').replace('\r', ' ')
            val safeDetails = details.replace('\n', ' ').replace('\r', ' ')
            file.appendText("$timestamp | $safeEvent | $safeDetails\n", Charsets.UTF_8)
            if (file.length() > MAX_BYTES) {
                val bytes = file.readBytes()
                val start = (bytes.size - KEEP_BYTES).coerceAtLeast(0)
                val trimmed = bytes.copyOfRange(start, bytes.size)
                file.writeBytes(trimmed)
            }
        } catch (_: Exception) {
            // Diagnostics must never interfere with playback or Data Layer traffic.
        }
    }

    @Synchronized
    fun read(context: Context): String {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (file.exists()) file.readText(Charsets.UTF_8) else "Nessun evento diagnostico registrato.\n"
        } catch (error: Exception) {
            "Impossibile leggere il registro: ${error.javaClass.simpleName}\n"
        }
    }
}
