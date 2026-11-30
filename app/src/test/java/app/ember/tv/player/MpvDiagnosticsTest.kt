package app.ember.tv.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvDiagnosticsTest {
    @Test
    fun aStalledWorkerLeavesTheActualPositionReadableAndAgesThePendingQuery() {
        var now = 10_000L
        val diagnostics = MpvDiagnostics { now }
        diagnostics.receivedPosition(24_000, now)
        assertTrue(diagnostics.beginQuery())
        diagnostics.finishQuery(now)
        val started = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val deliveries = LinkedBlockingQueue<() -> Unit>()
        val worker = MpvWorkQueue({ deliveries.add(it) }, { error("Unexpected worker failure") })
        try {
            now = 11_000
            assertTrue(diagnostics.beginQuery())
            worker.query({
                started.countDown()
                check(proceed.await(10, TimeUnit.SECONDS))
                17_000L
            }, diagnostics::finishQuery)
            assertTrue(started.await(5, TimeUnit.SECONDS))

            now = 17_000
            val snapshot = diagnostics.snapshot()
            assertEquals("0:24 · 7 s ago", snapshot.positionLabel())
            assertEquals("Waiting 6 s", snapshot.queryLabel())
            assertEquals(7_000L, snapshot.sampleAgeMs)
            assertFalse(diagnostics.beginQuery())

            proceed.countDown()
            checkNotNull(deliveries.poll(5, TimeUnit.SECONDS)).invoke()
            assertEquals("Read <1 s ago", diagnostics.snapshot().queryLabel())
            assertEquals(24_000L, diagnostics.snapshot().positionMs)
        } finally {
            proceed.countDown()
            worker.close {}
        }
    }

    @Test
    fun aNewFileClearsOlderSamplesAndDoesNotStartASecondQuery() {
        val diagnostics = MpvDiagnostics { 10_000L }
        diagnostics.receivedPosition(240, 9_000)
        assertTrue(diagnostics.beginQuery())
        diagnostics.resetFile()
        assertFalse(diagnostics.beginQuery())
        assertNull(diagnostics.snapshot().positionMs)
        diagnostics.finishQuery(null)
        assertEquals("No sample", diagnostics.snapshot().queryLabel())
        assertTrue(diagnostics.beginQuery())
    }
}
