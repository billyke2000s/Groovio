package com.groovio.app.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.groovio.app.GroovioApplication
import com.groovio.app.online.OnlineAlbum
import com.groovio.app.online.OnlineTrack
import com.groovio.app.online.SpotifyCollection
import com.groovio.app.online.SpotifyImporter
import com.groovio.app.online.YouTubeLinks
import com.groovio.app.online.SpotifyLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import java.io.IOException

data class SearchState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<OnlineTrack> = emptyList(),
    val albums: List<OnlineAlbum> = emptyList(),
    val playlists: List<OnlineAlbum> = emptyList(),
    /** Set when the query is a Spotify link that was read successfully. */
    val spotify: SpotifyCollection? = null,
    val error: String? = null,
)

@OptIn(FlowPreview::class)
class SearchViewModel(app: Application) : AndroidViewModel(app) {

    private val youtube = (app as GroovioApplication).youtube
    private val spotify: SpotifyImporter = (app as GroovioApplication).spotify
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
        viewModelScope.launch {
            val app = getApplication<GroovioApplication>()
            combine(debounced, retryTick, app.settings.offlineOnly, app.connectivity.online, app.downloads.tracks) { q, _, _, _, _ -> q }.collectLatest { q ->
                if (q.length < MIN_QUERY) {
                    _state.value = SearchState()
                    return@collectLatest
                }
                _state.value = _state.value.copy(query = q, loading = true, error = null)
                val app = getApplication<GroovioApplication>()
                if (!app.connectivity.online.value || app.settings.offlineOnly.value) {
                    val tracks = app.downloads.tracks.value.filter { (it.title + " " + it.artist.orEmpty()).contains(q, true) }
                        .map { OnlineTrack(it.mediaId.removePrefix("yt:"), it.title, it.artist, null, it.artworkUri) }
                    _state.value = SearchState(query = q, results = tracks)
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
                        val results = withContext(Dispatchers.IO) { youtube.searchSongs(q) }
                        // Albums are a bonus row; a failure there shouldn't hide the songs.
                        val albums = withContext(Dispatchers.IO) {
                            runCatching { youtube.searchAlbums(q).take(8) }.getOrDefault(emptyList())
                        }
                        val playlists = withContext(Dispatchers.IO) {
                            runCatching { youtube.searchPlaylists(q).take(8) }.getOrDefault(emptyList())
                        }
                        SearchState(query = q, results = results, albums = albums, playlists = playlists)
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

    private fun describe(e: Exception): String = when (e) {
        is ReCaptchaException, is SignInConfirmNotBotException ->
            "YouTube is blocking this network right now. Try again later or switch network."
        is IOException -> "Couldn't connect. Check your internet and try again."
        is IllegalArgumentException -> e.message ?: "Couldn't read that link."
        else -> "Search failed. Try again."
    }

    private companion object {
        const val DEBOUNCE_MS = 250L
        const val MIN_QUERY = 2
    }
}
