package com.groovio.app.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Recently streamed audio, so replaying or seeking back doesn't download it again.
 * Separate from downloads (which are permanent); this is evicted oldest-first.
 */
@OptIn(UnstableApi::class)
object AudioCache {
    const val MAX_BYTES = 400L * 1024 * 1024

    @Volatile private var instance: SimpleCache? = null

    @OptIn(UnstableApi::class)
    fun get(context: Context): SimpleCache = instance ?: synchronized(this) {
        instance ?: SimpleCache(
            File(context.cacheDir, "audio-stream-cache"),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { instance = it }
    }

    @OptIn(UnstableApi::class)
    fun sizeBytes(context: Context): Long = get(context).cacheSpace

    @OptIn(UnstableApi::class)
    fun clear(context: Context) {
        val cache = get(context)
        cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
    }

    /**
     * Stream URLs are signed and change on every lookup, so the cache key is the video
     * plus the exact format (itag) and byte length (clen). Different formats never share
     * a key, so a cached range can't be mixed with bytes of another encoding.
     * Returns null (don't cache) when the URL doesn't name both.
     */
    fun key(videoId: String, streamUrl: String): String? {
        val query = streamUrl.substringAfter('?', "").split('&')
        fun param(name: String) = query.firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=')?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
        val itag = param("itag") ?: return null
        val clen = param("clen") ?: return null
        return "yt:$videoId:$itag:$clen"
    }
}
