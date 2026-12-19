package app.wristpipe.watch

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy

/**
 * Wear OS navigation surface.
 *
 * The Activity supplies the Navigation 3 back stack and destination entries;
 * this host owns the Wear swipe-dismiss scene strategy and NavDisplay surface.
 * It deliberately does not maintain a second navigation state.
 */
@Composable
internal fun WatchNavigationHost(
    backStack: MutableList<NavKey>,
    onBack: () -> Unit,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier
) {
    val swipeDismissableStrategy = rememberSwipeDismissableSceneStrategy<NavKey>()
    NavDisplay(
        backStack = backStack,
        onBack = onBack,
        modifier = modifier.fillMaxSize(),
        sceneStrategies = listOf(swipeDismissableStrategy),
        entryProvider = entryProvider
    )
}
