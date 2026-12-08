package com.groovio.app.ui.player

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.groovio.app.data.PlaylistSummary
import com.groovio.app.playback.PlayerUiState
import com.groovio.app.playback.SleepTimer

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    positionMs: Long,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSwipePrevious: () -> Unit = onPrevious,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    isFavourite: Boolean,
    onToggleFavourite: () -> Unit,
    playlists: List<PlaylistSummary>,
    onAddToPlaylist: (Long) -> Unit,
    onAddToNewPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    sleepTimer: SleepTimer? = null,
    onSetSleepTimer: (Int?) -> Unit = {},
    onSetSpeed: (Float) -> Unit = {},
    /** Opens the full song menu (download, play next, queue, share…) for the current song. */
    onMore: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        LandscapePlayer(state = state, positionMs = positionMs, onCollapse = onCollapse,
            onTogglePlay = onTogglePlay, onSeek = onSeek, onNext = onNext,
            onPrevious = onPrevious, onSwipePrevious = onSwipePrevious)
    } else SharedPlayerScreen(
        state = state, positionMs = positionMs, onCollapse = onCollapse, onOpenQueue = onOpenQueue,
        onTogglePlay = onTogglePlay, onSeek = onSeek, onNext = onNext, onPrevious = onPrevious,
        onSwipePrevious = onSwipePrevious, onToggleShuffle = onToggleShuffle, onCycleRepeat = onCycleRepeat,
        isFavourite = isFavourite, onToggleFavourite = onToggleFavourite, playlists = playlists,
        onAddToPlaylist = onAddToPlaylist, onAddToNewPlaylist = onAddToNewPlaylist, onOpenArtist = onOpenArtist,
        sleepTimer = sleepTimer, onSetSleepTimer = onSetSleepTimer, onSetSpeed = onSetSpeed, onMore = onMore,
        onOpenOutput = { openOutputSwitcher(context) },
        lyricsContent = { tint, dismiss -> LyricsOverlay(state, positionMs, tint, onSeek, dismiss) }
    )
}
