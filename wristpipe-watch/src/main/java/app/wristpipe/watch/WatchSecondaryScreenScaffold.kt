package app.wristpipe.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator

/**
 * Owns the common Wear OS presentation and input surface for secondary
 * destinations. Destination state and business actions remain with the
 * feature owner; this component centralizes focus, rotary, scrolling and
 * pointer diagnostics without introducing another navigation state.
 */
@Composable
internal fun WatchSecondaryScreenScaffold(
    listState: LazyListState,
    isActive: Boolean,
    rotaryFocusRequester: FocusRequester,
    onFocusChanged: (FocusState) -> Unit,
    onPointerEvent: (PointerInputChange) -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    val rotaryBehavior = RotaryScrollableDefaults.behavior(scrollableState = listState)
    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = { ScrollIndicator(state = listState) }
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .onFocusChanged(onFocusChanged)
                .hierarchicalFocusGroup(active = isActive)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            event.changes.forEach(onPointerEvent)
                        }
                    }
                }
                .requestFocusOnHierarchyActive()
                .rotaryScrollable(
                    behavior = rotaryBehavior,
                    focusRequester = rotaryFocusRequester
                )
        ) {
            content(scaffoldPadding)
        }
    }
}
