package com.groovio.app.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import java.io.IOException

class YouTubeErrorsTest {
    private fun playability(status: String, reason: String?) =
        YouTubePlayabilityException("TVHTML5", status, reason, YouTubeErrors.classify(status, reason))

    @Test fun `LOGIN_REQUIRED is only a bot check when YouTube says so`() {
        assertEquals(YouTubeProblem.BOT_CHECK, YouTubeErrors.classify("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot"))
        assertEquals(YouTubeProblem.AGE_RESTRICTED, YouTubeErrors.classify("LOGIN_REQUIRED", "Sign in to confirm your age"))
        assertEquals(YouTubeProblem.PRIVATE, YouTubeErrors.classify("LOGIN_REQUIRED", "This video is private"))
        assertEquals(YouTubeProblem.SIGN_IN_REQUIRED, YouTubeErrors.classify("LOGIN_REQUIRED", "Something new"))
        assertEquals(YouTubeProblem.SIGN_IN_REQUIRED, YouTubeErrors.classify("LOGIN_REQUIRED", null))
    }

    @Test fun `other statuses map to content problems`() {
        assertEquals(YouTubeProblem.UNAVAILABLE, YouTubeErrors.classify("ERROR", "Video unavailable"))
        assertEquals(YouTubeProblem.REGION_BLOCKED, YouTubeErrors.classify("UNPLAYABLE", "The uploader has not made this video available in your country"))
        assertEquals(YouTubeProblem.MEMBERS_ONLY, YouTubeErrors.classify("UNPLAYABLE", "Join this channel to get access to members-only content"))
        assertNull(YouTubeErrors.classify("UNPLAYABLE", "The page needs to be reloaded."))
    }

    @Test fun `a specific content reason beats a bot check from another source`() {
        val newPipe = ContentNotAvailableException("This video is private")
        newPipe.addSuppressed(playability("LOGIN_REQUIRED", "Sign in to confirm you're not a bot"))
        assertEquals(YouTubeProblem.PRIVATE, YouTubeErrors.diagnose(newPipe)?.problem)
    }

    @Test fun `finds the reason in causes and suppressed errors`() {
        val wrapped = IOException("player failed", IOException("source", playability("ERROR", "Video unavailable")))
        val d = YouTubeErrors.diagnose(wrapped)!!
        assertEquals(YouTubeProblem.UNAVAILABLE, d.problem)
        assertEquals("Video unavailable", d.reason)

        val outer = IOException("newpipe failed")
        outer.addSuppressed(playability("LOGIN_REQUIRED", "Sign in to confirm you're not a bot"))
        assertEquals(YouTubeProblem.BOT_CHECK, YouTubeErrors.diagnose(outer)?.problem)
    }

    @Test fun `NewPipe exceptions are mapped`() {
        assertEquals(YouTubeProblem.BOT_CHECK, YouTubeErrors.diagnose(SignInConfirmNotBotException("x"))?.problem)
        assertEquals(YouTubeProblem.RATE_LIMITED, YouTubeErrors.diagnose(ReCaptchaException("YouTube is rate-limiting this device", "u"))?.problem)
        assertEquals(YouTubeProblem.BOT_CHECK, YouTubeErrors.diagnose(ReCaptchaException("reCaptcha Challenge requested", "u"))?.problem)
        assertEquals(YouTubeProblem.AGE_RESTRICTED, YouTubeErrors.diagnose(AgeRestrictedContentException("age"))?.problem)
        assertEquals(YouTubeProblem.RATE_LIMITED, YouTubeErrors.diagnose(YouTubeHttpException("TVHTML5", 429))?.problem)
        assertNull(YouTubeErrors.diagnose(YouTubeHttpException("TVHTML5", 500)))
        assertNull(YouTubeErrors.diagnose(IOException("timeout")))
    }

    @Test fun `only bot checks and rate limits are network-wide`() {
        assertEquals(setOf(YouTubeProblem.BOT_CHECK, YouTubeProblem.RATE_LIMITED),
            YouTubeProblem.entries.filter { it.networkWide }.toSet())
    }

    @Test fun `message includes YouTube's reason and adapts to sign-in`() {
        val d = YouTubeDiagnosis(YouTubeProblem.AGE_RESTRICTED, "Sign in to confirm your age")
        val out = YouTubeErrors.message(d, signedIn = false)
        assertTrue(out.contains("age-restricted"))
        assertTrue(out.contains("Settings"))
        assertTrue(out.endsWith("YouTube: Sign in to confirm your age"))
        assertTrue(!YouTubeErrors.message(d, signedIn = true).contains("Settings"))
        assertTrue(YouTubeErrors.message(YouTubeDiagnosis(YouTubeProblem.BOT_CHECK, null), false).contains("VPN"))
    }
}
