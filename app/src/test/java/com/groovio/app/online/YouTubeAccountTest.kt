package com.groovio.app.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAccountTest {
    private var stored: String? = null
    private fun account() = YouTubeAccount(load = { stored }, persist = { stored = it })

    @Test fun `rejects cookies without a signed-in session`() {
        val a = account()
        assertFalse(a.save("VISITOR_INFO1_LIVE=abc; YSC=def"))
        assertFalse(a.save(null))
        assertFalse(a.isSignedIn)
        assertNull(stored)
        assertNull(a.authHeaders())
    }

    @Test fun `saves, survives restart and signs out`() {
        val a = account()
        assertTrue(a.save("SID=s; SAPISID=abc/def; __Secure-3PAPISID=xyz"))
        assertTrue(a.signedIn.value)
        assertTrue(account().isSignedIn)
        a.signOut()
        assertFalse(a.signedIn.value)
        assertNull(stored)
        assertFalse(account().isSignedIn)
    }

    @Test fun `SAPISIDHASH matches the sha1 of timestamp, SAPISID and origin`() {
        // Known value: sha1("1700000000 abc https://www.youtube.com")
        val expected = YouTubeAccount.sha1Hex("1700000000 abc https://www.youtube.com")
        assertEquals(40, expected.length)
        assertEquals(
            "SAPISIDHASH 1700000000_$expected",
            YouTubeAccount.authorization(mapOf("SAPISID" to "abc"), "https://www.youtube.com", 1_700_000_000),
        )
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", YouTubeAccount.sha1Hex("abc"))
    }

    @Test fun `adds 1P and 3P variants when those cookies exist`() {
        val auth = YouTubeAccount.authorization(
            mapOf("SAPISID" to "a", "__Secure-1PAPISID" to "b", "__Secure-3PAPISID" to "c"), "https://www.youtube.com", 5,
        )!!
        assertTrue(auth.startsWith("SAPISIDHASH 5_"))
        assertTrue(auth.contains(" SAPISID1PHASH 5_" + YouTubeAccount.sha1Hex("5 b https://www.youtube.com")))
        assertTrue(auth.contains(" SAPISID3PHASH 5_" + YouTubeAccount.sha1Hex("5 c https://www.youtube.com")))
    }

    @Test fun `headers carry the cookie and origin`() {
        val a = account()
        a.save("SAPISID=abc; SID=x")
        val h = a.authHeaders(nowSeconds = 10)!!
        assertEquals("SAPISID=abc; SID=x", h["Cookie"])
        assertEquals("https://www.youtube.com", h["X-Origin"])
        assertEquals("0", h["X-Goog-AuthUser"])
        assertTrue(h["Authorization"]!!.startsWith("SAPISIDHASH 10_"))
    }
}
