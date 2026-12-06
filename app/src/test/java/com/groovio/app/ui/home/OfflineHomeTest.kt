package com.groovio.app.ui.home

import com.groovio.app.data.RecentCollection
import com.groovio.app.data.TrackEntity
import com.groovio.app.online.OnlineTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineHomeTest {
    private val saved = setOf("yt:a")
    private fun t(id: String) = TrackEntity(id, id, null, null)

    @Test fun `only playable songs and collections remain`() {
        assertEquals(listOf("yt:a", "content://media/1"),
            OfflineHome.tracks(listOf(t("yt:a"), t("yt:b"), t("content://media/1")), saved).map { it.mediaId })
        val keep = RecentCollection("1", "Has one", "Playlist", null, listOf(t("yt:b"), t("yt:a")))
        val drop = RecentCollection("2", "None", "Album", null, listOf(t("yt:b")))
        val savedPlaylist = RecentCollection("playlist:3", "Mine", "Playlist", null, emptyList(), playlistId = 3)
        assertEquals(listOf("1", "playlist:3"), OfflineHome.collections(listOf(keep, drop, savedPlaylist), saved).map { it.id })
    }

    @Test fun `mixes need a downloaded song`() {
        val yes = PersonalMix("m1", "Mix 1", "", listOf(OnlineTrack("a", "A", null, null, null)))
        val no = PersonalMix("m2", "Mix 2", "", listOf(OnlineTrack("b", "B", null, null, null)))
        assertEquals(listOf("m1"), OfflineHome.mixes(listOf(yes, no), saved).map { it.id })
    }
}
