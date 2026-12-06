package com.groovio.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerControllerTest {
    private var now = 1_000L
    private val timer = SleepTimerController { now }

    @Test fun `timed stop counts down`() {
        timer.set(15)
        assertEquals(15 * 60_000L, timer.remainingMs())
        now += 60_000
        assertEquals(14 * 60_000L, timer.remainingMs())
        now += 60 * 60_000
        assertEquals(0L, timer.remainingMs())
        assertFalse(timer.consumeEndOfTrack())
    }

    @Test fun `end of song is consumed once`() {
        timer.set(0)
        assertNull(timer.remainingMs())
        assertTrue(timer.consumeEndOfTrack())
        assertNull(timer.state.value)
        assertFalse(timer.consumeEndOfTrack())
    }

    @Test fun `off clears`() {
        timer.set(30); timer.set(null)
        assertNull(timer.state.value)
    }
}
