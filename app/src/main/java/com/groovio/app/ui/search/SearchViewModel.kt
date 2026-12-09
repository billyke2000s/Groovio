package com.groovio.app.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.groovio.app.GroovioApplication
import com.groovio.app.online.OnlineTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

class SearchViewModel(app: Application) : AndroidViewModel(app) {
    private val groovio = app as GroovioApplication
    private val controller = SearchController(
        groovio.youtube, groovio.spotify, viewModelScope,
        combine(groovio.settings.offlineOnly,groovio.connectivity.online,groovio.downloads.tracks) { _,_,_ -> Unit },
        isOffline = { !groovio.connectivity.online.value || groovio.settings.offlineOnly.value },
        signedIn = { groovio.youtubeAccount.isSignedIn },
        offlineSearch = { q ->
            val saved = groovio.downloads.tracks.value
            val tracks = saved.filter { (it.title+" "+it.artist.orEmpty()).contains(q,true) }
                .map { OnlineTrack(it.mediaId.removePrefix("yt:"),it.title,it.artist,null,it.artworkUri) }
            val phone = withContext(Dispatchers.IO) {
                runCatching {
                    val music=groovio.downloads.publicMusic
                    val copies=music.publishedCopyUris(saved)
                    music.tracks().filter { it.mediaId !in copies && (it.title+" "+it.artist.orEmpty()).contains(q,true) }
                }.getOrDefault(emptyList())
            }
            SearchState(query=q,results=tracks,phone=phone)
        }
    )
    val input = controller.input
    val state = controller.state
    fun onQueryChange(text: String) = controller.onQueryChange(text)
    fun retry() = controller.retry()
}
