package app.wristpipe.watch

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Stateless playlist selection UI. Playlist validation, selection storage and
 * persistence remain outside the renderer and are provided via callbacks.
 */
@Composable
internal fun <W, P> PlaylistEditorScreen(
    listState: LazyListState,
    contentPadding: PaddingValues,
    selectedCount: Int,
    playlistName: String,
    onPlaylistNameChange: (String) -> Unit,
    shuffle: Boolean,
    onShuffleChange: () -> Unit,
    watchTracks: List<W>,
    phoneTracks: List<P>,
    selectedKeys: Set<String>,
    isDuplicate: (source: String, id: String, name: String) -> Boolean,
    formatTrackSize: (Long) -> String,
    onTrackSelectionChange: (source: String, id: String, name: String, size: Long, selected: Boolean) -> Unit,
    watchId: (W) -> String = { (it as MusicTrack).name },
    watchName: (W) -> String = { (it as MusicTrack).name },
    watchSize: (W) -> Long = { (it as MusicTrack).size },
    phoneId: (P) -> String = { (it as RemoteMusicTrack).id },
    phoneName: (P) -> String = { (it as RemoteMusicTrack).name },
    phoneSize: (P) -> Long = { (it as RemoteMusicTrack).size }
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item(key = "playlist-editor-title", contentType = "header") {
            WearPageTitle("SELEZIONA BRANI", "$selectedCount selezionati")
        }
        item(key = "playlist-editor-settings", contentType = "settings") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    BasicTextField(
                        value = playlistName,
                        onValueChange = onPlaylistNameChange,
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp
                        ),
                        decorationBox = { inner ->
                            if (playlistName.isBlank()) {
                                Text("Nome playlist", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            inner()
                        }
                    )
                    Text(
                        if (shuffle) "Ordine casuale" else "Ordine lineare",
                        modifier = Modifier.clickable(onClick = onShuffleChange),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        item(key = "playlist-editor-watch-heading", contentType = "section") {
            Text("MUSICA WATCH", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        if (watchTracks.isEmpty()) {
            item(key = "playlist-editor-watch-empty", contentType = "empty") {
                Text("Nessun brano offline.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(watchTracks, key = { "newpl-watch-${watchId(it)}" }, contentType = { "watch-track" }) { track ->
                val id = watchId(track)
                val name = watchName(track)
                val size = watchSize(track)
                val key = "watch:$id"
                val chosen = selectedKeys.contains(key)
                val duplicate = !chosen && isDuplicate("watch", id, name)
                Card(
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = if (duplicate) 0.38f else 1f }
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = chosen || !duplicate) {
                                onTrackSelectionChange("watch", id, name, size, !chosen)
                            }
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WearOutlineIcon(
                            if (chosen) "check-circle" else "circle",
                            MaterialTheme.colorScheme.primary,
                            Modifier.size(17.dp)
                        )
                        Text(
                            name,
                            modifier = Modifier.weight(1f).padding(start = 6.dp).basicMarquee(iterations = 2),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
        item(key = "playlist-editor-phone-heading", contentType = "section") {
            Text("MUSICA PHONE", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        if (phoneTracks.isEmpty()) {
            item(key = "playlist-editor-phone-empty", contentType = "empty") {
                Text(
                    "Nessun brano remoto. Controlla la cartella musicale sul Phone.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(phoneTracks, key = { "newpl-phone-${phoneId(it)}" }, contentType = { "phone-track" }) { track ->
                val id = phoneId(track)
                val name = phoneName(track)
                val size = phoneSize(track)
                val key = "phone:$id"
                val chosen = selectedKeys.contains(key)
                val duplicate = !chosen && isDuplicate("phone", id, name)
                Card(
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = if (duplicate) 0.38f else 1f }
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = chosen || !duplicate) {
                                onTrackSelectionChange("phone", id, name, size, !chosen)
                            }
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WearOutlineIcon(
                            if (chosen) "check-circle" else "circle",
                            MaterialTheme.colorScheme.primary,
                            Modifier.size(17.dp)
                        )
                        Column(Modifier.weight(1f).padding(start = 6.dp)) {
                            Text(
                                name,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                            Text(formatTrackSize(size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item(key = "playlist-editor-hint", contentType = "footer") {
            Text(
                "Torna indietro per scegliere Play, Salva o Annulla.",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
