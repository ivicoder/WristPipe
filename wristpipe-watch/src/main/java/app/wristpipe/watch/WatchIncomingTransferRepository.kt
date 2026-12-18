package app.wristpipe.watch

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/** Owns validation, acknowledgement, byte reception and verification for phone-to-watch transfers. */
internal class WatchIncomingTransferRepository(context: Context) {
    private val appContext = context.applicationContext

    fun parseOffer(data: ByteArray, sourceNodeId: String): IncomingOffer {
        val json = JSONObject(String(data, Charsets.UTF_8))
        val id = json.optString("id").trim()
        val name = json.optString("name")
        val size = json.optLong("size", -1L)
        val sha256 = json.optString("sha256").lowercase()
        val mime = json.optString("mime")
        val extension = File(name).extension.lowercase()

        require(json.optInt("version", -1) == 1) { "Versione protocollo non supportata." }
        require(sourceNodeId.isNotBlank()) { "Nodo mittente non valido." }
        require(runCatching { UUID.fromString(id).toString() == id.lowercase() }.getOrDefault(false)) {
            "Identificativo trasferimento non valido."
        }
        require(name.isNotBlank() && File(name).name == name) { "Nome file non valido." }
        require(
            (extension == "mp3" && mime == "audio/mpeg") ||
                (extension == "m4a" && mime == "audio/mp4")
        ) { "Formato audio non supportato." }
        require(size > 0L) { "Dimensione file non valida." }
        require(sha256.matches(Regex("[a-f0-9]{64}"))) { "Checksum SHA-256 non valido." }

        return IncomingOffer(id, name, size, sha256, sourceNodeId)
    }

    fun sendDecision(incoming: IncomingOffer) =
        Wearable.getMessageClient(appContext).sendMessage(
            incoming.sourceNodeId,
            ACCEPT_PATH,
            JSONObject()
                .put("id", incoming.id)
                .put("accepted", true)
                .toString()
                .toByteArray(Charsets.UTF_8)
        )

    fun rejectDecision(incoming: IncomingOffer) =
        Wearable.getMessageClient(appContext).sendMessage(
            incoming.sourceNodeId,
            ACCEPT_PATH,
            JSONObject()
                .put("id", incoming.id)
                .put("accepted", false)
                .toString()
                .toByteArray(Charsets.UTF_8)
        )

    fun receive(channel: ChannelClient.Channel, incoming: IncomingOffer): ReceivedTransfer {
        val client = Wearable.getChannelClient(appContext)
        val tempDirectory = File(appContext.filesDir, INCOMING_DIRECTORY)
        val tempFile = File(tempDirectory, "${incoming.id}.part")

        try {
            require(runCatching { UUID.fromString(incoming.id).toString() == incoming.id.lowercase() }.getOrDefault(false)) {
                "Identificativo trasferimento non valido."
            }
            check(tempDirectory.isDirectory || tempDirectory.mkdirs()) {
                "Impossibile creare la cartella temporanea."
            }
            if (tempFile.exists()) {
                check(tempFile.delete()) { "Impossibile rimuovere un trasferimento parziale precedente." }
            }

            val input = Tasks.await(client.getInputStream(channel))
            input.use { source ->
                FileOutputStream(tempFile, false).use { output ->
                    val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }

            require(tempFile.length() == incoming.size) {
                "Dimensione non corrispondente: ${tempFile.length()} / ${incoming.size} byte."
            }
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(tempFile).use { inputFile ->
                val buffer = ByteArray(TRANSFER_BUFFER_SIZE)
                while (true) {
                    val count = inputFile.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualSha256 == incoming.sha256) { "SHA-256 non corrispondente." }

            val libraryDirectory = File(appContext.filesDir, LIBRARY_DIRECTORY)
            check(libraryDirectory.isDirectory || libraryDirectory.mkdirs()) {
                "Impossibile creare la libreria musicale."
            }
            val safeName = incoming.name.replace(UNSAFE_FILENAME_CHARACTERS, "_")
            var destination = File(libraryDirectory, safeName)
            if (destination.exists()) destination = File(libraryDirectory, "${incoming.id}_$safeName")
            check(!destination.exists()) { "Esiste già un file con lo stesso identificativo." }
            check(tempFile.renameTo(destination)) {
                "Impossibile spostare il file verificato nella libreria."
            }

            return ReceivedTransfer(destination, actualSha256)
        } catch (error: Exception) {
            runCatching { tempFile.delete() }
            throw error
        } finally {
            runCatching { client.close(channel) }
        }
    }

    internal data class ReceivedTransfer(
        val file: File,
        val sha256: String
    )

    private companion object {
        const val ACCEPT_PATH = "/wristpipe/transfer/accept"
        const val INCOMING_DIRECTORY = "incoming"
        const val LIBRARY_DIRECTORY = "music"
        const val TRANSFER_BUFFER_SIZE = 512 * 1024
        val UNSAFE_FILENAME_CHARACTERS = Regex("[^A-Za-z0-9._ -]")
    }
}
