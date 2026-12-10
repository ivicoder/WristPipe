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
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable

private const val PING_PATH = "/wristpipe/connection/ping"
private const val PONG_PATH = "/wristpipe/connection/pong"

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("Apri WristPipe anche sul telefono per verificare il collegamento.")
    private var listenerRegistered = false

    private val messageListener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            PING_PATH -> {
                status = "Ping ricevuto dal telefono. Invio risposta…"
                Wearable.getMessageClient(this)
                    .sendMessage(event.sourceNodeId, PONG_PATH, byteArrayOf(1))
                    .addOnSuccessListener { status = "Telefono raggiunto: risposta inviata." }
                    .addOnFailureListener { error ->
                        status = "Errore nella risposta: ${error.localizedMessage ?: "sconosciuto"}"
                    }
            }
            PONG_PATH -> status = "Connessione bidirezionale verificata con il telefono."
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
                    Text("Watch connection test")
                    Text(status, modifier = Modifier.padding(vertical = 8.dp))
                    Button(onClick = ::sendPing) {
                        Text("Ping telefono")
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
                .addOnFailureListener { error ->
                    status = "Listener non disponibile: ${error.localizedMessage ?: "errore"}"
                }
        }
    }

    override fun onStop() {
        if (listenerRegistered) {
            Wearable.getMessageClient(this).removeListener(messageListener)
            listenerRegistered = false
        }
        super.onStop()
    }

    private fun sendPing() {
        status = "Ricerca del telefono collegato…"
        Wearable.getNodeClient(this).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    status = "Nessun telefono raggiungibile. Verifica associazione e app aperta sul telefono."
                } else {
                    nodes.forEach { node ->
                        status = "Invio ping a ${node.displayName}…"
                        Wearable.getMessageClient(this)
                            .sendMessage(node.id, PING_PATH, byteArrayOf(1))
                            .addOnSuccessListener {
                                status = "Ping inviato a ${node.displayName}. Attendo risposta…"
                            }
                            .addOnFailureListener { error ->
                                status = "Invio non riuscito: ${error.localizedMessage ?: "errore"}"
                            }
                    }
                }
            }
            .addOnFailureListener { error ->
                status = "Ricerca dispositivi non riuscita: ${error.localizedMessage ?: "errore"}"
            }
    }
}
