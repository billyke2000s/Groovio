package com.groovio.app.online

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/**
 * Optional YouTube sign-in (owner decision 2026-12-06, see DECISIONS.md).
 *
 * Holds the youtube.com session cookies captured by the sign-in screen; no password is
 * ever seen or stored. The cookies live only in this app's private storage, are excluded
 * from Android backups, and are never logged. Anyone holding them can use the account,
 * which is why the sign-in screen insists on a throwaway account.
 */
class YouTubeAccount(
    private val load: () -> String?,
    private val persist: (String?) -> Unit,
) {
    @Volatile private var cookies: String? = load()?.takeIf(::hasSession)
    private val _signedIn = MutableStateFlow(cookies != null)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    val isSignedIn: Boolean get() = cookies != null

    /** Saves a Cookie header from youtube.com. Returns false if it holds no signed-in session. */
    fun save(cookieHeader: String?): Boolean {
        val value = cookieHeader?.trim()?.takeIf { hasSession(it) } ?: return false
        persist(value)
        cookies = value
        _signedIn.value = true
        return true
    }

    fun signOut() {
        persist(null)
        cookies = null
        _signedIn.value = false
    }

    /** Headers that make an InnerTube request as the signed-in account, or null when signed out. */
    fun authHeaders(origin: String = ORIGIN, nowSeconds: Long = System.currentTimeMillis() / 1000): Map<String, String>? {
        val c = cookies ?: return null
        val authorization = authorization(parseCookies(c), origin, nowSeconds) ?: return null
        return mapOf(
            "Cookie" to c,
            "Authorization" to authorization,
            "X-Origin" to origin,
            "Origin" to origin,
            "X-Goog-AuthUser" to "0",
        )
    }

    companion object {
        const val ORIGIN = "https://www.youtube.com"
        private const val PREFS = "youtube_account"
        private const val KEY = "cookies"

        /** Backed by a private preferences file that is excluded from backups (see res/xml). */
        fun create(context: Context): YouTubeAccount {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return YouTubeAccount(
                load = { prefs.getString(KEY, null) },
                persist = { v -> prefs.edit().apply { if (v == null) remove(KEY) else putString(KEY, v) }.commit() },
            )
        }

        fun parseCookies(header: String): Map<String, String> =
            header.split(';').mapNotNull { part ->
                val i = part.indexOf('=')
                if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim()
            }.toMap()

        fun hasSession(header: String): Boolean = parseCookies(header).let {
            !it["SAPISID"].isNullOrEmpty() || !it["__Secure-3PAPISID"].isNullOrEmpty()
        }

        /**
         * YouTube's cookie authorisation, as yt-dlp builds it:
         * "SAPISIDHASH <ts>_<sha1(ts SAPISID origin)>" plus the 1P/3P variants when present.
         */
        fun authorization(cookies: Map<String, String>, origin: String, nowSeconds: Long): String? {
            val schemes = listOf(
                "SAPISIDHASH" to (cookies["SAPISID"]?.takeIf { it.isNotEmpty() } ?: cookies["__Secure-3PAPISID"]),
                "SAPISID1PHASH" to cookies["__Secure-1PAPISID"],
                "SAPISID3PHASH" to cookies["__Secure-3PAPISID"],
            )
            val parts = schemes.mapNotNull { (scheme, sid) ->
                sid?.takeIf { it.isNotEmpty() }?.let { "$scheme ${nowSeconds}_${sha1Hex("$nowSeconds $it $origin")}" }
            }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
        }

        fun sha1Hex(text: String): String =
            MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
