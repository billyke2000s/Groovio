package com.groovio.app.ui.library
import com.groovio.app.data.*
import com.groovio.app.spoken.SpokenCollection
import com.groovio.app.spoken.SpokenItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
interface LibraryUiModel {
    val favourites: StateFlow<List<TrackEntity>>
    val recent: StateFlow<List<TrackEntity>>
    val playlists: StateFlow<List<PlaylistSummary>>
    val onRepeat: StateFlow<List<TrackEntity>>
    val forgottenFavourites: StateFlow<List<TrackEntity>>
    val recentCollections: StateFlow<List<RecentCollection>>
    val followed: StateFlow<List<SpokenCollection>>
    val savedSpoken: StateFlow<List<SpokenItem>>
    fun openSpoken(url:String)
    fun playlistName(id: Long): Flow<String?>
    fun playlistItems(id: Long): Flow<List<PlaylistItem>>
    fun createPlaylist(name: String)
    fun renamePlaylist(id: Long,name: String)
    fun deletePlaylist(id: Long)
    fun removeFromPlaylist(id: Long,position: Int)
    fun unlike(track: TrackEntity)
}
