package com.groovio.app.online

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.ConcurrentHashMap

/** A song found online. [id] is the YouTube video id. */
data class OnlineTrack(
    val id: String,
    val title: String,
    val artist: String?,
    val durationMs: Long?,
    val thumbnailUrl: String?,
)

/** An album or playlist on YouTube Music. */
data class OnlineAlbum(
    val url: String,
    val title: String,
    val artist: String?,
    val thumbnailUrl: String?,
    val kind: String = "Album",
)

data class ArtistPage(
    val name: String,
    val songs: List<OnlineTrack>,
    val albums: List<OnlineAlbum>,
    /** Artist photo from YouTube Music, when found. */
    val imageUrl: String? = null,
    val subscribers: Long? = null,
)

/** A resolved, directly playable audio URL. */
data class ResolvedAudio(
    val url: String,
    val codec: String?,
    val bitrate: Int,
    /** Extra request headers the stream host requires. */
    val headers: Map<String, String>,
    val resolvedAtMs: Long,
)

/**
 * YouTube Music search and audio resolution, entirely on-device via NewPipe Extractor.
 * Every function blocks on network I/O: call from a background thread.
 */
class YouTubeMusic(
    private val clock: () -> Long = System::currentTimeMillis,
    /** Settings → Audio quality → Data saver. */
    private val dataSaver: () -> Boolean = { false },
    private val onlineAllowed: () -> Boolean = { true },
    /** Optional YouTube sign-in: request headers for the account, or null when signed out. */
    private val auth: (origin: String) -> Map<String, String>? = { null },
) {

    private fun requireOnline() { if (!onlineAllowed()) throw java.io.IOException("Offline mode is enabled") }

    private val service = ServiceList.YouTube
    private val cache = ConcurrentHashMap<String, ResolvedAudio>()
    // Signed URLs rejected by the media host cannot be retried unchanged.
    // This is used only by the spoken-content fallback; music is untouched.
    private val rejectedSpokenUrls = ConcurrentHashMap<String, MutableSet<String>>()
    private val spokenProbe = StreamProbe()
    // Only local codec/decoder failures affect this preference, never an access denial.
    private val failedCodecs = ConcurrentHashMap<String, MutableSet<StreamSelector.Family>>()


    /** Songs only (YouTube Music "songs" filter), so videos, covers and uploads rank lower. */
    fun searchSpokenCollections(query: String): List<OnlineAlbum> {
        requireOnline()
        val extractor = service.getSearchExtractor(query, listOf(YoutubeSearchQueryHandlerFactory.PLAYLISTS), "")
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<PlaylistInfoItem>().map {
            OnlineAlbum(it.url, it.name, it.uploaderName, bestImage(it.thumbnails), "Playlist")
        }
    }

    fun searchSpoken(query: String): List<OnlineTrack> {
        requireOnline()
        val extractor = service.getSearchExtractor(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<StreamInfoItem>().mapNotNull(::toTrack)
    }

    /** Look up a pasted video directly, preserving its real title and artwork. */
    fun trackById(videoId: String): OnlineTrack {
        requireOnline()
        val info = StreamInfo.getInfo(service, service.streamLHFactory.fromId(videoId).url)
        return OnlineTrack(
            id = videoId,
            title = info.name,
            artist = info.uploaderName?.removeSuffix(" - Topic")?.takeIf { it.isNotBlank() },
            durationMs = info.duration.takeIf { it > 0 }?.times(1000),
            thumbnailUrl = bestImage(info.thumbnails),
        )
    }

    fun searchSongs(query: String): List<OnlineTrack> {
        requireOnline()
        val extractor = service.getSearchExtractor(
            query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS), "",
        )
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull(::toTrack)
    }

    fun searchAlbums(query: String): List<OnlineAlbum> {
        requireOnline()
        val extractor = service.getSearchExtractor(
            query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS), "",
        )
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<PlaylistInfoItem>()
            .map {
                OnlineAlbum(
                    url = it.url,
                    title = it.name,
                    artist = it.uploaderName?.removeSuffix(" - Topic")?.takeIf { a -> a.isNotBlank() },
                    thumbnailUrl = bestImage(it.thumbnails),
                )
            }
    }

    fun searchPlaylists(query: String): List<OnlineAlbum> {
        requireOnline()
        val extractor = service.getSearchExtractor(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS), "")
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<PlaylistInfoItem>().map {
            OnlineAlbum(it.url, it.name, it.uploaderName, bestImage(it.thumbnails), "Playlist")
        }
    }

    /** Name and cover of a pasted playlist link, so it opens like a searched playlist. */
    fun playlistById(listId: String): OnlineAlbum {
        requireOnline()
        val url = "https://www.youtube.com/playlist?list=$listId"
        val info = PlaylistInfo.getInfo(service, url)
        return OnlineAlbum(url, info.name, info.uploaderName, bestImage(info.thumbnails), "Playlist")
    }

    /** Full collection in order. Do not silently download just its first page. */
    fun albumTracks(album: OnlineAlbum): List<OnlineTrack> {
        requireOnline()
        val info = PlaylistInfo.getInfo(service, album.url)
        val items = info.relatedItems.filterIsInstance<StreamInfoItem>().toMutableList()
        var next = info.nextPage
        val seenPages = mutableSetOf<String>()
        var pages = 0
        while (org.schabi.newpipe.extractor.Page.isValid(next)) {
            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("Cancelled")
            require(++pages <= 50 && items.size < 5000) { "This playlist is too large; try a smaller playlist." }
            val key = next.url.orEmpty() + next.id.orEmpty() + next.ids.orEmpty().joinToString()
            require(seenPages.add(key)) { "Playlist returned a repeated page. Try again later." }
            val page = PlaylistInfo.getMoreItems(service, album.url, next)
            items.addAll(page.items)
            next = page.nextPage
        }
        return items.mapNotNull(::toTrack).map { t ->
            t.copy(artist = t.artist ?: album.artist, thumbnailUrl = if (album.kind == "Album") album.thumbnailUrl ?: t.thumbnailUrl else t.thumbnailUrl)
        }
    }

    /** Top songs and albums by an artist (YouTube Music search, filtered to that artist). */
    fun artist(name: String): ArtistPage {
        requireOnline()
        // The artist entry gives the photo; a failure there must not hide songs/albums.
        val channel = runCatching {
            val extractor = service.getSearchExtractor(
                name, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS), "",
            )
            extractor.fetchPage()
            extractor.initialPage.items.filterIsInstance<ChannelInfoItem>()
                .firstOrNull { sameArtist(name, it.name) }
        }.getOrNull()
        return ArtistPage(
            name = channel?.name ?: name,
            songs = searchSongs(name).filter { sameArtist(name, it.artist) }.take(10),
            albums = searchAlbums(name).filter { sameArtist(name, it.artist) }.take(12),
            imageUrl = channel?.thumbnails?.let(::bestImage)?.let { largeArtwork(it, 900) },
            subscribers = channel?.subscriberCount?.takeIf { it > 0 },
        )
    }

    private val relatedCache = ConcurrentHashMap<String, List<OnlineTrack>>()

    /** Songs YouTube suggests after [videoId] (its "up next" list), song-length only. */
    fun related(videoId: String): List<OnlineTrack> = relatedCache.getOrPut(videoId) {
        requireOnline()
        val info = StreamInfo.getInfo(service, service.streamLHFactory.fromId(videoId).url)
        info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration in 60..900 }
            .mapNotNull(::toTrack)
            .filter { it.id != videoId }
            .distinctBy { it.id }
            .take(20)
    }

    /** The Discord bot's way of getting audio (TV / Android VR clients), on the phone. */
    private val innertube = InnertubeAudio(clock = clock, auth = auth)

    fun resolve(videoId: String, spoken: Boolean = false): ResolvedAudio {
        requireOnline()
        val saver = dataSaver()
        val key = if (spoken) "$videoId|spoken|$saver" else if (saver) "$videoId|saver" else videoId
        cache[key]?.let { if (clock() - it.resolvedAtMs < URL_TTL_MS) return it }
        if (spoken) return resolveSpoken(videoId, saver, key)
        val excluded = failedCodecs[videoId]?.toSet().orEmpty()
        val first = runCatching { innertube.resolve(videoId, saver, excluded) }
        first.getOrNull()?.let { cache[key] = it; return it }
        return try {
            resolveWithNewPipe(videoId, saver, excluded).also { cache[key] = it }
        } catch (e: Exception) {
            first.exceptionOrNull()?.let { e.addSuppressed(it) }
            throw e
        }
    }

    /** An actual 403/404 during playback marks this signed URL unusable for the next retry. */
    fun rejectSpokenSource(videoId: String) {
        val rejected = rejectedSpokenUrls.getOrPut(videoId) { ConcurrentHashMap.newKeySet<String>() }
        for (key in listOf("$videoId|spoken|true", "$videoId|spoken|false")) {
            cache.remove(key)?.let { rejected.add(it.url) }
        }
        // Avoid retaining long-lived per-recording URL sets forever.
        if (rejectedSpokenUrls.size > 80) rejectedSpokenUrls.clear()
    }

    /** For spoken recordings, test actual CDN byte ranges and switch source if one is rejected. */
    private fun resolveSpoken(videoId: String, saver: Boolean, key: String): ResolvedAudio {
        val rejected = rejectedSpokenUrls.getOrPut(videoId) { ConcurrentHashMap.newKeySet<String>() }
        val selector = SpokenSourceSelector(spokenProbe::verify, rejected)
        fun accept(candidate: ResolvedAudio): ResolvedAudio? =
            selector.tryCandidate(candidate)?.also { cache[key] = it }

        // Do not trust the initial extractor result: a valid API response can carry
        // a CDN URL that returns HTTP 403, especially for long recordings.
        for (client in InnertubeAudio.CLIENTS) {
            val candidate = runCatching { innertube.resolveWith(client, videoId, saver) }.getOrNull() ?: continue
            accept(candidate)?.let { return it }
        }
        // Optional sign-in: one signed-in TV request, only when the user has signed in.
        if (innertube.canSignIn) {
            runCatching { innertube.resolveWith(InnertubeAudio.TV, videoId, saver, signedIn = true) }
                .getOrNull()?.let { accept(it)?.let { selected -> return selected } }
        }

        // NewPipe may offer other audio bitrates/codecs or an older muxed file.
        // Try up to five audio-only variants before resorting to a small muxed file.
        val info = runCatching {
            StreamInfo.getInfo(service, service.streamLHFactory.fromId(videoId).url)
        }.getOrNull()
        if (info != null) {
            val remaining = info.audioStreams.map {
                AudioCandidate(
                    url = if (it.isUrl) it.content else "",
                    codec = it.codec,
                    bitrate = if (it.averageBitrate > 0) it.averageBitrate else it.bitrate,
                    progressive = it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP,
                    originalTrack = it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL,
                )
            }.toMutableList()
            repeat(5) {
                val next = StreamSelector.choose(remaining, saver) ?: return@repeat
                remaining.remove(next)
                accept(resolvedFromNewPipe(next.url, next.codec, next.bitrate))?.let { return it }
            }
            val muxed = info.videoStreams.map {
                MuxedAudioFallback.Candidate(
                    url = if (it.isUrl) it.content else "",
                    resolution = it.resolution,
                    progressive = it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP,
                )
            }.toMutableList()
            repeat(3) {
                val next = MuxedAudioFallback.choose(muxed) ?: return@repeat
                muxed.remove(next)
                accept(resolvedFromNewPipe(next.url, null, 0))?.let { return it }
            }
        }
        // Final client-side alternative: the native Android player API may
        // offer a playable audio stream or a small progressive MP4 when the
        // TV/VR and NewPipe streams are rejected. Verify both byte ranges.
        runCatching { innertube.resolveWith(InnertubeAudio.ANDROID, videoId, saver) }
            .getOrNull()?.let { accept(it)?.let { selected -> return selected } }
        runCatching { innertube.resolveWith(InnertubeAudio.ANDROID, videoId, saver, muxedOnly = true) }
            .getOrNull()?.let { accept(it)?.let { selected -> return selected } }
        throw SpokenSourceRejectedException(selector.lastHttpCode)
    }

    private fun resolvedFromNewPipe(url: String, codec: String?, bitrate: Int): ResolvedAudio {
        val userAgent = (com.groovio.app.online.StreamUserAgents.forNewPipeUrl(url) ?: NewPipeDownloader.USER_AGENT)
        return ResolvedAudio(url, codec, bitrate, mapOf("User-Agent" to userAgent), clock())
    }

    private fun resolveWithNewPipe(videoId: String, saver: Boolean,
                                   excluded: Set<StreamSelector.Family> = emptySet()): ResolvedAudio {
        val url = service.streamLHFactory.fromId(videoId).url
        val info = StreamInfo.getInfo(service, url)
        val chosen = StreamSelector.choose(
            info.audioStreams.map {
                AudioCandidate(
                    url = if (it.isUrl) it.content else "",
                    codec = it.codec,
                    bitrate = if (it.averageBitrate > 0) it.averageBitrate else it.bitrate,
                    progressive = it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP,
                    originalTrack = it.audioTrackType == null ||
                        it.audioTrackType == AudioTrackType.ORIGINAL,
                )
            }, saver, excluded,
        )
        // Some long recordings have no separate audio representation at all.
        // NewPipe lists progressive video+audio files in videoStreams. Only use
        // these if audio-only is genuinely absent; the service disables the
        // video track so Groovio never starts a video renderer.
        val muxed = if (chosen == null) MuxedAudioFallback.choose(info.videoStreams.map {
            MuxedAudioFallback.Candidate(
                url = if (it.isUrl) it.content else "",
                resolution = it.resolution,
                progressive = it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP,
            )
        }) else null
        val streamUrl = chosen?.url ?: muxed?.url ?: throw NoPlayableAudioException(videoId)
        // Each YouTube client's stream URLs expect that client's user agent.
        val userAgent = com.groovio.app.online.StreamUserAgents.forNewPipeUrl(streamUrl)
        val headers = userAgent?.let { mapOf("User-Agent" to it) } ?: emptyMap()
        // A muxed stream's actual audio codec is measured by Media3, not guessed.
        return ResolvedAudio(streamUrl, chosen?.codec, chosen?.bitrate ?: 0, headers, clock())
    }

    /** Forget a cached URL, e.g. after the host rejected it as expired. */
    /** Forget all cached stream URLs (e.g. after changing audio quality). */
    fun clearCache() {
        cache.clear()
        failedCodecs.clear()
    }

    /** Prefer another compatible direct-file codec after a local decoder error. */
    fun avoidFailedCodec(videoId: String) {
        val source = cache[videoId] ?: cache["$videoId|saver"] ?: return
        val family = StreamSelector.family(source.codec)
        if (family == StreamSelector.Family.OTHER) return
        if (failedCodecs.size > 100) failedCodecs.clear()
        failedCodecs.getOrPut(videoId) { ConcurrentHashMap.newKeySet<StreamSelector.Family>() }.add(family)
    }

    fun invalidate(videoId: String) {
        cache.remove(videoId)
        cache.remove("$videoId|saver")
        cache.remove("$videoId|spoken|false")
        cache.remove("$videoId|spoken|true")
    }

    private fun toTrack(item: StreamInfoItem): OnlineTrack? {
        val id = try {
            service.streamLHFactory.fromUrl(item.url).id
        } catch (_: Exception) {
            return null
        }
        return OnlineTrack(
            id = id,
            title = item.name,
            artist = item.uploaderName?.removeSuffix(" - Topic")?.takeIf { it.isNotBlank() },
            durationMs = item.duration.takeIf { it > 0 }?.times(1000),
            thumbnailUrl = bestImage(item.thumbnails),
        )
    }

    companion object {
        /** YouTube stream URLs last about six hours; refresh well before that. */
        const val URL_TTL_MS = 4 * 60 * 60 * 1000L

        /** "Daft Punk" vs "Daft Punk, Pharrell Williams": loose, accent/case-insensitive. */
        fun sameArtist(wanted: String, actual: String?): Boolean {
            val a = TrackMatcher.compact(actual)
            if (a.isEmpty()) return false
            return wanted.split(',').map { TrackMatcher.compact(it) }.filter { it.isNotEmpty() }
                .any { w -> a == w || a.startsWith(w) || w.startsWith(a) }
        }

        fun bestImage(images: List<Image>): String? =
            images.maxByOrNull { it.height }?.url?.let(::largeArtwork)

        private val googleSize = Regex("=w\\d+-h\\d+")

        /**
         * YouTube Music returns 120px song art; Google's image server can serve the same
         * image larger by changing the size parameter (e.g. "=w120-h120-l90-rj").
         */
        fun largeArtwork(url: String, size: Int = 544): String =
            if (url.contains("googleusercontent.com")) url.replaceFirst(googleSize, "=w$size-h$size")
            else url
    }
}

class NoPlayableAudioException(videoId: String) :
    Exception("No playable audio stream for $videoId")
