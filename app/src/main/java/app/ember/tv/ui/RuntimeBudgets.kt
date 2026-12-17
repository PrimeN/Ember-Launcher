package app.ember.tv.ui

import androidx.core.content.edit

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.*
import app.ember.tv.BuildConfig
import app.ember.tv.data.FrameBudgetEvidence

/** Device-specific evidence stays outside user backups and never overrides manual performance modes. */
internal object RuntimeBudgets {
    var slowAuto by mutableStateOf(false);private set
    var pressured by mutableStateOf(false);private set
    @Volatile private var lastInput=0L
    @Volatile private var revision=0
    private val main=Handler(Looper.getMainLooper())
    private var pressureRevision=0
    fun input(){lastInput=SystemClock.elapsedRealtime()}
    fun reset(context:Context) {
        revision++;slowAuto=false
        context.applicationContext.getSharedPreferences("performance-runtime",0).edit { clear() }
    }
    fun observe(activity:Activity):()->Unit {
        val context=activity.applicationContext
        val prefs=context.getSharedPreferences("performance-runtime",0)
        slowAuto=prefs.getBoolean("slow",false) && System.currentTimeMillis()-prefs.getLong("at",0) in 0..7*86_400_000L
        if(BuildConfig.DEBUG)return {} // Debug overhead must not teach release Auto the wrong budget.
        val display = activity.window.decorView.display
        val fallbackBudget = frameIntervalNanos(display)
        val thread=HandlerThread("ember-frame-budget").apply {start()}
        var evidence=FrameBudgetEvidence(fallbackBudget)
        val attached=java.util.concurrent.atomic.AtomicBoolean(true)
        var seen=revision;val began=SystemClock.elapsedRealtime()
        val listener=Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
            if (seen != revision || dropped > 0) {
                seen = revision
                evidence = FrameBudgetEvidence(fallbackBudget)
            }
            val now = SystemClock.elapsedRealtime()
            if (dropped == 0 && attached.get() && now-began > 2000 && now-lastInput in 0..1500 &&
                !pressured && !slowAuto && metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L &&
                evidence.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION), frameDeadlineNanos(metrics, display))) {
                val observedRevision=seen
                main.post {if(attached.get() && revision==observedRevision){slowAuto=true;prefs.edit { putBoolean("slow",true); putLong("at",System.currentTimeMillis()) }}}
            }
        }
        try {activity.window.addOnFrameMetricsAvailableListener(listener,Handler(thread.looper))}
        catch(_:RuntimeException){thread.quitSafely();return {}}
        return {attached.set(false);runCatching {activity.window.removeOnFrameMetricsAvailableListener(listener)};thread.quitSafely()}
    }
    fun trim(level:Int) {
        if(!pressureLevel(level))return
        main.post {
            pressured=true;val generation=++pressureRevision
            main.postDelayed({if(generation==pressureRevision)pressured=false},30_000)
        }
        AppArtwork.clear();FrostCache.clear()
    }
    fun pressureLevel(level:Int)=level==10 || level==15 || level>=40
}

/** Use the system's deadline for this frame, with the active refresh interval on older TVs. */
internal fun frameDeadlineNanos(metrics: FrameMetrics, display: Display?): Long {
    if (Build.VERSION.SDK_INT >= 31) {
        val deadline = metrics.getMetric(FrameMetrics.DEADLINE)
        if (deadline > 0) return deadline
    }
    return frameIntervalNanos(display)
}

private fun frameIntervalNanos(display: Display?): Long {
    val rate = display?.refreshRate?.takeIf { it.isFinite() && it > 0f } ?: 60f
    return (1_000_000_000.0 / rate).toLong()
}
