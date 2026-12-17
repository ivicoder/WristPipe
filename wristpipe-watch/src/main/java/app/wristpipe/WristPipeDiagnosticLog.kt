package app.wristpipe

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bounded asynchronous diagnostic journal; file I/O never runs on the UI/input thread. */
object WristPipeDiagnosticLog {
    private const val FILE_NAME = "wristpipe_diagnostics.log"
    private const val MAX_BYTES = 64 * 1024
    private const val KEEP_BYTES = 48 * 1024

    private val writer = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(512),
        { task -> Thread(task, "WristPipe-Diagnostics").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardOldestPolicy()
    )

    @Synchronized
    fun append(context: Context, event: String, details: String = "") {
        val appContext = context.applicationContext
        val safeEvent = event.replace('\n', ' ').replace('\r', ' ')
        val safeDetails = details.replace('\n', ' ').replace('\r', ' ')
        try {
            writer.execute {
                try {
                    val file = File(appContext.filesDir, FILE_NAME)
                    val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                    file.appendText("$timestamp | $safeEvent | $safeDetails\n", Charsets.UTF_8)
                    if (file.length() > MAX_BYTES) {
                        val bytes = file.readBytes()
                        val start = (bytes.size - KEEP_BYTES).coerceAtLeast(0)
                        file.writeBytes(bytes.copyOfRange(start, bytes.size))
                    }
                } catch (_: Exception) { }
            }
        } catch (_: Exception) { }
    }

    @Synchronized
    fun read(context: Context): String {
        val appContext = context.applicationContext
        return try {
            writer.submit<String> {
                val file = File(appContext.filesDir, FILE_NAME)
                if (file.exists()) file.readText(Charsets.UTF_8)
                else "Nessun evento diagnostico registrato.\n"
            }.get()
        } catch (error: Exception) {
            "Impossibile leggere il registro: ${error.javaClass.simpleName}\n"
        }
    }
}