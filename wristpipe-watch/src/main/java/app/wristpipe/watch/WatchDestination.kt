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
    val page: Int

    @Serializable
    data object PlayerAndMenu : WatchDestination { override val page: Int = 1 }

    @Serializable
    data object HomeMenu : WatchDestination { override val page: Int = 0 }

    @Serializable
    data object WatchLibrary : WatchDestination { override val page: Int = 2 }

    @Serializable
    data object PhoneLibrary : WatchDestination { override val page: Int = 3 }

    @Serializable
    data object WatchTrackPicker : WatchDestination { override val page: Int = 6 }

    @Serializable
    data object PhoneTrackPicker : WatchDestination { override val page: Int = 7 }

    @Serializable
    data object DownloadBuffer : WatchDestination { override val page: Int = 8 }

    @Serializable
    data object PlaylistEditor : WatchDestination { override val page: Int = 9 }

    @Serializable
    data object Cache : WatchDestination { override val page: Int = 10 }

    @Serializable
    data object SavedPlaylists : WatchDestination { override val page: Int = 11 }

    @Serializable
    data object PlaylistActions : WatchDestination { override val page: Int = 12 }

    @Serializable
    data object DeleteTrack : WatchDestination { override val page: Int = 13 }

    @Serializable
    data class OtherPage(override val page: Int) : WatchDestination

    companion object {
        fun forPage(page: Int): WatchDestination = when (page) {
            0 -> HomeMenu
            1 -> PlayerAndMenu
            2 -> WatchLibrary
            3 -> PhoneLibrary
            6 -> WatchTrackPicker
            7 -> PhoneTrackPicker
            8 -> DownloadBuffer
            9 -> PlaylistEditor
            10 -> Cache
            11 -> SavedPlaylists
            12 -> PlaylistActions
            13 -> DeleteTrack
            else -> OtherPage(page)
        }
    }
}
