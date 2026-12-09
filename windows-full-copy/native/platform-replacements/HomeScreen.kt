package com.groovio.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import com.groovio.app.ui.LocalWindowsWide
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.groovio.app.ui.player.GroovioArtwork
import com.groovio.app.data.PlaylistSummary
import com.groovio.app.data.TrackEntity
import com.groovio.app.data.onlineTrackEntity
import com.groovio.app.online.OnlineAlbum
import com.groovio.app.online.OnlineTrack
import com.groovio.app.ui.browse.AlbumCard
import com.groovio.app.ui.motion.groovioCombinedClickable
import com.groovio.app.ui.theme.GroovioColors
import java.time.LocalTime

/** One quick-access tile at the top of Home (Spotify-style two-column grid). */
private data class Tile(
    val key: String,
    val title: String,
    val icon: ImageVector?,
    val artworkUri: String?,
    val artworkUris: List<String> = emptyList(),
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

@Composable
fun HomeScreen(
    recent: List<TrackEntity>,
    likedCount: Int,
    playlists: List<PlaylistSummary>,
    currentMediaId: String?,
    onPlayRecent: (List<TrackEntity>, Int) -> Unit,
    onOpenLiked: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onSearch: () -> Unit,
    onOpenFiles: () -> Unit,
    onMore: (TrackEntity) -> Unit,
    chart: com.groovio.app.online.SpotifyCollection? = null,
    onPlayChart: (com.groovio.app.online.SpotifyCollection) -> Unit = {},
    onDownloadChart: (com.groovio.app.online.SpotifyCollection) -> Unit = {},
    downloadsEnabled: Boolean = false,
    recentCollections: List<com.groovio.app.data.RecentCollection> = emptyList(),
    onOpenCollection: (com.groovio.app.data.RecentCollection) -> Unit = {},
    onOpenMix: (PersonalMix) -> Unit = {},
    onPlaylistLongPress: (com.groovio.app.data.RecentCollection, String) -> Unit = { _, _ -> },
    hiddenHomeCards: Set<String> = emptySet(),
    personalMixes: List<PersonalMix> = emptyList(),
    onSaveMix: (PersonalMix) -> Unit = {},
    mixNotice: String? = null,
    mix: RelatedShelf? = null,
    related: RelatedShelf? = null,
    discover: List<DiscoverShelf> = emptyList(),
    onOpenAlbum: (OnlineAlbum) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    update: UpdateState? = null,
    onUpdate: () -> Unit = {},
    onPlayRelated: (List<OnlineTrack>, Int) -> Unit = { _, _ -> },
    filter: String = "All",
    onFilter: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    localFilesLabel: String = "Phone files",
) {
    val homeCollections = visibleCollectionsForHome(recentCollections, filter)
    val firstRun = recent.isEmpty() && likedCount == 0 && playlists.isEmpty() && homeCollections.isEmpty()
    val tiles = buildList {
        // Always-visible entry point in addition to the header folder icon.
        add(Tile("local-files", "Your music", Icons.Default.FolderOpen, null, onClick = onOpenFiles))
        homeCollections.filter {
            HomeCardPolicy.visible(hiddenHomeCards, "quick", it.id)
        }.take(7).forEach { c ->
            add(Tile("collection:${c.id}", c.title, Icons.AutoMirrored.Filled.QueueMusic, c.artworkUri,
                artworkUris = c.tracks.mapNotNull { it.artworkUri }.distinct().take(4),
                onLongClick = { onPlaylistLongPress(c, "quick") }) { onOpenCollection(c) })
        }
        if (size < 8 && likedCount > 0 && none { it.key == "collection:liked" }) add(Tile("liked", "Liked songs", Icons.Default.Favorite, null, onClick = onOpenLiked))
        playlists.filter { p ->
            homeCollections.none { it.playlistId == p.id } &&
                HomeCardPolicy.visible(hiddenHomeCards, "quick", "playlist:${p.id}")
        }.take(8 - size).forEach { p ->
            val collection = com.groovio.app.data.RecentCollection(
                "playlist:${p.id}", p.name, "Playlist", p.artworkUri, emptyList(), playlistId = p.id)
            add(Tile("p${p.id}", p.name, Icons.AutoMirrored.Filled.QueueMusic, p.artworkUri,
                onLongClick = { onPlaylistLongPress(collection, "quick") }) { onOpenPlaylist(p.id) })
        }
    }.take(8)

    val desktop = LocalWindowsWide.current
    BoxWithConstraints(modifier.fillMaxSize()) {
    val columns = if(desktop) ((maxWidth.value - 32f + 12f) / 178f).toInt().coerceIn(2,9) else 2
    val quickColumns=if(desktop && maxWidth>=760.dp)4 else 2
    val cardWidth = if(desktop) ((maxWidth.value - 32f - (columns-1)*12f)/columns).coerceIn(116f,208f).dp else 140.dp
    LazyColumn(Modifier.fillMaxSize().then(if(desktop)Modifier.background(Brush.verticalGradient(listOf(GroovioColors.Accent.copy(alpha=.28f),GroovioColors.Background),endY=460f)) else Modifier), contentPadding = PaddingValues(bottom = 16.dp)) {
        if(!desktop) item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GroovioHomeMark(Modifier.padding(end = 10.dp).size(30.dp))
                Text(greeting(), fontSize = if(desktop) 32.sp else 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                androidx.compose.material3.IconButton(onClick = onOpenFiles) {
                    Icon(Icons.Default.FolderOpen, "Your music and downloads")
                }
                androidx.compose.material3.IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, "Settings")
                }
            }
        }

        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = if(desktop)12.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("All", "Music", "Podcasts", "Audiobooks")) { label ->
                    androidx.compose.material3.FilterChip(selected = filter == label, onClick = { onFilter(label) },
                        label = { Text(label) }, shape = androidx.compose.foundation.shape.CircleShape, border = null, colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            containerColor = GroovioColors.SurfaceHigh, selectedContainerColor = GroovioColors.Accent, selectedLabelColor = GroovioColors.OnAccent))
                }
            }
        }
        if (update != null) item { UpdateBanner(update, onUpdate) }

        // New users get the welcome card, then the discovery shelves below.
        if (firstRun) item { Welcome(onSearch, onOpenFiles, localFilesLabel) }

        // Two-column quick-access tiles.
        tiles.chunked(quickColumns).forEach { pair ->
            item(key = pair.joinToString { it.key }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { QuickTile(it, Modifier.weight(1f)) }
                    repeat((quickColumns)-pair.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        val visibleJump = homeCollections.filter {
            HomeCardPolicy.visible(hiddenHomeCards, "jump", it.id)
        }
        if (visibleJump.isNotEmpty()) {
            item { Shelf("Jump back in") }
            responsiveShelf("jump",visibleJump,desktop,columns,{it.id}) { _,collection ->
                SquareCard(collection.title, collection.kind, collection.artworkUri, false, cardWidth = cardWidth,
                    onLongClick = { onPlaylistLongPress(collection, "jump") },
                    artworkUris = if (collection.artworkUri == null) collection.tracks.mapNotNull { it.artworkUri }.distinct().take(4) else emptyList()) {
                    onOpenCollection(collection)
                }
            }
        }
        if (personalMixes.isNotEmpty()) {
            personalMixes.filter {
                HomeCardPolicy.visible(hiddenHomeCards, "mixes", "mix:${it.id}")
            }.groupBy { if(desktop) "Made for you" else when { it.title.startsWith("Daily Mix") -> "Made for you"; it.title == "Discovery mix" -> "Discover more"; else -> "Your top mixes" } }.forEach { (title, mixes) ->
                item { Shelf(title) }
                responsiveShelf("mix-"+title,mixes,desktop,columns,{it.id}) { _,mix ->
                    Column(Modifier.width(cardWidth)) {
                        val collection = com.groovio.app.data.RecentCollection(
                            "mix:${mix.id}", mix.title, "Mix", mix.tracks.firstOrNull()?.thumbnailUrl,
                            mix.tracks.map(::onlineTrackEntity))
                        SquareCard(mix.title, mix.reason, mix.tracks.firstOrNull()?.thumbnailUrl, false, cardWidth = cardWidth,
                            onLongClick = { onPlaylistLongPress(collection, "mixes") },
                            artworkUris = mix.tracks.mapNotNull { it.thumbnailUrl }.distinct().take(4)) { onOpenMix(mix) }
                        androidx.compose.material3.TextButton(onClick = { onSaveMix(mix) }) { Text("Save playlist") }
                    }
                }
            }
        }
        mixNotice?.let { item { Text(it, color = GroovioColors.Accent, modifier = Modifier.padding(16.dp)) } }
        if (mix != null && personalMixes.isEmpty()) {
            item { Shelf("Made from your favourites") }
            responsiveShelf("favourite-mix",mix.tracks,desktop,columns,{it.id}) { i,t ->
                SquareCard(t.title, t.artist, t.thumbnailUrl, currentMediaId == "yt:${t.id}", cardWidth = cardWidth,
                    onLongClick = { onMore(onlineTrackEntity(t)) }) { onPlayRelated(mix.tracks, i) }
            }
        }
        if (related != null) {
            item { Shelf("More like ${related.seedTitle}") }
            responsiveShelf("related",related.tracks,desktop,columns,{it.id}) { i,t ->
                SquareCard(t.title, t.artist, t.thumbnailUrl, currentMediaId == "yt:${t.id}", cardWidth = cardWidth,
                    onLongClick = { onMore(onlineTrackEntity(t)) }) { onPlayRelated(related.tracks, i) }
            }
        }
        val visiblePlaylists = playlists.filter {
            HomeCardPolicy.visible(hiddenHomeCards, "playlists", "playlist:${it.id}")
        }
        if (visiblePlaylists.isNotEmpty()) {
            item { Shelf("Your playlists") }
            responsiveShelf("playlists",visiblePlaylists,desktop,columns,{it.id}) { _,p ->
                val collection = com.groovio.app.data.RecentCollection(
                    "playlist:${p.id}", p.name, "Playlist", p.artworkUri, emptyList(), playlistId = p.id)
                SquareCard(p.name, "${p.trackCount} songs", p.artworkUri, false, Icons.AutoMirrored.Filled.QueueMusic, cardWidth = cardWidth,
                    onLongClick = { onPlaylistLongPress(collection, "playlists") }) { onOpenPlaylist(p.id) }
            }
        }
        discover.forEachIndexed { shelfIndex,shelf ->
            item(key = "dt-" + shelfIndex + shelf.title) { Shelf(shelf.title) }
            if (shelf.albums.isNotEmpty()) {
                responsiveShelf("album-"+shelfIndex,shelf.albums,desktop,columns,{it.url}) { _,a ->
                    AlbumCard(a, cardWidth = cardWidth) { onOpenAlbum(a) }
                }
            } else {
                responsiveShelf("discover-"+shelfIndex,shelf.tracks,desktop,columns,{it.id}) { i,t ->
                    SquareCard(t.title, t.artist, t.thumbnailUrl, currentMediaId == "yt:${t.id}", cardWidth = cardWidth,
                        onLongClick = { onMore(onlineTrackEntity(t)) }) { onPlayRelated(shelf.tracks, i) }
                }
            }
        }
        if (chart != null) item {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text("UK top songs", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Apple chart · matched to YouTube for playback", color = GroovioColors.TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Button(onClick = { onPlayChart(chart) }) { Text("Play") }
                    if (downloadsEnabled) androidx.compose.material3.OutlinedButton(onClick = { onDownloadChart(chart) }) { Text("Download & play") }
                }
                chart.tracks.take(5).forEachIndexed { i, t -> Text("${i + 1}. ${t.title} · ${t.artist.orEmpty()}", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    }
}

@Composable
private fun Welcome(onSearch: () -> Unit, onOpenFiles: () -> Unit, localFilesLabel: String) {
    Column(
        Modifier.fillMaxWidth().padding(16.dp)
            .background(GroovioColors.Surface, RoundedCornerShape(12.dp)).padding(20.dp),
    ) {
        Text("Find any song", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text("Search songs and artists, or paste a Spotify link. What you play and like shows up here.",
            color = GroovioColors.TextMuted, fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSearch) {
                Icon(Icons.Default.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Search")
            }
            OutlinedButton(onClick = onOpenFiles) { Text(localFilesLabel) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QuickTile(tile: Tile, modifier: Modifier) {
    Row(
        modifier.height(if(LocalWindowsWide.current) 68.dp else 56.dp).clip(RoundedCornerShape(6.dp)).background(GroovioColors.SurfaceHigh)
            .groovioCombinedClickable(onClickLabel = "Open ${tile.title}",
                onLongClickLabel = "Playlist options", onLongClick = tile.onLongClick,
                onClick = tile.onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if(LocalWindowsWide.current) 68.dp else 56.dp).background(GroovioColors.ArtworkFallback), contentAlignment = Alignment.Center) {
            if (tile.artworkUri != null) {
                GroovioArtwork(model = tile.artworkUri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize())
            } else if (tile.artworkUris.size >= 4) {
                Column(Modifier.fillMaxSize()) {
                    tile.artworkUris.take(4).chunked(2).forEach { pair ->
                        Row(Modifier.weight(1f)) {
                            pair.forEach { art ->
                                GroovioArtwork(model = art, contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.weight(1f).fillMaxSize())
                            }
                        }
                    }
                }
            } else if (tile.artworkUris.isNotEmpty()) {
                GroovioArtwork(model = tile.artworkUris.first(), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize())
            } else {
                Icon(tile.icon ?: Icons.Default.MusicNote, contentDescription = null, tint = GroovioColors.Accent)
            }
        }
        Text(tile.title, fontSize = if(LocalWindowsWide.current) 15.sp else 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
private fun Shelf(title: String) {
    Text(title, fontSize = if(LocalWindowsWide.current) 24.sp else 20.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 12.dp))
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SquareCard(
    title: String,
    subtitle: String?,
    artworkUri: String?,
    playing: Boolean,
    icon: ImageVector = Icons.Default.MusicNote,
    onLongClick: (() -> Unit)? = null,
    artworkUris: List<String> = emptyList(),
    cardWidth: androidx.compose.ui.unit.Dp = 140.dp,
    onClick: () -> Unit,
) {
    val desktop = LocalWindowsWide.current
    val hoverSource=androidx.compose.runtime.remember{MutableInteractionSource()}
    val hovered by hoverSource.collectIsHoveredAsState()
    Column(Modifier.width(cardWidth).clip(RoundedCornerShape(10.dp)).hoverable(hoverSource).background(if(desktop && hovered) GroovioColors.SurfaceHigh else Color.Transparent).groovioCombinedClickable(onClickLabel = "Play $title", onLongClick = onLongClick, onClick = onClick).padding(if(desktop) 10.dp else 0.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(GroovioColors.ArtworkFallback),
            contentAlignment = Alignment.Center) {
            if (artworkUris.size >= 4) {
                Column(Modifier.fillMaxSize()) {
                    artworkUris.take(4).chunked(2).forEach { pair ->
                        Row(Modifier.weight(1f)) { pair.forEach { art ->
                            GroovioArtwork(model = art, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxSize())
                        } }
                    }
                }
            } else if (artworkUri != null) {
                GroovioArtwork(model = artworkUri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize())
            } else {
                Icon(icon, contentDescription = null, tint = GroovioColors.Accent, modifier = Modifier.size(48.dp))
            }
            if(desktop && (hovered || playing)) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(48.dp).clip(CircleShape).background(GroovioColors.Accent).clickable(onClick=onClick),contentAlignment=Alignment.Center){
                Icon(Icons.Default.PlayArrow,"Play $title",tint=GroovioColors.OnAccent,modifier=Modifier.size(28.dp))
            }
        }
        Text(title, fontSize = if(desktop) 16.sp else 14.sp, fontWeight = FontWeight.Medium, maxLines = if(desktop) 2 else 1, overflow = TextOverflow.Ellipsis,
            color = if (playing) GroovioColors.Accent else GroovioColors.Text, modifier = Modifier.padding(top = 6.dp))
        subtitle?.let { Text(it, color = GroovioColors.TextMuted, fontSize = if(desktop) 13.sp else 12.sp, maxLines = if(desktop)2 else 1, overflow = TextOverflow.Ellipsis) }
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

/** In-app update banner: download progress inside Groovio, then Android's install screen. */
@Composable
private fun UpdateBanner(state: UpdateState, onUpdate: () -> Unit) {
    val (title, detail, action) = when (state) {
        is UpdateState.Available -> Triple("Update available", "Groovio ${state.update.version}", "Update")
        is UpdateState.Downloading -> Triple(
            "Downloading update…",
            if (state.progress >= 0) "${(state.progress * 100).toInt()}%" else "Groovio ${state.update.version}",
            null,
        )
        is UpdateState.NeedsPermission -> Triple("Allow Groovio to install updates", "Turn on the switch, then come back", "Allow")
        is UpdateState.Ready -> Triple("Update downloaded", "Groovio ${state.update.version}", "Install")
        is UpdateState.Failed -> Triple("Update failed", state.message, "Retry")
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .background(GroovioColors.Accent, RoundedCornerShape(12.dp))
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = GroovioColors.OnAccent, fontWeight = FontWeight.Bold)
                Text(detail, color = GroovioColors.OnAccent, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (state is UpdateState.Available || state is UpdateState.Ready) {
                    state.update.changes?.lineSequence()?.firstOrNull()?.let { summary ->
                        Text(summary, color = GroovioColors.OnAccent, fontSize = 12.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (action != null) {
                androidx.compose.material3.TextButton(onClick = onUpdate) {
                    Text(action, color = GroovioColors.OnAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (state is UpdateState.Downloading) {
            val p = state.progress
            if (p >= 0) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
                    color = GroovioColors.OnAccent, trackColor = GroovioColors.Accent.copy(alpha = 0.4f),
                )
            } else {
                androidx.compose.material3.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
                    color = GroovioColors.OnAccent,
                )
            }
        }
    }
}

/** Music is a real category filter, not just a highlighted Home tab. */
internal fun visibleCollectionsForHome(
    collections: List<com.groovio.app.data.RecentCollection>,
    filter: String,
): List<com.groovio.app.data.RecentCollection> =
    if (filter == "Music") collections.filterNot { it.kind == "Show" || it.kind == "Audiobook" }
    else collections

/** Lazy rows of cards for wide windows, horizontal shelves for narrow windows.
 * Indexes are preserved so selecting a song starts the original full collection.
 */
private fun <T> LazyListScope.responsiveShelf(
    prefix:String, entries:List<T>, wide:Boolean, columns:Int,
    id:(T)->Any, card:@Composable (Int,T)->Unit,
) {
    item(key="$prefix-shelf") {
        LazyRow(contentPadding=PaddingValues(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            itemsIndexed(entries,key={index,entry->"$prefix-$index-${id(entry)}"}) { index,entry -> card(index,entry) }
        }
    }
}
