package com.groovio.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.flow.first
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.groovio.app.GroovioApplication
import com.groovio.app.MainActivity
import com.groovio.app.data.LibraryRepository
import com.groovio.app.data.TrackMapping
import com.groovio.app.online.OnlineMedia
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** A media *library* service, so Android Auto and other browsers can open Groovio's music. */
class GroovioPlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: GroovioApplication
    private val library: LibraryRepository get() = app.library

    /** Videos already retried once after an HTTP error, to avoid retry loops. */
    private val recovery = RecoveryPolicy()

    /** The item whose play has been recorded in history, reset on every transition. */
    private var recordedMediaId: String? = null
    private var saveJob: Job? = null
    private var nextPreparation: Job? = null
    private var preparedNextId: String? = null

    /** Speculation only fills the next URL's cache. It never touches the active item/player. */
    private fun prepareNext(player: Player) {
        if (!app.settings.prepareNext.value || app.settings.offlineOnly.value || app.settings.dataSaver.value ||
            !player.isPlaying || player.playbackState != Player.STATE_READY || !player.hasNextMediaItem()) return
        val next = player.getMediaItemAt(player.nextMediaItemIndex)
        val id = OnlineMedia.youtubeId(next.localConfiguration?.uri?.toString()) ?: return
        if (id == preparedNextId || app.downloads.localFile(next.mediaId) != null) return
        preparedNextId = id
        nextPreparation?.cancel()
        nextPreparation = scope.launch {
            try { kotlinx.coroutines.withTimeout(8000) { withContext(Dispatchers.IO) { app.youtube.resolve(id) } } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* Playback resolves normally when the item is actually needed. */ }
        }
    }
    private val equalizer = SessionEffects()
    private val normalisation = SessionEffects(::createNormalisation)
    private fun updateEffects(sessionId: Int) {
        val eq = equalizer.apply(sessionId, app.settings.equalizerEnabled.value, app.settings.equalizerBands.value)
        val normal = normalisation.apply(sessionId, app.settings.normalise.value, emptyList())?.replace("Equaliser", "Normalisation")
        app.effectStatus.value = listOfNotNull(eq, normal).joinToString(" ").ifBlank { null }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        app = application as GroovioApplication
        val youtube = app.youtube

        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        // Streamed (http) audio goes through a size-limited cache so replays and seeking
        // back don't download again. Local files bypass it (DefaultDataSource routes them).
        val cached = androidx.media3.datasource.cache.CacheDataSource.Factory()
            .setCache(AudioCache.get(this))
            .setUpstreamDataSourceFactory(http)
            .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // groovio://youtube/<id> is turned into the real stream URL on the loader
        // thread (never the main thread) right before data is read.
        val dataSource = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, cached)) { spec ->
            val id = OnlineMedia.youtubeId(spec.uri.toString()) ?: return@Factory spec
            app.downloads.localFile("yt:$id")?.let { local ->
                return@Factory spec.withUri(Uri.fromFile(local))
            }
            if (app.settings.offlineOnly.value) throw IOException("Song is not downloaded")
            val audio = try {
                youtube.resolve(id, spoken = app.spoken.contains("yt:$id"))
            } catch (e: Exception) {
                throw IOException("Couldn't load audio for $id", e)
            }
            spec.buildUpon()
                .setUri(Uri.parse(audio.url))
                .setHttpRequestHeaders(spec.httpRequestHeaders + audio.headers)
                // Stable key per video+format; null falls back to the (signed) URL.
                .setKey(AudioCache.key(id, audio.url))
                .build()
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            // true = request/abandon audio focus and duck/pause for calls and other apps.
            .setAudioAttributes(audioAttributes, true)
            // Pause when headphones are unplugged or Bluetooth audio disconnects.
            .setHandleAudioBecomingNoisy(true)
            .build()
        // Groovio's primary session is audio-only. A rare muxed fallback may
        // contain video bytes, but must never enable video rendering/decoding.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()

        // Let the system / equalizer apps attach to Groovio's audio (Settings → Equalizer).
        app.audioSessionId = player.audioSessionId
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        )

        scope.launch {
            kotlinx.coroutines.flow.combine(app.settings.equalizerEnabled, app.settings.equalizerBands, app.settings.normalise) { _, _, _ -> Unit }
                .collect { updateEffects(player.audioSessionId) }
        }
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                app.audioSessionId = audioSessionId
                updateEffects(audioSessionId)
            }

            // Autoplay: when the queue runs out, continue with similar songs.
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && app.settings.autoplay.value && !app.settings.offlineOnly.value) autoplay(player)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Sleep timer "end of this song": stop as the next one starts.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && app.sleepTimer.consumeEndOfTrack()) player.pause()
                nextPreparation?.cancel(); preparedNextId = null
                recovery.transition()
                player.setPlaybackSpeed(if (mediaItem?.mediaId?.let(app.spoken::contains) == true) app.settings.spokenSpeed.value else 1f)
                recordedMediaId = null
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                oldPosition.mediaItem?.mediaId?.takeIf(app.spoken::contains)?.let { id ->
                    app.spoken.progress(id, oldPosition.positionMs)
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    val md = player.mediaMetadata
                    com.groovio.app.widget.PlayerWidget.update(this@GroovioPlaybackService,
                        md.title?.toString(), (md.artist ?: md.albumArtist)?.toString(), player.isPlaying, md.artworkData)
                }
                if (player.isPlaying) recovery.started()
                recordPlayIfStarted(player)
                prepareNext(player)
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && !player.isPlaying) {
                    // A user may close the app immediately after pausing a long audiobook.
                    saveNow(player)
                } else if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                    )
                ) {
                    scheduleSave(player)
                }
            }

            // An expired or rejected stream URL: resolve it again once and resume.
            override fun onPlayerError(error: PlaybackException) {
                val uri = player.currentMediaItem?.localConfiguration?.uri?.toString()
                val id = OnlineMedia.youtubeId(uri)
                val transient = error.errorCode in setOf(
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                )
                val wantsPlay = player.playWhenReady
                // The direct CDN URL (not the original YouTube ID) may be 403/404.
                // On retry, do not hand the same rejected signed URL back to Media3.
                if (id != null && app.spoken.contains("yt:$id")) {
                    val httpStatus = generateSequence<Throwable>(error) { it.cause }
                        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                        .firstOrNull()?.responseCode
                    if (httpStatus in setOf(403, 404, 410, 416)) youtube.rejectSpokenSource(id)
                }
                if (id != null && !app.settings.offlineOnly.value && recovery.retry(id, transient, wantsPlay)) {
                    youtube.invalidate(id)
                    player.prepare()
                    player.playWhenReady = wantsPlay
                } else {
                    // Only a network-wide refusal (bot check, rate limit) stops skipping;
                    // a private, removed or age-restricted song is an individual failure.
                    val blocked = com.groovio.app.online.YouTubeErrors.diagnose(error)?.problem?.networkWide == true
                    val disconnected = !app.connectivity.online.value && error.errorCode in setOf(
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                    )
                    // Media3 often wraps an unavailable YouTube source as a generic IOException.
                    // After one permitted retry, skip individual playback failures, not a
                    // network-wide block/disconnection. Cap consecutive skips to queue size.
                    if (recovery.skip(!blocked && !disconnected, app.settings.skipFailed.value, wantsPlay,
                            player.hasNextMediaItem(), player.mediaItemCount)) {
                        app.playbackNotice.value = "Skipped failed track: ${player.mediaMetadata.title}"
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.playWhenReady = wantsPlay
                    }
                }
            }
        })

        val activityIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, activityIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Groovio's own mark in the status bar instead of Media3's generic note.
        setMediaNotificationProvider(
            androidx.media3.session.DefaultMediaNotificationProvider.Builder(this).build()
                .apply { setSmallIcon(com.groovio.app.R.drawable.ic_stat_groovio) }
        )
        session = MediaLibrarySession.Builder(this, player, SessionCallback())
            .setSessionActivity(pendingIntent)
            .build()

        restoreQueue(player)
        // Timed sleep: the service owns it, so it still stops music with the app closed.
        scope.launch {
            app.sleepTimer.state.collectLatest { timer ->
                if (timer?.endsAtMs == null) return@collectLatest
                delay(app.sleepTimer.remainingMs() ?: return@collectLatest)
                player.pause()
                app.sleepTimer.clear()
            }
        }
        scope.launch { library.trimHistory() }
        // Optional fade between songs (off by default). Music only: spoken audio is never faded.
        scope.launch {
            app.settings.fadeSongs.collectLatest { on ->
                if (!on) { player.volume = 1f; return@collectLatest }
                while (true) {
                    val spoken = player.currentMediaItem?.mediaId?.let(app.spoken::contains) == true
                    player.volume = if (!player.isPlaying || spoken) 1f else SongFade.volume(
                        player.currentPosition, player.duration.takeIf { it != C.TIME_UNSET && it > 0 })
                    delay(if (player.isPlaying) 100 else 500)
                }
            }
        }
        scope.launch {
            while (true) {
                delay(5_000)
                if (player.isPlaying) saveNow(player)
            }
        }
        scope.launch {
            app.settings.offlineOnly.collect { offline ->
                if (offline && player.currentMediaItem?.mediaId?.startsWith("yt:") == true) {
                    val item = player.currentMediaItem ?: return@collect
                    val resume = player.playWhenReady
                    player.stop()
                    if (app.downloads.localFile(item.mediaId) != null) {
                        player.prepare(); player.playWhenReady = resume
                    } else {
                        player.pause()
                        app.playbackNotice.value = "Offline mode is on. Your saved music is waiting in Downloads."
                    }
                }
            }
        }
    }

    private var autoplayJob: Job? = null

    /** Appends YouTube's related songs for the last online song and keeps playing. */
    private fun autoplay(player: Player) {
        if (autoplayJob?.isActive == true || player.hasNextMediaItem() || player.currentMediaItem?.mediaId?.let(app.spoken::contains) == true) return
        val lastId = OnlineMedia.youtubeId(player.currentMediaItem?.localConfiguration?.uri?.toString()) ?: return
        val queued = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
        autoplayJob = scope.launch {
            val related = runCatching {
                withContext(Dispatchers.IO) { app.youtube.related(lastId) }
            }.getOrDefault(emptyList())
                .filter { "yt:${it.id}" !in queued }
                .take(10)
            if (related.isEmpty() || player.playbackState != Player.STATE_ENDED || !player.playWhenReady ||
                player.currentMediaItem?.mediaId != "yt:$lastId" || app.settings.offlineOnly.value) return@launch
            player.addMediaItems(related.map(OnlineMedia::mediaItem))
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        }
    }

    /** Restores the last queue (paused) if nothing has been queued yet. */
    private fun restoreQueue(player: Player) {
        scope.launch {
            val saved = runCatching { library.loadQueue() }.getOrNull() ?: return@launch
            if (player.mediaItemCount > 0) return@launch
            player.setMediaItems(saved.items, saved.index, saved.positionMs)
            player.shuffleModeEnabled = saved.shuffle
            player.repeatMode = saved.repeatMode
            // Not prepared: nothing loads (or hits the network) until the user presses play.
        }
    }

    /** History counts a song once it actually starts playing. */
    private fun recordPlayIfStarted(player: Player) {
        if (!player.isPlaying) return
        val item = player.currentMediaItem ?: return
        if (item.mediaId == recordedMediaId) return
        val track = TrackMapping.fromMediaItem(item) ?: return
        recordedMediaId = item.mediaId
        if (app.spoken.contains(item.mediaId)) return
        app.appScope.launch { runCatching { library.recordPlay(track) } }
    }

    /** Saves queue and position at most once a second while things change. */
    private fun scheduleSave(player: Player) {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1_000)
            saveNow(player)
        }
    }

    private fun saveNow(player: Player) {
        player.currentMediaItem?.mediaId?.takeIf(app.spoken::contains)?.let { id ->
            val complete = player.duration > 0 && player.duration - player.currentPosition < 5000
            app.spoken.progress(id, if (complete) 0 else player.currentPosition)
        }
        val items = (0 until player.mediaItemCount).map(player::getMediaItemAt)
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val shuffle = player.shuffleModeEnabled
        val repeat = player.repeatMode
        app.appScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            runCatching { library.saveQueue(items, index, position, shuffle, repeat) }
        }
    }

    /** The last list a browser (e.g. Android Auto) opened, so tapping a song plays the list from it. */
    @Volatile private var lastBrowsed: List<MediaItem> = emptyList()

    private suspend fun children(parentId: String): List<MediaItem>? = when (parentId) {
        AutoBrowseTree.ROOT -> AutoBrowseTree.topLevel()
        AutoBrowseTree.LIKED -> library.favourites.first().map(AutoBrowseTree::song)
        AutoBrowseTree.RECENT -> library.recent(50).first().map(AutoBrowseTree::song)
        AutoBrowseTree.DOWNLOADS -> app.downloads.tracks.value.map(AutoBrowseTree::song)
        AutoBrowseTree.PLAYLISTS -> library.playlists.first().map { AutoBrowseTree.playlist(it.id, it.name, it.artworkUri) }
        else -> AutoBrowseTree.playlistId(parentId)?.let { id ->
            library.playlistItems(id).first().map { AutoBrowseTree.song(it.track) }
        }
    }

    @OptIn(UnstableApi::class)
    private inner class SessionCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(AutoBrowseTree.root(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            scope.launch {
                val items = runCatching { children(parentId) }.getOrNull()
                if (items == null) {
                    result.set(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
                } else {
                    if (items.any { it.mediaMetadata.isPlayable == true && it.mediaMetadata.isBrowsable != true }) lastBrowsed = items
                    result.set(LibraryResult.ofItemList(ImmutableList.copyOf(AutoBrowseTree.page(items, page, pageSize)), params))
                }
            }
            return result
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val known = (AutoBrowseTree.topLevel() + lastBrowsed).firstOrNull { it.mediaId == mediaId }
            return Futures.immediateFuture(
                if (known != null) LibraryResult.ofItem(known, null) else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            )
        }

        // A browser plays one tapped song or a whole folder: expand it into a queue.
        @OptIn(UnstableApi::class)
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            // Groovio's own screens already send the full queue; only expand for other apps.
            val single = mediaItems.singleOrNull()?.takeIf { controller.packageName != packageName }
            if (single == null) {
                return Futures.immediateFuture(MediaItemsWithStartPosition(
                    mediaItems.map(TrackMapping::withUri), startIndex, startPositionMs))
            }
            val result = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                // Voice: "play <song> on Groovio" arrives as a search query, not an id.
                single.requestMetadata.searchQuery?.takeIf { it.isNotBlank() && single.mediaId.isBlank() }?.let { query ->
                    val found = runCatching {
                        withContext(Dispatchers.IO) { app.youtube.searchSongs(query).take(20) }
                    }.getOrDefault(emptyList())
                    if (found.isNotEmpty()) {
                        result.set(MediaItemsWithStartPosition(found.map(OnlineMedia::mediaItem), 0, 0))
                        return@launch
                    }
                }
                val folder = runCatching { children(single.mediaId) }.getOrNull()
                    ?.filter { it.mediaMetadata.isBrowsable != true }
                val browsedIndex = lastBrowsed.indexOfFirst { it.mediaId == single.mediaId }
                result.set(when {
                    !folder.isNullOrEmpty() -> MediaItemsWithStartPosition(folder.map(TrackMapping::withUri), 0, 0)
                    browsedIndex >= 0 -> MediaItemsWithStartPosition(lastBrowsed.map(TrackMapping::withUri), browsedIndex, startPositionMs)
                    else -> MediaItemsWithStartPosition(listOf(TrackMapping.withUri(single)), 0, startPositionMs)
                })
            }
            return result
        }

        // Bluetooth, car and other controllers send items without URIs; rebuild them.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map(TrackMapping::withUri).toMutableList())

        // Android's "resume playback" card: offer the saved queue.
        @OptIn(UnstableApi::class)
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                val saved = runCatching { library.loadQueue() }.getOrNull()
                if (saved == null) {
                    result.setException(UnsupportedOperationException("Nothing to resume"))
                } else {
                    result.set(MediaItemsWithStartPosition(saved.items, saved.index, saved.positionMs))
                }
            }
            return result
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        app.sleepTimer.clear()
        session?.player?.let { p ->
            sendBroadcast(
                Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, (p as? ExoPlayer)?.audioSessionId ?: 0)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            )
        }
        session?.run {
            saveNow(player)
            player.release()
            release()
        }
        equalizer.close()
        normalisation.close()
        session = null
        scope.cancel()
        super.onDestroy()
    }
}
