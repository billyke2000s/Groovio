package com.groovio.app.online

import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/**
 * The user agent a NewPipe-provided stream URL expects. Isolated here so extractor
 * upgrades only touch one place: NewPipe v0.27 removed its Android/iOS clients (and
 * their helpers), so their URLs can no longer come from NewPipe.
 */
object StreamUserAgents {
    fun forNewPipeUrl(url: String): String? =
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) YoutubeParsingHelper.getVisionOsUserAgent(null) else null
}
