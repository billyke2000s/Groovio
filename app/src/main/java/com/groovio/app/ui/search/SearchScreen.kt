package com.groovio.app.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groovio.app.GroovioApplication
import com.groovio.app.data.TrackEntity
import com.groovio.app.online.OnlineAlbum
import com.groovio.app.online.OnlineTrack
import com.groovio.app.online.SpotifyCollection
import com.groovio.app.playback.SpotifyImportProgress

@Composable
fun SearchScreen(
    vm: SearchViewModel,
    currentMediaId: String?,
    onPlay: (List<OnlineTrack>, Int) -> Unit,
    onPlayStored: (List<TrackEntity>, Int) -> Unit = { _, _ -> },
    spotifyImport: SpotifyImportProgress?,
    onPlaySpotify: (SpotifyCollection) -> Unit,
    onPlaySpotifyFrom: (SpotifyCollection, Int) -> Unit = { c, _ -> onPlaySpotify(c) },
    onOpenAlbum: (OnlineAlbum) -> Unit,
    onMore: (TrackEntity) -> Unit,
    onDownload: ((List<OnlineTrack>, Int) -> Unit)? = null,
    onDownloadSpotify: ((SpotifyCollection) -> Unit)? = null,
    downloadsEnabled: Boolean = false,
    recentCollections: List<com.groovio.app.data.RecentCollection> = emptyList(),
    onOpenCollection: (com.groovio.app.data.RecentCollection) -> Unit = {},
    onLongPressCollection: (com.groovio.app.data.RecentCollection) -> Unit = {},
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val input by vm.input.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val app = LocalContext.current.applicationContext as GroovioApplication
    val online by app.connectivity.online.collectAsStateWithLifecycle()
    val offlineOnly by app.settings.offlineOnly.collectAsStateWithLifecycle()
    SharedSearchScreen(input,state,online,offlineOnly,vm::onQueryChange,vm::retry,
        currentMediaId,onPlay,onPlayStored,spotifyImport,onPlaySpotify,onPlaySpotifyFrom,
        onOpenAlbum,onMore,onDownload,onDownloadSpotify,downloadsEnabled,recentCollections,
        onOpenCollection,onLongPressCollection,onBack,modifier)
}
