package app.ember.tv.player

/**
 * #586: lines a subtitle up against a reference subtitle made for this exact file, by the times
 * lines start. It tries the usual frame-rate mix-ups (23.976 against 25, 24 against 23.976) and
 * finds the shift that lines up the most lines. No audio is read.
 */
internal object SubtitleSync {
    /** The speeds tried, as the player's Subtitle speed choices. */
    val SPEEDS = listOf(1f, 0.95904f, 1.042709f, 0.96f, 1.041667f, 1.001f, 0.999f)
    private const val MAX_CUES = 1500
    private const val BUCKET_MS = 100L
    private const val WINDOW_MS = 600_000L
    private const val NEAR_MS = 400L

    /** [speed] and [offsetMs] as the player's subtitle speed and delay; [matched] is the share of lines that lined up. */
    data class Result(val speed: Float, val offsetMs: Long, val matched: Float)

    private val srt = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->""")
    private val vttShort = Regex("""(?m)^(\d{2}):(\d{2})\.(\d{3})\s*-->""")
    private val ass = Regex("""(?m)^Dialogue:\s*[^,]*,(\d+):(\d{2}):(\d{2})\.(\d{1,2}),""")

    /** The times lines start, in ms, from SRT, WebVTT or ASS/SSA text; empty for other formats. */
    fun starts(text: String): List<Long> {
        fun frac(s: String) = when (s.length) { 1 -> s.toLong() * 100; 2 -> s.toLong() * 10; else -> s.take(3).toLong() }
        val out = ArrayList<Long>()
        ass.findAll(text).forEach { m -> val (h, mi, se, f) = m.destructured; out += ((h.toLong() * 60 + mi.toLong()) * 60 + se.toLong()) * 1000 + frac(f) }
        if (out.isEmpty()) srt.findAll(text).forEach { m -> val (h, mi, se, f) = m.destructured; out += ((h.toLong() * 60 + mi.toLong()) * 60 + se.toLong()) * 1000 + frac(f) }
        if (out.isEmpty()) vttShort.findAll(text).forEach { m -> val (mi, se, f) = m.destructured; out += (mi.toLong() * 60 + se.toLong()) * 1000 + frac(f) }
        return out.distinct().sorted()
    }

    /**
     * The speed and delay that put [lines] (the subtitle to fix) on [reference] (in video time),
     * or null when too few lines line up to trust it.
     */
    fun align(lines: List<Long>, reference: List<Long>, minShare: Float = .3f): Result? {
        if (lines.size < 20 || reference.size < 20) return null
        val a = thin(lines); val b = thin(reference)
        var best: Result? = null
        for (speed in SPEEDS) {
            // A line at subtitle time t shows at video time (t + delay) / speed: compare t / speed with the reference.
            val scaled = a.map { (it / speed.toDouble()).toLong() }
            val counts = HashMap<Long, Int>()
            var lo = 0
            for (x in scaled) {
                while (lo < b.size && b[lo] < x - WINDOW_MS) lo++
                var j = lo
                while (j < b.size && b[j] <= x + WINDOW_MS) { counts.merge(Math.floorDiv(b[j] - x, BUCKET_MS), 1, Int::plus); j++ }
            }
            val bucket = counts.keys.maxByOrNull { k -> (counts[k] ?: 0) + (counts[k - 1] ?: 0) + (counts[k + 1] ?: 0) } ?: continue
            val guess = bucket * BUCKET_MS + BUCKET_MS / 2
            // Refine: the median gap of lines that land near a reference line with that shift.
            val gaps = scaled.mapNotNull { x -> nearest(b, x + guess)?.let { r -> (r - x).takeIf { kotlin.math.abs(it - guess) <= NEAR_MS } } }.sorted()
            if (gaps.isEmpty()) continue
            val shift = gaps[gaps.size / 2]
            val share = gaps.size.toFloat() / minOf(a.size, b.size)
            if (best == null || share > best.matched) best = Result(speed, (shift * speed).toLong(), share)
        }
        return best?.takeIf { it.matched >= minShare }
    }

    private fun thin(list: List<Long>) = if (list.size <= MAX_CUES) list else list.filterIndexed { i, _ -> i % (list.size / MAX_CUES + 1) == 0 }

    private fun nearest(sorted: List<Long>, x: Long): Long? {
        if (sorted.isEmpty()) return null
        var i = sorted.binarySearch(x)
        if (i >= 0) return sorted[i]
        i = -i - 1
        val after = sorted.getOrNull(i); val before = sorted.getOrNull(i - 1)
        return listOfNotNull(before, after).minByOrNull { kotlin.math.abs(it - x) }
    }
}
