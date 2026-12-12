package com.groovio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.groovio.app.data.PlaylistSummary
import com.groovio.app.playback.PlayerUiState

internal val LocalDesktopWorkspace = staticCompositionLocalOf<DesktopWorkspace?> { null }

internal enum class WorkspacePage { HOME, SEARCH, LIBRARY, FILES, SETTINGS, PLAYER, QUEUE }

internal data class WorkspaceNavigation(
    val page: WorkspacePage?,
    val back: (() -> Unit)?,
    val open: (WorkspacePage) -> Unit,
    val createPlaylist: () -> Unit,
    val openPlaylist: (Long) -> Unit,
    val selectedPlaylist: Long?,
    val playlists: List<PlaylistSummary>,
)

internal data class WorkspaceTransport(
    val state: PlayerUiState,
    val positionMs: Long,
    val playPause: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val seek: (Long) -> Unit,
    val shuffle: () -> Unit,
    val repeat: () -> Unit,
)

internal interface DesktopWorkspace {
    @Composable
    fun Layout(navigation: WorkspaceNavigation, transport: WorkspaceTransport, content: @Composable () -> Unit)

    val searchFocusRequest: Int
    fun requestSearchFocus()

    fun pointerActions(onContextMenu: (() -> Unit)?): Modifier
}

/** Wide shelves use vertically scrolling rows. The phone retains its horizontal shelves. */
internal fun <T> LazyListScope.mediaShelf(
    section: String,
    entries: List<T>,
    columns: Int,
    key: (T) -> Any,
    card: @Composable (T) -> Unit,
) {
    if (columns == 0) {
        item(key = "$section:shelf") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) { items(entries, key = key, itemContent = { card(it) }) }
        }
    } else {
        entries.chunked(columns).forEachIndexed { rowIndex, entriesInRow ->
            item(key = "$section:row:$columns:$rowIndex") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    entriesInRow.forEach { entry ->
                        androidx.compose.runtime.key(key(entry)) {
                            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { card(entry) }
                        }
                    }
                    repeat(columns - entriesInRow.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

internal fun desktopShelfColumns(width: Dp): Int =
    ((width - 32.dp + 12.dp) / 158.dp).toInt().coerceIn(2, 8)
