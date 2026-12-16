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
        add("Recording for ${RECORD_MS / 1000} s. Frames slower than ${SLOW_NS / 1_000_000} ms are listed.")
    }

    fun stop() {
        val w = window; val l = listener
        if (w != null && l != null) runCatching { w.removeOnFrameMetricsAvailableListener(l) }
        window = null; listener = null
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
        if (total < SLOW_NS) return
        fun ms(id: Int) = m.getMetric(id) / 1_000_000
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
