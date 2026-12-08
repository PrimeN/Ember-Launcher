package app.ember.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming

/**
 * #646: a forgiving SubRip/WebVTT reader for files Media3's parsers reject (missing numbers, odd
 * spacing, dotted or short timings). Follows the same idea as NuvioTV's fallback parser.
 */
@OptIn(UnstableApi::class)
internal object LenientSubtitles {
    private val timing = Regex("""((?:\d{1,2}:)?\d{1,2}:\d{2}(?:[,.]\d{1,3})?)\s*-->\s*((?:\d{1,2}:)?\d{1,2}:\d{2}(?:[,.]\d{1,3})?)""")
    private val tags = Regex("""<[^>]+>|\{\\[^\}]*\}""")

    fun parse(text: String): List<CuesWithTiming> {
        val out = ArrayList<CuesWithTiming>()
        for (block in text.replace("\r\n", "\n").replace('\r', '\n').split(Regex("""\n\s*\n"""))) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val at = lines.indexOfFirst { timing.containsMatchIn(it) }
            if (at < 0) continue
            val m = timing.find(lines[at]) ?: continue
            val start = micros(m.groupValues[1]) ?: continue
            val end = micros(m.groupValues[2]) ?: continue
            val body = lines.drop(at + 1).joinToString("\n") { it.replace(tags, "") }.trim()
            if (body.isEmpty() || end <= start) continue
            out += CuesWithTiming(listOf(Cue.Builder().setText(body).build()), start, end - start)
        }
        return out.sortedBy { it.startTimeUs }
    }

    internal fun micros(t: String): Long? {
        val parts = t.replace(',', '.').split(':')
        val sec = parts.last().toDoubleOrNull() ?: return null
        val min = parts.getOrNull(parts.size - 2)?.toLongOrNull() ?: 0L
        val hour = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        return ((hour * 3600 + min * 60) * 1_000_000L) + (sec * 1_000_000).toLong()
    }
}
