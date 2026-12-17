package app.ember.tv.ui

import android.app.Activity
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

/**
 * Diagnostics: records slow frames, with where their time went, next to the key presses and Home
 * scrolls around them. Off unless started from Settings; it stops itself after [RECORD_MS].
 */
internal object ScrollTiming {
    private const val RECORD_MS = 60_000L
    private const val MAX_LINES = 400

    val lines = mutableStateListOf<String>()
    var recording = mutableStateOf(false)
        private set
    private val main = Handler(android.os.Looper.getMainLooper())
    private val thread by lazy { HandlerThread("ember-frame-timing").apply { start() } }
    private val watchdog by lazy { Handler(thread.looper) }
    @Volatile private var current: Recording? = null
    private var generation = 0L
    private const val SAMPLE_AFTER_MS = 24L
    private const val LONG_MESSAGE_MS = 40L

    private class Recording(val generation: Long, val window: Window) {
        val startedAt = SystemClock.elapsedRealtime()
        val deadline = Runnable { if (current === this) stop() }
        val display = window.decorView.display
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped -> frame(this, metrics, dropped) }
        @Volatile var messageStart = 0L
        val samples = java.util.concurrent.ConcurrentHashMap<String, Int>()
        @Volatile var frames = 0
        @Volatile var missedFrames = 0
        @Volatile var droppedReports = 0
        @Volatile var renderSum = 0L
        @Volatile var gpuSum = 0L
        @Volatile var mainSum = 0L

        fun expired() = SystemClock.elapsedRealtime() - startedAt >= RECORD_MS

        val sampler = object : Runnable {
            override fun run() {
                if (current !== this@Recording) return
                if (expired()) {
                    main.post(deadline)
                    return
                }
                val started = messageStart
                if (started != 0L && SystemClock.uptimeMillis() - started >= SAMPLE_AFTER_MS) {
                    where()?.let { samples.merge(it, 1, Int::plus) }
                }
                watchdog.postDelayed(this, 8)
            }
        }
    }

    private val printer = android.util.Printer { line ->
        current?.let { recording ->
            if (line.startsWith(">>>>>")) {
                recording.messageStart = SystemClock.uptimeMillis()
                recording.samples.clear()
            } else if (line.startsWith("<<<<<")) {
                val took = SystemClock.uptimeMillis() - recording.messageStart
                recording.messageStart = 0L
                if (took >= LONG_MESSAGE_MS && recording.samples.isNotEmpty()) {
                    val top = recording.samples.entries.sortedByDescending { it.value }.take(3).joinToString("; ") { it.key }
                    add(recording, "  main thread busy $took ms in: $top")
                }
            }
        }
    }

    /** The innermost Ember frames on the main thread, as file:line, so a long stretch names its code. */
    private fun where(): String? {
        val trace = android.os.Looper.getMainLooper().thread.stackTrace
        fun name(e: StackTraceElement) = e.className.substringAfterLast('.').substringBefore("$") + "." +
            e.methodName.substringBefore("$") + (if (e.lineNumber > 0) ":${e.lineNumber}" else "")
        val ours = trace.filter { it.className.startsWith("app.ember") && !it.className.contains("ScrollTiming") }.take(3)
        val system = trace.firstOrNull { !it.className.startsWith("java.") && !it.className.startsWith("dalvik.") }
        val parts = (listOfNotNull(system?.takeIf { !it.className.startsWith("app.ember") }) + ours).map(::name).distinct()
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" < ")
    }

    fun start(activity: Activity) {
        stop()
        lines.clear()
        val session = Recording(++generation, activity.window)
        current = session
        recording.value = true
        runCatching { session.window.addOnFrameMetricsAvailableListener(session.listener, watchdog) }
        main.looper.setMessageLogging(printer)
        main.postDelayed(session.deadline, RECORD_MS)
        watchdog.post(session.sampler)
        add(session, "Recording for ${RECORD_MS / 1000} s. Frames that miss their deadlines are listed.")
    }

    fun stop(activity: Activity) {
        if (current?.window === activity.window) stop()
    }

    fun stop() {
        val session = current ?: return
        current = null
        recording.value = false
        main.removeCallbacks(session.deadline)
        watchdog.removeCallbacks(session.sampler)
        runCatching { session.window.removeOnFrameMetricsAvailableListener(session.listener) }
        main.looper.setMessageLogging(null)
        val frames = session.frames
        if (frames > 0) add(session, "Summary: ${session.missedFrames} deadline misses in $frames recorded frames. " +
            "Average per frame: main thread ${session.mainSum / frames} ms, render ${session.renderSum / frames} ms, " +
            "graphics chip ${session.gpuSum / frames} ms.")
        if (session.droppedReports > 0) add(session, "Missing frame reports: ${session.droppedReports}.")
        add(session, "Stopped.")
    }

    /** A key press or scroll, so slow frames can be read against what caused them. */
    fun event(text: String) {
        val session = current ?: return
        if (session.expired()) main.post(session.deadline) else add(session, text)
    }

    private fun frame(session: Recording, m: FrameMetrics, dropped: Int) {
        if (current !== session) return
        if (session.expired()) { main.post(session.deadline); return }
        session.droppedReports += dropped
        val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
        if (total <= 0) return
        val deadline = frameDeadlineNanos(m, session.display)
        fun ms(id: Int) = m.getMetric(id) / 1_000_000
        session.frames++
        session.mainSum += ms(FrameMetrics.ANIMATION_DURATION) + ms(FrameMetrics.LAYOUT_MEASURE_DURATION) + ms(FrameMetrics.DRAW_DURATION)
        session.renderSum += ms(FrameMetrics.COMMAND_ISSUE_DURATION) + ms(FrameMetrics.SWAP_BUFFERS_DURATION)
        if (android.os.Build.VERSION.SDK_INT >= 31) session.gpuSum += ms(FrameMetrics.GPU_DURATION)
        if (total <= deadline) return
        session.missedFrames++
        val gpu = if (android.os.Build.VERSION.SDK_INT >= 31) " gpu ${ms(FrameMetrics.GPU_DURATION)}" else ""
        add(session, "slow frame ${total / 1_000_000} ms (deadline ${deadline / 1_000_000.0} ms): waited ${ms(FrameMetrics.UNKNOWN_DELAY_DURATION)}, " +
            "input ${ms(FrameMetrics.INPUT_HANDLING_DURATION)}, compose/animation ${ms(FrameMetrics.ANIMATION_DURATION)}, " +
            "layout ${ms(FrameMetrics.LAYOUT_MEASURE_DURATION)}, draw ${ms(FrameMetrics.DRAW_DURATION)}, " +
            "sync ${ms(FrameMetrics.SYNC_DURATION)}, render ${ms(FrameMetrics.COMMAND_ISSUE_DURATION) + ms(FrameMetrics.SWAP_BUFFERS_DURATION)}$gpu")
    }

    private fun add(session: Recording, text: String) {
        val line = "+%6d ms  %s".format(SystemClock.elapsedRealtime() - session.startedAt, text)
        main.post {
            if (session.generation != generation) return@post
            lines.add(line)
            if (lines.size > MAX_LINES) lines.removeRange(0, lines.size - MAX_LINES)
        }
    }
}
