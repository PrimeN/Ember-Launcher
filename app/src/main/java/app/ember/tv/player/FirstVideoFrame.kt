package app.ember.tv.player

/** One outstanding frame probe for the current file, surface and renderer. All callbacks run on the player thread. */
internal class FirstVideoFrame(
    private val now: () -> Long,
    private val post: (Runnable, Long) -> Unit,
    private val remove: (Runnable) -> Unit,
    private val probe: ((Boolean) -> Unit) -> Unit,
    private val retryOutput: () -> Boolean,
    private val firstFrame: () -> Unit,
) {
    private var pending: Runnable? = null
    private var finished = false

    fun reset() {
        update(false)
        finished = false
    }

    fun update(ready: Boolean) {
        if (!ready) {
            pending?.let(remove)
            pending = null
        } else if (!finished && pending == null) {
            val check = object : Runnable {
                var deadline = now() + 4_000
                override fun run() {
                    probe { hasFrame ->
                        // An asynchronous surface read can finish after a switch or release.
                        if (pending !== this) return@probe
                        if (hasFrame) {
                            finished = true
                            pending = null
                            firstFrame()
                            return@probe
                        }
                        if (now() >= deadline) {
                            if (!retryOutput()) {
                                finished = true
                                pending = null
                                return@probe
                            }
                            deadline = now() + 4_000
                        }
                        if (pending === this) post(this, 250)
                    }
                }
            }
            pending = check
            post(check, 0)
        }
    }
}
