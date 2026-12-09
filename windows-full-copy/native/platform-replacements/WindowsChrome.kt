package com.groovio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextStyle
import com.groovio.app.ui.player.GroovioArtwork
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.border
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
import androidx.compose.runtime.saveable.rememberSaveable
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
internal fun WindowsTopBar(query:String,searching:Boolean,onSearch:(String)->Unit,onHome:()->Unit,onBack:()->Unit,canGoBack:Boolean,onSettings:()->Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Default.MusicNote,"Groovio",tint=C.Accent,modifier=Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            IconButton(onClick=onBack,enabled=canGoBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")}
        }
        FilledIconButton(onClick=onHome,modifier=Modifier.size(46.dp),colors=IconButtonDefaults.filledIconButtonColors(containerColor=C.SurfaceHigh,contentColor=C.Text)){Icon(Icons.Default.Home,"Home",modifier=Modifier.size(25.dp))}
        Spacer(Modifier.width(8.dp))
        Row(Modifier.widthIn(max=480.dp).weight(2.4f).height(46.dp).clip(CircleShape).background(C.SurfaceHigh).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Default.Search,null,tint=C.TextMuted)
            Spacer(Modifier.width(12.dp))
            BasicTextField(value=if(searching)query else "",onValueChange=onSearch,singleLine=true,
                textStyle=TextStyle(color=C.Text,fontSize=15.sp),cursorBrush=SolidColor(C.Accent),
                modifier=Modifier.weight(1f),
                decorationBox={field->Box{if(!searching || query.isEmpty())Text("What do you want to play?",color=C.TextMuted,fontSize=15.sp);field()}})
            if(searching && query.isNotEmpty())IconButton(onClick={onSearch("")},modifier=Modifier.size(28.dp)){Icon(Icons.Default.Close,"Clear search")}
        }
        Spacer(Modifier.weight(.65f))
        IconButton(onClick=onSettings){Icon(Icons.Default.Settings,"Settings")}
    }
}

@Composable
internal fun WindowsSidebar(
    selected: Tab?, settings: Boolean, files: Boolean, playlists: List<PlaylistSummary>,
    likedCount:Int,onLiked:()->Unit,width:Dp,collapsed:Boolean,onCollapse:()->Unit,
    onTab: (Tab) -> Unit, onSettings: () -> Unit, onFiles: () -> Unit,
    onPlaylist: (Long) -> Unit, onBack: () -> Unit, canGoBack: Boolean,
) {
    var filter by remember{mutableStateOf("")}
    var mode by rememberSaveable{mutableStateOf("List")}
    var menu by remember{mutableStateOf(false)}
    Column(Modifier.width(width).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(C.Surface).padding(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom=8.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=onCollapse){Icon(Icons.Default.LibraryMusic,if(collapsed)"Expand library" else "Collapse library")}
            if(!collapsed){
                Text("Your Library",fontSize=16.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f).clickable{onTab(Tab.LIBRARY)})
                IconButton(onClick={onTab(Tab.CREATE)}){Icon(Icons.Default.Add,"Create playlist")}
            }
        }
        if(!collapsed){
            Row(Modifier.padding(horizontal=4.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilterChip(selected=selected==Tab.LIBRARY,onClick={onTab(Tab.LIBRARY)},label={Text("Playlists")})
                FilterChip(selected=files,onClick=onFiles,label={Text("Downloaded")})
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                OutlinedTextField(filter,{filter=it},singleLine=true,placeholder={Text("Search library",fontSize=12.sp)},leadingIcon={Icon(Icons.Default.Search,null)},modifier=Modifier.weight(1f).padding(vertical=8.dp),shape=RoundedCornerShape(8.dp))
                Box {
                    TextButton(onClick={menu=true}){Text(mode,fontSize=12.sp)}
                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                        listOf("Compact","List","Grid").forEach{ option ->
                            DropdownMenuItem(text={Text(option,color=if(option==mode) C.Accent else C.Text)},onClick={mode=option;menu=false})
                        }
                    }
                }
            }
        }
        if(!collapsed && mode=="Grid") {
            LazyVerticalGrid(columns=GridCells.Adaptive(104.dp),modifier=Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                if("Liked Songs".contains(filter,true))item{LibraryGridTile("Liked Songs",null,Icons.Default.Favorite,onLiked)}
                if("Your music".contains(filter,true))item{LibraryGridTile("Your music",null,Icons.Default.FolderOpen,onFiles)}
                items(playlists.filter{it.name.contains(filter,true)},key={it.id}){playlist->LibraryGridTile(playlist.name,playlist.artworkUri,Icons.AutoMirrored.Filled.QueueMusic){onPlaylist(playlist.id)}}
            }
        } else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            if("Liked Songs".contains(filter,true))item {
                LibraryTile("Liked Songs","Playlist · $likedCount songs",null,Icons.Default.Favorite,collapsed,onLiked,compact=mode=="Compact")
            }
            if("Your music".contains(filter,true))item {
                LibraryTile("Your music","Local files and downloads",null,Icons.Default.FolderOpen,collapsed,onFiles,compact=mode=="Compact")
            }
            items(playlists.filter{it.name.contains(filter,true)},key={it.id}) { playlist ->
                LibraryTile(playlist.name,"Playlist · ${playlist.trackCount} songs",playlist.artworkUri,Icons.AutoMirrored.Filled.QueueMusic,collapsed,{onPlaylist(playlist.id)},compact=mode=="Compact")
            }
        }
        if(collapsed)IconButton(onClick={onTab(Tab.CREATE)}){Icon(Icons.Default.Add,"Create playlist")}
    }
}

@Composable
private fun LibraryTile(title:String,subtitle:String,art:String?,icon:ImageVector,collapsed:Boolean,onClick:()->Unit,compact:Boolean=false){
    val interaction=remember{MutableInteractionSource()}
    val hover by interaction.collectIsHoveredAsState()
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).hoverable(interaction).background(if(hover)C.SurfaceHigh else C.Surface).clickable(onClick=onClick).padding(5.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(if(compact && !collapsed)32.dp else 48.dp).clip(RoundedCornerShape(5.dp)).background(C.SurfaceHigh),contentAlignment=Alignment.Center){
            if(art!=null)GroovioArtwork(model=art,contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
            else Icon(icon,title,tint=C.Accent)
        }
        if(!collapsed)Column(Modifier.weight(1f).padding(start=10.dp)){
            Text(title,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=14.sp,fontWeight=FontWeight.Medium)
            if(!compact)Text(subtitle,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=12.sp,color=C.TextMuted)
        }
    }
}

@Composable
internal fun WindowsRightPanel(panel:String,state:PlayerUiState,width:Dp,onClose:()->Unit,onPlayAt:(Int)->Unit,onOpen:()->Unit){
    Column(Modifier.width(width).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(C.Surface).padding(16.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(if(panel=="queue")"Queue" else "Now playing",fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
            IconButton(onClick=onClose){Icon(Icons.Default.Close,"Close panel")}
        }
        val artwork=rememberArtwork(state.artworkData,512)
        if(panel=="playing"){
            if(state.hasItem){
                ArtworkImage(bitmap=artwork,url=state.artworkUri,iconSize=56.dp,modifier=Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable(onClick=onOpen))
                Spacer(Modifier.height(16.dp))
                Text(state.title,fontSize=24.sp,fontWeight=FontWeight.Bold)
                Text(state.artist.orEmpty(),color=C.TextMuted,fontSize=15.sp)
                state.audioLabel?.let{Text(it,color=C.TextMuted,fontSize=12.sp,modifier=Modifier.padding(top=8.dp))}
                TextButton(onClick=onOpen){Text("Open full player")}
            }else Text("Play something to see it here.",color=C.TextMuted)
        }
        if(state.queue.isNotEmpty()){
            Text(if(panel=="queue")"Now playing and next up" else "Next in queue",fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=16.dp,bottom=8.dp))
            val indices=if(panel=="queue") listOf(state.currentIndex)+state.upcomingIndices else state.upcomingIndices
            LazyColumn(Modifier.weight(1f)){
                items(indices.distinct().filter{it in state.queue.indices},key={it}){index->
                    val song=state.queue[index]
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable{onPlayAt(index)}.padding(vertical=10.dp,horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
                        Icon(if(index==state.currentIndex)Icons.Default.PlayArrow else Icons.Default.MusicNote,null,tint=if(index==state.currentIndex)C.Accent else C.TextMuted)
                        Column(Modifier.weight(1f).padding(start=10.dp)){
                            Text(song.title,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis,color=if(index==state.currentIndex)C.Accent else C.Text)
                            Text(song.artist.orEmpty(),fontSize=12.sp,color=C.TextMuted,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryGridTile(title:String,art:String?,icon:ImageVector,onClick:()->Unit){
    val interaction=remember{MutableInteractionSource()}
    val hover by interaction.collectIsHoveredAsState()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).hoverable(interaction).background(if(hover)C.SurfaceHigh else C.Surface).clickable(onClick=onClick).padding(6.dp)){
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(5.dp)).background(C.SurfaceHigh),contentAlignment=Alignment.Center){
            if(art!=null)GroovioArtwork(art,null,Modifier.fillMaxSize(),ContentScale.Crop)
            else Icon(icon,title,tint=C.Accent,modifier=Modifier.size(40.dp))
        }
        Text(title,fontWeight=FontWeight.SemiBold,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=8.dp))
        Text("Playlist",fontSize=12.sp,color=C.TextMuted)
    }
}

@Composable
internal fun WindowsPanelSeparator(onDrag:(Float)->Unit){
    val density=LocalDensity.current.density
    val drag by rememberUpdatedState(onDrag)
    val interaction=remember{MutableInteractionSource()}
    val hover by interaction.collectIsHoveredAsState()
    Box(Modifier.width(5.dp).fillMaxHeight().hoverable(interaction)
        .background(if(hover)C.Accent.copy(alpha=.65f) else C.Background)
        .pointerInput(density){detectHorizontalDragGestures{change,amount->change.consume();drag(amount/density)}})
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
    onShuffle:()->Unit,onRepeat:()->Unit,onFavourite:()->Unit,onQueue:()->Unit,
    volume:Float,onVolume:(Float)->Unit,activePanel:String,onNowPlaying:()->Unit
) {
    val artwork=rememberArtwork(state.artworkData,192)
    val duration=state.durationMs ?: 0L
    var dragging by remember(state.currentMediaId){mutableStateOf<Float?>(null)}
    val ratio=dragging ?: if(duration>0)(position.toFloat()/duration).coerceIn(0f,1f) else 0f
    Column(Modifier.fillMaxWidth().background(C.Surface)) {
        HorizontalDivider(color=C.SurfaceHigh)
        Row(Modifier.fillMaxWidth().height(90.dp).padding(horizontal=20.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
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
                        colors=IconButtonDefaults.filledIconButtonColors(containerColor=C.Text,contentColor=C.Background)) {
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
            Row(Modifier.weight(1f),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=onNowPlaying,enabled=state.hasItem,modifier=Modifier.size(34.dp)){Icon(Icons.Default.PlayCircle,"Now playing",tint=if(activePanel=="playing")C.Accent else C.TextMuted)}
                IconButton(onClick=onQueue,enabled=state.hasItem,modifier=Modifier.size(34.dp)){Icon(Icons.AutoMirrored.Filled.QueueMusic,"Queue",tint=if(activePanel=="queue")C.Accent else C.TextMuted)}
                IconButton(onClick={onVolume(if(volume>0f)0f else 1f)},modifier=Modifier.size(32.dp)){Icon(if(volume==0f)Icons.Default.VolumeOff else Icons.Default.VolumeUp,"Mute")}
                Slider(value=volume,onValueChange=onVolume,modifier=Modifier.widthIn(max=100.dp).weight(1f))
                IconButton(onClick=onOpen,enabled=state.hasItem,modifier=Modifier.size(32.dp)){Icon(Icons.Default.OpenInFull,"Open player")}
            }
        }
    }
}
