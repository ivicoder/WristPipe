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
    private val expectedSize: Long
) : MediaDataSource() {
    private val monitor = Object()
    private val randomFile = RandomAccessFile(file, "rw")
    private var availableBytes = 0L
    private var completed = false
    private var pausedForRetry = false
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

    fun pauseForRetry() {
        synchronized(monitor) {
            if (!completed && !closed) pausedForRetry = true
            monitor.notifyAll()
        }
    }

    fun resumeAfterRetry() {
        synchronized(monitor) {
            if (!completed && !closed) pausedForRetry = false
            monitor.notifyAll()
        }
    }

    fun finish() {
        synchronized(monitor) {
            pausedForRetry = false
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

    override fun getSize(): Long = synchronized(monitor) { if (completed && failure == null) expectedSize else -1L }

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        synchronized(monitor) {
            while (!closed && !completed && (pausedForRetry || position >= availableBytes)) {
                try {
                    monitor.wait(500L)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Lettura audio interrotta.", interrupted)
                }
            }
            if (closed) throw IOException("Sorgente audio chiusa.")
            failure?.let { throw it }
            if (position >= availableBytes && completed) return -1
            val readable = minOf(size.toLong(), availableBytes - position).toInt()
            randomFile.seek(position)
            return randomFile.read(buffer, offset, readable)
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
