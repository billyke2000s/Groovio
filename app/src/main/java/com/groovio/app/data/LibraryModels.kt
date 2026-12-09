package com.groovio.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Embedded

/** A song Groovio knows about. [mediaId] is "yt:<videoId>" or a local content:// URI. */
@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val artist: String?,
    val artworkUri: String?,
)

@Entity(
    tableName = "favourites",
    foreignKeys = [ForeignKey(TrackEntity::class, ["mediaId"], ["mediaId"], onDelete = ForeignKey.CASCADE)],
)
data class FavouriteEntity(
    @PrimaryKey val mediaId: String,
    val addedAt: Long,
)

@Entity(
    tableName = "history",
    indices = [Index("mediaId"), Index("playedAt")],
    foreignKeys = [ForeignKey(TrackEntity::class, ["mediaId"], ["mediaId"], onDelete = ForeignKey.CASCADE)],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    val playedAt: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    indices = [Index("mediaId")],
    foreignKeys = [
        ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TrackEntity::class, ["mediaId"], ["mediaId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val position: Int,
    val mediaId: String,
)

/** The saved play queue, restored when the app or service restarts. */
@Entity(
    tableName = "queue",
    indices = [Index("mediaId")],
    foreignKeys = [ForeignKey(TrackEntity::class, ["mediaId"], ["mediaId"], onDelete = ForeignKey.CASCADE)],
)
data class QueueEntity(
    @PrimaryKey val position: Int,
    val mediaId: String,
)

@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey val id: Int = 0,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
)


data class PlaylistItem(val position: Int, @Embedded val track: TrackEntity)

data class PlaylistSummary(val id: Long, val name: String, val trackCount: Int, val artworkUri: String? = null)
