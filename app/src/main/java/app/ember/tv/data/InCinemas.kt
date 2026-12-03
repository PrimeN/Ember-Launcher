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
    suspend fun refresh(context: Context, region: String) = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, FILE)
        if (ids.isEmpty() && file.exists()) ids = file.readLines().drop(1).filter { it.isNotBlank() }.toSet()
        val savedAt = runCatching { file.readLines().firstOrNull()?.toLong() }.getOrNull() ?: 0L
        val savedRegion = runCatching { file.readLines().getOrNull(1) }.getOrNull()
        if (System.currentTimeMillis() - savedAt < DAY && savedRegion == "region:$region") return@withContext
        val key = ApiKeys.get("TMDB_API_KEY").ifBlank { return@withContext }
        val fresh = runCatching { read(key, region) }.getOrNull() ?: return@withContext
        ids = fresh
        runCatching { file.writeText((listOf(System.currentTimeMillis().toString(), "region:$region") + fresh).joinToString("\n")) }
    }

    private suspend fun read(key: String, region: String): Set<String> = coroutineScope {
        val base = "https://api.themoviedb.org/3"
        val movies = (1..4).flatMap { page ->
            runCatching {
                Http.metadata("$base/movie/now_playing?api_key=$key&region=$region&page=$page").arr("results").list()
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
                    }.getOrDefault(emptyList())
                }
            }
        }.awaitAll().flatten().toSet()
    }
}
