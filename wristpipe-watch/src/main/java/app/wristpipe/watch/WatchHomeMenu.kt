package app.wristpipe.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.weight
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Card

@Composable
internal fun WatchMenuLibraryCard(
    title: String,
    subtitle: String,
    icon: String,
    iconTint: Color,
    iconBackground: Color,
    onOpen: () -> Unit
) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WearIconBadge(icon, iconTint, iconBackground, 27.dp)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun WatchMenuPlaylistCard(
    playlistCount: Int,
    onOpenPlaylists: () -> Unit
) {
    Card(onClick = onOpenPlaylists, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WearIconBadge("list-music", Color(0xFF77E2D2), Color(0x33317E79), 27.dp)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("PLAYLIST", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    "$playlistCount playlist",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            WearOutlineIcon("chevron-right", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun WatchMenuCacheCard(onOpenCache: () -> Unit) {
    Card(onClick = onOpenCache, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WearIconBadge("clock", Color(0xFFFFCF78), Color(0x335E4B26), 27.dp)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("CACHE", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            WearOutlineIcon("chevron-right", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun WatchBatteryStatusHeader(watchPercent: Int, phonePercent: Int) {
    val watchTint = when {
        watchPercent < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        watchPercent <= 20 -> Color(0xFFFF7185)
        watchPercent <= 50 -> Color(0xFFFFCF78)
        else -> Color(0xFF77E2D2)
    }
    val phoneTint = when {
        phonePercent < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        phonePercent <= 20 -> Color(0xFFFF7185)
        phonePercent <= 50 -> Color(0xFFFFCF78)
        else -> Color(0xFF77E2D2)
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            WearOutlineIcon("watch", watchTint, Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Text(if (watchPercent >= 0) "$watchPercent%" else "--%",
                fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = watchTint, maxLines = 1)
        }
        Box(modifier = Modifier.size(27.dp), contentAlignment = Alignment.Center) {
            WearOutlineIcon("battery", MaterialTheme.colorScheme.primary, Modifier.fillMaxSize())
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Text(if (phonePercent >= 0) "$phonePercent%" else "--%",
                fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = phoneTint, maxLines = 1)
            Spacer(Modifier.width(3.dp))
            WearOutlineIcon("smartphone", phoneTint, Modifier.size(15.dp))
        }
    }
}

@Composable
internal fun WatchHomeMenu(
    scaffoldPadding: PaddingValues,
    listState: LazyListState,
    watchTrackCount: Int,
    phoneTrackCount: Int,
    playlistCount: Int,
    phoneConnected: Boolean,
    watchBatteryPercent: Int,
    phoneBatteryPercent: Int,
    onOpenWatchLibrary: () -> Unit,
    onOpenPhoneLibrary: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenCache: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            contentPadding = PaddingValues(
                top = scaffoldPadding.calculateTopPadding() + 8.dp,
                bottom = scaffoldPadding.calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item(key = "menu-header", contentType = "menu-header") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "MENU",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    WatchBatteryStatusHeader(watchBatteryPercent, phoneBatteryPercent)
                }
            }

            item(key = "menu-watch-library", contentType = "menu-card") {
                WatchMenuLibraryCard(
                    title = "MUSICA WATCH",
                    subtitle = "$watchTrackCount brani",
                    icon = "music",
                    iconTint = Color(0xFF77E2D2),
                    iconBackground = Color(0x33317E79),
                    onOpen = onOpenWatchLibrary
                )
            }

            item(key = "menu-phone-library", contentType = "menu-card") {
                WatchMenuLibraryCard(
                    title = "MUSICA PHONE",
                    subtitle = "$phoneTrackCount brani",
                    icon = "smartphone",
                    iconTint = Color(0xFFC5B4FF),
                    iconBackground = Color(0x334E3E91),
                    onOpen = onOpenPhoneLibrary
                )
            }

            item(key = "menu-playlists", contentType = "menu-card") {
                WatchMenuPlaylistCard(
                    playlistCount = playlistCount,
                    onOpenPlaylists = onOpenPlaylists
                )
            }

            item(key = "menu-cache", contentType = "menu-card") {
                WatchMenuCacheCard(onOpenCache = onOpenCache)
            }

            item(key = "menu-phone-status", contentType = "menu-status") {
                WearPhoneConnectionIcon(phoneConnected)
            }
        }
    }
}
