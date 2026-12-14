package app.ember.tv

import android.view.KeyEvent
import app.ember.tv.ui.RepeatThrottle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #757: held arrows move one step per gate; single presses always go through. */
class RepeatThrottleTest {
    private val down = KeyEvent.ACTION_DOWN
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT

    @org.junit.Before fun clean() { RepeatThrottle.reset(); RepeatThrottle.fastSideways = false }

    @Test fun aSinglePressIsNeverDropped() {
        assertFalse(RepeatThrottle.drop(right, down, 0, 1_000))
        assertFalse(RepeatThrottle.drop(right, down, 0, 1_001))
    }

    @Test fun heldRepeatsFollowTheGate() {
        assertFalse(RepeatThrottle.drop(right, down, 1, 10_000))
        assertTrue(RepeatThrottle.drop(right, down, 2, 10_040))
        assertFalse(RepeatThrottle.drop(right, down, 3, 10_081))
        assertTrue(RepeatThrottle.drop(KeyEvent.KEYCODE_DPAD_DOWN, down, 1, 10_150))
    }

    @Test fun fastSidewaysHasAShorterGate() {
        RepeatThrottle.fastSideways = true
        assertFalse(RepeatThrottle.drop(right, down, 1, 20_000))
        assertFalse(RepeatThrottle.drop(right, down, 2, 20_050))
        RepeatThrottle.fastSideways = false
    }
}
