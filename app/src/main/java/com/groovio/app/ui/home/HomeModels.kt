package com.groovio.app.ui.home

import com.groovio.app.online.OnlineAlbum
import com.groovio.app.online.OnlineTrack
import com.groovio.app.update.AvailableUpdate

/** "More like <song>": YouTube's related songs for the most recent online play. */
data class RelatedShelf(val seedTitle: String, val tracks: List<OnlineTrack>)

/** A discovery shelf that works without any history (charts, new albums, genres). */
data class DiscoverShelf(
    val title: String,
    val tracks: List<OnlineTrack> = emptyList(),
    val albums: List<OnlineAlbum> = emptyList(),
)

sealed interface UpdateState {
    val update: AvailableUpdate
    data class Available(override val update: AvailableUpdate) : UpdateState
    data class Downloading(override val update: AvailableUpdate, val progress: Float) : UpdateState
    data class NeedsPermission(override val update: AvailableUpdate, val file: java.io.File) : UpdateState
    data class Ready(override val update: AvailableUpdate, val file: java.io.File) : UpdateState
    data class Failed(override val update: AvailableUpdate, val message: String) : UpdateState
}

