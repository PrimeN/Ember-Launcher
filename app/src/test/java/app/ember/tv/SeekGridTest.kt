package app.ember.tv

import app.ember.tv.player.SeekGrid
import org.junit.Assert.assertEquals
import org.junit.Test

class SeekGridTest {
    private val hour = 3_600_000L

    @Test fun stepsMoveWholePicturesFromTheNearestOne() {
        assertEquals(20_000L, SeekGrid.step(12_300, 10_000, 10_000, hour))   // nearest 10 s, one on
        assertEquals(40_000L, SeekGrid.step(26_000, 10_000, 10_000, hour))   // nearest is 30 s, one on is 40 s
    }

    @Test fun shortStepsStillMoveOnePictureAndLongStepsSeveral() {
        assertEquals(10_000L, SeekGrid.step(0, 5_000, 10_000, hour))
        assertEquals(30_000L, SeekGrid.step(0, 30_000, 10_000, hour))
        assertEquals(0L, SeekGrid.step(14_000, -10_000, 10_000, hour))
    }

    @Test fun clampedToTheVideo() {
        assertEquals(0L, SeekGrid.step(3_000, -10_000, 10_000, hour))
        assertEquals(hour, SeekGrid.step(hour - 2_000, 10_000, 10_000, hour))
    }
}
