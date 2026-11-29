package app.ember.tv.data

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

    suspend fun resolve(key: String): String? {
        cached(key)?.let { return it.ifEmpty { null } }
        val (type, id) = key.split(':').let { it[0] to it[1].toLongOrNull() }
        id ?: return null
        val imdb = gate.withPermit { app.ember.tv.tracker.Tmdb.imdbFor(if (type == "movie") app.ember.tv.tracker.Kind.MOVIE else app.ember.tv.tracker.Kind.SHOW, id) }
        known[key] = imdb ?: NONE
        return imdb
    }
}
