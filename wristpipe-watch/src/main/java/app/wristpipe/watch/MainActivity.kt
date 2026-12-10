package app.wristpipe.watch

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme as ComposeMaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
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
import android.media.MediaPlayer as AndroidMediaPlayer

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

private data class MusicTrack(val file: File) {
    val name: String get() = file.name
    val size: Long get() = file.length()
}

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("Pronta: invia un MP3 dal telefono.")
    private var offer by mutableStateOf<IncomingOffer?>(null)
    private var tracks by mutableStateOf<List<MusicTrack>>(emptyList())
    private var selectedTrack by mutableStateOf<MusicTrack?>(null)
    private var pendingDelete by mutableStateOf<MusicTrack?>(null)
    private var playingName by mutableStateOf<String?>(null)
    private var playerPrepared by mutableStateOf(false)
    private var listenerRegistered = false
    private var channelCallbackRegistered = false
    private val executor = Executors.newSingleThreadExecutor()
    private var mediaPlayer: AndroidMediaPlayer? = null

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
        refreshLibrary()
        setContent {
            MaterialTheme {
                val totalBytes = tracks.sumOf { it.size }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("WRISTPIPE", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary)
                            Text("La tua musica", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Text("${tracks.size} brani  ·  ${formatSize(totalBytes)}",
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    item {
                        Card(onClick = { refreshLibrary() }, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("LIBRERIA", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary)
                                Text(if (tracks.isEmpty()) "La tua raccolta è vuota" else "I tuoi brani sono pronti offline",
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("Tocca un brano per aprire i comandi",
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    if (tracks.isEmpty()) {
                        item {
                            Card(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("♫", fontSize = 34.sp, color = MaterialTheme.colorScheme.primary)
                                    Text("Nessun MP3 ancora", fontWeight = FontWeight.SemiBold)
                                    Text("Apri WristPipe sul telefono e invia un brano.",
                                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        items(tracks, key = { it.name }) { track ->
                            Card(
                                onClick = { selectedTrack = track; pendingDelete = null },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("♫", fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
                                    Column(modifier = Modifier.weight(1f).padding(start = 9.dp)) {
                                        Text(track.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(formatSize(track.size), fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (playingName == track.name) {
                                        Text(if (playerPrepared) "▶" else "…",
                                            color = MaterialTheme.colorScheme.primary, fontSize = 15.sp)
                                    }
                                }
                            }
                        }
                    }

                    selectedTrack?.let { track ->
                        item(key = "selected-${track.name}") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("BRANO SELEZIONATO", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary)
                                    Text(track.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Dimensione: ${formatSize(track.size)}",
                                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (pendingDelete?.name == track.name) {
                                        Text("Eliminare definitivamente questo MP3 dal watch?",
                                            fontSize = 12.sp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = { deleteTrack(track) }, modifier = Modifier.weight(1f)) {
                                                Text("Conferma")
                                            }
                                            Button(onClick = { pendingDelete = null }, modifier = Modifier.weight(1f)) {
                                                Text("Annulla")
                                            }
                                        }
                                    } else {
                                        Button(
                                            onClick = { togglePlayback(track) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                when {
                                                    playingName == track.name && playerPrepared -> "Pausa Ⅱ"
                                                    playingName == track.name -> "Caricamento…"
                                                    else -> "Riproduci ▶"
                                                }
                                            )
                                        }
                                        Button(
                                            onClick = { pendingDelete = track },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Elimina brano") }
                                        Button(
                                            onClick = { selectedTrack = null },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Chiudi dettagli") }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("STATO", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary)
                                Text(status, fontSize = 11.sp)
                                if (playingName != null) {
                                    Text("In riproduzione: ${playingName}",
                                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    offer?.let { incoming ->
                        item(key = "incoming-${incoming.id}") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("NUOVO MP3", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary)
                                    Text(incoming.name, fontWeight = FontWeight.SemiBold)
                                    Text(formatSize(incoming.size), fontSize = 11.sp)
                                    Button(onClick = { acceptOffer(incoming) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Accetta")
                                    }
                                    Button(onClick = { rejectOffer(incoming) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Rifiuta")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("WristPipe · Musica offline", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 20.dp))
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLibrary()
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
        releasePlayer()
        executor.shutdown()
        super.onDestroy()
    }

    private fun refreshLibrary() {
        val library = File(filesDir, "music")
        if (!library.exists()) library.mkdirs()
        tracks = library.listFiles()
            ?.filter { it.isFile && it.extension.equals("mp3", ignoreCase = true) }
            ?.map { MusicTrack(it) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
        selectedTrack?.let { selected ->
            selectedTrack = tracks.firstOrNull { it.name == selected.name }
        }
    }

    private fun togglePlayback(track: MusicTrack) {
        if (playingName == track.name) {
            val current = mediaPlayer
            if (current != null && playerPrepared) {
                if (current.isPlaying) {
                    current.pause()
                    status = "Riproduzione in pausa."
                } else {
                    current.start()
                    status = "Riproduzione avviata."
                }
            } else {
                status = "Caricamento del brano…"
            }
            return
        }

        releasePlayer()
        status = "Apertura di ${track.name}…"
        playingName = track.name
        playerPrepared = false
        try {
            val created = AndroidMediaPlayer()
            mediaPlayer = created
            created.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            created.setDataSource(track.file.absolutePath)
            created.setOnPreparedListener { ready ->
                if (mediaPlayer === ready) {
                    playerPrepared = true
                    ready.start()
                    status = "Riproduzione avviata."
                }
            }
            created.setOnCompletionListener {
                if (mediaPlayer === created) {
                    releasePlayer()
                    status = "Brano terminato."
                }
            }
            created.setOnErrorListener { _, what, extra ->
                status = "Errore lettore audio ($what/$extra)."
                releasePlayer()
                true
            }
            created.prepareAsync()
        } catch (error: Exception) {
            releasePlayer()
            status = "Impossibile riprodurre il brano: ${error.localizedMessage ?: "errore"}"
        }
    }

    private fun releasePlayer() {
        try { mediaPlayer?.release() } catch (_: Exception) { }
        mediaPlayer = null
        playingName = null
        playerPrepared = false
    }

    private fun deleteTrack(track: MusicTrack) {
        if (playingName == track.name) releasePlayer()
        val deleted = track.file.delete()
        pendingDelete = null
        selectedTrack = null
        refreshLibrary()
        status = if (deleted) "${track.name} eliminato dalla libreria." else "Non è stato possibile eliminare il file."
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.ITALY, "%.1f KB", bytes / 1024.0)
        else -> String.format(java.util.Locale.ITALY, "%.2f MB", bytes / (1024.0 * 1024.0))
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
                refreshLibrary()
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
