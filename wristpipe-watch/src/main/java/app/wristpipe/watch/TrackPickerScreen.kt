package app.wristpipe.watch

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Shared picker renderer for local and remote tracks. Source-specific selection,
 * duplicate detection and playback are injected from the navigation owner.
 */
@Composable
internal fun <T> TrackPickerScreen(
    listState: LazyListState,
    contentPadding: PaddingValues,
    title: String,
    emptyMessage: String,
    selectedCount: Int,
    tracks: List<T>,
    trackKey: (T) -> String,
    trackId: (T) -> String,
    trackName: (T) -> String,
    trackSize: (T) -> Long,
    formatSize: (Long) -> String,
    selectedKeys: Set<String>,
    source: String,
    isDuplicate: (source: String, id: String, name: String) -> Boolean,
    showTrackSize: Boolean,
    onSelectionChange: (id: String, name: String, size: Long, selected: Boolean) -> Unit,
    onPlay: (T) -> Unit
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item(key = "picker-header-$source", contentType = "header") {
            WearPageTitle(title, "Tocca un brano per selezionarlo")
        }
        if (tracks.isEmpty()) {
            item(key = "picker-empty-$source", contentType = "empty") {
                Text(emptyMessage, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(tracks, key = { "picker-$source-${trackKey(it)}" }, contentType = { "track" }) { track ->
                val id = trackId(track)
                val name = trackName(track)
                val size = trackSize(track)
                val key = "$source:$id"
                val selected = selectedKeys.contains(key)
                val duplicate = !selected && isDuplicate(source, id, name)
                Card(
                    onClick = { onSelectionChange(id, name, size, !selected) },
                    enabled = selected || !duplicate,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = if (duplicate) 0.38f else 1f }
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WearOutlineIcon(
                            if (selected) "check-circle" else "circle",
                            MaterialTheme.colorScheme.primary,
                            Modifier.size(17.dp)
                        )
                        Column(Modifier.weight(1f).padding(start = 7.dp)) {
                            Text(
                                name,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2),
                                fontSize = if (showTrackSize) 14.sp else 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                            if (showTrackSize) {
                                Text(formatSize(size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        WearOutlineIcon("play", MaterialTheme.colorScheme.primary, Modifier.size(17.dp).clickable { onPlay(track) })
                    }
                }
            }
        }
        item(key = "picker-selection-count-$source", contentType = "footer") {
            Text("$selectedCount selezionati", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
