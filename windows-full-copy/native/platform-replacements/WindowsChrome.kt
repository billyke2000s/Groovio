package com.groovio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.groovio.app.data.PlaylistSummary
import com.groovio.app.playback.PlayerUiState
import com.groovio.app.playback.PlaybackText
import com.groovio.app.playback.RepeatMode
import com.groovio.app.ui.player.ArtworkImage
import com.groovio.app.ui.player.rememberArtwork
import com.groovio.app.ui.theme.GroovioColors as C

internal val LocalWindowsWide = staticCompositionLocalOf { false }

@Composable
internal fun WindowsSidebar(
    selected: Tab?, settings: Boolean, files: Boolean, playlists: List<PlaylistSummary>,
    onTab: (Tab) -> Unit, onSettings: () -> Unit, onFiles: () -> Unit,
    onPlaylist: (Long) -> Unit, onBack: () -> Unit, canGoBack: Boolean,
) {
    Column(Modifier.width(224.dp).fillMaxHeight().background(C.Surface).padding(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.MusicNote, null, tint=C.Accent, modifier=Modifier.size(28.dp))
            Text("Groovio", fontWeight=FontWeight.Bold, fontSize=23.sp, modifier=Modifier.padding(start=8.dp).weight(1f))
            IconButton(onClick=onBack,enabled=canGoBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back") }
        }
        Tab.entries.forEach { tab -> DesktopNavItem(tab.label,tab.icon,selected==tab){onTab(tab)} }
        Spacer(Modifier.height(12.dp))
        DesktopNavItem("Your music",Icons.Default.FolderOpen,files,onFiles)
        DesktopNavItem("Settings",Icons.Default.Settings,settings,onSettings)
        Spacer(Modifier.height(20.dp))
        HorizontalDivider(color=C.SurfaceHigh)
        Text("PLAYLISTS", color=C.TextMuted, fontSize=12.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(12.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(playlists,key={it.id}) { playlist ->
                DesktopNavItem(playlist.name,Icons.AutoMirrored.Filled.QueueMusic,false){onPlaylist(playlist.id)}
            }
            if(playlists.isEmpty()) item {
                Text("Your saved playlists appear here.",color=C.TextMuted,fontSize=13.sp,modifier=Modifier.padding(12.dp))
            }
        }
        Text("Groovio for Windows",color=C.TextMuted,fontSize=12.sp,modifier=Modifier.padding(12.dp))
    }
}

@Composable
private fun DesktopNavItem(title:String,icon:ImageVector,active:Boolean,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical=2.dp).clip(RoundedCornerShape(8.dp))
        .background(if(active) C.SurfaceHigh else C.Surface).clickable(onClick=onClick).padding(horizontal=12.dp,vertical=12.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,tint=if(active) C.Accent else C.TextMuted,modifier=Modifier.size(22.dp))
        Text(title,fontSize=15.sp,fontWeight=if(active)FontWeight.SemiBold else FontWeight.Normal,
            color=if(active)C.Text else C.TextMuted,modifier=Modifier.padding(start=12.dp).weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
internal fun WindowsPlaybackBar(
    state: PlayerUiState, position:Long, favourite:Boolean,
    onOpen:()->Unit,onPlay:()->Unit,onNext:()->Unit,onPrevious:()->Unit,onSeek:(Long)->Unit,
    onShuffle:()->Unit,onRepeat:()->Unit,onFavourite:()->Unit,onQueue:()->Unit
) {
    val artwork=rememberArtwork(state.artworkData,192)
    val duration=state.durationMs ?: 0L
    var dragging by remember(state.currentMediaId){mutableStateOf<Float?>(null)}
    val ratio=dragging ?: if(duration>0)(position.toFloat()/duration).coerceIn(0f,1f) else 0f
    Column(Modifier.fillMaxWidth().background(C.Surface)) {
        HorizontalDivider(color=C.SurfaceHigh)
        Row(Modifier.fillMaxWidth().height(104.dp).padding(horizontal=20.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(enabled=state.hasItem,onClick=onOpen),verticalAlignment=Alignment.CenterVertically) {
                ArtworkImage(bitmap=artwork,url=state.artworkUri,iconSize=28.dp,modifier=Modifier.size(62.dp).clip(RoundedCornerShape(6.dp)))
                Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                    Text(if(state.hasItem)state.title else "Nothing playing",fontSize=16.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(state.error ?: if(state.isBuffering)"Loading audio…" else state.artist.orEmpty(),fontSize=13.sp,color=C.TextMuted,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                IconButton(onClick=onFavourite,enabled=state.hasItem){Icon(if(favourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,"Liked song",tint=if(favourite) C.Accent else C.TextMuted)}
            }
            Column(Modifier.weight(1.55f),horizontalAlignment=Alignment.CenterHorizontally) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick=onShuffle,enabled=state.hasItem){Icon(Icons.Default.Shuffle,"Shuffle",tint=if(state.shuffle)C.Accent else C.TextMuted)}
                    IconButton(onClick=onPrevious,enabled=state.hasItem){Icon(Icons.Default.SkipPrevious,"Previous")}
                    FilledIconButton(onClick=onPlay,enabled=state.hasItem,modifier=Modifier.size(42.dp),
                        colors=IconButtonDefaults.filledIconButtonColors(containerColor=C.Accent,contentColor=C.OnAccent)) {
                        if(state.isBuffering) CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp,color=C.OnAccent)
                        else Icon(if(state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,if(state.isPlaying)"Pause" else "Play")
                    }
                    IconButton(onClick=onNext,enabled=state.hasNext){Icon(Icons.Default.SkipNext,"Next")}
                    IconButton(onClick=onRepeat,enabled=state.hasItem){Icon(if(state.repeatMode==RepeatMode.ONE)Icons.Default.RepeatOne else Icons.Default.Repeat,"Repeat",tint=if(state.repeatMode!=RepeatMode.OFF)C.Accent else C.TextMuted)}
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(PlaybackText.time((ratio*duration).toLong()),fontSize=12.sp,color=C.TextMuted)
                    Slider(value=ratio,onValueChange={dragging=it},onValueChangeFinished={dragging?.let{onSeek((it*duration).toLong())};dragging=null},
                        enabled=duration>0,modifier=Modifier.weight(1f).height(30.dp))
                    Text(PlaybackText.time(duration),fontSize=12.sp,color=C.TextMuted)
                }
            }
            Row(Modifier.weight(.65f),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=onQueue,enabled=state.hasItem){Icon(Icons.AutoMirrored.Filled.QueueMusic,"Queue")}
                IconButton(onClick=onOpen,enabled=state.hasItem){Icon(Icons.Default.OpenInFull,"Open player")}
            }
        }
    }
}
