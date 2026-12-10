package app.wristpipe.watch

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaMetadataRetriever
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Slider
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
import kotlin.math.roundToInt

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
    private var isPlaying by mutableStateOf(false)
    private var volumePercent by mutableStateOf(0)
    private var artistName by mutableStateOf<String?>(null)
    private var albumName by mutableStateOf<String?>(null)
    private var albumArt by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    private var listenerRegistered = false
    private var channelCallbackRegistered = false
    private var focusHeld = false
    private var resumeAfterFocusGain = false
    private var ducked = false
    private val executor = Executors.newSingleThreadExecutor()
    private var mediaPlayer: MediaPlayer? = null
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val rotaryFocusRequester = FocusRequester()

    private val mediaAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val audioFocusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(mediaAudioAttributes)
            .setOnAudioFocusChangeListener(::handleAudioFocusChange)
            .build()
    }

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
        updateVolumeLabel()
        setContent {
            MaterialTheme {
                LaunchedEffect(Unit) { rotaryFocusRequester.requestFocus() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(rotaryFocusRequester)
                        .onRotaryScrollEvent { event ->
                            if (!playerPrepared) {
                                false
                            } else {
                                val direction = if (event.verticalScrollPixels > 0f) {
                                    AudioManager.ADJUST_RAISE
                                } else {
                                    AudioManager.ADJUST_LOWER
                                }
                                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
                                updateVolumeLabel()
                                true
                            }
                        }
                        .focusable()
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "WRISTPIPE",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("Music on your wrist", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${tracks.size} brani  ·  ${formatSize(tracks.sumOf { it.size })}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(13.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Text(
                                        "NOW PLAYING",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Box(
                                        modifier = Modifier.size(112.dp).background(
                                            Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)),
                                            RoundedCornerShape(22.dp)
                                        ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val art = albumArt
                                        if (art != null) {
                                            Image(bitmap = art, contentDescription = "Copertina album", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        } else {
                                            Text("♫", fontSize = 56.sp, color = MaterialTheme.colorScheme.onPrimary)
                                        }
                                    }
                                    Text(
                                        playingName ?: "Scegli un brano",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        artistName ?: if (playerPrepared) "Artista non indicato" else "La tua musica, sempre con te",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!albumName.isNullOrBlank()) {
                                        Text(albumName!!, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        when {
                                            isPlaying -> "In riproduzione"
                                            playerPrepared -> "In pausa"
                                            playingName != null -> "Caricamento…"
                                            else -> "La tua musica, sempre con te"
                                        },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(
                                            onClick = ::playPrevious,
                                            modifier = Modifier.weight(1f),
                                            enabled = playerPrepared
                                        ) { Text("⏮") }
                                        Button(
                                            onClick = ::toggleCurrentPlayback,
                                            modifier = Modifier.weight(1.35f),
                                            enabled = playerPrepared
                                        ) { Text(if (isPlaying) "Ⅱ" else "▶") }
                                        Button(
                                            onClick = ::playNext,
                                            modifier = Modifier.weight(1f),
                                            enabled = playerPrepared
                                        ) { Text("⏭") }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("VOLUME", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("${volumePercent}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(onClick = { adjustVolume(-1) }, enabled = playerPrepared) { Text("−") }
                                        Slider(value = volumePercent.toFloat(), onValueChange = { newValue -> applyVolumePercent(newValue.roundToInt()) }, steps = 0, valueRange = 0f..100f, enabled = playerPrepared, modifier = Modifier.weight(1f))
                                        Button(onClick = { adjustVolume(1) }, enabled = playerPrepared) { Text("+") }
                                    }
                                    Text("Touch o corona per regolare", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        item {
                            Card(onClick = { refreshLibrary() }, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(
                                        "LA TUA MUSICA",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        if (tracks.isEmpty()) "Ancora nessun brano" else "Musica disponibile offline",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "Tocca un brano per ascoltarlo. Usa il menu per eliminarlo.",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (tracks.isEmpty()) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("♫", fontSize = 34.sp, color = MaterialTheme.colorScheme.primary)
                                        Text("La libreria è vuota", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Apri WristPipe sul telefono e invia un MP3.",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            items(tracks, key = { it.name }) { track ->
                                Card(
                                    onClick = { togglePlayback(track) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            if (playingName == track.name && isPlaying) "♫" else "♪",
                                            fontSize = 23.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Column(modifier = Modifier.weight(1f).padding(start = 9.dp)) {
                                            Text(
                                                track.name,
                                                modifier = Modifier.clickable {
                                                    selectedTrack = track
                                                    pendingDelete = track
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                formatSize(track.size),
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (playingName == track.name) {
                                            Text(
                                                if (isPlaying) "▶" else "Ⅱ",
                                                color = MaterialTheme.colorScheme.primary,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Button(
                                            onClick = { selectedTrack = track; pendingDelete = track },
                                            modifier = Modifier.padding(start = 2.dp)
                                        ) { Text("⋮", fontSize = 14.sp) }
                                    }
                                }
                            }
                        }

                        if (pendingDelete != null && selectedTrack != null) {
                            val track = selectedTrack!!
                            item(key = "delete-${track.name}") {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            "ELIMINARE IL BRANO?",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Text(track.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Il file verrà cancellato definitivamente dalla memoria del Watch.",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = { deleteTrack(track) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Conferma eliminazione") }
                                        Button(
                                            onClick = { pendingDelete = null; selectedTrack = null },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Annulla") }
                                    }
                                }
                            }
                        }

                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(
                                        "STATO",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(status, fontSize = 10.sp)
                                }
                            }
                        }

                        offer?.let { incoming ->
                            item(key = "incoming-${incoming.id}") {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            "NUOVO MP3",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(incoming.name, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text(formatSize(incoming.size), fontSize = 10.sp)
                                        Button(
                                            onClick = { acceptOffer(incoming) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Accetta") }
                                        Button(
                                            onClick = { rejectOffer(incoming) },
                                            modifier = Modifier.fillMaxWidth()
                                        ) { Text("Rifiuta") }
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                "WristPipe · Musica offline",
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLibrary()
        updateVolumeLabel()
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

    private fun updateVolumeLabel() {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        volumePercent = (current * 100) / maximum
    }

    private fun applyVolumePercent(percent: Int) {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (maximum * percent.coerceIn(0, 100) / 100f).roundToInt().coerceIn(0, maximum)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        updateVolumeLabel()
    }

    private fun adjustVolume(delta: Int) {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (current + delta).coerceIn(0, maximum), 0)
        updateVolumeLabel()
    }

    private fun loadTrackMetadata(track: MusicTrack) {
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(track.file.absolutePath)
            artistName = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            albumName = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
            val bytes = retriever.embeddedPicture
            albumArt = if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() else null
        } catch (_: Exception) {
            artistName = null
            albumName = null
            albumArt = null
        } finally {
            try { retriever?.release() } catch (_: Exception) { }
        }
    }

    private fun handleAudioFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                focusHeld = true
                if (ducked) {
                    mediaPlayer?.setVolume(1f, 1f)
                    ducked = false
                }
                if (resumeAfterFocusGain && playerPrepared) {
                    mediaPlayer?.start()
                    isPlaying = true
                    status = "Riproduzione ripresa."
                }
                resumeAfterFocusGain = false
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeAfterFocusGain = isPlaying
                mediaPlayer?.pause()
                isPlaying = false
                status = "Riproduzione sospesa temporaneamente."
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (playerPrepared && isPlaying) {
                    mediaPlayer?.setVolume(0.25f, 0.25f)
                    ducked = true
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeAfterFocusGain = false
                mediaPlayer?.pause()
                isPlaying = false
                focusHeld = false
                status = "Audio interrotto da un'altra app."
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val result = audioManager.requestAudioFocus(audioFocusRequest)
        focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return focusHeld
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
            if (selectedTrack == null) pendingDelete = null
        }
    }

    private fun toggleCurrentPlayback() {
        val currentName = playingName ?: return
        val track = tracks.firstOrNull { it.name == currentName } ?: return
        togglePlayback(track)
    }

    private fun togglePlayback(track: MusicTrack) {
        if (playingName == track.name && playerPrepared) {
            if (isPlaying) {
                mediaPlayer?.pause()
                isPlaying = false
                status = "Riproduzione in pausa."
            } else if (requestAudioFocus()) {
                mediaPlayer?.start()
                isPlaying = true
                status = "Riproduzione avviata."
            } else {
                status = "Audio occupato da un'altra applicazione."
            }
            return
        }
        playTrack(track)
    }

    private fun playTrack(track: MusicTrack) {
        releasePlayer()
        if (!requestAudioFocus()) {
            status = "Impossibile ottenere il controllo audio."
            return
        }
        status = "Apertura di ${track.name}…"
        selectedTrack = track
        playingName = track.name
        artistName = null
        albumName = null
        albumArt = null
        loadTrackMetadata(track)
        playerPrepared = false
        isPlaying = false
        try {
            val created = MediaPlayer()
            mediaPlayer = created
            created.setAudioAttributes(mediaAudioAttributes)
            created.setDataSource(track.file.absolutePath)
            created.setOnPreparedListener { ready ->
                if (mediaPlayer === ready) {
                    playerPrepared = true
                    ready.start()
                    isPlaying = true
                    status = "Riproduzione avviata."
                    updateVolumeLabel()
                }
            }
            created.setOnCompletionListener {
                if (mediaPlayer === created) {
                    val currentIndex = tracks.indexOfFirst { it.name == track.name }
                    val next = tracks.getOrNull(currentIndex + 1)
                    if (next != null) {
                        playTrack(next)
                    } else {
                        releasePlayer()
                        status = "Playlist terminata."
                    }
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

    private fun playNext() {
        val currentIndex = tracks.indexOfFirst { it.name == playingName }
        val next = if (currentIndex < 0) tracks.firstOrNull() else tracks.getOrNull(currentIndex + 1)
        if (next == null) {
            status = "Non ci sono altri brani."
        } else {
            playTrack(next)
        }
    }

    private fun playPrevious() {
        val current = mediaPlayer
        if (current != null && playerPrepared && current.currentPosition > 3000) {
            current.seekTo(0)
            return
        }
        val currentIndex = tracks.indexOfFirst { it.name == playingName }
        val previous = if (currentIndex > 0) tracks[currentIndex - 1] else null
        if (previous != null) playTrack(previous) else current?.seekTo(0)
    }

    private fun releasePlayer() {
        try { mediaPlayer?.release() } catch (_: Exception) { }
        mediaPlayer = null
        if (focusHeld) {
            try { audioManager.abandonAudioFocusRequest(audioFocusRequest) } catch (_: Exception) { }
        }
        focusHeld = false
        resumeAfterFocusGain = false
        ducked = false
        playingName = null
        artistName = null
        albumName = null
        albumArt = null
        playerPrepared = false
        isPlaying = false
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
            runOnUiThread {
                status = "Trasferimento non completato: ${error.cause?.localizedMessage ?: error.localizedMessage}"
            }
        } finally {
            try { client.close(channel) } catch (_: Exception) { }
        }
    }
}
