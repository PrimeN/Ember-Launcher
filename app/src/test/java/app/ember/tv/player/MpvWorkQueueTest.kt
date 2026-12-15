package app.ember.tv.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvWorkQueueTest {
    @Test
    fun releaseReturnsWhileMpvIsBlockedAndDropsObsoleteCommands() {
        val deliveries = LinkedBlockingQueue<() -> Unit>()
        val reading = CountDownLatch(1)
        val readCanFinish = CountDownLatch(1)
        val cleaned = CountDownLatch(1)
        val calls = mutableListOf<String>()
        val work = MpvWorkQueue({ deliveries.add(it) }, { error("Unexpected failure") })
        try {
            work.query({
                reading.countDown()
                check(readCanFinish.await(10, TimeUnit.SECONDS))
                calls.add("read")
            }) { error("A closed player cannot update its UI") }
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            work.execute { calls.add("queued seek") }
            work.close {
                calls.add("cleanup")
                cleaned.countDown()
            }
            assertEquals(1L, cleaned.count)
            readCanFinish.countDown()
            assertTrue(cleaned.await(5, TimeUnit.SECONDS))
            assertEquals(listOf("read", "cleanup"), calls)
            assertTrue(deliveries.isEmpty())
        } finally {
            readCanFinish.countDown()
            work.close {}
        }
    }

    @Test
    fun releaseSuppressesAResultAlreadyQueuedForTheUi() {
        val deliveries = LinkedBlockingQueue<() -> Unit>()
        val work = MpvWorkQueue({ deliveries.add(it) }, { error("Unexpected failure") })
        try {
            work.query({ "snapshot" }) { error("A queued result belongs to the closed session") }
            val delivery = checkNotNull(deliveries.poll(5, TimeUnit.SECONDS))
            work.close {}
            delivery()
        } finally {
            work.close {}
        }
    }

    @Test
    fun executeAndWaitReturnsOnlyAfterTheActionRan() {
        val work = MpvWorkQueue({ it() }, { error("Unexpected failure") })
        try {
            val calls = mutableListOf<String>()
            work.execute { Thread.sleep(50); calls.add("earlier") }
            assertTrue(work.executeAndWait(5_000) { calls.add("detach") })
            assertEquals(listOf("earlier", "detach"), calls)
        } finally {
            work.close {}
        }
    }

    @Test
    fun executeAndWaitDoesNothingAfterClose() {
        val work = MpvWorkQueue({ it() }, { error("Unexpected failure") })
        work.close {}
        assertFalse(work.executeAndWait(1_000) { error("A closed player must not run work") })
    }
}
