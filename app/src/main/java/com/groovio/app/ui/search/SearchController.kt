package com.groovio.app.ui.search

import com.groovio.app.online.OnlineAlbum
import com.groovio.app.online.OnlineTrack
import com.groovio.app.online.SpotifyCollection
import com.groovio.app.online.SpotifyImporter
import com.groovio.app.online.YouTubeLinks
import com.groovio.app.online.SpotifyLinks
import com.groovio.app.online.YouTubeErrors
import com.groovio.app.online.YouTubeMusic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class SearchState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<OnlineTrack> = emptyList(),
    val albums: List<OnlineAlbum> = emptyList(),
    val playlists: List<OnlineAlbum> = emptyList(),
    /** Offline: matching music imported onto this phone (Music/Groovio). */
    val phone: List<com.groovio.app.data.TrackEntity> = emptyList(),
    /** Set when the query is a Spotify link that was read successfully. */
    val spotify: SpotifyCollection? = null,
    val error: String? = null,
)

@OptIn(FlowPreview::class)
class SearchController(
    private val youtube: YouTubeMusic,
    private val spotify: SpotifyImporter,
    private val scope: CoroutineScope,
    private val refresh: Flow<Unit>,
    private val isOffline: () -> Boolean,
    private val signedIn: () -> Boolean,
    private val offlineSearch: suspend (String) -> SearchState,
) {
    private val query = MutableStateFlow("")
    private val retryTick = MutableStateFlow(0)

    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()

    /** What's typed, updated immediately (searching is debounced). */
    val input: StateFlow<String> = query.asStateFlow()

    init {
        val debounced = query
            .map { it.trim() }
            .debounce(DEBOUNCE_MS)
            .distinctUntilChanged()
        scope.launch {
            combine(debounced, retryTick, refresh) { q, _, _ -> q }.collectLatest { q ->
                if (q.length < MIN_QUERY) {
                    _state.value = SearchState()
                    return@collectLatest
                }
                _state.value = _state.value.copy(query = q, loading = true, error = null)
                if (isOffline()) {
                    _state.value = offlineSearch(q)
                    return@collectLatest
                }
                val link = SpotifyLinks.findLink(q)
                val youtubeId = YouTubeLinks.videoId(q)
                val youtubePlaylist = YouTubeLinks.playlistId(q)
                _state.value = try {
                    if (link != null) {
                        val collection = withContext(Dispatchers.IO) { spotify.load(link) }
                        SearchState(query = q, spotify = collection)
                    } else if (youtubePlaylist != null) {
                        val playlist = withContext(Dispatchers.IO) { youtube.playlistById(youtubePlaylist) }
                        SearchState(query = q, playlists = listOf(playlist))
                    } else if (youtubeId != null) {
                        val track = withContext(Dispatchers.IO) { youtube.trackById(youtubeId) }
                        SearchState(query = q, results = listOf(track))
                    } else {
                        // All three run at once (they used to run one after another).
                        // Albums and playlists are bonus rows; their failure doesn't hide songs.
                        kotlinx.coroutines.coroutineScope {
                            val albums = async(Dispatchers.IO) {
                                runCatching { youtube.searchAlbums(q).take(8) }.getOrDefault(emptyList())
                            }
                            val playlists = async(Dispatchers.IO) {
                                runCatching { youtube.searchPlaylists(q).take(8) }.getOrDefault(emptyList())
                            }
                            val results = withContext(Dispatchers.IO) { youtube.searchSongs(q) }
                            SearchState(query = q, results = results, albums = albums.await(), playlists = playlists.await())
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SearchState(query = q, error = describe(e))
                }
            }
        }
    }

    fun onQueryChange(text: String) {
        query.value = text
    }

    fun retry() {
        retryTick.value++
    }

    private fun describe(e: Exception): String = YouTubeErrors.diagnose(e)?.let {
        YouTubeErrors.message(it, signedIn())
    } ?: when (e) {
        is IOException -> "Couldn't connect. Check your internet and try again."
        is IllegalArgumentException -> e.message ?: "Couldn't read that link."
        else -> "Search failed. Try again."
    }

    private companion object {
        const val DEBOUNCE_MS = 250L
        const val MIN_QUERY = 2
    }
}
