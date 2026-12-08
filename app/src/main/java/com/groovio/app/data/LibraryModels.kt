package com.groovio.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A song Groovio knows about. [mediaId] is "yt:<videoId>" or a local content:// URI. */
data class PlaylistSummary(val id: Long, val name: String, val trackCount: Int, val artworkUri: String? = null)
