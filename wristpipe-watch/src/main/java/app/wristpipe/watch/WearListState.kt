package app.wristpipe.watch

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable

/**
 * Named, stable scroll states for the watch destinations.
 *
 * Each destination owns a stable scroll state that survives while the app composition remains alive.
 */
internal class WearListStates(
    val homeMenu: LazyListState,
    val player: LazyListState,
    val watchLibrary: LazyListState,
    val phoneLibrary: LazyListState,
    val watchTrackPicker: LazyListState,
    val phoneTrackPicker: LazyListState,
    val downloadBuffer: LazyListState,
    val playlistEditor: LazyListState,
    val cacheDetail: LazyListState,
    val savedPlaylists: LazyListState,
    val playlistActions: LazyListState,
    val deleteTrack: LazyListState
) {
    fun forDestination(destination: WatchDestination): LazyListState = when (destination) {
        WatchDestination.PlayerAndMenu -> player
        WatchDestination.HomeMenu -> homeMenu
        WatchDestination.WatchLibrary -> watchLibrary
        WatchDestination.PhoneLibrary -> phoneLibrary
        WatchDestination.WatchTrackPicker -> watchTrackPicker
        WatchDestination.PhoneTrackPicker -> phoneTrackPicker
        WatchDestination.DownloadBuffer -> downloadBuffer
        WatchDestination.PlaylistEditor -> playlistEditor
        WatchDestination.Cache -> cacheDetail
        WatchDestination.SavedPlaylists -> savedPlaylists
        WatchDestination.PlaylistActions -> playlistActions
        WatchDestination.DeleteTrack -> deleteTrack
    }

}

@Composable
internal fun rememberWearListStates() = WearListStates(
    homeMenu = rememberLazyListState(),
    player = rememberLazyListState(),
    watchLibrary = rememberLazyListState(),
    phoneLibrary = rememberLazyListState(),
    watchTrackPicker = rememberLazyListState(),
    phoneTrackPicker = rememberLazyListState(),
    downloadBuffer = rememberLazyListState(),
    playlistEditor = rememberLazyListState(),
    cacheDetail = rememberLazyListState(),
    savedPlaylists = rememberLazyListState(),
    playlistActions = rememberLazyListState(),
    deleteTrack = rememberLazyListState()
)
