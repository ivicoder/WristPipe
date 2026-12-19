package app.wristpipe.watch

import androidx.navigation3.runtime.NavKey

/**
 * Owns the bridge between Activity-originated navigation requests and the
 * Navigation 3 back stack. Navigation 3 remains the sole source of history;
 * this controller never keeps a parallel destination or stack.
 */
internal class WatchNavigationController {
    private var backStack: MutableList<NavKey>? = null

    fun attach(backStack: MutableList<NavKey>) {
        this.backStack = backStack
    }

    fun detach(backStack: MutableList<NavKey>) {
        if (this.backStack === backStack) this.backStack = null
    }

    fun currentDestination(): WatchDestination =
        backStack?.lastOrNull() as? WatchDestination ?: WatchDestination.PlayerAndMenu

    fun navigateToDestination(destination: WatchDestination): Boolean {
        val stack = backStack ?: return false
        val existingIndex = stack.indexOf(destination)
        if (existingIndex >= 0) {
            while (stack.lastIndex > existingIndex) {
                stack.removeAt(stack.lastIndex)
            }
        } else {
            stack.add(destination)
        }
        return true
    }

    fun navigateBack(): Boolean {
        val stack = backStack ?: return false
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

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
