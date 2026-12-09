package com.groovio.app.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.groovio.windowsfull.ResolvedRecording
import kotlinx.coroutines.flow.first
import com.groovio.app.GroovioApplication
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

/** Direct desktop playback coordinator. Retains original queue, history, recovery and sleep logic. */
class WindowsPlayback(private val app: GroovioApplication) : AutoCloseable {
    lateinit var player: ExoPlayer
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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
    private fun updateEffects() {
        player.setSessionEqualizer(app.settings.equalizerBands.value.takeIf { app.settings.equalizerEnabled.value })
        player.setSessionNormalisation(app.settings.normalise.value)
        app.effectStatus.value = null
    }

    fun start(): ExoPlayer {
        check(javax.swing.SwingUtilities.isEventDispatchThread())
        val youtube = app.youtube
        val player = ExoPlayer.direct(app) { uri ->
            val id = OnlineMedia.youtubeId(uri)
            if (id == null) ResolvedRecording(uri)
            else {
                val local = app.downloads.localFile("yt:$id")
                if (local != null) ResolvedRecording(local.toURI().toASCIIString())
                else {
                    if (app.settings.offlineOnly.value) throw IOException("Song is not downloaded")
                    val audio = try { youtube.resolve(id, spoken = app.spoken.contains("yt:$id")) }
                    catch (e: Exception) { throw IOException("Couldn't load audio",e) }
                    ResolvedRecording(audio.url,audio.headers)
                }
            }
        }
        this.player = player
        app.audioSessionId = player.audioSessionId
        updateEffects()
        scope.launch {
            kotlinx.coroutines.flow.combine(app.settings.equalizerEnabled, app.settings.equalizerBands, app.settings.normalise) { _, _, _ -> Unit }
                .collect { updateEffects() }
        }
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                app.audioSessionId = audioSessionId
                updateEffects()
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
        return player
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

    override fun close() {
        check(javax.swing.SwingUtilities.isEventDispatchThread())
        app.sleepTimer.clear()
        if (::player.isInitialized) {
            saveNow(player)
            player.release()
        }
        scope.cancel()
    }
}
