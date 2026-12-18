package app.wristpipe.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

/**
 * Stateless renderer for the offline Watch library.
 * Playback, refresh and navigation remain owned by the activity/view-model layer.
 */
@Composable
internal fun <T> WatchLibraryScreen(
    tracks: List<T>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    trackKey: (T) -> String,
    trackName: (T) -> String,
    trackSizeLabel: (T) -> String,
    onRefresh: () -> Unit,
    onPlayAll: () -> Unit,
    onPlaySingle: (T) -> Unit,
    onPlayLoop: (T) -> Unit
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item(key = "watch-library-header", contentType = "header") {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                WearPageTitle("MUSICA WATCH")
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WearOutlineIcon("watch", Color(0xFF72DFFF), Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "${tracks.size} brani",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item(key = "watch-library-play-all", contentType = "play-all") {
            Box(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(44.dp).clickable(onClick = onPlayAll),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(Color(0x553B6E9D)),
                        contentAlignment = Alignment.Center
                    ) {
                        WearOutlineIcon("play", Color(0xFF72DFFF), Modifier.size(18.dp))
                    }
                }
            }
        }
        if (tracks.isEmpty()) {
            item(key = "watch-library-empty", contentType = "empty") {
                Card(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Nessun brano offline sul Watch. Tocca per aggiornare.",
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        fontSize = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            items(tracks, key = trackKey, contentType = { "watch-track" }) { track ->
                Card(
                    onClick = { onPlaySingle(track) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WearOutlineIcon("music", Color(0xFF72DFFF), Modifier.size(16.dp))
                        Column(Modifier.weight(1f).padding(start = 7.dp)) {
                            Text(
                                trackName(track),
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                            Text(
                                trackSizeLabel(track),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        WearOutlineIcon(
                            "list-start",
                            MaterialTheme.colorScheme.primary,
                            Modifier.size(18.dp).clickable { onPlayLoop(track) }
                        )
                    }
                }
            }
        }
    }
}
