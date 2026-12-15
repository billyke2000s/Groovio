package com.groovio.app.online

import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import java.io.IOException

/**
 * Why YouTube refused a song. Ordered from most to least specific: when several sources
 * fail for different reasons, the most specific one is reported (a private video stays
 * private however many clients also hit a bot check).
 */
enum class YouTubeProblem(val networkWide: Boolean = false) {
    PRIVATE,
    UNAVAILABLE,
    MEMBERS_ONLY,
    REGION_BLOCKED,
    AGE_RESTRICTED,
    BOT_CHECK(networkWide = true),
    RATE_LIMITED(networkWide = true),
    SIGN_IN_REQUIRED,
}

/** YouTube's player API answered, but with a non-OK playability status. */
class YouTubePlayabilityException(
    val client: String,
    val status: String,
    /** YouTube's own explanation, shown to the listener after Groovio's summary. */
    val reason: String?,
    val problem: YouTubeProblem?,
    /** True when the request carried the signed-in account. */
    val signedIn: Boolean = false,
) : IOException("$client${if (signedIn) " (signed in)" else ""}: $status${reason?.let { ": $it" } ?: ""}")

/** YouTube's player API answered with an HTTP error status. */
class YouTubeHttpException(val client: String, val code: Int, val signedIn: Boolean = false) :
    IOException("$client${if (signedIn) " (signed in)" else ""}: HTTP $code")

data class YouTubeDiagnosis(val problem: YouTubeProblem, val reason: String?)

object YouTubeErrors {

    /** Maps a playabilityStatus (status + reason text) to a problem, or null if unrecognised. */
    fun classify(status: String?, reason: String?): YouTubeProblem? {
        val r = reason.orEmpty().lowercase().replace('’', '\'')
        return when {
            "not a bot" in r || "unusual traffic" in r -> YouTubeProblem.BOT_CHECK
            "private" in r -> YouTubeProblem.PRIVATE
            "members" in r || "join this channel" in r || "premium" in r || "purchase" in r ->
                YouTubeProblem.MEMBERS_ONLY
            "country" in r || "your location" in r -> YouTubeProblem.REGION_BLOCKED
            "confirm your age" in r || "age-restricted" in r || "age restricted" in r ||
                "inappropriate for some users" in r -> YouTubeProblem.AGE_RESTRICTED
            "unavailable" in r || "no longer available" in r || "removed" in r ||
                "terminated" in r || "does not exist" in r || "deleted" in r -> YouTubeProblem.UNAVAILABLE
            status == "LOGIN_REQUIRED" -> YouTubeProblem.SIGN_IN_REQUIRED
            else -> null
        }
    }

    /** Looks through the error, its causes and suppressed errors for the most specific reason. */
    fun diagnose(error: Throwable): YouTubeDiagnosis? {
        val seen = HashSet<Throwable>()
        val all = ArrayList<Throwable>()
        fun walk(t: Throwable?, depth: Int) {
            if (t == null || depth > 12 || !seen.add(t)) return
            all += t
            walk(t.cause, depth + 1)
            t.suppressed.forEach { walk(it, depth + 1) }
        }
        walk(error, 0)
        return all.mapNotNull(::diagnoseOne).minByOrNull { it.problem.ordinal }
    }

    private fun diagnoseOne(t: Throwable): YouTubeDiagnosis? = when (t) {
        is YouTubePlayabilityException -> t.problem?.let { YouTubeDiagnosis(it, t.reason) }
        is YouTubeHttpException -> if (t.code == 429) YouTubeDiagnosis(YouTubeProblem.RATE_LIMITED, null) else null
        is SignInConfirmNotBotException -> YouTubeDiagnosis(YouTubeProblem.BOT_CHECK, null)
        // NewPipeDownloader turns HTTP 429 into a ReCaptchaException with this message.
        is ReCaptchaException -> YouTubeDiagnosis(
            if (t.message?.contains("rate-limiting") == true) YouTubeProblem.RATE_LIMITED else YouTubeProblem.BOT_CHECK,
            null,
        )
        is PrivateContentException -> YouTubeDiagnosis(YouTubeProblem.PRIVATE, t.message)
        is PaidContentException, is YoutubeMusicPremiumContentException ->
            YouTubeDiagnosis(YouTubeProblem.MEMBERS_ONLY, t.message)
        is GeographicRestrictionException -> YouTubeDiagnosis(YouTubeProblem.REGION_BLOCKED, t.message)
        is AgeRestrictedContentException -> YouTubeDiagnosis(YouTubeProblem.AGE_RESTRICTED, t.message)
        // NewPipe's general "not available" (its subclasses are matched above).
        is ContentNotAvailableException -> YouTubeDiagnosis(
            classify(null, t.message) ?: YouTubeProblem.UNAVAILABLE, t.message,
        )
        else -> null
    }

    /** Unknown I/O, CDN and decoder failures never establish track unavailability. */
    fun unavailableForPlayback(diagnosis: YouTubeDiagnosis?): Boolean =
        diagnosis?.problem in setOf(YouTubeProblem.PRIVATE, YouTubeProblem.UNAVAILABLE,
            YouTubeProblem.MEMBERS_ONLY, YouTubeProblem.REGION_BLOCKED,
            YouTubeProblem.AGE_RESTRICTED, YouTubeProblem.SIGN_IN_REQUIRED)

    /** A short message for the listener, with YouTube's own reason appended when known. */
    fun message(d: YouTubeDiagnosis, signedIn: Boolean): String {
        val summary = when (d.problem) {
            YouTubeProblem.PRIVATE -> "This video is private on YouTube."
            YouTubeProblem.UNAVAILABLE -> "YouTube says this video is unavailable (removed, deleted or blocked)."
            YouTubeProblem.MEMBERS_ONLY -> "This video is for channel members or paid subscribers only."
            YouTubeProblem.REGION_BLOCKED -> "This video isn't available in your country."
            YouTubeProblem.AGE_RESTRICTED ->
                if (signedIn) "This video is age-restricted, and YouTube didn't accept the signed-in account for it."
                else "This video is age-restricted. Signing in to YouTube in Settings may let it play."
            YouTubeProblem.BOT_CHECK ->
                if (signedIn) "YouTube asked for a bot check even with the signed-in account. Try another network or turn off your VPN."
                else "YouTube wants this network to prove it isn't a bot. Turn off your VPN, switch network, or sign in to YouTube in Settings."
            YouTubeProblem.RATE_LIMITED -> "YouTube is rate-limiting this device (too many requests). Wait a few minutes and try again."
            YouTubeProblem.SIGN_IN_REQUIRED ->
                if (signedIn) "YouTube refused this video even with the signed-in account."
                else "YouTube wants a signed-in account for this video. You can sign in under Settings."
        }
        val reason = d.reason?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it.length > 140) it.take(137) + "…" else it }
        return if (reason == null) summary else "$summary\nYouTube: $reason"
    }
}
