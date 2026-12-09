package com.groovio.app.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.groovio.app.GroovioApplication
import com.groovio.app.data.PlaylistItem
import com.groovio.app.data.PlaylistSummary
import com.groovio.app.data.TrackEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(app: Application) : AndroidViewModel(app), LibraryUiModel {

    private val groovio = app as GroovioApplication
    private val library = groovio.library
    override val recentCollections = groovio.collectionHistory.recent
    override val followed = groovio.spoken.followed
    override val savedSpoken = groovio.spoken.saved
    override fun openSpoken(url: String) { groovio.spokenOpenRequest.value = url }

    override val favourites: StateFlow<List<TrackEntity>> = library.favourites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    override val recent: StateFlow<List<TrackEntity>> = library.recent(50)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    override val playlists: StateFlow<List<PlaylistSummary>> = library.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override val onRepeat: StateFlow<List<TrackEntity>> = library.onRepeat()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    override val forgottenFavourites: StateFlow<List<TrackEntity>> = library.forgottenFavourites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override fun playlistName(id: Long): Flow<String?> = library.playlistName(id)
    override fun playlistItems(id: Long): Flow<List<PlaylistItem>> = library.playlistItems(id)

    override fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { library.createPlaylist(name) }
    }

    override fun renamePlaylist(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { library.renamePlaylist(id, name) }
    }

    override fun deletePlaylist(id: Long) {
        viewModelScope.launch { library.deletePlaylist(id) }
    }

    override fun removeFromPlaylist(id: Long, position: Int) {
        viewModelScope.launch { library.removeFromPlaylist(id, position) }
    }

    override fun unlike(track: TrackEntity) {
        viewModelScope.launch { library.setFavourite(track, false) }
    }
}
