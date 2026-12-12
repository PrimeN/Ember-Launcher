package app.ember.tv.home

import kotlinx.coroutines.launch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * #725: on Chromecast-style remotes the mic button never reaches apps as a key; it opens Google's listening
 * screen directly. Ember watches for that screen, reads the words it shows, closes it and searches in Ember.
 */
internal object GoogleVoice {
    /** Google's voice search and Assistant on Android TV and Google TV. */
    val PACKAGES = setOf("com.google.android.katniss", "com.google.android.apps.tvsearch",
        "com.google.android.googlequicksearchbox", "com.google.android.apps.googleassistant")

    /** Google's own prompts and labels, never what you said. */
    private val prompts = Regex(
        "^(?:listening|listening\\.\\.\\.|listening…|speak now|say something|try saying.*|hi[,!]? how can i help.*|how can i help.*|" +
            "searching.*|ok google|hey google|cancel|search|google|google assistant|assistant|mic|microphone|" +
            "tap to speak|didn't catch that.*|sorry.*|there are several ways to watch.*|pick an app.*)$",
        RegexOption.IGNORE_CASE)

    /** What you said, picked from the texts on Google's screen: the longest that isn't one of its prompts. */
    fun transcript(texts: List<String>): String? = texts.asSequence()
        .map { it.trim().trim('"', '“', '”', '\'').trim() }
        .filter { it.length >= 2 && it.length <= 120 && !prompts.matches(it) && it.any(Char::isLetterOrDigit) }
        .maxByOrNull { it.length }

    /** Seconds of no change in the words before they count as finished. */
    const val SETTLE_MS = 1_200L
    /** How long Ember waits for any words before listening itself instead. */
    const val GIVE_UP_MS = 10_000L
}

/** #725: "Test the mic button": what Ember saw after the last press, shown under the Mic button setting. */
internal object MicProbe {
    var armedUntil = 0L
        private set
    var result by mutableStateOf<String?>(null)
        private set

    fun arm(now: Long) { armedUntil = now + 15_000; result = "Press the mic button on the remote now…" }
    fun armed(now: Long) = now < armedUntil
    fun saw(now: Long, what: String) { if (armed(now)) { result = what; armedUntil = 0 } }
    fun timedOut(now: Long) { if (armedUntil in 1..now) { armedUntil = 0; result = "Nothing reached Ember in 15 seconds: no key, and no Google listening screen." } }
}

/**
 * #726: with Google TV's home switched off, Google Assistant or Gemini has nowhere to show a title. To route that
 * request to Ember we first need to see what it tries to open; System access can read the TV's own log for that.
 */
internal object VoiceRequestCapture {
    /** Lines worth showing: activity starts, failed starts, and Google's voice and Gemini apps. */
    private const val PATTERN =
        "START u0|ActivityTaskManager|ActivityNotFound|No Activity found|Unable to find|launcherx|katniss|tvsearch|" +
            "gemini|bard|googlequicksearchbox|assistant|VoiceInteraction|act=|dat=|cmp="
    private val worth = Regex(PATTERN, RegexOption.IGNORE_CASE)

    /**
     * #728: the whole log is too much to carry back over the debugging link, so the TV filters it first and
     * only the matching lines come back. timeout stops logcat if it doesn't finish; the echo marks the end.
     */
    private const val FILTER = " 2>&1 | grep -iE '$PATTERN' | tail -n 120; echo ember-ok"

    /** #729: no clearing; only lines since [startedAt] (this TV's own clock) are read. */
    fun readCommand(startedAt: Long): String {
        val since = java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.ROOT).format(java.util.Date(startedAt))
        return "timeout 15 logcat -d -v time -T '$since'$FILTER"
    }

    // #729: the capture lives here, not in the dialog, so it carries on while Google's page is open and the
    // result is waiting when you come back to Ember.
    var status by mutableStateOf("")
        private set
    var lines by mutableStateOf<List<String>>(emptyList())
        private set
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var job: kotlinx.coroutines.Job? = null
    private const val NOT_CONNECTED = "System access isn't connected. Connect it in Settings › System › System access."

    fun start(context: android.content.Context) {
        val ctx = context.applicationContext
        job?.cancel()
        lines = emptyList()
        job = scope.launch {
            status = "Preparing…"
            if (app.ember.tv.system.SystemAccess.run(ctx, "echo ember-ok", timeoutMs = 10_000) == null) {
                status = NOT_CONNECTED; return@launch
            }
            val startedAt = System.currentTimeMillis()
            running = true
            for (left in 30 downTo 1) {
                status = "Now press the mic and ask for a film, e.g. \"Play Spider-Man: Far From Home\". Reading the log in $left s…"
                kotlinx.coroutines.delay(1_000)
            }
            readLog(ctx, startedAt)
        }
    }

    fun readNow(context: android.content.Context) {
        val ctx = context.applicationContext
        val startedAt = System.currentTimeMillis() - 60_000
        job?.cancel()
        job = scope.launch { readLog(ctx, startedAt) }
    }

    fun stop() { job?.cancel(); running = false }

    private suspend fun readLog(ctx: android.content.Context, startedAt: Long) {
        status = "Reading the TV's log…"
        val log = app.ember.tv.system.SystemAccess.run(ctx, readCommand(startedAt), timeoutMs = 25_000)
        running = false
        if (log == null) {
            status = if (app.ember.tv.system.SystemAccess.state.value == app.ember.tv.system.SystemAccess.State.CONNECTED)
                "System access is connected, but the TV didn't answer in time. Try again." else NOT_CONNECTED
            return
        }
        lines = relevant(log)
        status = if (lines.isEmpty()) "Nothing from Google's voice apps in the log. Try again, and ask within 30 seconds." else
            "${lines.size} lines. Take photos of these (scroll down for more) and send them to me."
    }

    /** While a capture runs, the mic setting steps aside so Google handles the request as usual. */
    var running by mutableStateOf(false)

    fun relevant(log: String, max: Int = 80): List<String> =
        log.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && worth.containsMatchIn(it) }
            .map { if (it.length > 260) it.take(260) + "…" else it }.toList().takeLast(max)
}
