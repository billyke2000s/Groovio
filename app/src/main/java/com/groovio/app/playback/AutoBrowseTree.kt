package com.groovio.app.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.groovio.app.data.TrackEntity
import com.groovio.app.data.TrackMapping

/**
 * What Android Auto (and other media browsers) can open in Groovio:
 * Liked songs, Recently played, Your music (downloads) and each saved playlist.
 */
object AutoBrowseTree {
    const val ROOT = "groovio:root"
    const val LIKED = "groovio:liked"
    const val RECENT = "groovio:recent"
    const val DOWNLOADS = "groovio:downloads"
    const val PLAYLISTS = "groovio:playlists"
    private const val PLAYLIST_PREFIX = "groovio:playlist:"

    fun playlistNode(id: Long) = "$PLAYLIST_PREFIX$id"
    fun playlistId(node: String): Long? = node.removePrefix(PLAYLIST_PREFIX).takeIf { node.startsWith(PLAYLIST_PREFIX) }?.toLongOrNull()

    fun root(): MediaItem = folder(ROOT, "Groovio", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    fun topLevel(): List<MediaItem> = listOf(
        folder(LIKED, "Liked songs", MediaMetadata.MEDIA_TYPE_PLAYLIST, playable = true),
        folder(RECENT, "Recently played", MediaMetadata.MEDIA_TYPE_PLAYLIST, playable = true),
        folder(DOWNLOADS, "Your music", MediaMetadata.MEDIA_TYPE_PLAYLIST, playable = true),
        folder(PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
    )

    fun playlist(id: Long, name: String, artwork: String?): MediaItem =
        folder(playlistNode(id), name, MediaMetadata.MEDIA_TYPE_PLAYLIST, playable = true, artwork = artwork)

    /** A playable song; its media id is the real Groovio id, so it plays like any other. */
    fun song(track: TrackEntity): MediaItem {
        val item = TrackMapping.toMediaItem(track)
        return item.buildUpon().setMediaMetadata(
            item.mediaMetadata.buildUpon().setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()
        ).build()
    }

    private fun folder(id: String, title: String, type: Int, playable: Boolean = false, artwork: String? = null) =
        MediaItem.Builder().setMediaId(id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(playable)
                .setMediaType(type).setArtworkUri(artwork?.let(Uri::parse)).build()
        ).build()

    /** Paging for browsers that ask for it. */
    fun <T> page(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0) return items
        val from = page.toLong() * pageSize
        if (from >= items.size) return emptyList()
        return items.subList(from.toInt(), minOf(items.size, (from + pageSize).toInt()))
    }
}
