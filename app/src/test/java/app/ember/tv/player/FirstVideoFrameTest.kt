package app.ember.tv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstVideoFrameTest {
    private var now = 0L
    private val scheduled = mutableListOf<Runnable>()
    private lateinit var answer: (Boolean) -> Unit
    private var frames = 0
    private val retries = mutableListOf<Long>()
    private val check = FirstVideoFrame(
        { now }, { task, _ -> scheduled.add(task) }, { scheduled.remove(it) },
        { answer = it }, { retries.add(now); retries.size <= 2 }, { frames++ },
    )

    private fun poll(at: Long) {
        now = at
        scheduled.single().also { scheduled.remove(it) }.run()
    }

    @Test fun lateTrackDiscoveryStartsAFullTrialAndOnlyAFrameCompletesIt() {
        check.update(false)
        now = 8_000
        assertTrue(scheduled.isEmpty())
        check.update(true)
        check.update(true)
        poll(11_999)
        answer(false)
        assertTrue(retries.isEmpty())
        poll(12_000)
        answer(false)
        assertEquals(listOf(12_000L), retries)
        poll(12_250)
        answer(true)
        check.update(true)
        assertEquals(1, frames)
        assertTrue(scheduled.isEmpty())
    }

    @Test fun aLateCopyFromAReleasedSurfaceCannotConfirmOrRetryItsReplacement() {
        check.update(true)
        poll(0)
        val oldCopy = answer
        check.reset()
        check.update(true)
        poll(4_500)
        oldCopy(true)
        assertEquals(0, frames)
        answer(false)
        assertEquals(listOf(4_500L), retries)
        check.reset()
        assertTrue(scheduled.isEmpty())
    }

    @Test fun bufferingSuspendsRecoveryAndEachRendererGetsItsOwnTrial() {
        check.update(true)
        poll(0)
        answer(false)
        check.update(false)
        now = 15_000
        check.update(true)
        for (time in listOf(18_999L, 19_000L, 19_250L, 23_000L, 27_000L)) {
            check.update(true)
            poll(time)
            answer(false)
        }
        check.update(true)
        assertTrue(scheduled.isEmpty())
        assertEquals(listOf(19_000L, 23_000L, 27_000L), retries)
        assertEquals(0, frames)
    }
}
