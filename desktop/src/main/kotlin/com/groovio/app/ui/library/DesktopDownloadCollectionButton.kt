package com.groovio.app.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.groovio.app.data.TrackEntity

internal data class CollectionDownloadState(val enabled:Boolean=false,val offline:Boolean=true,
    val saved:Set<String> = emptySet(), val jobs:Map<String,Int> = emptyMap(),
    val enqueue:(List<TrackEntity>)->Unit = {})
internal val LocalCollectionDownloads = compositionLocalOf { CollectionDownloadState() }

@Composable
fun DownloadCollectionButton(tracks:List<TrackEntity>,onPlay:()->Unit) {
    val state=LocalCollectionDownloads.current
    val ids=tracks.map { it.mediaId }.filter { it.startsWith("yt:") }.distinct()
    if(!state.enabled || ids.isEmpty()) return
    val saved=ids.all { it in state.saved }
    val active=ids.mapNotNull { state.jobs[it] }
    val downloading=active.isNotEmpty()
    SharedDownloadCollectionButton(if(downloading) "downloading" else if(saved) "saved" else "ready",
        saved,downloading,active.any { it>0 },if(active.isEmpty()) 0f else active.average().toFloat()/100f,
        !state.offline,state.offline,{state.enqueue(tracks)},onPlay)
}
