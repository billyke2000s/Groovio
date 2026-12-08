package com.groovio.app.ui.home

import com.groovio.app.data.TrackEntity
import com.groovio.app.online.OnlineTrack

/** A real ordered collection, persisted before being presented as a daily mix. */
data class PersonalMix(val id: String, val title: String, val reason: String, val tracks: List<OnlineTrack>)

object MixSelection {
    fun seeds(liked: List<TrackEntity>, recent: List<TrackEntity>): List<TrackEntity> =
        (recent.take(15) + liked).filter { it.mediaId.startsWith("yt:") }
            .distinctBy { it.artist?.lowercase()?.takeIf(String::isNotBlank) ?: it.mediaId }.take(6)

    /** A song belongs to one daily shelf, so shelves don't repeat the same results. */
    fun diversify(mixes: List<PersonalMix>): List<PersonalMix> {
        val used = mutableSetOf<String>()
        return mixes.map { mix -> mix.copy(tracks = mix.tracks.filter { used.add(it.id) }.take(25)) }
            .filter { it.tracks.isNotEmpty() }
    }
}

