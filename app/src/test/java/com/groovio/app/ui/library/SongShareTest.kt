package com.groovio.app.ui.library

import com.groovio.app.data.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongShareTest {
    @Test fun `streamed songs share a YouTube Music link`() {
        assertEquals("Song – Artist\nhttps://music.youtube.com/watch?v=abc123DEF45",
            SongShare.text(TrackEntity("yt:abc123DEF45", "Song", "Artist", null)))
        assertNull(SongShare.text(TrackEntity("content://media/1", "Local", null, null)))
    }
}
