package com.groovio.app.playback

/** Bounded recovery per queue item; unknown failures must not be treated as unavailable tracks. */
class RecoveryPolicy {
    private val retries = mutableMapOf<String, Int>()
    private var skipped = 0
    fun transition() { retries.clear() }
    fun started() { skipped = 0 }
    fun retry(id: String, transient: Boolean, userWantsPlay: Boolean): Boolean {
        if (!transient || !userWantsPlay) return false
        val count = retries[id] ?: 0
        if (count >= 2) return false
        retries[id] = count + 1
        return true
    }
    /** At most one queue's worth of consecutive failed items, reset by actual audio playback. */
    fun skip(skippable: Boolean, enabled: Boolean, userWantsPlay: Boolean, hasNext: Boolean, queueSize: Int): Boolean {
        if (!skippable || !enabled || !userWantsPlay || !hasNext || skipped >= queueSize.coerceAtLeast(1)) return false
        skipped++
        return true
    }
}
