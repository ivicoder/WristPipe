package app.wristpipe.watch

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey

/**
 * Registers the Watch destinations in Navigation 3.
 *
 * The Activity retains ownership of its existing screen state and callbacks;
 * this file owns the destination-to-content mapping, keeping the navigation
 * registry out of the Activity without introducing a second state holder.
 */
internal fun EntryProviderScope<NavKey>.watchDestinationEntries(
    playerContent: @Composable () -> Unit,
    secondaryContent: @Composable (WatchDestination) -> Unit
) {
    entry<WatchDestination.PlayerAndMenu> { playerContent() }
    entry<WatchDestination.HomeMenu> { secondaryContent(WatchDestination.HomeMenu) }
    entry<WatchDestination.WatchLibrary> { secondaryContent(WatchDestination.WatchLibrary) }
    entry<WatchDestination.PhoneLibrary> { secondaryContent(WatchDestination.PhoneLibrary) }
    entry<WatchDestination.WatchTrackPicker> { secondaryContent(WatchDestination.WatchTrackPicker) }
    entry<WatchDestination.PhoneTrackPicker> { secondaryContent(WatchDestination.PhoneTrackPicker) }
    entry<WatchDestination.DownloadBuffer> { secondaryContent(WatchDestination.DownloadBuffer) }
    entry<WatchDestination.PlaylistEditor> { secondaryContent(WatchDestination.PlaylistEditor) }
    entry<WatchDestination.Cache> { secondaryContent(WatchDestination.Cache) }
    entry<WatchDestination.SavedPlaylists> { secondaryContent(WatchDestination.SavedPlaylists) }
    entry<WatchDestination.PlaylistActions> { secondaryContent(WatchDestination.PlaylistActions) }
    entry<WatchDestination.DeleteTrack> { secondaryContent(WatchDestination.DeleteTrack) }
}
