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

    private val TAGS = listOf("katniss_search_ConversationImpl:I", "katniss_search_AppFlowEventLoggerImpl:I",
        "katniss_search_RobinOpRequestStreamHandlerImpl:I")

    /**
     * Follows the log from now on, on its own thread, and calls [onTitle] with each title request.
     * #751: through System access when it's connected (the shell reads the log without Android's "Allow one-time
     * access" prompt); otherwise in Ember itself, which needs the log permission and Android's prompt.
     */
    class Watcher(context: Context, private val onTitle: (Request) -> Unit) {
        private val ctx = context.applicationContext
        @Volatile private var source: java.io.Closeable? = null
        @Volatile private var thread: Thread? = null
        /** #743: each start gets its own number; an older follower that's still winding down stops for good. */
        @Volatile private var generation = 0
        val running get() = source != null

        /** Ember can follow the log one way or the other. */
        fun possible() = canRead(ctx) || app.ember.tv.system.SystemAccess.canWriteSettings(ctx)

        fun start() {
            if (thread?.isAlive == true && source != null) return
            val mine = ++generation
            runCatching { source?.close() }
            thread = Thread({
                val pairing = Pairing()
                var shellWorks = true
                while (mine == generation) {
                    // #753: a System access stream that can't be opened means Ember reads the log itself from now on.
                    val opened = (if (shellWorks) openShell().also { if (it == null) shellWorks = false } else null) ?: openInProcess()
                    if (opened == null) { if (mine == generation) Thread.sleep(30_000); continue }
                    val (input, closeable, viaShell) = opened
                    source = closeable
                    // Opening can take seconds; a stop or a newer start in the meantime means this one is stale.
                    if (mine != generation) {
                        runCatching { closeable.close() }
                        if (source === closeable) source = null
                        break
                    }
                    // logcat writes a line straight away ("beginning of main"); silence means this way doesn't work.
                    val gotLine = java.util.concurrent.atomic.AtomicBoolean(false)
                    if (viaShell) Thread({
                        Thread.sleep(6_000)
                        if (!gotLine.get()) runCatching { closeable.close() }
                    }, "ember-google-voice-check").apply { isDaemon = true; start() }
                    runCatching {
                        input.bufferedReader().forEachLine { raw ->
                            gotLine.set(true)
                            if (mine != generation) return@forEachLine
                            parse(raw)?.let { line -> pairing.feed(line, android.os.SystemClock.elapsedRealtime())?.let(onTitle) }
                        }
                    }
                    runCatching { closeable.close() }
                    if (source === closeable) source = null
                    if (viaShell && !gotLine.get()) shellWorks = false
                    if (mine == generation) Thread.sleep(5_000) // the log ended (connection lost, TV restarted it); follow again.
                }
            }, "ember-google-voice").apply { isDaemon = true; start() }
        }

        private fun openShell(): Triple<java.io.InputStream, java.io.Closeable, Boolean>? {
            if (!app.ember.tv.system.SystemAccess.canWriteSettings(ctx)) return null
            val cmd = "logcat -v brief -T 1 " + TAGS.joinToString(" ") + " '*:S'"
            val input = runCatching { kotlinx.coroutines.runBlocking { app.ember.tv.system.SystemAccess.openStream(ctx, cmd) } }.getOrNull()
                ?: return null
            return Triple(input, input, true)
        }

        private fun openInProcess(): Triple<java.io.InputStream, java.io.Closeable, Boolean>? {
            if (!canRead(ctx)) return null
            val p = runCatching {
                ProcessBuilder(listOf("logcat", "-v", "brief", "-T", "1") + TAGS + "*:S").redirectErrorStream(true).start()
            }.getOrNull() ?: return null
            return Triple(p.inputStream, java.io.Closeable { p.destroy() }, false)
        }

        fun stop() {
            generation++
            runCatching { source?.close() }
            source = null
        }
    }
}
