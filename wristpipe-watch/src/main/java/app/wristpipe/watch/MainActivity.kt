package app.wristpipe.watch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.Executors

private const val PING_PATH = "/wristpipe/connection/ping"
private const val PONG_PATH = "/wristpipe/connection/pong"
private const val OFFER_PATH = "/wristpipe/transfer/offer"
private const val ACCEPT_PATH = "/wristpipe/transfer/accept"
private const val CHANNEL_PREFIX = "/wristpipe/transfer/data/"
private const val BUFFER_SIZE = 64 * 1024

private data class IncomingOffer(
    val id: String,
    val name: String,
    val size: Long,
    val sha256: String,
    val sourceNodeId: String
)

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("Apri WristPipe sul telefono e scegli un MP3.")
    private var offer by mutableStateOf<IncomingOffer?>(null)
    private var listenerRegistered = false
    private var channelCallbackRegistered = false
    private val executor = Executors.newSingleThreadExecutor()

    private val messageListener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            PING_PATH -> {
                status = "Ping ricevuto dal telefono. Invio risposta…"
                Wearable.getMessageClient(this).sendMessage(event.sourceNodeId, PONG_PATH, byteArrayOf(1))
                    .addOnSuccessListener { status = "Telefono raggiungibile: risposta inviata." }
                    .addOnFailureListener { error -> status = "Errore ping: ${error.localizedMessage}" }
            }
            PONG_PATH -> status = "Connessione bidirezionale verificata con il telefono."
            OFFER_PATH -> receiveOffer(event)
        }
    }

    private val channelCallback = object : ChannelClient.ChannelCallback() {
        override fun onChannelOpened(channel: ChannelClient.Channel) {
            if (!channel.path.startsWith(CHANNEL_PREFIX)) return
            val transferId = channel.path.removePrefix(CHANNEL_PREFIX)
            val incoming = offer
            if (incoming == null || incoming.id != transferId) {
                Wearable.getChannelClient(this@MainActivity).close(channel)
                return
            }
            status = "Ricezione di ${incoming.name}…"
            executor.execute { receiveChannel(channel, incoming) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("WristPipe")
                    Text("Watch · trasferimento MP3")
                    Text(status, modifier = Modifier.padding(vertical = 8.dp))
                    offer?.let { incoming ->
                        Text(incoming.name)
                        Text("${incoming.size} byte")
                        Button(onClick = { acceptOffer(incoming) }) { Text("Accetta MP3") }
                        Button(onClick = { rejectOffer(incoming) }) { Text("Rifiuta") }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!listenerRegistered) {
            Wearable.getMessageClient(this).addListener(messageListener)
                .addOnSuccessListener { listenerRegistered = true }
                .addOnFailureListener { error -> status = "Listener messaggi non disponibile: ${error.localizedMessage}" }
        }
        if (!channelCallbackRegistered) {
            Wearable.getChannelClient(this).registerChannelCallback(channelCallback)
                .addOnSuccessListener { channelCallbackRegistered = true }
                .addOnFailureListener { error -> status = "Listener trasferimento non disponibile: ${error.localizedMessage}" }
        }
    }

    override fun onStop() {
        if (listenerRegistered) {
            Wearable.getMessageClient(this).removeListener(messageListener)
            listenerRegistered = false
        }
        if (channelCallbackRegistered) {
            Wearable.getChannelClient(this).unregisterChannelCallback(channelCallback)
            channelCallbackRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    private fun receiveOffer(event: MessageEvent) {
        val json = try { JSONObject(String(event.data, Charsets.UTF_8)) } catch (_: Exception) {
            status = "Richiesta di trasferimento non valida."
            return
        }
        val id = json.optString("id")
        val name = json.optString("name")
        val size = json.optLong("size", -1)
        val sha = json.optString("sha256")
        val safeName = File(name).name
        if (json.optInt("version") != 1 || id.isBlank() || safeName != name ||
            !name.lowercase().endsWith(".mp3") || json.optString("mime") != "audio/mpeg" ||
            size <= 0 || !sha.matches(Regex("[a-fA-F0-9]{64}"))) {
            status = "Richiesta rifiutata: metadati MP3 non validi."
            return
        }
        offer = IncomingOffer(id, safeName, size, sha.lowercase(), event.sourceNodeId)
        status = "MP3 in arrivo. Conferma per iniziare il trasferimento."
    }

    private fun acceptOffer(incoming: IncomingOffer) {
        offer = null
        status = "Invio accettazione…"
        val response = JSONObject().put("id", incoming.id).put("accepted", true)
        Wearable.getMessageClient(this).sendMessage(
            incoming.sourceNodeId, ACCEPT_PATH, response.toString().toByteArray(Charsets.UTF_8)
        ).addOnSuccessListener {
            offer = incoming
            status = "MP3 accettato. Attendo il canale dal telefono…"
        }.addOnFailureListener { error ->
            offer = incoming
            status = "Accettazione non inviata: ${error.localizedMessage}"
        }
    }

    private fun rejectOffer(incoming: IncomingOffer) {
        offer = null
        val response = JSONObject().put("id", incoming.id).put("accepted", false)
        Wearable.getMessageClient(this).sendMessage(
            incoming.sourceNodeId, ACCEPT_PATH, response.toString().toByteArray(Charsets.UTF_8)
        ).addOnSuccessListener { status = "Trasferimento rifiutato." }
            .addOnFailureListener { error -> status = "Rifiuto non inviato: ${error.localizedMessage}" }
    }

    private fun receiveChannel(channel: ChannelClient.Channel, incoming: IncomingOffer) {
        val client = Wearable.getChannelClient(this)
        val tempDir = File(filesDir, "incoming").apply { mkdirs() }
        val tempFile = File(tempDir, "${incoming.id}.part")
        try {
            val input = Tasks.await(client.getInputStream(channel))
            FileOutputStream(tempFile).use { output ->
                input.use { source ->
                    val buffer = ByteArray(BUFFER_SIZE)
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
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val count = inputFile.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualSha == incoming.sha256) { "SHA-256 non corrispondente." }

            val library = File(filesDir, "music").apply { mkdirs() }
            val safeName = incoming.name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
            var destination = File(library, safeName)
            if (destination.exists()) destination = File(library, "${incoming.id}_$safeName")
            check(tempFile.renameTo(destination)) { "Impossibile spostare il file verificato nella libreria." }
            runOnUiThread {
                offer = null
                status = "Trasferimento verificato! Salvato in Libreria: ${destination.name}\nSHA-256: $actualSha"
            }
        } catch (error: Exception) {
            tempFile.delete()
            runOnUiThread { status = "Trasferimento non completato: ${error.cause?.localizedMessage ?: error.localizedMessage}" }
        } finally {
            try { client.close(channel) } catch (_: Exception) { }
        }
    }
}
