package com.groovio.app.ui.player

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groovio.app.GroovioApplication
import com.groovio.app.ui.LocalDesktopWorkspace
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
    val desktop = LocalDesktopWorkspace.current != null
    var showingVideo by remember { mutableStateOf(false) }
    val showLandscape = if (desktop) showingVideo
        else LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (showLandscape) {
        LandscapePlayer(state = state, positionMs = positionMs, onCollapse = if (desktop) {
            { showingVideo = false }
        } else onCollapse,
            onTogglePlay = onTogglePlay, onSeek = onSeek, onNext = onNext,
            onPrevious = onPrevious, onSwipePrevious = onSwipePrevious)
    } else {
        val showVideoAction = if (desktop) {
            val app = context.applicationContext as GroovioApplication
            val mode by app.settings.landscapeVideoMode.collectAsStateWithLifecycle()
            val online by app.connectivity.online.collectAsStateWithLifecycle()
            val offline by app.settings.offlineOnly.collectAsStateWithLifecycle()
            val unmetered by app.connectivity.wifiConnected.collectAsStateWithLifecycle()
            state.currentMediaId?.startsWith("yt:") == true && online && !offline &&
                (mode == "always" || (mode == "wifi" && unmetered))
        } else false
        SharedPlayerScreen(
        state = state, positionMs = positionMs, onCollapse = onCollapse, onOpenQueue = onOpenQueue,
        onTogglePlay = onTogglePlay, onSeek = onSeek, onNext = onNext, onPrevious = onPrevious,
        onSwipePrevious = onSwipePrevious, onToggleShuffle = onToggleShuffle, onCycleRepeat = onCycleRepeat,
        isFavourite = isFavourite, onToggleFavourite = onToggleFavourite, playlists = playlists,
        onAddToPlaylist = onAddToPlaylist, onAddToNewPlaylist = onAddToNewPlaylist, onOpenArtist = onOpenArtist,
        sleepTimer = sleepTimer, onSetSleepTimer = onSetSleepTimer, onSetSpeed = onSetSpeed, onMore = onMore,
        onOpenOutput = { openOutputSwitcher(context) },
        onOpenVideo = if (showVideoAction) ({ showingVideo = true }) else null,
        lyricsContent = { tint, dismiss -> LyricsOverlay(state, positionMs, tint, onSeek, dismiss) }
        )
    }
}
