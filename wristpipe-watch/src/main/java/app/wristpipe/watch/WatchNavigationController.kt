package app.wristpipe.watch

import androidx.navigation3.runtime.NavKey

/**
 * Centralized operations for the Wear OS Navigation 3 back stack.
 *
 * The stack is the sole owner of navigation history. Parent resolution is
 * centralized here so screens do not maintain a second navigation model.
 */
internal object WatchNavigationController {
    fun navigateToDestination(backStack: MutableList<NavKey>, destination: WatchDestination) {
        val existingIndex = backStack.indexOf(destination)
        if (existingIndex >= 0) {
            while (backStack.lastIndex > existingIndex) {
                backStack.removeAt(backStack.lastIndex)
            }
        } else {
            backStack.add(destination)
        }
    }

    fun navigateBack(backStack: MutableList<NavKey>) {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun currentDestination(backStack: List<NavKey>): WatchDestination =
        backStack.lastOrNull() as? WatchDestination ?: WatchDestination.PlayerAndMenu
    fun parentDestination(
        destination: WatchDestination,
        mainTabsParent: WatchDestination,
        cacheParent: WatchDestination,
        savedPlaylistsParent: WatchDestination,
        playlistParent: WatchDestination
    ): WatchDestination = when (destination) {
        WatchDestination.WatchLibrary,
        WatchDestination.PhoneLibrary,
        WatchDestination.DownloadBuffer -> mainTabsParent
        WatchDestination.WatchTrackPicker,
        WatchDestination.PhoneTrackPicker -> WatchDestination.PlaylistEditor
        WatchDestination.PlaylistEditor -> WatchDestination.PlaylistActions
        WatchDestination.Cache -> cacheParent
        WatchDestination.SavedPlaylists -> savedPlaylistsParent
        WatchDestination.PlaylistActions -> playlistParent
        WatchDestination.DeleteTrack -> WatchDestination.WatchLibrary
        WatchDestination.HomeMenu -> WatchDestination.PlayerAndMenu
        WatchDestination.PlayerAndMenu -> WatchDestination.HomeMenu
    }

}
