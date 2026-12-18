package app.wristpipe.watch

import androidx.navigation3.runtime.NavKey

/**
 * Centralized operations for the Wear OS Navigation 3 back stack.
 *
 * The stack is the sole owner of navigation history. Legacy page numbers are
 * accepted only at the compatibility boundary used by existing UI callbacks.
 */
internal object WatchNavigationController {
    fun navigateToPage(backStack: MutableList<NavKey>, page: Int) {
        navigateToDestination(backStack, WatchDestination.forPage(page))
    }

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
}
