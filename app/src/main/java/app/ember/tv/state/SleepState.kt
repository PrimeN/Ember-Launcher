package app.ember.tv.state

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.ember.tv.data.SleepTimer
import app.ember.tv.ui.QuickActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Quick settings > Sleep timer. Split out of HomeViewModel. */
class SleepState(
    private val app: Application,
    private val scope: CoroutineScope,
) {
    var sleepMinutes by mutableIntStateOf(0); private set
    var sleepLeftText by mutableStateOf<String?>(null); private set
    var paused by mutableStateOf(false); private set
    /** #792: whole minutes left on a running or paused timer (after any added minutes); null when off. */
    var minutesLeft by mutableStateOf<Int?>(null); private set
    private var deadline = 0L
    private var pausedRemaining = 0L
    private var sleepJob: Job? = null
    internal var nowMillis: () -> Long = { android.os.SystemClock.elapsedRealtime() }
    internal var pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
    internal var onSleep: () -> Unit = { SleepTimer.fire(); QuickActions.screensaver(app) }

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepMinutes = minutes.coerceAtLeast(0)
        sleepLeftText = null
        minutesLeft = null
        paused = false
        pausedRemaining = 0
        deadline = 0
        if (sleepMinutes > 0) start(sleepMinutes * 60_000L)
    }

    fun togglePause() {
        if (sleepMinutes == 0) return
        if (paused) {
            val remaining = pausedRemaining
            pausedRemaining = 0
            paused = false
            start(remaining)
            return
        }
        val remaining = deadline - nowMillis()
        if (remaining <= 0) return
        sleepJob?.cancel()
        pausedRemaining = remaining
        paused = true
        updateText(remaining)
    }

    fun extend(minutes: Int) {
        if (minutes <= 0 || sleepMinutes == 0) return
        val remaining = (if (paused) pausedRemaining else deadline - nowMillis()).coerceAtLeast(0)
        val extended = (remaining + minutes * 60_000L).coerceAtMost(180 * 60_000L)
        if (paused) {
            pausedRemaining = extended
            updateText(extended)
        } else start(extended)
    }

    private fun start(remaining: Long) {
        sleepJob?.cancel()
        deadline = nowMillis() + remaining
        updateText(remaining)
        sleepJob = scope.launch {
            while (true) {
                val left = deadline - nowMillis()
                if (left <= 0) break
                updateText(left)
                pause(30_000L.coerceAtMost(left))
            }
            ensureActive()
            sleepMinutes = 0
            sleepLeftText = null
            minutesLeft = null
            deadline = 0
            onSleep()
        }
    }

    private fun updateText(remaining: Long) {
        val minutes = (remaining + 59_999) / 60_000
        minutesLeft = minutes.toInt()
        sleepLeftText = if (paused) "Paused · $minutes min left"
            else "Sleeping in $minutes min. Stops what is playing and starts the screensaver."
    }
}
