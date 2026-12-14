package app.ember.tv.ui

import android.view.KeyEvent

/**
 * #757 (after Nuvio Arc): a held arrow sends repeats faster than the screen can move. They pile up, and when Ember
 * catches up they all land at once, so focus jumps several places. Repeats that come sooner than the screen can
 * follow are dropped: one step per 80 ms sideways (48 ms with Fast sideways), 112 ms up and down. A single press is
 * never dropped.
 */
internal object RepeatThrottle {
    const val SIDEWAYS_MS = 80L
    const val FAST_SIDEWAYS_MS = 48L
    const val UP_DOWN_MS = 112L
    @Volatile var fastSideways = false
    private var lastAt = 0L

    /** Tests start from a clean slate. */
    internal fun reset() { lastAt = 0L }

    fun drop(keyCode: Int, action: Int, repeatCount: Int, now: Long): Boolean {
        if (action != KeyEvent.ACTION_DOWN || repeatCount == 0) return false
        val gate = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (fastSideways) FAST_SIDEWAYS_MS else SIDEWAYS_MS
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> UP_DOWN_MS
            else -> return false
        }
        if (now - lastAt < gate) return true
        lastAt = now
        return false
    }
}
