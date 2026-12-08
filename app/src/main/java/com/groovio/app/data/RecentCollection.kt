package com.groovio.app.data

/** Collection context is independent from the per-song events used by recommendations. */
data class RecentCollection(
    val id: String,
    val title: String,
    val kind: String,
    val artworkUri: String?,
    val tracks: List<TrackEntity>,
    val playlistId: Long? = null,
    val source: String? = null,
    val playedAt: Long = System.currentTimeMillis(),
)

