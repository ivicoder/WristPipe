package app.wristpipe.phone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable

private const val PING_PATH = "/wristpipe/connection/ping"
private const val PONG_PATH = "/wristpipe/connection/pong"

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("Apri WristPipe anche sull'orologio, poi invia un ping.")
    private var listenerRegistered = false

    private val messageListener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            PING_PATH -> {
                status = "Ping ricevuto dall'orologio. Invio risposta…"
                Wearable.getMessageClient(this)
                    .sendMessage(event.sourceNodeId, PONG_PATH, byteArrayOf(1))
                    .addOnSuccessListener { status = "Richiesta ricevuta e risposta inviata." }
                    .addOnFailureListener { error ->
                        status = "Errore nella risposta: ${error.localizedMessage ?: "sconosciuto"}"
                    }
            }
            PONG_PATH -> status = "Connessione bidirezionale verificata con l'orologio."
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
                        Button(onClick = ::sendPing) {
                            Text("Cerca orologio e invia ping")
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
        status = "Ricerca dei dispositivi Wear OS collegati…"
        Wearable.getNodeClient(this).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    status = "Nessun dispositivo raggiungibile. Verifica associazione e app aperta sull'orologio."
                } else {
                    nodes.forEach { node ->
                        status = "Invio ping a ${node.displayName}…"
                        Wearable.getMessageClient(this)
                            .sendMessage(node.id, PING_PATH, byteArrayOf(1))
                            .addOnSuccessListener {
                                status = "Ping inviato a ${node.displayName}. In attesa della risposta…"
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
