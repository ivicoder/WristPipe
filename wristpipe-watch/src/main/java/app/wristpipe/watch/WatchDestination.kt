package app.wristpipe.watch

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Typed route keys for the gradual migration of the watch UI to Navigation 3.
 *
 * The player and its adjacent menu remain one destination for now: their existing
 * horizontal pager is preserved while secondary screens move to the navigation
 * back stack in a later migration step.
 */
@Serializable
sealed interface WatchDestination : NavKey {
    @Serializable
    data object PlayerAndMenu : WatchDestination

    @Serializable
    data class Secondary(val page: Int) : WatchDestination
}
