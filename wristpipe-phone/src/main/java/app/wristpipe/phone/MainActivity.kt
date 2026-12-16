package app.wristpipe.phone

import app.wristpipe.WristPipeDiagnosticLog

import android.net.Uri
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import org.json.JSONArray
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors

private const val PING_PATH = "/wristpipe/connection/ping"
private const val PONG_PATH = "/wristpipe/connection/pong"
private const val OFFER_PATH = "/wristpipe/transfer/offer"
private const val ACCEPT_PATH = "/wristpipe/transfer/accept"
private const val CHANNEL_PREFIX = "/wristpipe/transfer/data/"
private const val REMOTE_LIBRARY_REQUEST = "/wristpipe/remote/library/request"
private const val REMOTE_LIBRARY_RESPONSE = "/wristpipe/remote/library/response"
private const val REMOTE_PLAY_REQUEST = "/wristpipe/remote/play/request"
private const val REMOTE_PLAY_READY = "/wristpipe/remote/play/ready"
private const val REMOTE_CHANNEL_PREFIX = "/wristpipe/remote/play/data/"
private const val PLAYLIST_SYNC_PATH = "/wristpipe/playlist/sync"
private const val PLAYLIST_REQUEST_PATH = "/wristpipe/playlist/request"
private const val PLAYLIST_DELETED_IDS_KEY = "wristpipe_playlist_deleted_ids"
private const val WATCH_LIBRARY_REQUEST_PATH = "/wristpipe/playlist/library/request"
private const val WATCH_LIBRARY_RESPONSE_PATH = "/wristpipe/playlist/library/response"
private const val MUSIC_TREE_PREF = "phone_music_tree_uri"
private const val BUFFER_SIZE = 256 * 1024
private const val PROGRESS_UPDATE_BYTES = 1024L * 1024L
private const val PROGRESS_UPDATE_MS = 400L

private data class PlaylistTrackChoice(
    val key: String,
    val source: String,
    val id: String,
    val name: String,
    val size: Long
)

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
    private var musicTreeUri: Uri? = null
    private var playlistSummary by mutableStateOf("Nessuna playlist ancora sincronizzata.")
    private var playlistCount by mutableStateOf(0)
    private var phoneTracks by mutableStateOf<List<PhoneMusicDocument>>(emptyList())
    private var watchTracks by mutableStateOf<List<PhoneMusicDocument>>(emptyList())
    private var librarySourceTab by mutableStateOf("phone")
    // The ordered entries are the only source of truth for both selection and order.
    // This prevents the checkbox-key set and selected-track list from drifting apart.
    private var playlistSelectionOrder by mutableStateOf<List<PlaylistTrackChoice>>(emptyList())
    private val playlistSelection: Set<String>
        get() = playlistSelectionOrder.mapTo(LinkedHashSet()) { it.key }
    private var draggingSelectionIndex by mutableStateOf<Int?>(null)
    private var playlistNameInput by mutableStateOf("")
    private var playlistShuffle by mutableStateOf(false)
    private var playlistsJson by mutableStateOf("[]")
    private var playlistStatus by mutableStateOf("Seleziona brani e crea una playlist.")
    private var editingPlaylistId by mutableStateOf<String?>(null)
    private var pendingPlaylistDeleteId by mutableStateOf<String?>(null)
    private val executor = Executors.newSingleThreadExecutor()
    private var pendingDiagnosticExport = ""
    private val diagnosticExportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(pendingDiagnosticExport.toByteArray(Charsets.UTF_8)) }
                status = "Registro diagnostico esportato."
            } catch (error: Exception) {
                status = "Esportazione diagnostica fallita: ${error.localizedMessage}"
            }
        } else {
            status = "Esportazione diagnostica annullata."
        }
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) prepareTransfer(uri)
    }

    private val musicFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                musicTreeUri = uri
                getSharedPreferences("wristpipe_phone", MODE_PRIVATE).edit().putString(MUSIC_TREE_PREF, uri.toString()).apply()
                val count = listPhoneMusic().size
                refreshPhoneTracks()
                status = "Cartella musica collegata: $count brani disponibili sul telefono."
            } catch (error: Exception) {
                status = "Non posso accedere alla cartella: ${error.localizedMessage}"
            }
        }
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
            PLAYLIST_SYNC_PATH -> Handler(Looper.getMainLooper()).postDelayed({ refreshPlaylists() }, 250L)
            WATCH_LIBRARY_RESPONSE_PATH -> receiveWatchLibrary(event.data)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        musicTreeUri = getSharedPreferences("wristpipe_phone", MODE_PRIVATE).getString(MUSIC_TREE_PREF, null)?.let(Uri::parse)
        refreshPlaylists()
        refreshPhoneTracks()
        loadCachedWatchLibrary()
        setContent {
            // Derive selection indexes once per selection change, not once per visible track.
            val selectedPlaylistKeys = remember(playlistSelectionOrder) {
                playlistSelectionOrder.mapTo(LinkedHashSet()) { it.key }
            }
            val selectedPlaylistNameSet = remember(playlistSelectionOrder) {
                playlistSelectionOrder.map { normalizedPlaylistName(it.name) }
                    .filter { it.isNotBlank() }
                    .toSet()
            }
            // Playlist JSON is parsed only when the backing string changes.
            val currentPlaylists = remember(playlistsJson) {
                try { JSONArray(playlistsJson) } catch (_: Exception) { JSONArray() }
            }
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF9AAEFF),
                    onPrimary = Color(0xFF10172B),
                    secondary = Color(0xFFB7A7FF),
                    tertiary = Color(0xFF65D7F2),
                    background = Color(0xFF070B16),
                    surface = Color(0xFF172033),
                    onSurface = Color(0xFFF4F6FF),
                    surfaceVariant = Color(0xFF202B43),
                    onSurfaceVariant = Color(0xFFB6C0D8),
                    error = Color(0xFFFF7185)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 28.dp)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("WRISTPIPE", style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.primary)
                            Text("COMPANION PER IL TUO WATCH", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("LIBRERIA MUSICA", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (musicTreeUri == null) "Collega una cartella per rendere disponibili i brani sul Watch."
                                    else "Cartella collegata. I brani MP3 e M4A saranno visibili nella libreria remota.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(onClick = { musicFolderPicker.launch(musicTreeUri) }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (musicTreeUri == null) "Collega cartella musica" else "Cambia cartella")
                                }
                                OutlinedButton(onClick = {
                                    executor.execute {
                                        val count = try { listPhoneMusic().size } catch (_: Exception) { 0 }
                                        runOnUiThread { status = "Libreria aggiornata: " + count + " brani disponibili." }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Aggiorna libreria") }
                            }
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("TRASFERIMENTO OFFLINE", style = MaterialTheme.typography.titleMedium)
                                Text("Invia un file al Watch per conservarlo nella sua libreria e ascoltarlo senza telefono.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(onClick = { picker.launch(arrayOf("audio/mpeg", "audio/mp4", "audio/*")) },
                                    modifier = Modifier.fillMaxWidth()) { Text("Scegli MP3 o M4A") }
                            }
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("PLAYLIST CONDIVISE", style = MaterialTheme.typography.titleMedium)
                                Text("$playlistCount playlist sincronizzate", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary)
                                Text(playlistSummary, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                for (i in 0 until currentPlaylists.length()) {
                                    val playlist = currentPlaylists.optJSONObject(i) ?: continue
                                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(playlist.optString("name", "Playlist"), style = MaterialTheme.typography.bodyMedium)
                                            Text((playlist.optJSONArray("tracks")?.length() ?: 0).toString() + " brani",
                                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        OutlinedButton(onClick = { beginEditPlaylist(playlist) }) { Text("Modifica") }
                                        OutlinedButton(onClick = { pendingPlaylistDeleteId = playlist.optString("id") }) { Text("Elimina") }
                                    }
                                }
                                if (pendingPlaylistDeleteId != null) {
                                    Text("Confermi eliminazione playlist?", style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { deletePhonePlaylist(pendingPlaylistDeleteId!!); pendingPlaylistDeleteId = null },
                                            modifier = Modifier.weight(1f)) { Text("✓ Conferma") }
                                        OutlinedButton(onClick = { pendingPlaylistDeleteId = null },
                                            modifier = Modifier.weight(1f)) { Text("✕ Annulla") }
                                    }
                                }
                                OutlinedButton(onClick = ::syncPlaylistsWithWatch, modifier = Modifier.fillMaxWidth()) {
                                    Text("Sincronizza con Watch")
                                }
                                OutlinedButton(onClick = ::refreshPlaylists, modifier = Modifier.fillMaxWidth()) {
                                    Text("Aggiorna elenco")
                                }
                                Text(if (editingPlaylistId == null) "CREA PLAYLIST DAL TELEFONO" else "MODIFICA PLAYLIST", style = MaterialTheme.typography.titleSmall)
                                OutlinedTextField(value = playlistNameInput, onValueChange = { playlistNameInput = it },
                                    label = { Text("Nome playlist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Riproduzione casuale")
                                    Spacer(Modifier.weight(1f))
                                    androidx.compose.material3.Switch(checked = playlistShuffle, onCheckedChange = { playlistShuffle = it })
                                }
                                OutlinedButton(onClick = ::refreshPhoneTracks, modifier = Modifier.fillMaxWidth()) {
                                    Text("Aggiorna brani Phone")
                                }
                                Text("LIBRERIA PER LA PLAYLIST", style = MaterialTheme.typography.titleSmall)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { librarySourceTab = "phone"; refreshPhoneTracks() },
                                        modifier = Modifier.weight(1f)) { Text("BRANI PHONE") }
                                    OutlinedButton(onClick = {
                                        librarySourceTab = "watch"
                                        loadCachedWatchLibrary()
                                        Wearable.getNodeClient(this@MainActivity).connectedNodes.addOnSuccessListener { nodes ->
                                            nodes.forEach { node ->
                                                Wearable.getMessageClient(this@MainActivity)
                                                    .sendMessage(node.id, WATCH_LIBRARY_REQUEST_PATH, byteArrayOf(1))
                                            }
                                        }
                                    }, modifier = Modifier.weight(1f)) { Text("BRANI WATCH") }
                                }
                                Text("${selectedPlaylistKeys.size} brani selezionati", style = MaterialTheme.typography.labelMedium)
                                if (playlistSelectionOrder.isNotEmpty()) {
                                    Text("ORDINE PLAYLIST · tieni premuto e trascina", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary)
                                    playlistSelectionOrder.forEachIndexed { index, choice ->
                                        val haptic = LocalHapticFeedback.current
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .pointerInput(choice.key) {
                                                    var accumulated = 0f
                                                    var currentIndex = -1
                                                    detectDragGesturesAfterLongPress(
                                                        onDragStart = {
                                                            currentIndex = playlistSelectionOrder.indexOfFirst { it.key == choice.key }
                                                            draggingSelectionIndex = currentIndex.takeIf { it >= 0 }
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        },
                                                        onDragEnd = { draggingSelectionIndex = null },
                                                        onDragCancel = { draggingSelectionIndex = null }
                                                    ) { change, dragAmount ->
                                                        accumulated += dragAmount.y
                                                        if (kotlin.math.abs(accumulated) >= 34.dp.toPx()) {
                                                            val nextIndex = currentIndex + if (accumulated > 0f) 1 else -1
                                                            if (movePlaylistSelection(currentIndex, nextIndex)) {
                                                                currentIndex = nextIndex
                                                                draggingSelectionIndex = currentIndex
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                            accumulated = 0f
                                                        }
                                                        change.consume()
                                                    }
                                                }
                                                .graphicsLayer {
                                                    val active = draggingSelectionIndex == index
                                                    scaleX = if (active) 1.035f else 1f
                                                    scaleY = if (active) 1.035f else 1f
                                                }
                                                .padding(vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("${index + 1}.", color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.labelMedium)
                                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                                Text(choice.name, style = MaterialTheme.typography.bodyMedium)
                                                Text(if (choice.source == "watch") "Watch" else "Phone",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text("≡", color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.titleLarge)
                                        }
                                    }
                                }
                                if (librarySourceTab == "watch") {
                                    if (watchTracks.isEmpty()) {
                                        Text("Nessun brano ricevuto dal Watch. Aggiorna la libreria o verifica la connessione.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        watchTracks.forEach { track ->
                                            val key = playlistSelectionKey("watch", track.id)
                                            val chosen = selectedPlaylistKeys.contains(key)
                                            val duplicateName = !chosen && selectedPlaylistNameSet.contains(normalizedPlaylistName(track.name))
                                            val choice = PlaylistTrackChoice(key, "watch", track.id, track.name, track.size)
                                            val canSelect = chosen || !duplicateName
                                            Row(
                                                Modifier.fillMaxWidth().graphicsLayer {
                                                    alpha = if (duplicateName) 0.38f else 1f
                                                }.toggleable(
                                                    value = chosen,
                                                    enabled = canSelect,
                                                    role = Role.Checkbox
                                                ) { checked -> setPlaylistTrackSelected(choice, checked) }
                                                    .padding(vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                androidx.compose.material3.Checkbox(
                                                    checked = chosen,
                                                    onCheckedChange = null
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    Text(track.name, style = MaterialTheme.typography.bodyMedium)
                                                    Text("Sul Watch · ${track.size} byte", style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    if (phoneTracks.isEmpty()) {
                                        Text(
                                            if (musicTreeUri == null) "Collega una cartella musicale per scegliere i brani da inserire nella playlist."
                                            else "Nessun MP3/M4A trovato nella cartella collegata.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedButton(onClick = { musicFolderPicker.launch(musicTreeUri) },
                                            modifier = Modifier.fillMaxWidth()) {
                                            Text(if (musicTreeUri == null) "Collega cartella e scegli brani" else "Cambia cartella musicale")
                                        }
                                    } else {
                                        phoneTracks.forEach { track ->
                                            val key = playlistSelectionKey("phone", track.id)
                                            val chosen = playlistSelection.contains(key)
                                            val duplicateName = !chosen && selectedPlaylistNameSet.contains(normalizedPlaylistName(track.name))
                                            val choice = PlaylistTrackChoice(key, "phone", track.id, track.name, track.size)
                                            val canSelect = chosen || !duplicateName
                                            Row(
                                                Modifier.fillMaxWidth().graphicsLayer {
                                                    alpha = if (duplicateName) 0.38f else 1f
                                                }.toggleable(
                                                    value = chosen,
                                                    enabled = canSelect,
                                                    role = Role.Checkbox
                                                ) { checked -> setPlaylistTrackSelected(choice, checked) }
                                                    .padding(vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                androidx.compose.material3.Checkbox(
                                                    checked = chosen,
                                                    onCheckedChange = null
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    Text(track.name, style = MaterialTheme.typography.bodyMedium)
                                                    Text("${track.size} byte", style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                                Button(onClick = ::createPhonePlaylist, enabled = selectedPlaylistKeys.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth()) { Text(if (editingPlaylistId == null) "Crea e sincronizza playlist" else "Salva modifiche e sincronizza") }
                                if (editingPlaylistId != null) OutlinedButton(onClick = {
                                        editingPlaylistId = null
                                        playlistSelectionOrder = emptyList()
                                        draggingSelectionIndex = null
                                        playlistNameInput = ""
                                        playlistShuffle = false
                                    }, modifier = Modifier.fillMaxWidth()) { Text("Annulla modifica") }
                                Text(playlistStatus, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("STATO", style = MaterialTheme.typography.titleMedium)
                                Text(status, style = MaterialTheme.typography.bodyMedium)
                                OutlinedButton(onClick = ::sendPing, modifier = Modifier.fillMaxWidth()) {
                                    Text("Verifica connessione Watch")
                                }
                                OutlinedButton(onClick = ::exportDiagnostics, modifier = Modifier.fillMaxWidth()) {
                                    Text("Esporta diagnostica Watch + Phone")
                                }
                            }
                        }
                        Text("Il servizio di collegamento può ricevere le richieste audio anche quando questa schermata non è aperta.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPlaylists()
        loadCachedWatchLibrary()
    }

    private fun refreshPlaylists() {
        try {
            val raw = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
                .getString("wristpipe_playlists_json", null)
            if (raw.isNullOrBlank()) {
                playlistCount = 0
                playlistSummary = "Crea una playlist dal Watch: comparirà qui automaticamente."
                return
            }
            val root = JSONObject(raw)
            val playlists = root.optJSONArray("playlists") ?: JSONArray()
            playlistCount = playlists.length()
            val lines = mutableListOf<String>()
            for (i in 0 until playlists.length()) {
                val playlist = playlists.optJSONObject(i) ?: continue
                val songs = playlist.optJSONArray("tracks") ?: JSONArray()
                lines.add("• " + playlist.optString("name", "Playlist") + " (" + songs.length() + " brani)")
                for (j in 0 until songs.length()) {
                    val song = songs.optJSONObject(j) ?: continue
                    val source = if (song.optString("source") == "phone") "Phone" else "Watch"
                    lines.add("   $source · " + song.optString("name"))
                }
            }
            playlistsJson = playlists.toString()
            playlistSummary = if (lines.isEmpty()) "Nessuna playlist ancora sincronizzata." else lines.joinToString("\n")
        } catch (_: Exception) {
            playlistCount = 0
            playlistSummary = "Non riesco a leggere le playlist sincronizzate."
        }
    }

    private fun receiveWatchLibrary(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val array = root.optJSONArray("tracks") ?: JSONArray()
            val found = mutableListOf<PhoneMusicDocument>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                found.add(PhoneMusicDocument(item.optString("id"), item.optString("name"),
                    item.optLong("size"), Uri.EMPTY))
            }
            watchTracks = found
            getSharedPreferences("wristpipe_phone", MODE_PRIVATE).edit()
                .putString("wristpipe_watch_library_json", root.toString()).apply()
            playlistStatus = "Libreria Watch aggiornata: ${found.size} brani."
        } catch (error: Exception) {
            playlistStatus = "Risposta libreria Watch non valida: ${error.localizedMessage}"
        }
    }

    private fun loadCachedWatchLibrary() {
        try {
            val raw = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
                .getString("wristpipe_watch_library_json", null) ?: return
            val root = JSONObject(raw)
            val array = root.optJSONArray("tracks") ?: JSONArray()
            val found = mutableListOf<PhoneMusicDocument>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val name = item.optString("name").trim()
                if (id.isNotBlank() && name.isNotBlank()) {
                    found.add(PhoneMusicDocument(id, name, item.optLong("size"), Uri.EMPTY))
                }
            }
            watchTracks = found
        } catch (_: Exception) {
            // Keep the last in-memory list if the cached snapshot is malformed.
        }
    }

    private fun refreshPhoneTracks() {
        executor.execute {
            try {
                val found = listPhoneMusic()
                runOnUiThread { phoneTracks = found }
            } catch (error: Exception) {
                runOnUiThread { playlistStatus = "Errore lettura libreria Phone: ${error.localizedMessage}" }
            }
        }
    }

    private fun savePhonePlaylists(array: JSONArray) {
        val root = JSONObject().put("version", 1).put("playlists", array)
        getSharedPreferences("wristpipe_phone", MODE_PRIVATE).edit()
            .putString("wristpipe_playlists_json", root.toString()).apply()
        playlistsJson = array.toString()
        refreshPlaylists()
    }

    private fun playlistRevision(item: JSONObject): Long =
        item.optLong("updatedAt", item.optLong("createdAt", 0L))

    private fun mergeIncomingPlaylists(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val incoming = root.optJSONArray("playlists") ?: JSONArray()
            val deleted = root.optJSONArray("deletedIds") ?: JSONArray()
            val prefs = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
            val locallyDeleted = JSONArray(prefs.getString(PLAYLIST_DELETED_IDS_KEY, "[]") ?: "[]")
            val allDeleted = LinkedHashSet<String>()
            for (i in 0 until locallyDeleted.length()) locallyDeleted.optString(i).takeIf { it.isNotBlank() }?.let { allDeleted.add(it) }
            for (i in 0 until deleted.length()) deleted.optString(i).takeIf { it.isNotBlank() }?.let { allDeleted.add(it) }
            val deletedIds = allDeleted.toSet()
            prefs.edit().putString(PLAYLIST_DELETED_IDS_KEY, JSONArray(allDeleted).toString()).apply()
            val existing = JSONArray(playlistsJson)
            val merged = LinkedHashMap<String, JSONObject>()
            for (i in 0 until existing.length()) existing.optJSONObject(i)?.let { if (it.optString("id") !in deletedIds) merged[it.optString("id")] = it }
            for (i in 0 until incoming.length()) incoming.optJSONObject(i)?.let { item ->
                val id = item.optString("id")
                if (id.isNotBlank() && id !in deletedIds) {
                    val previous = merged[id]
                    if (previous == null || playlistRevision(item) > playlistRevision(previous)) merged[id] = item
                }
            }
            val combined = JSONArray()
            merged.values.forEach { combined.put(it) }
            savePhonePlaylists(combined)
            playlistStatus = "Ricevute e unite ${incoming.length()} playlist dal Watch."
        } catch (error: Exception) {
            playlistStatus = "Sincronizzazione ricevuta non valida: ${error.localizedMessage}"
        }
    }

    private fun syncPlaylistsToWatch(nodeId: String? = null) {
        val deletedIds = JSONArray(getSharedPreferences("wristpipe_phone", MODE_PRIVATE).getString(PLAYLIST_DELETED_IDS_KEY, "[]") ?: "[]")
        val payload = JSONObject().put("version", 2).put("playlists", JSONArray(playlistsJson)).put("deletedIds", deletedIds)
            .toString().toByteArray(Charsets.UTF_8)
        if (nodeId != null) {
            Wearable.getMessageClient(this).sendMessage(nodeId, PLAYLIST_SYNC_PATH, payload)
                .addOnSuccessListener { runOnUiThread { playlistStatus = "Playlist inviate al Watch." } }
                .addOnFailureListener { error -> runOnUiThread { playlistStatus = "Invio playlist fallito: ${error.localizedMessage}" } }
            return
        }
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
            if (nodes.isEmpty()) { playlistStatus = "Watch non collegato."; return@addOnSuccessListener }
            nodes.forEach { node -> syncPlaylistsToWatch(node.id) }
        }.addOnFailureListener { error -> playlistStatus = "Watch non raggiungibile: ${error.localizedMessage}" }
    }

    private fun syncPlaylistsWithWatch() {
        playlistStatus = "Sincronizzazione in corso…"
        syncPlaylistsToWatch()
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
            nodes.forEach { node ->
                Wearable.getMessageClient(this).sendMessage(node.id, PLAYLIST_REQUEST_PATH, byteArrayOf(1))
                Wearable.getMessageClient(this).sendMessage(node.id, WATCH_LIBRARY_REQUEST_PATH, byteArrayOf(1))
            }
        }
    }

    // Identical to the Watch app: compare the names after applying the Watch's
    // filename sanitization, so original Phone names match their stored Watch copies.
    private fun normalizedPlaylistName(name: String): String =
        java.io.File(name).name.trim()
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .lowercase(java.util.Locale.ROOT)

    private fun playlistSelectionKey(source: String, id: String): String = "$source:$id"

    private fun selectedPlaylistNames(excludingKey: String? = null): Set<String> =
        playlistSelectionOrder.asSequence()
            .filter { it.key != excludingKey }
            .map { normalizedPlaylistName(it.name) }
            .filter { it.isNotBlank() }
            .toSet()

    private fun setPlaylistTrackSelected(choice: PlaylistTrackChoice, selected: Boolean) {
        if (selected) {
            val duplicateName = selectedPlaylistNames(excludingKey = choice.key)
                .contains(normalizedPlaylistName(choice.name))
            if (duplicateName) {
                playlistStatus = "Brano non aggiunto: esiste già un file con lo stesso nome nella playlist."
                return
            }
            if (playlistSelectionOrder.none { it.key == choice.key }) {
                playlistSelectionOrder = playlistSelectionOrder + choice
            }
        } else {
            playlistSelectionOrder = playlistSelectionOrder.filterNot { it.key == choice.key }
        }
    }

    private fun movePlaylistSelection(from: Int, to: Int): Boolean {
        if (from !in playlistSelectionOrder.indices || to !in playlistSelectionOrder.indices || from == to) return false
        val reordered = playlistSelectionOrder.toMutableList()
        val moved = reordered.removeAt(from)
        reordered.add(to, moved)
        playlistSelectionOrder = reordered
        return true
    }

    private fun beginEditPlaylist(playlist: JSONObject) {
        editingPlaylistId = playlist.optString("id")
        playlistNameInput = playlist.optString("name", "")
        playlistShuffle = playlist.optString("mode", "linear") == "shuffle"
        val tracks = playlist.optJSONArray("tracks") ?: JSONArray()
        val restoredNames = HashSet<String>()
        var skippedDuplicateNames = 0
        val orderedChoices = (0 until tracks.length()).mapNotNull { index ->
            val item = tracks.optJSONObject(index) ?: return@mapNotNull null
            val source = item.optString("source")
            val id = item.optString("id")
            if (source !in setOf("watch", "phone") || id.isBlank()) return@mapNotNull null
            val name = item.optString("name", "Brano")
            val normalizedName = normalizedPlaylistName(name)
            if (normalizedName.isBlank() || !restoredNames.add(normalizedName)) {
                skippedDuplicateNames++
                return@mapNotNull null
            }
            PlaylistTrackChoice(
                key = playlistSelectionKey(source, id),
                source = source,
                id = id,
                name = name,
                size = item.optLong("size")
            )
        }
        playlistSelectionOrder = orderedChoices
        draggingSelectionIndex = null
        refreshPhoneTracks()
        playlistStatus = if (skippedDuplicateNames > 0) {
            "Modifica caricata: rimossi dalla selezione $skippedDuplicateNames brani con nomi duplicati."
        } else {
            "Playlist caricata in modifica. Controlla la selezione prima di salvare."
        }
    }

    private fun deletePhonePlaylist(id: String) {
        try {
            val current = JSONArray(playlistsJson)
            val remaining = JSONArray()
            for (i in 0 until current.length()) {
                val item = current.optJSONObject(i) ?: continue
                if (item.optString("id") != id) remaining.put(item)
            }
            savePhonePlaylists(remaining)
            val prefs = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
            val deleted = JSONArray(prefs.getString(PLAYLIST_DELETED_IDS_KEY, "[]") ?: "[]")
            val ids = LinkedHashSet<String>()
            for (i in 0 until deleted.length()) deleted.optString(i).takeIf { it.isNotBlank() }?.let { ids.add(it) }
            ids.add(id)
            prefs.edit().putString(PLAYLIST_DELETED_IDS_KEY, JSONArray(ids).toString()).apply()
            syncPlaylistsToWatch()
            playlistStatus = "Playlist eliminata dal Phone e tombstone inviato al Watch."
        } catch (error: Exception) {
            playlistStatus = "Eliminazione playlist fallita: \${error.localizedMessage}"
        }
    }

    private fun createPhonePlaylist() {
        if (playlistSelection.isEmpty()) { playlistStatus = "Seleziona almeno un brano."; return }
        val duplicateNames = playlistSelectionOrder.groupBy { normalizedPlaylistName(it.name) }
            .filterValues { it.size > 1 }.keys
        if (duplicateNames.isNotEmpty()) {
            playlistStatus = "Playlist non salvata: rimuovi i brani con nomi duplicati."
            return
        }
        try {
            val existing = JSONArray(playlistsJson)
            val tracksArray = JSONArray()
            playlistSelectionOrder.forEach { track ->
                tracksArray.put(JSONObject().put("source", track.source).put("id", track.id)
                    .put("name", track.name).put("size", track.size))
            }
            val name = playlistNameInput.trim().ifBlank { "Playlist " + (existing.length() + 1) }
            val editedId = editingPlaylistId
            val updated = JSONObject().put("id", editedId ?: UUID.randomUUID().toString()).put("name", name)
                .put("createdAt", System.currentTimeMillis()).put("updatedAt", System.currentTimeMillis())
                .put("mode", if (playlistShuffle) "shuffle" else "linear").put("tracks", tracksArray)
            if (editedId == null) {
                existing.put(updated)
                savePhonePlaylists(existing)
            } else {
                val replaced = JSONArray()
                var found = false
                for (i in 0 until existing.length()) {
                    val item = existing.optJSONObject(i) ?: continue
                    if (item.optString("id") == editedId) { replaced.put(updated); found = true }
                    else replaced.put(item)
                }
                if (!found) replaced.put(updated)
                savePhonePlaylists(replaced)
            }
            if (editedId != null) {
                val prefs = getSharedPreferences("wristpipe_phone", MODE_PRIVATE)
                val oldDeleted = JSONArray(prefs.getString(PLAYLIST_DELETED_IDS_KEY, "[]") ?: "[]")
                val stillDeleted = (0 until oldDeleted.length()).map { oldDeleted.optString(it) }
                    .filter { it.isNotBlank() && it != editedId }
                prefs.edit().putString(PLAYLIST_DELETED_IDS_KEY, JSONArray(stillDeleted).toString()).apply()
            }
            playlistSelectionOrder = emptyList()
            draggingSelectionIndex = null
            playlistNameInput = ""
            playlistShuffle = false
            editingPlaylistId = null
            playlistStatus = "Playlist '$name' salvata sul Phone. Invio al Watch…"
            syncPlaylistsToWatch()
        } catch (error: Exception) {
            playlistStatus = "Creazione playlist fallita: ${error.localizedMessage}"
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

    private fun exportDiagnostics() {
        status = "Raccolta diagnostica in corso…"
        getSharedPreferences("wristpipe_diagnostics", MODE_PRIVATE).edit().remove("watch_log").apply()
        WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_EXPORT_STARTED")
        Wearable.getNodeClient(this).connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_EXPORT_NO_WATCH")
                    pendingDiagnosticExport = "=== PHONE ===\n" + WristPipeDiagnosticLog.read(this) +
                        "\n=== WATCH ===\nWatch non raggiungibile.\n"
                    diagnosticExportLauncher.launch("wristpipe-diagnostics.txt")
                    return@addOnSuccessListener
                }

                val handler = Handler(Looper.getMainLooper())
                var retryCount = 0
                fun sendWatchDiagnosticRequest() {
                    nodes.forEach { node ->
                        Wearable.getMessageClient(this).sendMessage(
                            node.id, "/wristpipe/diagnostics/watch/request", byteArrayOf(1)
                        ).addOnSuccessListener {
                            WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_REQUEST_SENT",
                                "node=${node.id} attempt=${retryCount + 1}")
                        }.addOnFailureListener { error ->
                            WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_REQUEST_FAILED",
                                "node=${node.id} attempt=${retryCount + 1} error=${error.javaClass.simpleName}")
                        }
                    }
                }

                val finishExport = object : Runnable {
                    override fun run() {
                        val watchLog = getSharedPreferences("wristpipe_diagnostics", MODE_PRIVATE)
                            .getString("watch_log", null)
                        if (watchLog.isNullOrBlank() && retryCount == 0) {
                            retryCount = 1
                            WristPipeDiagnosticLog.append(this@MainActivity, "DIAGNOSTIC_RETRY",
                                "reason=no_watch_response")
                            sendWatchDiagnosticRequest()
                            handler.postDelayed(this, 12000L)
                            return
                        }
                        WristPipeDiagnosticLog.append(this@MainActivity, "DIAGNOSTIC_EXPORT_FINISHED",
                            "watchReceived=${!watchLog.isNullOrBlank()} retries=$retryCount")
                        pendingDiagnosticExport = "=== PHONE ===\n" + WristPipeDiagnosticLog.read(this@MainActivity) +
                            "\n=== WATCH ===\n" + (watchLog ?: "Nessuna risposta dal Watch dopo due tentativi. Verifica che WristPipe sia installato e che l'orologio sia collegato.\n")
                        diagnosticExportLauncher.launch("wristpipe-diagnostics.txt")
                    }
                }

                sendWatchDiagnosticRequest()
                // I log del Watch possono richiedere diversi secondi per essere letti e inviati.
                handler.postDelayed(finishExport, 12000L)
            }
            .addOnFailureListener { error ->
                WristPipeDiagnosticLog.append(this, "DIAGNOSTIC_NODE_LOOKUP_FAILED", error.javaClass.simpleName)
                pendingDiagnosticExport = "=== PHONE ===\n" + WristPipeDiagnosticLog.read(this) +
                    "\n=== WATCH ===\nRicerca Watch fallita.\n"
                diagnosticExportLauncher.launch("wristpipe-diagnostics.txt")
            }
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
                val extension = name.substringAfterLast(".", "").lowercase()
                require(extension in setOf("mp3", "m4a")) { "Formato non supportato: scegli un file MP3 o M4A." }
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
                    getSharedPreferences("wristpipe_phone", MODE_PRIVATE).edit()
                        .putString("pending_offline_transfer", JSONObject()
                            .put("id", transfer.id)
                            .put("uri", transfer.uri.toString())
                            .put("nodeId", transfer.nodeId)
                            .put("name", transfer.name)
                            .put("size", transfer.size)
                            .put("sha256", transfer.sha256)
                            .toString())
                        .apply()
                    val offer = JSONObject()
                        .put("version", 1)
                        .put("id", transfer.id)
                        .put("name", transfer.name)
                        .put("mime", if (transfer.name.lowercase().endsWith(".m4a")) "audio/mp4" else "audio/mpeg")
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

    private data class PhoneMusicDocument(val id: String, val name: String, val size: Long, val uri: Uri)

    private fun listPhoneMusic(): List<PhoneMusicDocument> {
        val tree = musicTreeUri ?: return emptyList()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val found = LinkedHashMap<String, PhoneMusicDocument>()
        contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            // SAF providers can differ: validate required columns before accessing them.
            if (idCol < 0 || nameCol < 0) return@use
            while (cursor.moveToNext() && found.size < 120) {
                val id = cursor.getString(idCol)?.trim().orEmpty()
                val name = cursor.getString(nameCol)?.trim().orEmpty()
                if (id.isBlank() || name.isBlank()) continue
                val mime = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else null
                val lowerName = name.lowercase()
                val lowerMime = mime?.lowercase()
                val supportedByName = lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a")
                val supportedByMime = lowerMime in setOf("audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/aac")
                if (!supportedByName && !supportedByMime) continue
                val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                val documentUri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                if (!found.containsKey(id)) found[id] = PhoneMusicDocument(id, name, size, documentUri)
            }
        }
        return found.values.sortedBy { it.name.lowercase() }
    }

    private fun readAudioDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private fun sendRemoteLibrary(nodeId: String) {
        executor.execute {
            try {
                val tracks = listPhoneMusic()
                val array = JSONArray()
                tracks.forEach { track ->
                    array.put(JSONObject().put("id", track.id).put("name", track.name).put("size", track.size))
                }
                val payload = JSONObject().put("version", 1).put("tracks", array)
                    .toString().toByteArray(Charsets.UTF_8)
                Wearable.getMessageClient(this).sendMessage(nodeId, REMOTE_LIBRARY_RESPONSE, payload)
                    .addOnSuccessListener { status = "Libreria telefono inviata al Watch: ${tracks.size} MP3." }
                    .addOnFailureListener { error -> status = "Invio libreria remota fallito: ${error.localizedMessage}" }
            } catch (error: Exception) {
                runOnUiThread { status = "Errore lettura cartella musica: ${error.localizedMessage}" }
            }
        }
    }

    private fun sendRemoteTrack(nodeId: String, data: ByteArray) {
        val request = try { JSONObject(String(data, Charsets.UTF_8)) } catch (_: Exception) { return }
        val documentId = request.optString("id")
        val requestId = request.optString("requestId")
        if (documentId.isBlank() || requestId.isBlank()) return
        runOnUiThread { status = "Richiesta audio ricevuta. Preparo il brano dal telefono…" }
        executor.execute {
            var channel: ChannelClient.Channel? = null
            try {
                runOnUiThread { status = "Ricerca del file nella cartella collegata…" }
                val track = listPhoneMusic().firstOrNull { it.id == documentId }
                    ?: error("Il brano non è più disponibile nella cartella del telefono.")
                val durationMs = readAudioDurationMs(track.uri)
                val ready = JSONObject().put("requestId", requestId).put("name", track.name)
                    .put("size", track.size).put("durationMs", durationMs)
                    .toString().toByteArray(Charsets.UTF_8)
                runOnUiThread { status = "File trovato: ${track.name}. Apro il canale verso il Watch…" }
                Tasks.await(Wearable.getMessageClient(this).sendMessage(nodeId, REMOTE_PLAY_READY, ready))
                val client = Wearable.getChannelClient(this)
                channel = Tasks.await(client.openChannel(nodeId, REMOTE_CHANNEL_PREFIX + requestId))
                    ?: error("Impossibile aprire il canale audio.")
                val output = Tasks.await(client.getOutputStream(channel))
                contentResolver.openInputStream(track.uri).use { input ->
                    requireNotNull(input) { "File sorgente non leggibile." }
                    output.use { out ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var sent = 0L
                        var lastReportedBytes = 0L
                        var lastReportAt = SystemClock.elapsedRealtime()
                        runOnUiThread { status = "Trasferimento di ${track.name}: 0% · ${track.size} byte" }
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            sent += count
                            val now = SystemClock.elapsedRealtime()
                            if (sent - lastReportedBytes >= PROGRESS_UPDATE_BYTES || now - lastReportAt >= PROGRESS_UPDATE_MS) {
                                val progress = sent
                                runOnUiThread {
                                    val percent = if (track.size > 0) (progress * 100 / track.size).toInt().coerceIn(0, 100) else 0
                                    status = "Trasferimento ${track.name}: $percent% · $progress / ${track.size} byte"
                                }
                                lastReportedBytes = sent
                                lastReportAt = now
                            }
                        }
                        val completed = sent
                        runOnUiThread { status = "Trasferimento ${track.name}: 100% · $completed / ${track.size} byte" }
                        out.flush()
                    }
                }
                runOnUiThread { status = "Audio remoto inviato al Watch (cache temporanea)." }
            } catch (error: Exception) {
                channel?.let { Wearable.getChannelClient(this).close(it) }
                runOnUiThread { status = "Invio audio remoto fallito: ${error.cause?.localizedMessage ?: error.localizedMessage}" }
            }
        }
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
