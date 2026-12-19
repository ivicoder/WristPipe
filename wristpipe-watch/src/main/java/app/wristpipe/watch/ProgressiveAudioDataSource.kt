package app.wristpipe.watch

import android.media.MediaDataSource
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Lets MediaPlayer read bytes from a file while the Wearable Channel receiver
 * is still appending the rest of the track.
 */
internal class ProgressiveAudioDataSource(
    file: File,
    private val expectedSize: Long,
    private val onBufferingChanged: (Boolean) -> Unit = {}
) : MediaDataSource() {
    private val monitor = Object()
    private val randomFile = RandomAccessFile(file, "rw")
    private var availableBytes = 0L
    private var waitingReaders = 0
    private var completed = false
    private var closed = false
    private var failure: IOException? = null

    fun append(data: ByteArray, offset: Int, length: Int) {
        synchronized(monitor) {
            check(!closed) { "Sorgente audio chiusa." }
            randomFile.seek(availableBytes)
            randomFile.write(data, offset, length)
            availableBytes += length
            monitor.notifyAll()
        }
    }

    fun availableBytes(): Long = synchronized(monitor) { availableBytes }

    fun finish() {
        synchronized(monitor) {
            completed = true
            monitor.notifyAll()
        }
    }

    fun fail(error: Throwable) {
        synchronized(monitor) {
            failure = IOException(error.message ?: "Errore durante la ricezione audio.", error)
            completed = true
            monitor.notifyAll()
        }
    }

    override fun getSize(): Long = synchronized(monitor) {
        if (!completed || failure != null) -1L
        else expectedSize.takeIf { it > 0L } ?: availableBytes
    }

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        synchronized(monitor) {
            // Continua a fornire i byte già bufferizzati anche se il canale è in retry.
            // Attende soltanto quando MediaPlayer richiede una posizione non ancora ricevuta.
            var registeredAsWaiting = false
            try {
                while (!closed && !completed && position >= availableBytes) {
                    if (!registeredAsWaiting) {
                        registeredAsWaiting = true
                        waitingReaders++
                        if (waitingReaders == 1) {
                            // Il callback del chiamante deve soltanto accodare l'aggiornamento UI.
                            onBufferingChanged(true)
                        }
                    }
                    try {
                        monitor.wait(500L)
                    } catch (interrupted: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IOException("Lettura audio interrotta.", interrupted)
                    }
                }
            } finally {
                if (registeredAsWaiting) {
                    waitingReaders = (waitingReaders - 1).coerceAtLeast(0)
                    if (waitingReaders == 0) onBufferingChanged(false)
                }
            }
            if (closed) throw IOException("Sorgente audio chiusa.")
            if (position < availableBytes) {
                val readable = minOf(size.toLong(), availableBytes - position).toInt()
                randomFile.seek(position)
                return randomFile.read(buffer, offset, readable)
            }
            // L'errore viene propagato solo dopo aver consegnato i dati disponibili.
            failure?.let { throw it }
            return -1
        }
    }

    override fun close() {
        synchronized(monitor) {
            if (closed) return
            closed = true
            monitor.notifyAll()
            randomFile.close()
        }
    }
}
