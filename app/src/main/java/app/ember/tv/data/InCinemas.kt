package app.ember.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.ember.tv.tracker.Http
import app.ember.tv.tracker.arr
import app.ember.tv.tracker.int
import app.ember.tv.tracker.list
import app.ember.tv.tracker.obj
import app.ember.tv.tracker.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.time.OffsetDateTime

/**
 * #556: films still only in cinemas: on TMDB's "now playing" list for your country and with no
 * digital, disc or TV release yet anywhere. Read from TMDB once a day and kept on the TV.
 * Matched by IMDb id and by TMDB id.
 */
object InCinemas {
    private const val FILE = "in-cinemas.txt"
    private const val DAY = 24 * 3600_000L

    /** IMDb ids ("tt…") and TMDB ids ("tmdb:123"). */
    var ids by mutableStateOf<Set<String>>(emptySet())
        private set

    fun contains(meta: Meta): Boolean {
        if (meta.type != "movie" || ids.isEmpty()) return false
        meta.imdb?.let { if (it in ids) return true }
        val tmdb = meta.tmdbId ?: meta.id.takeIf { it.startsWith("tmdb:") }?.removePrefix("tmdb:")?.toLongOrNull()
        return tmdb != null && "tmdb:$tmdb" in ids
    }

    /** Loads the saved list, then reads TMDB again when it's a day old. Safe to call often. */
    suspend fun refresh(context: Context, region: String) = withContext(Dispatchers.IO) { refreshLock.withLock {
        val file = File(context.filesDir, FILE)
        val lines = runCatching { if (file.exists()) file.readLines() else emptyList() }.getOrDefault(emptyList())
        // Line 1 is when it was read, line 2 the country; the ids follow.
        if (ids.isEmpty()) ids = lines.drop(1).filter { it.isNotBlank() && !it.startsWith("region:") }.toSet()
        val savedAt = lines.firstOrNull()?.toLongOrNull() ?: 0L
        val savedRegion = lines.getOrNull(1)
        if (System.currentTimeMillis() - savedAt < DAY && savedRegion == "region:$region") return@withContext
        // A failed read is tried again after a while, not on every call.
        val now = android.os.SystemClock.elapsedRealtime()
        if (failedAt != 0L && failedRegion == region && now - failedAt in 0 until RETRY) return@withContext
        val key = ApiKeys.get("TMDB_API_KEY").ifBlank { return@withContext }
        val result = try { read(key, region) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        if (result == null) { failedAt = now; failedRegion = region; return@withContext }
        val (fresh, complete) = result
        ids = fresh
        // Some titles could not be checked: shown for now, read again after a while instead of kept for a day.
        if (!complete) { failedAt = now; failedRegion = region; return@withContext }
        failedAt = 0L
        AtomicFile.write(file, (listOf(System.currentTimeMillis().toString(), "region:$region") + fresh).joinToString("\n"))
    } }

    /** Overlapping calls (start-up and the setting) share one read instead of each asking TMDB. */
    private val refreshLock = kotlinx.coroutines.sync.Mutex()

    private const val RETRY = 30 * 60_000L
    @Volatile private var failedAt = 0L
    @Volatile private var failedRegion: String? = null

    /** The ids, and whether every title could be checked. */
    private suspend fun read(key: String, region: String): Pair<Set<String>, Boolean> = coroutineScope {
        val base = "https://api.themoviedb.org/3"
        val movies = (1..4).flatMap { page ->
            runCatching {
                Http.metadata("$base/movie/now_playing?api_key=$key&region=${java.net.URLEncoder.encode(region, "UTF-8")}&page=$page").arr("results").list()
                    .mapNotNull { it.int("id") }
            }.getOrDefault(emptyList())
        }.distinct()
        if (movies.isEmpty()) error("TMDB didn't answer")
        val now = System.currentTimeMillis()
        val gate = Semaphore(6)
        movies.map { id ->
            async {
                gate.withPermit {
                    runCatching {
                        val j = Http.metadata("$base/movie/$id?api_key=$key&append_to_response=external_ids,release_dates")
                        // Release types 4 digital, 5 physical, 6 TV: any of them out already means it can be streamed.
                        val home = j.obj("release_dates").arr("results").list().flatMap { it.arr("release_dates").list() }.any { r ->
                            r.int("type") in setOf(4, 5, 6) &&
                                (r.str("release_date")?.let { d -> runCatching { OffsetDateTime.parse(d).toInstant().toEpochMilli() }.getOrNull() } ?: Long.MAX_VALUE) <= now
                        }
                        if (home) emptyList() else listOfNotNull("tmdb:$id", j.obj("external_ids").str("imdb_id")?.takeIf { it.startsWith("tt") })
                    }.getOrNull()
                }
            }
        }.awaitAll().let { found -> found.filterNotNull().flatten().toSet() to found.none { it == null } }
    }
}
