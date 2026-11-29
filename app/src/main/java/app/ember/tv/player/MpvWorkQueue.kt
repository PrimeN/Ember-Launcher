package app.ember.tv.player

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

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
