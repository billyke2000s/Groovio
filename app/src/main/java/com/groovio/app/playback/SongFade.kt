package com.groovio.app.playback

/**
 * "Fade between songs": volume ramps up over the first seconds of a song and down over the
 * last ones. It is NOT an overlapping crossfade (one player plays one song at a time).
 */
object SongFade {
    const val FADE_MS = 3_000L

    /** Volume 0..1 for [positionMs] in a song of [durationMs] (unknown length: fade in only). */
    fun volume(positionMs: Long, durationMs: Long?, fadeMs: Long = FADE_MS): Float {
        if (fadeMs <= 0) return 1f
        val fadeIn = (positionMs.toFloat() / fadeMs).coerceIn(0f, 1f)
        val fadeOut = if (durationMs != null && durationMs > fadeMs * 3)
            ((durationMs - positionMs).toFloat() / fadeMs).coerceIn(0f, 1f) else 1f
        // Never fully silent while playing, so a seek near either end is still audible.
        return minOf(fadeIn, fadeOut).coerceAtLeast(0.05f)
    }
}
