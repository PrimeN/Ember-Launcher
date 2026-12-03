package app.ember.tv.data

import app.ember.tv.tracker.str
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Collections

/**
 * #479: IMDb ids for titles that only came with a TMDB id (Explore, Spark, TMDB collections), so
 * rating posters that look titles up by IMDb id (Better Posters) cover them too. One TMDB call per
 * title, at most four at once, remembered for the session (500 titles).
 */
object PosterIds {
    private val known = Collections.synchronizedMap(object : LinkedHashMap<String, String>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 500
    })
    private val gate = Semaphore(4)
    private const val NONE = "-"

    /** The TMDB key for [meta], or null when it has an IMDb id already or no TMDB id. */
    fun key(meta: Meta): String? {
        if (meta.imdb != null) return null
        val tmdb = meta.tmdbId ?: meta.id.removePrefix("tmdb:").substringAfterLast(':').toLongOrNull()?.takeIf { meta.id.startsWith("tmdb:") } ?: return null
        return (if (meta.type == "movie") "movie:" else "tv:") + tmdb
    }

    /** A remembered answer: the IMDb id, "" for "TMDB has none", or null when not asked yet. */
    fun cached(key: String): String? = known[key]?.let { if (it == NONE) "" else it }

    private val pending = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<String?>>()

    /**
     * #557: one lookup per title however many cards ask; a failed lookup (TMDB busy, no network)
     * is tried again twice and then on the next showing, and only "TMDB has no IMDb id" is remembered.
     */
    suspend fun resolve(key: String): String? {
        cached(key)?.let { return it.ifEmpty { null } }
        val (type, id) = key.split(':').let { it[0] to it[1].toLongOrNull() }
        id ?: return null
        val job = pending.computeIfAbsent(key) {
            @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
            kotlinx.coroutines.GlobalScope.async(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    repeat(3) { attempt ->
                        val answer = runCatching { gate.withPermit { lookup(type, id) } }
                        answer.getOrNull()?.let { found -> known[key] = found.ifEmpty { NONE }; return@async found.ifEmpty { null } }
                        kotlinx.coroutines.delay(1_500L * (attempt + 1))
                    }
                    null
                } finally { pending.remove(key) }
            }
        }
        return job.await()
    }

    /** The IMDb id, "" when TMDB has none; throws when TMDB couldn't be asked. */
    private suspend fun lookup(type: String, id: Long): String {
        val key = ApiKeys.get("TMDB_API_KEY").ifBlank { return "" }
        val t = if (type == "movie") "movie" else "tv"
        val j = app.ember.tv.tracker.Http.metadata("https://api.themoviedb.org/3/$t/$id/external_ids?api_key=$key")
        return j.str("imdb_id")?.takeIf { it.startsWith("tt") }.orEmpty()
    }
}
