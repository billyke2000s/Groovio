package com.groovio.app.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class SongFadeTest {
    @Test fun `ramps in and out`() {
        assertEquals(0.05f, SongFade.volume(0, 200_000), 0.001f)
        assertEquals(0.5f, SongFade.volume(1_500, 200_000), 0.001f)
        assertEquals(1f, SongFade.volume(100_000, 200_000), 0.001f)
        assertEquals(0.5f, SongFade.volume(198_500, 200_000), 0.001f)
    }

    @Test fun `short or unknown-length audio only fades in`() {
        assertEquals(1f, SongFade.volume(7_900, 8_000), 0.001f)
        assertEquals(1f, SongFade.volume(60_000, null), 0.001f)
    }
}
