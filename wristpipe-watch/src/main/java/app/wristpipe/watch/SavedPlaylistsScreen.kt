package app.wristpipe.watch

import org.json.JSONObject
import org.json.JSONArray
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlin.math.abs

/**
 * Saved playlist list and reorder gestures. Persistence and playlist operations
 * remain outside this UI renderer and are supplied through callbacks.
 */
@Composable
internal fun SavedPlaylistsScreen(
    listState: LazyListState,
    contentPadding: PaddingValues,
    playlists: List<JSONObject>,
    expandedPlaylistId: String?,
    draggingTrackIndex: Int?,
    onCreatePlaylist: () -> Unit,
    onToggleExpanded: (String) -> Unit,
    onPlay: (JSONObject) -> Unit,
    onEdit: (JSONObject) -> Unit,
    onDelete: (String) -> Unit,
    onDragIndexChange: (Int?) -> Unit,
    onMoveTrack: (playlistId: String, from: Int, to: Int) -> Boolean
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item(key = "saved-playlists-header", contentType = "header") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                WearPageTitle("PLAYLIST", "${playlists.size} playlist")
                Box(Modifier.fillMaxWidth().padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(44.dp).clickable(onClick = onCreatePlaylist), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color(0x33317E65)),
                            contentAlignment = Alignment.Center
                        ) {
                            WearOutlineIcon("plus", Color(0xFF8EE6C2), Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        if (playlists.isEmpty()) {
            item(key = "saved-playlists-empty", contentType = "empty") {
                Text(
                    "Non hai ancora creato playlist.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else {
            items(playlists, key = { "saved-playlist-" + it.optString("id") }, contentType = { "playlist" }) { playlist ->
                val playlistId = playlist.optString("id")
                val expanded = expandedPlaylistId == playlistId
                val playlistTracks = playlist.optJSONArray("tracks") ?: JSONArray()
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                modifier = Modifier.weight(1f).clickable { onToggleExpanded(playlistId) }
                            ) {
                                Text(
                                    playlist.optString("name", "Playlist"),
                                    modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                                Text(
                                    "${playlistTracks.length()} brani",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(23.dp).clickable { onPlay(playlist) }, contentAlignment = Alignment.Center) {
                                    WearOutlineIcon("play", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                }
                                Box(Modifier.size(23.dp).clickable { onEdit(playlist) }, contentAlignment = Alignment.Center) {
                                    WearOutlineIcon("edit-3", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                }
                                Box(Modifier.size(23.dp).clickable { onDelete(playlistId) }, contentAlignment = Alignment.Center) {
                                    WearOutlineIcon("x", MaterialTheme.colorScheme.error, Modifier.size(17.dp))
                                }
                            }
                        }
                        if (expanded) {
                            if (playlistTracks.length() == 0) {
                                Text("Playlist vuota", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                for (index in 0 until playlistTracks.length()) {
                                    val trackItem = playlistTracks.optJSONObject(index) ?: continue
                                    val source = trackItem.optString("source")
                                    val haptic = LocalHapticFeedback.current
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 1.dp)
                                            .pointerInput(playlistId, index) {
                                                var accumulated = 0f
                                                var currentIndex = index
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        onDragIndexChange(currentIndex)
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDragEnd = { onDragIndexChange(null) },
                                                    onDragCancel = { onDragIndexChange(null) }
                                                ) { change, dragAmount ->
                                                    accumulated += dragAmount.y
                                                    if (abs(accumulated) >= 30.dp.toPx()) {
                                                        val step = if (accumulated > 0f) 1 else -1
                                                        val nextIndex = currentIndex + step
                                                        if (onMoveTrack(playlistId, currentIndex, nextIndex)) {
                                                            currentIndex = nextIndex
                                                            onDragIndexChange(currentIndex)
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                        accumulated = 0f
                                                    }
                                                    change.consume()
                                                }
                                            }
                                            .graphicsLayer {
                                                val active = draggingTrackIndex == index
                                                scaleX = if (active) 1.075f else 1f
                                                scaleY = if (active) 1.075f else 1f
                                                rotationZ = if (active) 2.4f else 0f
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        WearOutlineIcon(
                                            if (source == "watch") "watch" else "smartphone",
                                            MaterialTheme.colorScheme.primary,
                                            Modifier.size(14.dp)
                                        )
                                        Text(
                                            trackItem.optString("name", "Brano"),
                                            modifier = Modifier.weight(1f).padding(start = 7.dp).basicMarquee(iterations = 2),
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
