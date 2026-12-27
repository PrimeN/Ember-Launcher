package app.ember.tv

import android.view.KeyEvent
import app.ember.tv.ui.RepeatThrottle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test

/** #757: held arrows move one step per gate; single presses always go through. */
class RepeatThrottleTest {
    private val down = KeyEvent.ACTION_DOWN
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT

    @org.junit.Before fun clean() { RepeatThrottle.reset(); RepeatThrottle.fastSideways = false }

    @After fun release() { RepeatThrottle.reset(); RepeatThrottle.fastSideways = false }

    /** #931: a repeat queued while Ember was busy doesn't carry focus on after the key is let go. */
    @Test fun aLateRepeatIsDroppedButALatePressIsNot() {
        assertFalse(RepeatThrottle.drop(right, down, 1, 5_000, received = 5_100))
        assertTrue(RepeatThrottle.drop(right, down, 2, 5_200, received = 5_400))
        assertFalse(RepeatThrottle.drop(right, down, 0, 6_000, received = 6_500))
    }

    @Test fun aSinglePressIsNeverDropped() {
        assertFalse(RepeatThrottle.drop(right, down, 0, 1_000))
        assertFalse(RepeatThrottle.drop(right, down, 0, 1_001))
    }

    @Test fun heldRepeatsFollowTheGate() {
        assertFalse(RepeatThrottle.drop(right, down, 1, 10_000))
        assertTrue(RepeatThrottle.drop(right, down, 2, 10_040))
        assertFalse(RepeatThrottle.drop(right, down, 3, 10_081))
        assertFalse(RepeatThrottle.drop(KeyEvent.KEYCODE_DPAD_DOWN, down, 1, 10_150))
    }

    @Test fun fastSidewaysHasAShorterGate() {
        RepeatThrottle.fastSideways = true
        assertFalse(RepeatThrottle.drop(right, down, 1, 20_000))
        assertFalse(RepeatThrottle.drop(right, down, 2, 20_050))
        RepeatThrottle.fastSideways = false
    }

    @Test fun aRowBlockedRepeatDoesNotSpendTheNextAvailableMove() {
        var waiting = true
        val owner = Any()
        RepeatThrottle.focusedRow(owner) { waiting }
        assertFalse(RepeatThrottle.drop(right, down, 0, 1_000))
        assertTrue(RepeatThrottle.drop(right, down, 1, 1_100))
        waiting = false
        assertFalse(RepeatThrottle.drop(right, down, 2, 1_101))
        assertTrue(RepeatThrottle.drop(right, down, 3, 1_140))
    }

    @Test fun reversalAndReleaseDoNotInheritTheBlockedDirection() {
        val owner = Any()
        val left = KeyEvent.KEYCODE_DPAD_LEFT
        RepeatThrottle.focusedRow(owner) { true }
        assertFalse(RepeatThrottle.drop(right, down, 0, 1_000))
        assertTrue(RepeatThrottle.drop(right, down, 1, 1_100))
        assertFalse(RepeatThrottle.drop(left, down, 0, 1_101))
        assertTrue(RepeatThrottle.drop(left, down, 1, 1_190))
        assertFalse(RepeatThrottle.drop(left, KeyEvent.ACTION_UP, 0, 1_191))
        RepeatThrottle.clearRow(owner)
        assertFalse(RepeatThrottle.drop(left, down, 0, 1_192))
        assertFalse(RepeatThrottle.drop(left, down, 1, 1_280))
    }

    /** #931: after a second of holding, steps come faster. */
    @Test fun aLongHoldSpeedsUp() {
        val downKey = KeyEvent.KEYCODE_DPAD_DOWN
        assertFalse(RepeatThrottle.drop(downKey, down, 1, 30_000, downTime = 29_950))
        assertTrue(RepeatThrottle.drop(downKey, down, 2, 30_070, downTime = 29_950))
        assertFalse(RepeatThrottle.drop(downKey, down, 20, 31_000, downTime = 29_950))
        assertFalse(RepeatThrottle.drop(downKey, down, 21, 31_070, downTime = 29_950))
    }

    /** #931: repeats made while the row catches up are kept and played, up to a few. */
    @Test fun repeatsWhileTheRowCatchesUpAreKept() {
        var waiting = true
        val owner = Any()
        RepeatThrottle.focusedRow(owner) { waiting }
        assertFalse(RepeatThrottle.drop(right, down, 0, 1_000))
        repeat(5) { assertTrue(RepeatThrottle.drop(right, down, it + 1, 1_100L + it * 90)) }
        assertEquals(RepeatThrottle.MAX_PENDING, RepeatThrottle.pending)
        assertEquals(null, RepeatThrottle.nextPending(1_500))
        waiting = false
        assertEquals(right, RepeatThrottle.nextPending(1_520))
        assertEquals(RepeatThrottle.MAX_PENDING - 1, RepeatThrottle.pending)
        // Kept presses go stale if the row never catches up in time.
        assertEquals(null, RepeatThrottle.nextPending(5_000))
        RepeatThrottle.clearRow(owner)
    }
}
