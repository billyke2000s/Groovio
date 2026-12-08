package com.groovio.app.ui.player

/** Changes the requested image URL, never upscales the already-loaded bitmap. */
object ArtworkQuality {
    private val googleSize = Regex("=w\\d+-h\\d+")
    private val ytSize = Regex("/(default|mqdefault|hqdefault|sddefault|hq720|maxresdefault)\\.(jpg|webp)(?=\\?|$)", RegexOption.IGNORE_CASE)

    /** Returning null means the source does not advertise a larger image variant. */
    fun highResolutionUrl(url: String): String? {
        val source = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        if (source.scheme != "https") return null
        val host = source.host?.lowercase() ?: return null
        if (host == "yt3.googleusercontent.com" || host.endsWith(".googleusercontent.com")) {
            val result = url.replaceFirst(googleSize, "=w1080-h1080")
            return result.takeIf { it != url }
        }
        if (host == "i.ytimg.com" || host == "img.youtube.com") {
            // YouTube's 1280px cover, if the uploader supplied it. Coil falls back on 404.
            // Thumbnail query parameters can request a small rendered variant; drop them for HD.
            val publicThumbnail = url.substringBefore('?')
            val match = ytSize.find(publicThumbnail) ?: return null
            val result = publicThumbnail.replaceRange(match.range, "/maxresdefault.${match.groupValues[2].lowercase()}")
            return result.takeIf { it != url }
        }
        return null
    }
}

