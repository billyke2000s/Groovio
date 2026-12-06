package com.groovio.app.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinksTest {
    @Test fun supportsCommonVideoLinks() {
        val id = "WSh-6ITDPOQ"
        assertEquals(id, YouTubeLinks.videoId("https://youtu.be/$id?si=VgFZjQmOASjAghZd"))
        assertEquals(id, YouTubeLinks.videoId("https://www.youtube.com/watch?v=$id&t=12"))
        assertEquals(id, YouTubeLinks.videoId("https://music.youtube.com/watch?v=$id"))
        assertEquals(id, YouTubeLinks.videoId("https://youtube.com/shorts/$id"))
        assertEquals(id, YouTubeLinks.videoId("https://youtube.com/live/$id"))
    }

    @Test fun ignoresNonYouTubeOrInvalidLinks() {
        assertNull(YouTubeLinks.videoId("Daft Punk"))
        assertNull(YouTubeLinks.videoId("https://youtube.com/watch?v=invalid"))
        assertNull(YouTubeLinks.videoId("https://youtube.com.evil.test/watch?v=WSh-6ITDPOQ"))
        assertNull(YouTubeLinks.videoId("https://youtu.be/WSh-6ITDPOQ/extra"))
    }

    @Test fun `recognises pasted playlist page links only`() {
        assertEquals("PLx0sYbCqOb8TBPRdmBHs5Iftvv9TPboYG",
            YouTubeLinks.playlistId("https://www.youtube.com/playlist?list=PLx0sYbCqOb8TBPRdmBHs5Iftvv9TPboYG"))
        assertEquals("OLAK5uy_abcdefghijk", YouTubeLinks.playlistId("https://music.youtube.com/playlist?list=OLAK5uy_abcdefghijk&si=x"))
        assertNull(YouTubeLinks.playlistId("https://www.youtube.com/watch?v=WSh-6ITDPOQ&list=PLx0sYbCqOb8TBPRdmBHs5Iftvv9TPboYG"))
        assertNull(YouTubeLinks.playlistId("https://youtube.com.evil.test/playlist?list=PLx0sYbCqOb8TBPRdmBHs5Iftvv9TPboYG"))
        assertNull(YouTubeLinks.playlistId("lofi playlist"))
    }
}
