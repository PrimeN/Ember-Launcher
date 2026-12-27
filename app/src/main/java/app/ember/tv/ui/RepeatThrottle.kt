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
    /** #931: after an arrow has been held this long, steps come faster so long rows go by quickly. */
    const val ACCELERATE_AFTER_MS = 1_000L
    const val FAST_UP_DOWN_MS = 64L
    const val FASTEST_SIDEWAYS_MS = 40L
    /**
     * #931: presses made while the row is still scrolling to the last one are kept (up to this many)
     * and played as it catches up, instead of being dropped.
     */
    const val MAX_PENDING = 3
    const val PENDING_FOR_MS = 700L
    var pendingKey = KeyEvent.KEYCODE_UNKNOWN; private set
    var pending = 0; private set
    private var pendingAt = 0L
    /** Set while a kept press is being played, so it isn't kept again. */
    @Volatile var replaying = false
    /** Called when a press has been kept, so the screen can play it once the row catches up. */
    var onPending: (() -> Unit)? = null

    /** The press to play now, if one is kept and the row has caught up. */
    fun nextPending(now: Long): Int? {
        if (pending == 0) return null
        if (now - pendingAt > PENDING_FOR_MS) { pending = 0; return null }
        if (waitingForCard?.invoke() == true) return null
        pending--
        return pendingKey
    }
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
        pending = 0; pendingKey = KeyEvent.KEYCODE_UNKNOWN; replaying = false
        lastKey = KeyEvent.KEYCODE_UNKNOWN
        lastAt = 0
        rowOwner = null
        waitingForCard = null
    }

    fun drop(keyCode: Int, action: Int, repeatCount: Int, now: Long, received: Long = now, downTime: Long = now): Boolean {
        val sideways = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        if (!sideways && keyCode != KeyEvent.KEYCODE_DPAD_UP && keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return false
        if (action == KeyEvent.ACTION_UP) {
            if (lastKey == keyCode) lastKey = KeyEvent.KEYCODE_UNKNOWN
            return false
        }
        if (action != KeyEvent.ACTION_DOWN) return false
        if (replaying) { lastKey = keyCode; lastAt = now; return false }
        if (repeatCount > 0 && received - now > STALE_MS) return true
        // A different arrow starts afresh; kept presses for the old one are let go.
        if (keyCode != pendingKey) pending = 0
        val held = repeatCount > 0 && now - downTime >= ACCELERATE_AFTER_MS
        val interval = when {
            !sideways -> if (held) FAST_UP_DOWN_MS else UP_DOWN_MS
            held -> FASTEST_SIDEWAYS_MS
            fastSideways -> FAST_SIDEWAYS_MS
            else -> SIDEWAYS_MS
        }
        if (repeatCount > 0 && keyCode == lastKey && now - lastAt < interval) return true
        // #931: the row is still scrolling to the last card: keep the repeat and play it once it's there.
        // A single press always goes straight through.
        if (sideways && repeatCount > 0 && waitingForCard?.invoke() == true) {
            if (pending < MAX_PENDING) { pending++; pendingKey = keyCode; pendingAt = now; onPending?.invoke() }
            return true
        }
        lastKey = keyCode
        lastAt = now
        return false
    }
}
