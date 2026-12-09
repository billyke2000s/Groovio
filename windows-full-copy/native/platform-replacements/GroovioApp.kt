package com.groovio.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.groovio.app.data.RecentCollection
import com.groovio.app.data.TrackMapping
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.groovio.app.BuildConfig
import com.groovio.app.GroovioApplication
import com.groovio.app.playback.PlayerViewModel
import com.groovio.app.ui.browse.AlbumScreen
import com.groovio.app.ui.browse.ArtistScreen
import com.groovio.app.ui.browse.Detail
import com.groovio.app.ui.home.HomeScreen
import com.groovio.app.ui.home.HomeViewModel
import com.groovio.app.data.TrackEntity
import com.groovio.app.ui.library.LibraryScreen
import com.groovio.app.ui.library.SongMenu
import com.groovio.app.ui.library.CollectionMenu
import com.groovio.app.ui.library.LibraryView
import com.groovio.app.ui.library.LibraryViewModel
import com.groovio.app.ui.player.MiniPlayer
import com.groovio.app.ui.player.PlayerScreen
import com.groovio.app.ui.player.QueueScreen
import com.groovio.app.ui.search.SearchScreen
import com.groovio.app.ui.settings.SettingsScreen
import com.groovio.app.ui.search.SearchViewModel
import com.groovio.app.ui.theme.GroovioColors

private object Routes {
    const val TABS = "tabs"
    const val PLAYER = "player"
    const val QUEUE = "queue"
    const val SETTINGS = "settings"
    const val DOWNLOADS = "downloads"
    const val LOCAL_FILES = "local_files"
    const val SEARCH = "full_search"
    const val YOUTUBE_SIGN_IN = "youtube_sign_in"
}


@Composable
fun GroovioApp(
    vm: PlayerViewModel = viewModel(),
    searchVm: SearchViewModel = viewModel(),
    libraryVm: LibraryViewModel = viewModel(),
    homeVm: HomeViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val positionState = vm.positionMs.collectAsStateWithLifecycle(initialValue = 0L)
    val searchInput by searchVm.input.collectAsStateWithLifecycle()
    var rightPanel by rememberSaveable { mutableStateOf("none") }
    var libraryWidth by rememberSaveable { mutableStateOf(300f) }
    var detailsWidth by rememberSaveable { mutableStateOf(320f) }
    var libraryCollapsed by rememberSaveable { mutableStateOf(false) }
    val isFavourite by vm.isFavourite.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val spotifyImport by vm.spotifyImport.collectAsStateWithLifecycle()
    val sleepTimer by vm.sleepTimer.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    var homeFilter by rememberSaveable { mutableStateOf("All") }
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var creatingPlaylist by rememberSaveable { mutableStateOf(false) }
    var libraryView by rememberSaveable { mutableStateOf(LibraryView.ROOT) }
    val recent by libraryVm.recent.collectAsStateWithLifecycle()
    val liked by libraryVm.favourites.collectAsStateWithLifecycle()
    val related by homeVm.related.collectAsStateWithLifecycle()
    val discover by homeVm.discover.collectAsStateWithLifecycle()
    val chart by homeVm.chart.collectAsStateWithLifecycle()
    val personalMixes by homeVm.personalMixes.collectAsStateWithLifecycle()
    val hiddenHomeCards by homeVm.hiddenHomeCards.collectAsStateWithLifecycle()
    val mixNotice by homeVm.mixNotice.collectAsStateWithLifecycle()
    val mix by homeVm.mix.collectAsStateWithLifecycle()
    val update by homeVm.update.collectAsStateWithLifecycle()
    val updateMessage by homeVm.updateMessage.collectAsStateWithLifecycle()
    // Check for updates whenever Groovio comes back to the foreground.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { homeVm.onResume() }
    // Retry discovery when Home is shown again (e.g. after coming back online).
    LaunchedEffect(tab) { if (tab == Tab.HOME) homeVm.loadDiscover() }

    // Song menu (⋮ / long press), shown over everything.
    var menuTrack by remember { mutableStateOf<TrackEntity?>(null) }
    val openMenu: (TrackEntity) -> Unit = { menuTrack = it }
    var menuCollection by remember { mutableStateOf<Pair<RecentCollection, String?>?>(null) }
    val openCollectionMenu: (RecentCollection, String?) -> Unit = { collection, section ->
        menuTrack = null
        menuCollection = collection to section
    }

    // Artist/album pages stack over the current tab (back pops one level).
    val details = remember { mutableStateListOf<Detail>() }
    fun openDetail(d: Detail) {
        details.add(d)
        nav.popBackStack(Routes.TABS, inclusive = false)
    }
    fun selectTab(t: Tab) {
        if (t == Tab.CREATE) { creatingPlaylist = true; return }
        if (t == Tab.SEARCH) { searchVm.onQueryChange(""); nav.navigate(Routes.SEARCH) { launchSingleTop = true }; return }
        details.clear()
        // Tapping Library again returns to its top level.
        if (t == Tab.LIBRARY && tab == Tab.LIBRARY) libraryView = LibraryView.ROOT
        tab = t
    }

    // A link or text shared to Groovio opens in Search.
    val app = LocalContext.current.applicationContext as GroovioApplication
    val recentCollections by app.collectionHistory.recent.collectAsStateWithLifecycle()
    fun rememberAlbum(album: com.groovio.app.online.OnlineAlbum, tracks: List<com.groovio.app.online.OnlineTrack>) {
        if (tracks.isNotEmpty()) vm.rememberCollection(RecentCollection(album.url, album.title, album.kind, album.thumbnailUrl,
            tracks.map(TrackMapping::fromOnline), source = album.url))
    }
    val online by app.connectivity.online.collectAsStateWithLifecycle()
    val offlineOnly by app.settings.offlineOnly.collectAsStateWithLifecycle()
    val downloadsEnabled by app.settings.downloadsEnabled.collectAsStateWithLifecycle()
    val downloaded by app.downloads.tracks.collectAsStateWithLifecycle()
    val notice by app.playbackNotice.collectAsStateWithLifecycle()
    val offline = !online || offlineOnly
    val downloadedIds = remember(downloaded) { downloaded.mapTo(HashSet()) { it.mediaId } }
    LaunchedEffect(online, offlineOnly) { if (online && !offlineOnly) homeVm.loadDiscover() }
    val shared by app.sharedText.collectAsStateWithLifecycle()
    LaunchedEffect(shared) {
        val text = shared ?: return@LaunchedEffect
        app.sharedText.value = null
        searchVm.onQueryChange(text)
        details.clear()
        nav.popBackStack(Routes.TABS, inclusive = false)
        nav.navigate(Routes.SEARCH) { launchSingleTop = true }
    }

    val route by nav.currentBackStackEntryAsState()
    val currentRoute = route?.destination?.route ?: Routes.TABS
    BoxWithConstraints(Modifier.fillMaxSize().background(GroovioColors.Background)) {
        val windowWidth = maxWidth
        val wide = windowWidth >= 860.dp
        val canShowDetails = windowWidth >= 1180.dp
        val compactLibrary = libraryCollapsed || windowWidth < 950.dp
        val showRight = wide && canShowDetails && rightPanel != "none" && currentRoute != Routes.PLAYER
        CompositionLocalProvider(LocalWindowsWide provides wide) {
        Column(Modifier.fillMaxSize()) {
        if(wide) WindowsTopBar(searchInput,currentRoute == Routes.SEARCH,
            onSearch = { query ->
                searchVm.onQueryChange(query)
                if(currentRoute != Routes.SEARCH) nav.navigate(Routes.SEARCH) { launchSingleTop = true }
            },
            onHome = { nav.popBackStack(Routes.TABS,inclusive=false);selectTab(Tab.HOME) },
            onBack = { if(currentRoute != Routes.TABS) nav.popBackStack() else if(details.isNotEmpty()) details.removeAt(details.lastIndex) },
            canGoBack = currentRoute != Routes.TABS || details.isNotEmpty(),
            onSettings = { nav.navigate(Routes.SETTINGS){launchSingleTop=true} })
        Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal=if(wide)8.dp else 0.dp),horizontalArrangement=Arrangement.spacedBy(if(wide)8.dp else 0.dp)) {
            if (wide) WindowsSidebar(
                selected = if (currentRoute == Routes.SEARCH) Tab.SEARCH else if(currentRoute == Routes.TABS) tab else null,
                settings = currentRoute == Routes.SETTINGS,
                files = currentRoute == Routes.LOCAL_FILES || currentRoute == Routes.DOWNLOADS,
                playlists = playlists,
                onLiked = { nav.popBackStack(Routes.TABS,inclusive=false);details.clear();tab=Tab.LIBRARY;libraryView=LibraryView.LIKED },
                likedCount=liked.size,
                width=if(compactLibrary)85.dp else libraryWidth.coerceIn(280f,(windowWidth.value*.28f).coerceAtLeast(280f)).dp,
                collapsed=compactLibrary,onCollapse={libraryCollapsed=!libraryCollapsed},
                onTab = { t ->
                    nav.popBackStack(Routes.TABS, inclusive = false)
                    selectTab(t)
                },
                onSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                onFiles = { nav.navigate(Routes.LOCAL_FILES) { launchSingleTop = true } },
                onPlaylist = { id ->
                    tab = Tab.LIBRARY
                    playlists.firstOrNull { it.id == id }?.let { p ->
                        details.clear()
                        openDetail(Detail.Collection(RecentCollection("playlist:${p.id}",p.name,"Playlist",p.artworkUri,emptyList(),playlistId=p.id)))
                    }
                },
                onBack = { if(currentRoute != Routes.TABS) nav.popBackStack() else if(details.isNotEmpty()) details.removeAt(details.lastIndex) },
                canGoBack = currentRoute != Routes.TABS || details.isNotEmpty(),
            )
            if(wide && !compactLibrary) WindowsPanelSeparator { change -> libraryWidth=(libraryWidth+change).coerceIn(280f,(windowWidth.value*.28f).coerceAtLeast(280f)) }
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(if(wide)8.dp else 0.dp)).background(GroovioColors.Background)) {
    NavHost(
        navController = nav,
        startDestination = Routes.TABS,
        modifier = Modifier.fillMaxSize().background(GroovioColors.Background),
        enterTransition = { fadeIn(tween(190)) + slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 10 } },
        exitTransition = { fadeOut(tween(140)) },
        popEnterTransition = { fadeIn(tween(180)) },
        popExitTransition = { fadeOut(tween(150)) + slideOutHorizontally(tween(210, easing = FastOutSlowInEasing)) { it / 10 } },
    ) {
        composable(Routes.TABS) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (offline) {
                    androidx.compose.material3.TextButton(
                        onClick = { nav.navigate(Routes.DOWNLOADS) { launchSingleTop = true } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (downloaded.isNotEmpty()) "Offline · ${downloaded.size} saved songs · Open Your music"
                            else "Offline · Open Your music")
                    }
                }
                notice?.let { Text(it, modifier = Modifier.padding(horizontal = 20.dp)) }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (val detail = details.lastOrNull()) {
                        is Detail.Artist -> ArtistScreen(
                            name = detail.name,
                            currentMediaId = state.currentMediaId,
                            onBack = { details.removeAt(details.lastIndex) },
                            onPlay = vm::playTracks,
                            onOpenAlbum = { openDetail(Detail.Album(it)) },
                            onMore = openMenu,
                        )
                        is Detail.Collection -> {
                            val chosen = detail.collection
                            // A saved playlist uses live Room items, never a stale history snapshot.
                            val songs = if (chosen.playlistId != null) {
                                val rows by remember(chosen.playlistId) {
                                    libraryVm.playlistItems(chosen.playlistId)
                                }.collectAsStateWithLifecycle(initialValue = emptyList())
                                rows.map { it.track }
                            } else chosen.tracks
                            com.groovio.app.ui.browse.CollectionDetailScreen(
                                collection = chosen, tracks = songs,
                                currentMediaId = state.currentMediaId,
                                onBack = { details.removeAt(details.lastIndex) },
                                onPlay = { items, index ->
                                    if (items.isNotEmpty()) {
                                        vm.rememberCollection(chosen.copy(
                                            tracks = items, playedAt = System.currentTimeMillis()))
                                        vm.playStored(items, index)
                                    }
                                },
                                onMore = openMenu,
                                onOptions = { openCollectionMenu(chosen, null) },
                            )
                        }
                        is Detail.Album -> AlbumScreen(
                            album = detail.album,
                            currentMediaId = state.currentMediaId,
                            onBack = { details.removeAt(details.lastIndex) },
                            onPlay = { tracks, index -> rememberAlbum(detail.album, tracks); vm.playTracks(tracks, index) },
                            onShuffle = { tracks -> rememberAlbum(detail.album, tracks); vm.shuffleTracks(tracks) },
                            onOpenArtist = { openDetail(Detail.Artist(it)) },
                            onMore = openMenu,
                        )
                        null -> Crossfade(
                            targetState = tab,
                            animationSpec = tween(190, easing = FastOutSlowInEasing),
                            label = "Home and Library",
                        ) { visibleTab ->
                            when (visibleTab) {
                        Tab.HOME -> if (homeFilter == "Podcasts" || homeFilter == "Audiobooks") {
                            Column {
                                Text(when (java.time.LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" },
                                    modifier = Modifier.padding(16.dp), style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)
                                androidx.compose.foundation.lazy.LazyRow(
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                ) {
                                    items(4) { index ->
                                        val label = listOf("All", "Music", "Podcasts", "Audiobooks")[index]
                                        androidx.compose.material3.FilterChip(selected = homeFilter == label, onClick = { homeFilter = label },
                                            label = { Text(label) }, shape = androidx.compose.foundation.shape.CircleShape, border = null, colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                                containerColor = GroovioColors.SurfaceHigh, selectedContainerColor = GroovioColors.Accent, selectedLabelColor = GroovioColors.OnAccent))
                                    }
                                }
                                com.groovio.app.spoken.SpokenScreen(
                                    homeFilter, vm::playTracks, vm::downloadOnline,
                                    playbackError = state.error?.takeIf {
                                        app.spoken.saved.value.any { item ->
                                            "yt:${item.track.id}" == state.currentMediaId && item.kind == homeFilter
                                        }
                                    },
                                )
                            }
                        } else HomeScreen(
                            filter = homeFilter, onFilter = { homeFilter = it },
                            recentCollections = if (offline) com.groovio.app.ui.home.OfflineHome.collections(recentCollections, downloadedIds) else recentCollections,
                            onOpenCollection = { openDetail(Detail.Collection(it)) },
                            onOpenMix = { mix ->
                                openDetail(Detail.Collection(RecentCollection(
                                    "mix:${mix.id}", mix.title, "Mix",
                                    mix.tracks.firstOrNull()?.thumbnailUrl,
                                    mix.tracks.map(TrackMapping::fromOnline),
                                )))
                            },
                            recent = if (offline) com.groovio.app.ui.home.OfflineHome.tracks(recent, downloadedIds) else recent,
                            likedCount = liked.size,
                            playlists = playlists,
                            currentMediaId = state.currentMediaId,
                            onPlayRecent = vm::playStored,
                            onOpenLiked = { libraryView = LibraryView.LIKED; tab = Tab.LIBRARY },
                            onOpenPlaylist = { id ->
                                playlists.firstOrNull { it.id == id }?.let { p ->
                                    openDetail(Detail.Collection(RecentCollection(
                                        "playlist:${p.id}", p.name, "Playlist",
                                        p.artworkUri, emptyList(), playlistId = p.id,
                                    )))
                                }
                            },
                            onSearch = { searchVm.onQueryChange(""); nav.navigate(Routes.SEARCH) { launchSingleTop = true } },
                            onOpenFiles = { nav.navigate(Routes.LOCAL_FILES) { launchSingleTop = true } },
                            onMore = openMenu,
                            chart = if (offline) null else chart,
                            onPlayChart = vm::playSpotify,
                            onDownloadChart = { vm.playSpotify(it, true) },
                            downloadsEnabled = downloadsEnabled,
                            personalMixes = if (offline) com.groovio.app.ui.home.OfflineHome.mixes(personalMixes, downloadedIds) else personalMixes, onSaveMix = homeVm::saveMix, mixNotice = mixNotice,
                            hiddenHomeCards = hiddenHomeCards,
                            onPlaylistLongPress = openCollectionMenu,
                            mix = if (offline) null else mix,
                            related = if (offline) null else related,
                            onPlayRelated = vm::playTracks,
                            discover = if (offline) emptyList() else discover,
                            update = update,
                            onUpdate = homeVm::startUpdate,
                            onOpenSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                            onOpenAlbum = { openDetail(Detail.Album(it)) },
                        )
                        Tab.SEARCH, Tab.CREATE -> SearchScreen(
                            vm = searchVm,
                            currentMediaId = state.currentMediaId,
                            onPlay = vm::playTracks, onPlayStored = vm::playStored,
                            spotifyImport = spotifyImport,
                            onPlaySpotify = vm::playSpotify, onPlaySpotifyFrom = vm::playSpotifyFrom,
                            onDownload = { tracks, index -> vm.downloadOnline(tracks, index) },
                            onDownloadSpotify = { vm.playSpotify(it, true) },
                            downloadsEnabled = downloadsEnabled && !offline,
                            onOpenAlbum = { openDetail(Detail.Album(it)) },
                            onMore = openMenu,
                        )
                        Tab.LIBRARY -> LibraryScreen(
                            vm = libraryVm,
                            onOpenCollection = { openDetail(Detail.Collection(it)) },
                            onLongPressCollection = { openCollectionMenu(it, null) },
                            view = libraryView,
                            onViewChange = { libraryView = it },
                            currentMediaId = state.currentMediaId,
                            onPlay = { tracks, index ->
                                val id = LibraryView.playlistId(libraryView)
                                val playlist = playlists.firstOrNull { it.id == id }
                                when {
                                    playlist != null -> vm.rememberCollection(RecentCollection("playlist:${playlist.id}", playlist.name, "Playlist",
                                        playlist.artworkUri, tracks, playlistId = playlist.id))
                                    libraryView == LibraryView.LIKED -> vm.rememberCollection(RecentCollection("liked", "Liked songs", "Playlist", tracks.firstOrNull()?.artworkUri, tracks))
                                }
                                vm.playStored(tracks, index)
                            },
                            onMore = openMenu,
                            onOpenDownloads = { nav.navigate(Routes.DOWNLOADS) },
                            onOpenFiles = { nav.navigate(Routes.LOCAL_FILES) { launchSingleTop = true } },
                            onOpenSpoken = { homeFilter = it; tab = Tab.HOME },
                            onOpenArtist = { openDetail(Detail.Artist(it)) },
                            onSearch = { searchVm.onQueryChange(""); nav.navigate(Routes.SEARCH) { launchSingleTop = true } },
                            versionName = BuildConfig.VERSION_NAME,
                            updateMessage = updateMessage,
                            onCheckUpdates = { homeVm.checkForUpdates(manual = true) },
                        )
                            }
                        }
                    }
                }
                if (!wide) GroovioBottomBar(state, positionState.value, tab, ::selectTab,
                    { nav.navigate(Routes.PLAYER) { launchSingleTop = true } },
                    vm::togglePlay, vm::next, vm::previous)
            }
        }
        composable(
            Routes.SEARCH,
            enterTransition = { slideInVertically(animationSpec = tween(280, easing = FastOutSlowInEasing)) { it } },
            popExitTransition = { slideOutVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)) { it } },
        ) {
            androidx.activity.compose.BackHandler { nav.popBackStack() }
            SearchScreen(
                vm = searchVm, currentMediaId = state.currentMediaId,
                onPlay = vm::playTracks, onPlayStored = vm::playStored, spotifyImport = spotifyImport,
                onPlaySpotify = vm::playSpotify, onPlaySpotifyFrom = vm::playSpotifyFrom,
                onDownload = { tracks, index -> vm.downloadOnline(tracks, index) },
                onDownloadSpotify = { vm.playSpotify(it, true) },
                downloadsEnabled = downloadsEnabled && !offline,
                onOpenAlbum = { openDetail(Detail.Album(it)) }, onMore = openMenu,
                recentCollections = recentCollections,
                onOpenCollection = { openDetail(Detail.Collection(it)) },
                onLongPressCollection = { openCollectionMenu(it, null) },
                onBack = { nav.popBackStack() },
                modifier = Modifier.statusBarsPadding(),
            )
        }
        composable(
            Routes.PLAYER,
            enterTransition = { slideInVertically(animationSpec = tween(280, easing = FastOutSlowInEasing)) { it } },
            popExitTransition = { slideOutVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)) { it } },
        ) {
            // If the queue is emptied while the player is open, go back.
            LaunchedEffect(state.connected, state.hasItem) {
                if (state.connected && !state.hasItem) nav.popBackStack(Routes.TABS, inclusive = false)
            }
            PlayerScreen(
                state = state,
                positionMs = positionState.value,
                onCollapse = { nav.popBackStack() },
                onOpenQueue = { nav.navigate(Routes.QUEUE) { launchSingleTop = true } },
                onTogglePlay = vm::togglePlay,
                onSeek = vm::seekTo,
                onNext = vm::next,
                onPrevious = vm::previous,
                onSwipePrevious = vm::swipePrevious,
                onToggleShuffle = vm::toggleShuffle,
                onCycleRepeat = vm::cycleRepeat,
                isFavourite = isFavourite,
                onToggleFavourite = vm::toggleFavourite,
                playlists = playlists,
                onAddToPlaylist = vm::addCurrentToPlaylist,
                onAddToNewPlaylist = vm::addCurrentToNewPlaylist,
                onOpenArtist = { openDetail(Detail.Artist(it)) },
                sleepTimer = sleepTimer,
                onSetSleepTimer = vm::setSleepTimer,
                onSetSpeed = vm::setSpeed,
                onMore = { vm.currentTrack()?.let(openMenu) },
            )
        }
        composable(Routes.LOCAL_FILES) {
            com.groovio.app.ui.library.LocalFilesScreen(
                currentMediaId = state.currentMediaId,
                onPlay = vm::playStored,
                onMore = openMenu,
                onPlayLegacy = vm::playFiles,
                onBack = { nav.popBackStack() },
                onSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
            )
        }
        // Legacy Downloads route is kept for navigation state and bookmarks,
        // but both entry points render the same Your music screen.
        composable(Routes.DOWNLOADS) {
            com.groovio.app.ui.library.LocalFilesScreen(
                currentMediaId = state.currentMediaId,
                onPlay = vm::playStored,
                onMore = openMenu,
                onPlayLegacy = vm::playFiles,
                onBack = { nav.popBackStack() },
                onSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                versionName = BuildConfig.VERSION_NAME,
                updateMessage = updateMessage,
                onCheckUpdates = { homeVm.checkForUpdates(manual = true) },
                onBack = { nav.popBackStack() },
                onOpenDownloads = { nav.navigate(Routes.DOWNLOADS) { launchSingleTop = true } },
                onSleepTimer = vm::setSleepTimer,
                onSignInYouTube = { nav.navigate(Routes.YOUTUBE_SIGN_IN) { launchSingleTop = true } },
            )
        }
        composable(Routes.YOUTUBE_SIGN_IN) {
            com.groovio.app.ui.settings.YouTubeSignInScreen(
                onBack = { nav.popBackStack() },
                onSignedIn = { nav.popBackStack() },
            )
        }
        composable(Routes.QUEUE) {
            QueueScreen(
                state = state,
                onBack = { nav.popBackStack() },
                onPlayAt = vm::playAt,
                onRemoveAt = vm::removeAt,
                onMove = vm::move,
                onMoreAt = { index -> vm.trackAt(index)?.let(openMenu) },
            )
        }
    }

            }
            if(showRight) {
                WindowsPanelSeparator { change -> detailsWidth=(detailsWidth-change).coerceIn(windowWidth.value*.23f,windowWidth.value*.30f) }
                WindowsRightPanel(rightPanel,state,width=detailsWidth.coerceIn(windowWidth.value*.23f,windowWidth.value*.30f).dp,onClose={rightPanel="none"},onPlayAt=vm::playAt,onOpen={nav.navigate(Routes.PLAYER){launchSingleTop=true}})
            }
        }
        if(wide && currentRoute != Routes.PLAYER) WindowsPlaybackBar(
            state = state, position = positionState.value, favourite = isFavourite,
            volume = vm.desktopVolume.collectAsStateWithLifecycle().value, onVolume=vm::setDesktopVolume,
            activePanel=rightPanel,
            onNowPlaying={ if(canShowDetails) rightPanel=if(rightPanel=="playing")"none" else "playing" else nav.navigate(Routes.PLAYER){launchSingleTop=true} },
            onOpen = { if(state.hasItem) nav.navigate(Routes.PLAYER) { launchSingleTop = true } },
            onPlay = vm::togglePlay, onNext = vm::next, onPrevious = vm::previous,
            onSeek = vm::seekTo, onShuffle = vm::toggleShuffle, onRepeat = vm::cycleRepeat,
            onFavourite = vm::toggleFavourite,
            onQueue = { if(canShowDetails)rightPanel=if(rightPanel=="queue")"none" else "queue" else nav.navigate(Routes.QUEUE) { launchSingleTop = true } },
        )
        }
        }
    }

    if (creatingPlaylist) com.groovio.app.ui.library.PlaylistNameDialog(
        title = "Create playlist", confirmLabel = "Create",
        onConfirm = { libraryVm.createPlaylist(it); tab = Tab.LIBRARY; libraryView = LibraryView.ROOT },
        onDismiss = { creatingPlaylist = false },
    )

    var dismissedUpdate by rememberSaveable { mutableStateOf<String?>(null) }
    update?.takeIf { it.update.version != dismissedUpdate }?.let { available ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dismissedUpdate = available.update.version },
            title = { Text("Groovio update") },
            text = {
                Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) {
                    Text(available.update.version)
                    Spacer(Modifier.height(12.dp))
                    Text("What's new", style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                    Text(available.update.changes ?: "No itemised changelog for this version. The GitHub release has more details.")
                    androidx.compose.material3.TextButton(onClick = {
                        app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(available.update.pageUrl))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Full release notes on GitHub") }
                    Spacer(Modifier.height(8.dp))
                    when (available) {
                        is com.groovio.app.ui.home.UpdateState.Downloading -> {
                            Text("Downloading…")
                            androidx.compose.material3.LinearProgressIndicator(progress = { available.progress.coerceIn(0f, 1f) })
                        }
                        is com.groovio.app.ui.home.UpdateState.Failed -> Text(available.message)
                        is com.groovio.app.ui.home.UpdateState.NeedsPermission -> Text("Allow installation, then return to Groovio.")
                        else -> Text("Groovio saves a library JSON backup before updating Windows. Your downloads remain in place. JSON backups exclude audio and individual song-play history.")
                    }
                }
            },
            confirmButton = { if (available !is com.groovio.app.ui.home.UpdateState.Downloading)
                androidx.compose.material3.TextButton(onClick = homeVm::startUpdate) { Text(
                    if (available is com.groovio.app.ui.home.UpdateState.Failed) "Retry" else "Install update") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { dismissedUpdate = available.update.version }) { Text("Later") } },
        )
    }

    menuTrack?.let { track ->
        SongMenu(
            track = track,
            vm = vm,
            playlists = playlists,
            onOpenArtist = { openDetail(Detail.Artist(it)) },
            onOpenDownloads = { nav.navigate(Routes.DOWNLOADS) { launchSingleTop = true } },
            onDismiss = { menuTrack = null },
        )
    }
    menuCollection?.let { (collection, section) ->
        val resolvedTracks = if (collection.playlistId != null) {
            val rows by remember(collection.playlistId) {
                libraryVm.playlistItems(collection.playlistId)
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            rows.map { it.track }
        } else collection.tracks
        CollectionMenu(
            collection = collection,
            tracks = resolvedTracks,
            playlists = playlists,
            onPlay = { tracks ->
                if (tracks.isNotEmpty()) {
                    vm.rememberCollection(collection.copy(
                        tracks = tracks, playedAt = System.currentTimeMillis()))
                    vm.playStored(tracks, 0)
                }
            },
            onDownload = { vm.downloadTracks(it, play = false) },
            onOpenDownloads = { nav.navigate(Routes.DOWNLOADS) { launchSingleTop = true } },
            onCopyTo = vm::addCollectionToPlaylist,
            onCopyToNew = vm::addCollectionToNewPlaylist,
            onRemoveFromSection = section?.let { selectedSection ->
                { homeVm.hideHomeCard(selectedSection, collection.id) }
            },
            onDismiss = { menuCollection = null },
        )
    }
}
