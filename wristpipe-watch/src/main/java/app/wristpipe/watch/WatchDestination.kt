package app.wristpipe.watch

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Stable, typed destinations for the Wear OS navigation hierarchy.
 *
 * The player/menu Pager remains one persistent destination. Each secondary
 * screen has its own Navigation 3 key so back-stack identity and screen state
 * are not coupled to a single generic "secondary page".
 */
@Serializable
sealed interface WatchDestination : NavKey {

    @Serializable
    data object PlayerAndMenu : WatchDestination

    @Serializable
    data object HomeMenu : WatchDestination

    @Serializable
    data object WatchLibrary : WatchDestination

    @Serializable
    data object PhoneLibrary : WatchDestination

    @Serializable
    data object WatchTrackPicker : WatchDestination

    @Serializable
    data object PhoneTrackPicker : WatchDestination

    @Serializable
    data object DownloadBuffer : WatchDestination

    @Serializable
    data object PlaylistEditor : WatchDestination

    @Serializable
    data object Cache : WatchDestination

    @Serializable
    data object SavedPlaylists : WatchDestination

    @Serializable
    data object PlaylistActions : WatchDestination

    @Serializable
    data object DeleteTrack : WatchDestination


}
