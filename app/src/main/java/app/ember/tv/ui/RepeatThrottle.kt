package app.ember.tv.ui

import android.view.KeyEvent

/** Applies repeat timing and focus readiness in one decision before dispatching an arrow. */
internal object RepeatThrottle {
    const val SIDEWAYS_MS = 80L
    const val FAST_SIDEWAYS_MS = 48L
    const val UP_DOWN_MS = 112L
    /**
     * #931: a held-key repeat delivered this late was queued while Ember was busy. Played back, a
     * backlog of them carries focus on after the key is let go, so a late repeat is dropped.
     */
    const val STALE_MS = 150L
    @Volatile var fastSideways = false

    private var lastKey = KeyEvent.KEYCODE_UNKNOWN
    private var lastAt = 0L
    private var rowOwner: Any? = null
    private var waitingForCard: (() -> Boolean)? = null

    fun focusedRow(owner: Any, waiting: () -> Boolean) {
        rowOwner = owner
        waitingForCard = waiting
    }

    fun clearRow(owner: Any) {
        if (rowOwner !== owner) return
        rowOwner = null
        waitingForCard = null
    }

    internal fun reset() {
        lastKey = KeyEvent.KEYCODE_UNKNOWN
        lastAt = 0
        rowOwner = null
        waitingForCard = null
    }

    fun drop(keyCode: Int, action: Int, repeatCount: Int, now: Long, received: Long = now): Boolean {
        val sideways = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        if (!sideways && keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return false
        if (action == KeyEvent.ACTION_UP) {
            if (lastKey == keyCode) lastKey = KeyEvent.KEYCODE_UNKNOWN
            return false
        }
        if (action != KeyEvent.ACTION_DOWN) return false
        if (repeatCount > 0 && received - now > STALE_MS) return true
        val interval = if (!sideways) UP_DOWN_MS else if (fastSideways) FAST_SIDEWAYS_MS else SIDEWAYS_MS
        if (repeatCount > 0 && keyCode == lastKey &&
            (now - lastAt < interval || (sideways && waitingForCard?.invoke() == true))) return true
        lastKey = keyCode
        lastAt = now
        return false
    }
}
