package app.wristpipe.phone

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors

private const val PING_PATH = "/wristpipe/connection/ping"
private const val PONG_PATH = "/wristpipe/connection/pong"
private const val OFFER_PATH = "/wristpipe/transfer/offer"
private const val ACCEPT_PATH = "/wristpipe/transfer/accept"
private const val CHANNEL_PREFIX = "/wristpipe/transfer/data/"
private const val BUFFER_SIZE = 64 * 1024

private data class PendingSend(
    val id: String,
    val uri: Uri,
    val nodeId: String,
    val name: String,
    val size: Long,
    val sha256: String
)

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("Seleziona un MP3 per inviarlo all'orologio.")
    private var listenerRegistered = false
    private var pendingSend: PendingSend? = null
    private val executor = Executors.newSingleThreadExecutor()

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) prepareTransfer(uri)
    }

    private val channelCallback = object : ChannelClient.ChannelCallback() {
        override fun onOutputClosed(channel: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
            runOnUiThread {
                status = "Dati inviati. Lo smartwatch sta verificando dimensione e SHA-256… (chiusura canale: $closeReason)"
            }
        }

        override fun onInputClosed(channel: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
            // ChannelClient 20.0.1 does not expose CLOSE_REASON_NORMAL as a public constant.
            // The callback itself confirms that the remote input side has closed.
            Wearable.getChannelClient(this@MainActivity).close(channel)
            if (closeReason != ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL) {
                runOnUiThread { status = "Il watch ha chiuso il canale (codice $closeReason)." }
            }
        }
    }

    private val messageListener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            PING_PATH -> {
                status = "Ping ricevuto dall'orologio. Invio risposta…"
                Wearable.getMessageClient(this).sendMessage(event.sourceNodeId, PONG_PATH, byteArrayOf(1))
                    .addOnSuccessListener { status = "Connessione con l'orologio verificata." }
                    .addOnFailureListener { error -> status = "Errore ping: ${error.localizedMessage}" }
            }
            PONG_PATH -> status = "Connessione bidirezionale verificata con l'orologio."
            ACCEPT_PATH -> handleAcceptance(event)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("WristPipe")
                        Text("Companion phone")
                        Text(status, modifier = Modifier.padding(vertical = 16.dp))
                        Button(onClick = { picker.launch(arrayOf("audio/mpeg", "audio/*")) }) {
                            Text("Scegli MP3 da inviare")
                        }
                        Button(onClick = ::sendPing, modifier = Modifier.padding(top = 8.dp)) {
                            Text("Verifica connessione")
                        }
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
                .addOnFailureListener { error -> status = "Listener non disponibile: ${error.localizedMessage}" }
        }
    }

    override fun onStop() {
        if (listenerRegistered) {
            Wearable.getMessageClient(this).removeListener(messageListener)
            listenerRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    private fun sendPing() {
        status = "Ricerca dell'orologio…"
        Wearable.getNodeClient(this).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) status = "Nessun orologio collegato."
                else nodes.forEach { node ->
                    Wearable.getMessageClient(this).sendMessage(node.id, PING_PATH, byteArrayOf(1))
                        .addOnSuccessListener { status = "Ping inviato a ${node.displayName}." }
                        .addOnFailureListener { error -> status = "Ping fallito: ${error.localizedMessage}" }
                }
            }
            .addOnFailureListener { error -> status = "Ricerca fallita: ${error.localizedMessage}" }
    }

    private fun prepareTransfer(uri: Uri) {
        status = "Analisi del file e calcolo SHA-256…"
        executor.execute {
            try {
                val name = queryDisplayName(uri) ?: "audio.mp3"
                require(name.lowercase().endsWith(".mp3")) { "Seleziona un file con estensione .mp3." }
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Impossibile leggere il file selezionato." }
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                        size += count
                    }
                }
                require(size > 0) { "Il file è vuoto." }
                try {
                    contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                    // The picker grant remains valid for this foreground transfer.
                }
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
                    if (nodes.isEmpty()) {
                        status = "Nessun orologio raggiungibile. Apri WristPipe sul watch."
                        return@addOnSuccessListener
                    }
                    val node = nodes.first()
                    val transfer = PendingSend(UUID.randomUUID().toString(), uri, node.id, name, size, sha)
                    pendingSend = transfer
                    val offer = JSONObject()
                        .put("version", 1)
                        .put("id", transfer.id)
                        .put("name", transfer.name)
                        .put("mime", "audio/mpeg")
                        .put("size", transfer.size)
                        .put("sha256", transfer.sha256)
                    Wearable.getMessageClient(this).sendMessage(node.id, OFFER_PATH, offer.toString().toByteArray(Charsets.UTF_8))
                        .addOnSuccessListener { status = "Richiesta inviata: ${transfer.name} (${transfer.size} byte). Conferma sullo smartwatch." }
                        .addOnFailureListener { error -> status = "Invio richiesta fallito: ${error.localizedMessage}" }
                }.addOnFailureListener { error -> status = "Ricerca orologio fallita: ${error.localizedMessage}" }
            } catch (error: Exception) {
                runOnUiThread { status = "File non utilizzabile: ${error.localizedMessage ?: error.javaClass.simpleName}" }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun handleAcceptance(event: MessageEvent) {
        val accepted = try { JSONObject(String(event.data, Charsets.UTF_8)) } catch (_: Exception) { return }
        val transfer = pendingSend ?: return
        if (accepted.optString("id") != transfer.id) return
        if (!accepted.optBoolean("accepted")) {
            pendingSend = null
            status = "Trasferimento rifiutato dallo smartwatch."
            return
        }
        status = "Accettato. Apertura del canale di trasferimento…"
        executor.execute {
            var channel: ChannelClient.Channel? = null
            try {
                val client = Wearable.getChannelClient(this)
                channel = Tasks.await(client.openChannel(transfer.nodeId, CHANNEL_PREFIX + transfer.id))
                    ?: error("Il canale non è stato aperto.")
                val activeChannel = channel
                Tasks.await(client.registerChannelCallback(activeChannel, channelCallback))
                val output = Tasks.await(client.getOutputStream(activeChannel))
                contentResolver.openInputStream(transfer.uri).use { input ->
                    requireNotNull(input) { "Il file originale non è più accessibile." }
                    output.use { out ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var sent = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            sent += count
                            val progress = sent
                            runOnUiThread { status = "Trasferimento: $progress / ${transfer.size} byte" }
                        }
                        out.flush()
                    }
                }
            } catch (error: Exception) {
                channel?.let { Wearable.getChannelClient(this).close(it) }
                runOnUiThread { status = "Trasferimento fallito: ${error.cause?.localizedMessage ?: error.localizedMessage}" }
            }
        }
    }
}
