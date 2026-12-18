package app.wristpipe.watch

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable

/**
 * Keeps scroll position independently for every legacy page slot while the
 * remaining screens are migrated to typed Navigation 3 destinations.
 *
 * The numeric slots intentionally preserve the existing page-to-list mapping
 * so this extraction does not change screen behavior during the migration.
 */
@Composable
internal fun rememberWearListStates(): List<LazyListState> = listOf(
    rememberLazyListState(), // 0 menu
    rememberLazyListState(), // 1 player
    rememberLazyListState(), // 2 libreria Watch
    rememberLazyListState(), // 3 libreria Phone
    rememberLazyListState(), // 4 playlist
    rememberLazyListState(), // 5 cache
    rememberLazyListState(), // 6 selezione playlist Watch
    rememberLazyListState(), // 7 selezione playlist Phone
    rememberLazyListState(), // 8 trasferimento
    rememberLazyListState(), // 9 gestione playlist
    rememberLazyListState(), // 10 dettaglio cache
    rememberLazyListState(), // 11 playlist salvate
    rememberLazyListState(), // 12 modifica playlist
    rememberLazyListState()  // 13 conferma eliminazione
)
