package com.groovio.app.ui.home

import com.groovio.app.data.RecentCollection
import com.groovio.app.data.TrackEntity

/** What Home may show while offline: only things with at least one playable song. */
object OfflineHome {
    fun playable(mediaId: String, downloaded: Set<String>): Boolean =
        mediaId in downloaded || mediaId.startsWith("content://") || mediaId.startsWith("file://")

    fun tracks(tracks: List<TrackEntity>, downloaded: Set<String>): List<TrackEntity> =
        tracks.filter { playable(it.mediaId, downloaded) }

    /** Saved playlists stay (their songs load live); snapshots need a playable song. */
    fun collections(items: List<RecentCollection>, downloaded: Set<String>): List<RecentCollection> =
        items.filter { c -> c.playlistId != null || c.tracks.any { playable(it.mediaId, downloaded) } }

    fun mixes(items: List<PersonalMix>, downloaded: Set<String>): List<PersonalMix> =
        items.filter { mix -> mix.tracks.any { "yt:${it.id}" in downloaded } }
}
