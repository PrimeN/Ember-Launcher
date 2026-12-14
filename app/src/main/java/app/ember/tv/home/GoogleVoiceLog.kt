package app.ember.tv.home

import android.content.Context
import android.content.pm.PackageManager

/**
 * #731: Google's voice app (Google Assistant and Gemini on Google TV) writes what it heard to the TV's log, then
 * opens the title on Google TV's own page, addressed to Google's home app by name, so no other app can answer it.
 * Ember reads those two lines instead: what was heard, then that a title page is being opened, and opens the title
 * in Ember. Other requests (weather, settings, apps) are left to Google.
 */
internal object GoogleVoiceLog {
    const val READ_LOGS = "android.permission.READ_LOGS"
    private val heardLine = Regex("Final ASR result[^:]*:\\s*(.+)$")
    private const val TITLE_PAGE = "LX_ENTITY_PAGE_EXECUTION_START"
    /** A title page further than this from what was heard belongs to another request. */
    const val PAIR_MS = 20_000L

    /** #740: Google opening an app (Gemini sends a title straight to Prime Video, say). */
    private const val OPEN_APP = "Handling RobinOp: OPEN_APP"
    /** #740: asking for an app itself ("open YouTube") is never taken for a title. */
    private val appRequest = Regex("^(please\\s+)?(open|launch|start|go to|switch to|show me the)\\b", RegexOption.IGNORE_CASE)

    sealed interface Line {
        data class Heard(val words: String) : Line
        data object TitlePage : Line
        data object OpenApp : Line
    }

    fun parse(line: String): Line? {
        heardLine.find(line)?.let { m -> m.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let { return Line.Heard(it) } }
        return when {
            TITLE_PAGE in line -> Line.TitlePage
            OPEN_APP in line -> Line.OpenApp
            else -> null
        }
    }

    /** What Ember should open, and whether Google was sending it to another app rather than its own title page. */
    data class Request(val words: String, val otherApp: Boolean)

    /**
     * Pairs a title page with the words heard just before it. Google's title page also comes with an OPEN_APP,
     * after it; an OPEN_APP with no title page first is Google sending the title to another app.
     */
    class Pairing {
        private var words: String? = null
        private var at = 0L
        fun feed(line: Line, now: Long): Request? = when (line) {
            is Line.Heard -> { words = line.words; at = now; null }
            Line.TitlePage -> words?.takeIf { now - at <= PAIR_MS }?.let { Request(it, otherApp = false) }.also { words = null }
            Line.OpenApp -> words?.takeIf { now - at <= PAIR_MS && !appRequest.containsMatchIn(it.trim()) }
                ?.let { Request(it, otherApp = true) }.also { words = null }
        }
    }

    fun canRead(context: Context) = context.checkSelfPermission(READ_LOGS) == PackageManager.PERMISSION_GRANTED

    /** Follows the log from now on, on its own thread, and calls [onTitle] with the words for each title request. */
    class Watcher(private val onTitle: (Request) -> Unit) {
        @Volatile private var process: Process? = null
        @Volatile private var stopped = false
        val running get() = process != null

        fun start() {
            if (process != null) return
            stopped = false
            Thread({
                val pairing = Pairing()
                while (!stopped) {
                    val p = runCatching {
                        ProcessBuilder("logcat", "-v", "brief", "-T", "1",
                            "katniss_search_ConversationImpl:I", "katniss_search_AppFlowEventLoggerImpl:I",
                            "katniss_search_RobinOpRequestStreamHandlerImpl:I", "*:S")
                            .redirectErrorStream(true).start()
                    }.getOrNull() ?: break
                    process = p
                    runCatching {
                        p.inputStream.bufferedReader().forEachLine { raw ->
                            if (stopped) return@forEachLine
                            parse(raw)?.let { line -> pairing.feed(line, android.os.SystemClock.elapsedRealtime())?.let(onTitle) }
                        }
                    }
                    process = null
                    if (!stopped) Thread.sleep(5_000) // logcat ended (the TV restarted it); follow again.
                }
                process = null
            }, "ember-google-voice").apply { isDaemon = true; start() }
        }

        fun stop() {
            stopped = true
            process?.destroy()
            process = null
        }
    }
}
