package app.ember.tv.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * #587: upcoming episodes of the shows you follow on Trakt, as an iCalendar (.ics) feed for a phone's
 * calendar: from the TV's own link on the home network, or as a file from Phone setup.
 */
object CalendarFeed {
    /** An episode, or (#604) a film: no season or episode, [allDay] on its release date. */
    data class Entry(val uid: String, val show: String, val season: Int?, val episode: Int?, val title: String?, val startUtcMs: Long, val minutes: Int,
        val allDay: Boolean = false)

    /** Where the entries come from (Trakt, set by the app); null when no source is connected. */
    @Volatile var source: (suspend () -> List<Entry>?)? = null

    private const val CACHE_MS = 3_600_000L
    @Volatile private var cached: Pair<Long, String>? = null

    /** The feed, at most an hour old; null without a connected source. */
    suspend fun current(now: Long = System.currentTimeMillis()): String? {
        cached?.takeIf { now - it.first in 0 until CACHE_MS }?.let { return it.second }
        // Calendars asking at the same moment share one read from the source.
        return loading.withLock {
            cached?.takeIf { now - it.first in 0 until CACHE_MS }?.let { return@withLock it.second }
            val entries = runCatching { source?.invoke() }.getOrNull() ?: return@withLock null
            ics(entries, now).also { cached = now to it }
        }
    }
    private val loading = Mutex()

    fun forget() { cached = null }

    fun ics(entries: List<Entry>, now: Long): String {
        val stamp = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val out = StringBuilder()
        fun line(text: String) {
            // RFC 5545: lines end in CRLF and fold at 75 octets.
            var rest = text
            var first = true
            while (rest.toByteArray(Charsets.UTF_8).size > 75) {
                var cut = minOf(rest.length, if (first) 75 else 74)
                while (cut > 1 && rest.substring(0, cut).toByteArray(Charsets.UTF_8).size > (if (first) 75 else 74)) cut--
                out.append(if (first) "" else " ").append(rest, 0, cut).append("\r\n")
                rest = rest.substring(cut); first = false
            }
            out.append(if (first) "" else " ").append(rest).append("\r\n")
        }
        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//Ember Launcher//Upcoming episodes//EN")
        line("CALSCALE:GREGORIAN")
        line("METHOD:PUBLISH")
        line("X-WR-CALNAME:Ember · Upcoming episodes")
        line("REFRESH-INTERVAL;VALUE=DURATION:PT6H")
        line("X-PUBLISHED-TTL:PT6H")
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        entries.sortedBy { it.startUtcMs }.forEach { e ->
            val name = if (e.season == null || e.episode == null) "${e.show} · film release"
                else "${e.show} S${e.season}E${e.episode}" + e.title?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            line("BEGIN:VEVENT")
            line("UID:${escape(e.uid)}@ember-launcher")
            line("DTSTAMP:${stamp.format(Date(now))}")
            if (e.allDay) {
                line("DTSTART;VALUE=DATE:${day.format(Date(e.startUtcMs))}")
                line("DTEND;VALUE=DATE:${day.format(Date(e.startUtcMs + 86_400_000L))}")
                line("TRANSP:TRANSPARENT")
            } else {
                line("DTSTART:${stamp.format(Date(e.startUtcMs))}")
                line("DTEND:${stamp.format(Date(e.startUtcMs + e.minutes.coerceIn(5, 300) * 60_000L))}")
            }
            line("SUMMARY:${escape(name)}")
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return out.toString()
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n").replace("\r", "")
}
