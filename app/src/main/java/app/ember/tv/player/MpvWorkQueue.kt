package app.ember.tv.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Owns all calls into an active mpv instance, including destruction after an outstanding call. */
internal class MpvWorkQueue(
    private val deliver: (() -> Unit) -> Unit,
    private val failed: () -> Unit,
) {
    private val executor = ThreadPoolExecutor(
        1, 1, 0, TimeUnit.MILLISECONDS, LinkedBlockingQueue(),
    ) { task -> Thread(task, "Ember-mpv").apply { isDaemon = true } }
    @Volatile private var closed = false

    // Submission and close run on the application's player thread.
    fun execute(action: () -> Unit) {
        if (closed) return
        executor.execute {
            if (!closed) {
                try {
                    action()
                } catch (_: Exception) {
                    publish(failed)
                } catch (_: LinkageError) {
                    publish(failed)
                }
            }
        }
    }

    /**
     * Runs [action] on the mpv thread and blocks until it finishes or [timeoutMs] passes, for work that
     * must be done before the caller returns (a surface that is about to be destroyed). True when it ran.
     */
    fun executeAndWait(timeoutMs: Long, action: () -> Unit): Boolean {
        if (closed) return false
        val finished = CountDownLatch(1)
        val ran = AtomicBoolean(false)
        executor.execute {
            try {
                if (!closed) {
                    action()
                    ran.set(true)
                }
            } catch (_: Exception) {
                publish(failed)
            } catch (_: LinkageError) {
                publish(failed)
            } finally {
                finished.countDown()
            }
        }
        val completed = try {
            finished.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        return completed && ran.get()
    }

    fun <T> query(read: () -> T, received: (T) -> Unit) {
        execute {
            val result = read()
            publish { received(result) }
        }
    }

    private fun publish(action: () -> Unit) {
        if (!closed) deliver { if (!closed) action() }
    }

    fun close(cleanup: () -> Unit) {
        if (closed) return
        closed = true
        executor.queue.clear()
        executor.execute(cleanup)
        executor.shutdown()
    }
}
