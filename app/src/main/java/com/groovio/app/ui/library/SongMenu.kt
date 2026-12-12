package com.groovio.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.Dialog
import com.groovio.app.ui.LocalDesktopWorkspace
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.groovio.app.data.PlaylistSummary
import com.groovio.app.data.TrackEntity
import com.groovio.app.playback.PlayerViewModel
import com.groovio.app.ui.theme.GroovioColors

/** Spotify-style song actions, opened from a song's ⋮ button or a long press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(
    track: TrackEntity,
    vm: PlayerViewModel,
    playlists: List<PlaylistSummary>,
    onOpenArtist: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    val desktop = LocalDesktopWorkspace.current != null
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext as com.groovio.app.GroovioApplication
    val downloadsEnabled by app.settings.downloadsEnabled.collectAsStateWithLifecycle()
    val online by app.connectivity.online.collectAsStateWithLifecycle()
    val offlineOnly by app.settings.offlineOnly.collectAsStateWithLifecycle()
    val downloaded by app.downloads.tracks.collectAsStateWithLifecycle()
    val saved = downloaded.any { it.mediaId == track.mediaId }
    val downloadable = track.mediaId.startsWith("yt:")
    val jobs = if (downloadable && downloadsEnabled && !saved)
        app.downloads.jobs.collectAsStateWithLifecycle(initialValue = emptyList()).value
    else emptyList()
    val downloading = jobs.any { !it.state.isFinished && track.mediaId in it.tags }
    val liked by remember(track.mediaId) { vm.isFavourite(track.mediaId) }.collectAsStateWithLifecycle(false)
    var pickingPlaylist by rememberSaveable { mutableStateOf(false) }

    if (pickingPlaylist) {
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { vm.addToPlaylist(it, track) },
            onCreate = { vm.addToNewPlaylist(it, track) },
            onDismiss = onDismiss,
        )
        return
    }

    MusicOptions(onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)).background(GroovioColors.ArtworkFallback),
                    contentAlignment = Alignment.Center) {
                    if (track.artworkUri != null) {
                        AsyncImage(track.artworkUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Default.MusicNote, null, tint = GroovioColors.Accent)
                    }
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text(track.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    track.artist?.let { Text(it, color = GroovioColors.TextMuted, fontSize = 13.sp, maxLines = 1) }
                }
            }
            HorizontalDivider(color = GroovioColors.SurfaceHigh, modifier = Modifier.padding(vertical = 8.dp))
            MenuItem(Icons.Default.MusicNote, if (saved) "Play · saved offline" else "Play") { vm.playStored(listOf(track), 0); onDismiss() }
            if (downloadsEnabled && downloadable) {
                when {
                    saved -> MenuItem(Icons.Default.Check, "Downloaded · View downloads") {
                        onOpenDownloads(); onDismiss()
                    }
                    downloading -> MenuItem(Icons.Default.Download, "Downloading · View downloads") {
                        onOpenDownloads(); onDismiss()
                    }
                    online && !offlineOnly -> MenuItem(Icons.Default.Download, "Download song") {
                        vm.downloadTracks(listOf(track), play = false); onDismiss()
                    }
                    else -> MenuItem(Icons.Default.Download, "View downloads · Offline") {
                        onOpenDownloads(); onDismiss()
                    }
                }
            }
            MenuItem(
                if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (liked) "Remove from Liked songs" else "Add to Liked songs",
                tint = if (liked) GroovioColors.Accent else GroovioColors.Text,
            ) { vm.setFavourite(track, !liked); onDismiss() }
            MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { pickingPlaylist = true }
            MenuItem(Icons.AutoMirrored.Filled.PlaylistPlay, "Play next") { vm.playNext(track); onDismiss() }
            MenuItem(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") { vm.addToQueue(track); onDismiss() }
            SongShare.intent(track)?.let { share ->
                val shareLabel = if (!desktop) "Share"
                    else if (SongShare.text(track) != null) "Copy song link" else "Show file in Explorer"
                MenuItem(Icons.Default.Share, shareLabel) {
                    onDismiss()
                    runCatching { context.startActivity(android.content.Intent.createChooser(share, "Share song")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            track.artist?.let { artist ->
                MenuItem(Icons.Default.Person, "Go to artist") { onDismiss(); onOpenArtist(artist.substringBefore(',').trim()) }
            }
        }
    }
}

@Composable
internal fun MenuItem(icon: ImageVector, label: String, tint: androidx.compose.ui.graphics.Color = GroovioColors.Text, onClick: () -> Unit) {
    val workspace = LocalDesktopWorkspace.current
    Row(
        Modifier.fillMaxWidth().then(workspace?.pointerActions(null) ?: Modifier)
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = if (workspace != null) 9.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(label, fontSize = 16.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicOptions(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    if (LocalDesktopWorkspace.current == null) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = GroovioColors.Surface,
        ) { content() }
    } else {
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                modifier = Modifier.widthIn(min = 340.dp, max = 460.dp),
                shape = RoundedCornerShape(12.dp),
                color = GroovioColors.Surface,
            ) {
                Column {
                    IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                        Icon(Icons.Default.Close, "Close options")
                    }
                    Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) { content() }
                }
            }
        }
    }
}

/** What "Share" sends: a YouTube Music link for streamed songs, the file for phone audio. */
object SongShare {
    fun text(track: TrackEntity): String? {
        val id = track.mediaId.removePrefix("yt:").takeIf { track.mediaId.startsWith("yt:") } ?: return null
        val name = listOfNotNull(track.title, track.artist).joinToString(" – ")
        return "$name\nhttps://music.youtube.com/watch?v=$id"
    }

    fun intent(track: TrackEntity): android.content.Intent? {
        text(track)?.let { body ->
            return android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, body)
        }
        if (!track.mediaId.startsWith("content://")) return null
        return android.content.Intent(android.content.Intent.ACTION_SEND).setType("audio/*")
            .putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(track.mediaId))
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
