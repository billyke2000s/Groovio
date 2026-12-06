package com.groovio.app.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-wide sleep timer state. The playback service enforces it (it keeps running when
 * the screen is closed); screens only set and display it.
 */
class SleepTimerController(private val clock: () -> Long = System::currentTimeMillis) {
    private val mutable = MutableStateFlow<SleepTimer?>(null)
    val state: StateFlow<SleepTimer?> = mutable.asStateFlow()

    /** null = off, 0 = end of this song, otherwise minutes. */
    fun set(minutes: Int?) {
        mutable.value = when {
            minutes == null || minutes < 0 -> null
            minutes == 0 -> SleepTimer(endsAtMs = null, endOfTrack = true)
            else -> SleepTimer(endsAtMs = clock() + minutes * 60_000L, endOfTrack = false)
        }
    }

    fun clear() { mutable.value = null }

    /** Milliseconds until a timed stop, 0 if already due, or null when not timed. */
    fun remainingMs(): Long? = mutable.value?.endsAtMs?.let { (it - clock()).coerceAtLeast(0) }

    /** True (and clears the timer) when an automatic song change should pause playback. */
    fun consumeEndOfTrack(): Boolean {
        if (mutable.value?.endOfTrack != true) return false
        mutable.value = null
        return true
    }
}
