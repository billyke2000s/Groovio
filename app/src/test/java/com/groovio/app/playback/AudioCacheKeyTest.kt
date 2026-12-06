package com.groovio.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioCacheKeyTest {
    @Test fun `key ignores the changing signature but not the format`() {
        val a = "https://rr1.googlevideo.com/videoplayback?expire=1&itag=251&clen=3456789&sig=AAA&n=x"
        val b = "https://rr5.googlevideo.com/videoplayback?expire=2&sig=BBB&itag=251&clen=3456789"
        assertEquals("yt:abc:251:3456789", AudioCache.key("abc", a))
        assertEquals(AudioCache.key("abc", a), AudioCache.key("abc", b))
        assertEquals("yt:abc:140:999", AudioCache.key("abc", "https://x/videoplayback?itag=140&clen=999"))
    }

    @Test fun `no key without itag and length`() {
        assertNull(AudioCache.key("abc", "https://x/videoplayback?itag=251"))
        assertNull(AudioCache.key("abc", "https://x/videoplayback?clen=5"))
        assertNull(AudioCache.key("abc", "https://x/manifest.m3u8"))
    }
}
