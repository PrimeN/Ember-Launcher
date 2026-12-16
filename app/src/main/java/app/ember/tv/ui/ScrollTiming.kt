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
    private const val SLOW_NS = 20_000_000L
    private const val MAX_LINES = 400

    val lines = mutableStateListOf<String>()
    var recording = mutableStateOf(false)
        private set
    @Volatile private var startedAt = 0L
    @Volatile private var active = false
    private var window: Window? = null
    private var listener: Window.OnFrameMetricsAvailableListener? = null
    private val thread by lazy { HandlerThread("ember-frame-timing").apply { start() } }
    private val watchdog by lazy { Handler(thread.looper) }

    // Main-thread sampler: which code (file and line) runs during a long message or frame.
    @Volatile private var messageStart = 0L
    @Volatile private var messageSeq = 0L
    private val samples = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private const val SAMPLE_AFTER_MS = 24L
    private const val LONG_MESSAGE_MS = 40L

    // Totals for the summary line.
    @Volatile private var frames = 0
    @Volatile private var renderSum = 0L
    @Volatile private var gpuSum = 0L
    @Volatile private var mainSum = 0L

    private val printer = android.util.Printer { line ->
        if (line.startsWith(">>>>>")) { messageSeq++; messageStart = SystemClock.uptimeMillis(); samples.clear() }
        else if (line.startsWith("<<<<<")) {
            val took = SystemClock.uptimeMillis() - messageStart
            messageStart = 0L
            if (took >= LONG_MESSAGE_MS && samples.isNotEmpty()) {
                val top = samples.entries.sortedByDescending { it.value }.take(3).joinToString("; ") { it.key }
                add("  main thread busy $took ms in: $top")
            }
        }
    }

    private val sampler = object : Runnable {
        override fun run() {
            if (!active) return
            val started = messageStart
            if (started != 0L && SystemClock.uptimeMillis() - started >= SAMPLE_AFTER_MS) {
                where()?.let { samples.merge(it, 1, Int::plus) }
            }
            watchdog.postDelayed(this, 8)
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
        startedAt = SystemClock.elapsedRealtime()
        active = true
        recording.value = true
        val w = activity.window
        val l = Window.OnFrameMetricsAvailableListener { _, metrics, _ -> frame(metrics) }
        runCatching { w.addOnFrameMetricsAvailableListener(l, Handler(thread.looper)) }
        window = w; listener = l
        frames = 0; renderSum = 0; gpuSum = 0; mainSum = 0
        android.os.Looper.getMainLooper().setMessageLogging(printer)
        watchdog.post(sampler)
        add("Recording for ${RECORD_MS / 1000} s. Frames slower than ${SLOW_NS / 1_000_000} ms are listed.")
    }

    fun stop() {
        val w = window; val l = listener
        if (w != null && l != null) runCatching { w.removeOnFrameMetricsAvailableListener(l) }
        window = null; listener = null
        android.os.Looper.getMainLooper().setMessageLogging(null)
        watchdog.removeCallbacks(sampler)
        if (active && frames > 0) add("Summary: $frames frames. Average per frame: main thread ${mainSum / frames} ms, " +
            "render ${renderSum / frames} ms, graphics chip ${gpuSum / frames} ms. Below 16 ms each keeps 60 fps.")
        if (active) add("Stopped.")
        active = false
        recording.value = false
    }

    /** A key press or scroll, so slow frames can be read against what caused them. */
    fun event(text: String) {
        if (!active) return
        if (SystemClock.elapsedRealtime() - startedAt > RECORD_MS) { stopOnMain(); return }
        add(text)
    }

    private fun frame(m: FrameMetrics) {
        if (!active) return
        if (SystemClock.elapsedRealtime() - startedAt > RECORD_MS) { stopOnMain(); return }
        val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
        fun ms(id: Int) = m.getMetric(id) / 1_000_000
        frames++
        mainSum += ms(FrameMetrics.ANIMATION_DURATION) + ms(FrameMetrics.LAYOUT_MEASURE_DURATION) + ms(FrameMetrics.DRAW_DURATION)
        renderSum += ms(FrameMetrics.COMMAND_ISSUE_DURATION) + ms(FrameMetrics.SWAP_BUFFERS_DURATION)
        if (android.os.Build.VERSION.SDK_INT >= 31) gpuSum += ms(FrameMetrics.GPU_DURATION)
        if (total < SLOW_NS) return
        val gpu = if (android.os.Build.VERSION.SDK_INT >= 31) " gpu ${ms(FrameMetrics.GPU_DURATION)}" else ""
        add("slow frame ${total / 1_000_000} ms: waited ${ms(FrameMetrics.UNKNOWN_DELAY_DURATION)}, " +
            "input ${ms(FrameMetrics.INPUT_HANDLING_DURATION)}, compose/animation ${ms(FrameMetrics.ANIMATION_DURATION)}, " +
            "layout ${ms(FrameMetrics.LAYOUT_MEASURE_DURATION)}, draw ${ms(FrameMetrics.DRAW_DURATION)}, " +
            "sync ${ms(FrameMetrics.SYNC_DURATION)}, render ${ms(FrameMetrics.COMMAND_ISSUE_DURATION) + ms(FrameMetrics.SWAP_BUFFERS_DURATION)}$gpu")
    }

    private fun stopOnMain() = Handler(android.os.Looper.getMainLooper()).post { if (active) stop() }

    private fun add(text: String) {
        val line = "+%6d ms  %s".format(SystemClock.elapsedRealtime() - startedAt, text)
        Handler(android.os.Looper.getMainLooper()).post {
            lines.add(line)
            if (lines.size > MAX_LINES) lines.removeRange(0, lines.size - MAX_LINES)
        }
    }
}
