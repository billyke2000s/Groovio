package com.groovio.app.online

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Exercises InnerTube error handling against canned responses (no network). */
class InnertubeAudioErrorsTest {
    private val requests = mutableListOf<Request>()

    private fun client(code: Int = 200, body: String) = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val req = chain.request()
        requests += req
        val (c, b) = if (req.url.encodedPath.endsWith("visitor_id"))
            200 to """{"responseContext":{"visitorData":"VISITOR"}}""" else code to body
        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(c).message("x")
            .body(b.toResponseBody("application/json".toMediaType())).build()
    }).build()

    private fun player(status: String, reason: String) =
        """{"playabilityStatus":{"status":"$status","reason":"$reason"}}"""

    private inline fun <reified T : Throwable> failure(block: () -> Unit): T {
        try { block() } catch (t: Throwable) { if (t is T) return t; throw t }
        fail("expected ${T::class.simpleName}"); throw IllegalStateException()
    }

    @Test fun `bot check is reported as a bot check`() {
        val audio = InnertubeAudio(client(body = player("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot")))
        val e = failure<YouTubePlayabilityException> { audio.resolveWith(InnertubeAudio.ANDROID_VR, "abc") }
        assertEquals(YouTubeProblem.BOT_CHECK, e.problem)
        assertEquals("LOGIN_REQUIRED", e.status)
    }

    @Test fun `age restriction is not reported as a network block`() {
        val audio = InnertubeAudio(client(body = player("LOGIN_REQUIRED", "Sign in to confirm your age")))
        val e = failure<YouTubePlayabilityException> { audio.resolveWith(InnertubeAudio.ANDROID_VR, "abc") }
        assertEquals(YouTubeProblem.AGE_RESTRICTED, e.problem)
        assertFalse(e.problem!!.networkWide)
    }

    @Test fun `reason from the error screen is used when reason is absent`() {
        val body = """{"playabilityStatus":{"status":"ERROR","errorScreen":{"playerErrorMessageRenderer":{"reason":{"simpleText":"Video unavailable"}}}}}"""
        val e = failure<YouTubePlayabilityException> { InnertubeAudio(client(body = body)).resolveWith(InnertubeAudio.ANDROID_VR, "abc") }
        assertEquals("Video unavailable", e.reason)
        assertEquals(YouTubeProblem.UNAVAILABLE, e.problem)
    }

    @Test fun `HTTP 429 is a rate limit`() {
        val e = failure<YouTubeHttpException> { InnertubeAudio(client(429, "{}")).resolveWith(InnertubeAudio.ANDROID_VR, "abc") }
        assertEquals(429, e.code)
        assertEquals(YouTubeProblem.RATE_LIMITED, YouTubeErrors.diagnose(e)?.problem)
    }

    @Test fun `signed-out requests carry no account headers`() {
        val audio = InnertubeAudio(client(body = player("ERROR", "Video unavailable")), auth = { null })
        assertFalse(audio.canSignIn)
        runCatching { audio.resolveWith(InnertubeAudio.ANDROID_VR, "abc") }
        val player = requests.last { it.url.encodedPath.endsWith("player") }
        assertNull(player.header("Cookie"))
        assertNull(player.header("Authorization"))
        assertEquals("youtubei.googleapis.com", player.url.host)
    }

    @Test fun `signed-in requests go to youtube_com with cookie headers`() {
        val account = YouTubeAccount(load = { "SAPISID=abc; SID=x" }, persist = {})
        val audio = InnertubeAudio(client(body = player("ERROR", "Video unavailable")), auth = { account.authHeaders(it) })
        assertTrue(audio.canSignIn)
        val cookieClient = InnertubeAudio.ANDROID_VR.copy(name = "TEST", supportsCookies = true, clientId = 99)
        val e = failure<YouTubePlayabilityException> { audio.resolveWith(cookieClient, "abc", signedIn = true) }
        assertTrue(e.signedIn)
        val player = requests.last()
        assertEquals("www.youtube.com", player.url.host)
        assertEquals("SAPISID=abc; SID=x", player.header("Cookie"))
        assertTrue(player.header("Authorization")!!.startsWith("SAPISIDHASH "))
        assertEquals("99", player.header("X-YouTube-Client-Name"))
        assertNull(player.header("X-Goog-Visitor-Id"))
    }

    @Test fun `clients that reject cookies are never sent the account`() {
        val account = YouTubeAccount(load = { "SAPISID=abc" }, persist = {})
        val audio = InnertubeAudio(client(body = "{}"), auth = { account.authHeaders(it) })
        failure<IllegalArgumentException> { audio.resolveWith(InnertubeAudio.ANDROID_VR, "abc", signedIn = true) }
        assertTrue(requests.isEmpty())
        assertTrue(InnertubeAudio.TV.supportsCookies)
    }

    @Test fun `sign-in is only attempted for problems it can fix`() {
        fun p(problem: YouTubeProblem?) = YouTubePlayabilityException("X", "S", null, problem)
        assertTrue(InnertubeAudio.signInMayHelp(p(YouTubeProblem.BOT_CHECK)))
        assertTrue(InnertubeAudio.signInMayHelp(p(YouTubeProblem.AGE_RESTRICTED)))
        assertFalse(InnertubeAudio.signInMayHelp(p(YouTubeProblem.PRIVATE)))
        assertFalse(InnertubeAudio.signInMayHelp(p(YouTubeProblem.UNAVAILABLE)))
        assertFalse(InnertubeAudio.signInMayHelp(p(null)))
        assertFalse(InnertubeAudio.signInMayHelp(YouTubeHttpException("X", 429)))
    }
}
