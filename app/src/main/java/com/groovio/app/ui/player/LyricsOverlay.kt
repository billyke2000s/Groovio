package com.groovio.app.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.groovio.app.lyrics.LyricsRepository
import com.groovio.app.playback.PlayerUiState
import java.io.File

@Composable
fun LyricsOverlay(
    state: PlayerUiState,
    positionMs: Long,
    tint: Color,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { LyricsRepository(File(context.filesDir, "lyrics")) }
    SharedLyricsOverlay(state, positionMs, tint, onSeek, onDismiss, load = repository::load)
}
