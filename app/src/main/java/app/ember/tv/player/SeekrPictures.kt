package app.ember.tv.player

import app.ember.tv.tracker.Kind
import app.ember.tv.tracker.TrackedItem
import okhttp3.OkHttpClient
import tv.seekr.previews.android.Seekr
import tv.seekr.previews.android.SeekrTrack
import tv.seekr.previews.core.SeekrContent

/**
 * #611: seek pictures from Seekr (seekr.tv), with the user's own key (Settings › Player). They're
 * there from the first second, made from Seekr's copy of the title; Ember's own pictures from the
 * file itself replace them as they're made. Seekr gets the key and the title's IMDb/TMDB id with
 * the season and episode. Off until a key is added.
 */
internal object SeekrPictures {
    private val http by lazy { OkHttpClient() }
    private var client: Pair<String, Seekr>? = null

    @Synchronized private fun client(key: String): Seekr =
        client?.takeIf { it.first == key }?.second ?: Seekr.create(key, httpClient = http).also { client = key to it }

    /** What Seekr is asked for: a film, or an episode by its show's ids. Null without an IMDb or TMDB id. */
    fun content(item: TrackedItem): SeekrContent? {
        val imdb = item.imdbId?.takeIf { it.startsWith("tt") }
        val tmdb = item.tmdbId?.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
        if (imdb == null && tmdb == null) return null
        val season = item.season; val episode = item.episode
        return if (item.kind != Kind.MOVIE && season != null && episode != null)
            SeekrContent.Episode(showTmdbId = tmdb, showImdbId = imdb, season = season, episode = episode)
        else if (item.kind == Kind.MOVIE) SeekrContent.Movie(tmdbId = tmdb, imdbId = imdb)
        else null
    }

    /** The pictures for [item], or null (no key, no ids, or Seekr has none). */
    suspend fun load(key: String?, item: TrackedItem, durationMs: Long): SeekrTrack? {
        val k = key?.trim()?.takeIf { it.length in 8..256 } ?: return null
        if (durationMs <= 0) return null
        val content = content(item) ?: return null
        return runCatching { client(k).loadTrack(content, durationMs)?.takeIf { !it.isEmpty }?.also { it.prefetchSheets() } }.getOrNull()
    }

    /** Whether Seekr accepts [key]; null when it couldn't be reached. */
    suspend fun check(key: String): Boolean? = runCatching { client(key.trim()).validateKey() }.getOrNull()

    /** Choices for the picture-timing nudge, in seconds. */
    val OFFSETS = listOf(-30, -20, -10, -5, -2, -1, 0, 1, 2, 5, 10, 20, 30)
}
