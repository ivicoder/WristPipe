package app.wristpipe.watch

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable

/**
 * Named, stable scroll states for the watch destinations.
 *
 * The legacy numeric page mapping is isolated in [forPage] while destinations
 * are progressively migrated. Each list keeps its own position across navigation.
 */
internal class WearListStates(
    val homeMenu: LazyListState,
    val player: LazyListState,
    val watchLibrary: LazyListState,
    val phoneLibrary: LazyListState,
    val legacyPlaylist: LazyListState,
    val legacyCache: LazyListState,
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
        is WatchDestination.OtherPage -> forPage(destination.page)
    }

    fun forPage(page: Int): LazyListState = when (page) {
        0 -> homeMenu
        1 -> player
        2 -> watchLibrary
        3 -> phoneLibrary
        4 -> legacyPlaylist
        5 -> legacyCache
        6 -> watchTrackPicker
        7 -> phoneTrackPicker
        8 -> downloadBuffer
        9 -> playlistEditor
        10 -> cacheDetail
        11 -> savedPlaylists
        12 -> playlistActions
        13 -> deleteTrack
        else -> player
    }
}

@Composable
internal fun rememberWearListStates() = WearListStates(
    homeMenu = rememberLazyListState(),
    player = rememberLazyListState(),
    watchLibrary = rememberLazyListState(),
    phoneLibrary = rememberLazyListState(),
    legacyPlaylist = rememberLazyListState(),
    legacyCache = rememberLazyListState(),
    watchTrackPicker = rememberLazyListState(),
    phoneTrackPicker = rememberLazyListState(),
    downloadBuffer = rememberLazyListState(),
    playlistEditor = rememberLazyListState(),
    cacheDetail = rememberLazyListState(),
    savedPlaylists = rememberLazyListState(),
    playlistActions = rememberLazyListState(),
    deleteTrack = rememberLazyListState()
)
