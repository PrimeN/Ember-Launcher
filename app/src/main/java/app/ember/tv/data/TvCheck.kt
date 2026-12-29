package app.ember.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * #941: Optimize for this TV, run again by hand (after moving Ember to another box, say): how fast
 * this box is and how fast its connection is, on top of the memory, screen and sound checks.
 */
object TvCheck {
    /** How long and how much the connection test downloads at most. */
    const val SPEED_MS = 8_000L
    const val SPEED_BYTES = 40L * 1024 * 1024
    /** The box test's time on a box Ember runs smoothly on, and the time past which it is slow. */
    const val FAST_MS = 90L
    const val SLOW_MS = 220L
    @Volatile private var sink = 0L

    /**
     * A fixed piece of work timed three times, keeping the best (the first run warms up). Bigger is slower.
     */
    suspend fun boxMs(): Long = withContext(Dispatchers.Default) {
        var best = Long.MAX_VALUE
        repeat(3) {
            currentCoroutineContext().ensureActive()
            val start = System.nanoTime()
            var x = 0x9E3779B97F4A7C15uL.toLong(); var sum = 0L
            for (i in 0 until 30_000_000) { x = x xor (x shl 13); x = x xor (x ushr 7); x = x xor (x shl 17); sum += x and 0xff }
            sink = sum // keeps the loop from being skipped
            best = minOf(best, (System.nanoTime() - start) / 1_000_000)
        }
        best
    }

    fun boxSpeed(ms: Long) = when { ms <= FAST_MS -> "Fast"; ms <= SLOW_MS -> "Average"; else -> "Slow" }

    /**
     * Megabits a second, downloading Ember's own latest release for up to [SPEED_MS] (the same place
     * updates come from, so no other service is contacted); null when it can't be reached.
     */
    suspend fun downloadMbps(): Double? = withContext(Dispatchers.IO) {
        runCatching {
            val client = Net.client(10, 10)
            val apiUrl = Updater.releaseUrl(Updater.repository("releases"), "releases")
            val release = client.newCall(okhttp3.Request.Builder().url(apiUrl).header("User-Agent", Net.USER_AGENT).build()).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                Updater.releaseOf(Json.parseToJsonElement(r.body!!.string()).jsonObject as JsonObject)
            } ?: return@runCatching null
            client.newCall(okhttp3.Request.Builder().url(release.assetApiUrl).header("User-Agent", Net.USER_AGENT)
                .header("Accept", "application/octet-stream").build()).execute().use { r ->
                if (!r.isSuccessful) return@runCatching null
                val input = r.body!!.byteStream()
                val buffer = ByteArray(64 * 1024)
                val start = System.nanoTime()
                var bytes = 0L
                while (bytes < SPEED_BYTES && (System.nanoTime() - start) / 1_000_000 < SPEED_MS) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer); if (n < 0) break
                    bytes += n
                }
                val seconds = (System.nanoTime() - start) / 1e9
                if (bytes < 512 * 1024 || seconds <= 0) null else bytes * 8 / seconds / 1_000_000
            }
        }.getOrNull()
    }

    /** The buffer for this connection: a slow one gets more time in hand, a very fast wired one with memory to spare the most. */
    fun buffer(planned: String, mbps: Double?, ramMb: Long): String = when {
        mbps == null -> planned
        ramMb in 1 until 1800 -> planned
        mbps < 30 && planned == "normal" -> "large"
        mbps >= 150 && ramMb >= 3800 -> "huge"
        else -> planned
    }

    /** Low on a slow or low-memory box; otherwise Auto, which picks Medium or High from memory. */
    fun performance(boxMs: Long, caps: DevicePerformance.Capabilities): String =
        if (boxMs > SLOW_MS || DevicePerformance.resolve("auto", caps.lowRam, caps.heapMb, caps.totalBytes) == "low") "low" else "auto"

    fun mbpsText(mbps: Double?) = mbps?.let { if (it >= 100) "${it.toInt()} Mbps" else String.format(java.util.Locale.US, "%.1f Mbps", it) } ?: "Couldn't test"
}
