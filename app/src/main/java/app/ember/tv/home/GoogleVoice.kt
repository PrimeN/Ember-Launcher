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
            "gemini|bard|googlequicksearchbox|assistant|VoiceInteraction|act=|dat=|cmp=|" +
            // #732: what Android does with Ember's Home button service (switched off, crashed, killed).
            "Accessibility|HomeButtonService|FATAL|AndroidRuntime|am_crash|am_kill|ANR in|Process app.ember"
    private val worth = Regex(PATTERN, RegexOption.IGNORE_CASE)

    private fun since(startedAt: Long): String =
        java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.ROOT).format(java.util.Date(startedAt))

    /**
     * #730: the log doesn't come back over the debugging link directly. The TV writes the log to a file first
     * (timeout stops logcat if it doesn't finish), then only the matching lines are read from that file.
     */
    private const val FILE = "/data/local/tmp/ember-voice.log"
    fun saveCommand(startedAt: Long): String = "timeout 12 logcat -d -v time -T '${since(startedAt)}' > $FILE 2>&1; echo ember-ok"
    const val FILTER_COMMAND = "grep -iE '$PATTERN|INTENT_RECEIVED' $FILE | tail -n 400; rm -f $FILE; echo ember-ok"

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
            // #733: Android pauses Ember while it's in the background, so there's no countdown to rely on: the
            // capture covers everything from now until "Read the log now", however long you're away.
            val startedAt = System.currentTimeMillis()
            captureFrom = startedAt
            running = true
            val clock = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(startedAt))
            status = "Capturing since $clock. Do what you want captured (ask Google for a film, or switch the Home button " +
                "service on), come back to Ember and choose Read the log now."
        }
    }

    /** Start of the running capture; 0 when none. */
    private var captureFrom = 0L

    fun readNow(context: android.content.Context) {
        val ctx = context.applicationContext
        val startedAt = captureFrom.takeIf { it > 0 } ?: (System.currentTimeMillis() - 60_000)
        job?.cancel()
        job = scope.launch { readLog(ctx, startedAt) }
    }

    /**
     * #732: switches the Home button service on through System access while Ember stays on screen, waits a few
     * seconds, and shows whether it stayed on, with Android's own lines about it and the log since.
     */
    fun checkService(context: android.content.Context) {
        val ctx = context.applicationContext
        job?.cancel()
        lines = emptyList()
        job = scope.launch {
            val access = app.ember.tv.system.SystemAccess
            status = "Switching the Home button service on…"
            val startedAt = System.currentTimeMillis()
            val result = app.ember.tv.ui.SystemTweaks.homeButtonService(ctx)
            if (result != "The Home button service is on.") { status = result ?: NOT_CONNECTED; return@launch }
            status = "Waiting to see if it stays on…"
            kotlinx.coroutines.delay(4_000)
            val stayed = DefaultHome.serviceOn(ctx)
            val dump = access.run(ctx, "dumpsys accessibility 2>&1 | grep -iE 'ember|crash|bound|enabled|installed' | head -n 40; echo ember-ok", timeoutMs = 15_000)
                .orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it != "ember-ok" }.map { "accessibility: $it" }.toList()
            val saved = access.run(ctx, saveCommand(startedAt), timeoutMs = 25_000)
            val log = if (saved != null) access.run(ctx, FILTER_COMMAND, timeoutMs = 15_000) else null
            lines = dump + relevant(log.orEmpty())
            status = if (stayed) "The Home button service stayed on." else
                "Android switched the Home button service off again. Take photos of these lines and send them to me."
        }
    }

    fun stop() { job?.cancel(); running = false; captureFrom = 0L }

    private suspend fun readLog(ctx: android.content.Context, startedAt: Long) {
        val access = app.ember.tv.system.SystemAccess
        status = "Reading the TV's log (step 1 of 2)…"
        val saved = access.run(ctx, saveCommand(startedAt), timeoutMs = 25_000)
        var log: String? = null
        val step1 = saved != null
        if (saved != null) {
            status = "Reading the TV's log (step 2 of 2)…"
            log = access.run(ctx, FILTER_COMMAND, timeoutMs = 15_000)
        }
        if (log == null) {
            // Fallback: Ember reads the log itself, with the log permission granted through System access.
            status = "Reading the TV's log another way…"
            log = readInProcess(ctx, startedAt)
        }
        running = false
        if (log == null) {
            status = when {
                access.state.value != app.ember.tv.system.SystemAccess.State.CONNECTED -> NOT_CONNECTED
                !step1 -> "The TV didn't finish saving its log, and Ember couldn't read it directly. If the TV asked to allow Ember to read its logs, choose Allow, then try again."
                else -> "The TV saved its log, but didn't send the lines back, and Ember couldn't read it directly. If the TV asked to allow Ember to read its logs, choose Allow, then try again."
            }
            return
        }
        val recents = app.ember.tv.system.SystemAccess.run(ctx, RECENTS_COMMAND, timeoutMs = 15_000).orEmpty()
            .lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it != "ember-ok" }.map { "recent: $it" }.toList()
        lines = relevant(log) + recents
        status = if (lines.isEmpty()) "Nothing matching in the log since the capture started. Try again." else
            "${lines.size} lines. Take photos of these (scroll down for more) and send them to me."
    }

    /** Reads the log in Ember's own process. Null when the permission isn't in effect or logcat doesn't finish. */
    private suspend fun readInProcess(ctx: android.content.Context, startedAt: Long): String? {
        val perm = "android.permission.READ_LOGS"
        if (ctx.checkSelfPermission(perm) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            app.ember.tv.system.SystemAccess.run(ctx, "pm grant ${ctx.packageName} $perm; echo ember-ok", timeoutMs = 10_000)
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val process = ProcessBuilder("logcat", "-d", "-v", "time", "-T", since(startedAt)).redirectErrorStream(true).start()
                val out = StringBuilder()
                val reader = Thread({
                    runCatching { process.inputStream.bufferedReader().forEachLine { if (worth.containsMatchIn(it)) out.appendLine(it) } }
                }, "ember-logcat").apply { isDaemon = true; start() }
                reader.join(15_000)
                if (reader.isAlive) { process.destroy(); null } else out.toString()
            }.getOrNull()
        }
    }

    /** While a capture runs, the mic setting steps aside so Google handles the request as usual. */
    var running by mutableStateOf(false)

    /** Lines that say what was opened: kept whole and always shown, however many other lines there are. */
    private val key = Regex("START u0|ActivityNotFound|No Activity found|Unable to find|INTENT_RECEIVED|intent=|realActivity|HomeButtonService|FATAL|ANR in", RegexOption.IGNORE_CASE)

    fun relevant(log: String, max: Int = 150): List<String> {
        val all = log.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && worth.containsMatchIn(it) }.toList()
        val keys = all.filter { key.containsMatchIn(it) }
        val rest = all.filterNot { key.containsMatchIn(it) }.takeLast((max - keys.size).coerceAtLeast(0)).toSet()
        return all.filter { it in keys || it in rest }.map { if (it in keys || it.length <= 260) it else it.take(260) + "…" }
    }

    /** #726: what Android itself says opened Google's recent pages, with the full request. */
    const val RECENTS_COMMAND = "dumpsys activity recents | grep -iE 'intent=|realActivity|affinity' | head -n 40; echo ember-ok"
}
