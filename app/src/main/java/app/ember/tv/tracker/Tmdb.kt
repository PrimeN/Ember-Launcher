package app.ember.tv.tracker

import app.ember.tv.data.ApiKeys

data class TmdbInfo(val title: String, val year: Int?, val poster: String?, val overview: String?)

/** Looks up titles and posters. Trackers rarely send artwork, so this fills the gaps. */
object Tmdb {
    private val cache = object : LinkedHashMap<String, Pair<Long,TmdbInfo>>(16,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,Pair<Long,TmdbInfo>>?) = size > 128
    }

    private val key get() = ApiKeys.get("TMDB_API_KEY")
    val available: Boolean get() = key.isNotBlank()

    suspend fun lookup(kind: Kind, id: Long): TmdbInfo? = lookupUsing(kind, id, key) { Http.metadata(it) }

    internal suspend fun lookupUsing(kind: Kind, id: Long, credential: String,
        fetch: suspend (String) -> kotlinx.serialization.json.JsonElement): TmdbInfo? {
        if (credential.isBlank()) return null
        val type = if (kind == Kind.MOVIE) "movie" else "tv"
        val cacheKey = "$type:$id:${app.ember.tv.data.CachePolicy.digest(credential)}:${app.ember.tv.data.CachePolicy.epoch(app.ember.tv.data.CacheKind.METADATA)}"
        synchronized(cache) { cache[cacheKey]?.takeIf { app.ember.tv.data.CachePolicy.fresh(app.ember.tv.data.CacheKind.METADATA,it.first) }?.let { return it.second } }
        val info = runCatching {
            val j = fetch("https://api.themoviedb.org/3/$type/$id?api_key=${app.ember.tv.discover.ExploreRepository.enc(credential)}")
            val date = j.str("release_date") ?: j.str("first_air_date")
            TmdbInfo(
                title = j.str("title") ?: j.str("name") ?: return@runCatching null,
                year = date?.take(4)?.toIntOrNull(),
                poster = j.str("poster_path")?.let { "https://image.tmdb.org/t/p/w342$it" },
                overview = j.str("overview"),
            )
        }.getOrNull()
        synchronized(cache) { if (info != null) cache[cacheKey] = System.currentTimeMillis() to info }
        return info
    }

    /**
     * Directors (or a series' creators), the top ten cast with photos, and the best YouTube trailer.
     * Finds the TMDB title from [tmdbId], or from [imdbId] when that is all there is.
     */
    private suspend fun idFor(movie: Boolean, tmdbId: Long?, imdbId: String?): Long? = tmdbId ?: imdbId?.let { imdb ->
        Http.metadata("https://api.themoviedb.org/3/find/$imdb?api_key=$key&external_source=imdb_id")
            .arr(if (movie) "movie_results" else "tv_results").list().firstOrNull().long("id")
    }

    /** #676: the age rating (PG-13, TV-MA…) for your country, else the US one. */
    suspend fun ageRating(movie: Boolean, tmdbId: Long?, imdbId: String?): String? {
        if (!available) return null
        return runCatching {
            val id = idFor(movie, tmdbId, imdbId) ?: return null
            val region = java.util.Locale.getDefault().country.ifBlank { "US" }
            val results = if (movie) Http.metadata("https://api.themoviedb.org/3/movie/$id/release_dates?api_key=$key").arr("results").list()
                else Http.metadata("https://api.themoviedb.org/3/tv/$id/content_ratings?api_key=$key").arr("results").list()
            fun forCountry(c: String) = results.firstOrNull { it.str("iso_3166_1") == c }?.let { r ->
                if (movie) r.arr("release_dates").list().mapNotNull { it.str("certification")?.trim()?.takeIf(String::isNotEmpty) }.firstOrNull()
                else r.str("rating")?.trim()?.takeIf(String::isNotEmpty)
            }
            forCountry(region) ?: forCountry("US")
        }.getOrNull()
    }

    /** #677: YouTube trailers, teasers and clips, trailers first. */
    suspend fun videos(movie: Boolean, tmdbId: Long?, imdbId: String?): List<Pair<String, String>> {
        if (!available) return emptyList()
        return runCatching {
            val id = idFor(movie, tmdbId, imdbId) ?: return emptyList()
            val order = listOf("Trailer", "Teaser", "Clip", "Featurette")
            Http.metadata("https://api.themoviedb.org/3/${if (movie) "movie" else "tv"}/$id/videos?api_key=$key").arr("results").list()
                .filter { it.str("site") == "YouTube" && (it.str("type") ?: "") in order && !it.str("key").isNullOrBlank() }
                .sortedBy { order.indexOf(it.str("type") ?: "") }
                .map { it.str("key")!! to (it.str("name") ?: it.str("type")!!) }
                .distinctBy { it.first }.take(12)
        }.getOrDefault(emptyList())
    }

    /** #637: an episode's directors and writers, from TMDB's episode page. */
    suspend fun episodeCrew(tmdbId: Long?, imdbId: String?, season: Int, episode: Int): List<app.ember.tv.data.Person> {
        if (!available) return emptyList()
        return runCatching {
            val id = tmdbId ?: imdbId?.let { imdb ->
                Http.metadata("https://api.themoviedb.org/3/find/$imdb?api_key=$key&external_source=imdb_id")
                    .arr("tv_results").list().firstOrNull().long("id")
            } ?: return emptyList()
            val j = Http.metadata("https://api.themoviedb.org/3/tv/$id/season/$season/episode/$episode?api_key=$key")
            val photo = { p: String? -> p?.let { "https://image.tmdb.org/t/p/w185$it" } }
            val crew = j.arr("crew").list()
            fun people(role: String, keep: (kotlinx.serialization.json.JsonElement?) -> Boolean) = crew.filter(keep)
                .distinctBy { it.long("id") ?: it.str("name") }.take(4)
                .map { app.ember.tv.data.Person(it.str("name") ?: "", role, photo(it.str("profile_path")), isCrew = true, tmdbId = it.long("id")) }
            (people("Director") { it.str("job") == "Director" } + people("Writer") { it.str("department") == "Writing" })
                .filter { it.name.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    suspend fun credits(movie: Boolean, tmdbId: Long?, imdbId: String?): app.ember.tv.data.Credits? {
        if (!available) return null
        return runCatching {
            val type = if (movie) "movie" else "tv"
            val id = tmdbId ?: imdbId?.let { imdb ->
                val found = Http.metadata("https://api.themoviedb.org/3/find/$imdb?api_key=$key&external_source=imdb_id")
                found.arr(if (movie) "movie_results" else "tv_results").list().firstOrNull().long("id")
            } ?: return null
            val j = Http.metadata("https://api.themoviedb.org/3/$type/$id?api_key=$key&append_to_response=credits,videos")
            val photo = { p: String? -> p?.let { "https://image.tmdb.org/t/p/w185$it" } }
            val crew = if (movie) {
                val all = j.obj("credits").arr("crew").list()
                all.filter { it.str("job") == "Director" }
                    .map { app.ember.tv.data.Person(it.str("name") ?: "", "Director", photo(it.str("profile_path")), isCrew = true, tmdbId = it.long("id")) } +
                    // Screenplay, writer, story and novel credits, once per person.
                    all.filter { it.str("department") == "Writing" && it.str("job") in setOf("Screenplay", "Writer", "Story", "Novel", "Author") }
                        .distinctBy { it.long("id") ?: it.str("name") }.take(4)
                        .map { app.ember.tv.data.Person(it.str("name") ?: "", "Writer", photo(it.str("profile_path")), isCrew = true, tmdbId = it.long("id")) }
            } else {
                j.arr("created_by").list()
                    .map { app.ember.tv.data.Person(it.str("name") ?: "", "Creator", photo(it.str("profile_path")), isCrew = true, tmdbId = it.long("id")) }
            }
            val cast = j.obj("credits").arr("cast").list().take(10).map {
                app.ember.tv.data.Person(it.str("name") ?: "", it.str("character")?.takeIf { c -> c.isNotBlank() }, photo(it.str("profile_path")), tmdbId = it.long("id"))
            }
            // Official trailers first, then any trailer, then a teaser.
            val videos = j.obj("videos").arr("results").list().filter { it.str("site") == "YouTube" && it.str("key") != null }
            val trailer = (
                videos.firstOrNull { it.str("type") == "Trailer" && it.bool("official") == true }
                    ?: videos.firstOrNull { it.str("type") == "Trailer" }
                    ?: videos.firstOrNull { it.str("type") == "Teaser" }
                ).str("key")
            app.ember.tv.data.Credits((crew + cast).filter { it.name.isNotBlank() }.distinctBy { it.name + it.role }, trailer)
        }.getOrNull()
    }

    /**
     * #419: a film's collection (its parts in release order) and TMDB's recommendations, falling
     * back to similar titles. Finds the TMDB title from [tmdbId], or from [imdbId].
     */
    suspend fun related(movie: Boolean, tmdbId: Long?, imdbId: String?): app.ember.tv.data.RelatedTitles? {
        if (!available) return null
        return runCatching {
            val type = if (movie) "movie" else "tv"
            val kind = if (movie) app.ember.tv.discover.ExploreKind.MOVIE else app.ember.tv.discover.ExploreKind.TV
            val id = tmdbId ?: imdbId?.let { imdb ->
                Http.metadata("https://api.themoviedb.org/3/find/$imdb?api_key=$key&external_source=imdb_id")
                    .arr(if (movie) "movie_results" else "tv_results").list().firstOrNull().long("id")
            } ?: return null
            val j = Http.metadata("https://api.themoviedb.org/3/$type/$id?api_key=$key&append_to_response=recommendations,similar")
            fun titles(list: List<kotlinx.serialization.json.JsonElement>) = list.mapNotNull {
                app.ember.tv.discover.ExploreRepository.parseTitle(it, kind)?.takeUnless { t -> t.adult || t.meta.tmdbId == id }?.meta
            }
            val recommended = titles(j.obj("recommendations").arr("results").list()).ifEmpty { titles(j.obj("similar").arr("results").list()) }.take(20)
            val collection = j.obj("belongs_to_collection")
            val parts = collection.long("id")?.let { cid ->
                runCatching {
                    Http.metadata("https://api.themoviedb.org/3/collection/$cid?api_key=$key").arr("parts").list()
                        .mapNotNull { app.ember.tv.discover.ExploreRepository.parseTitle(it, app.ember.tv.discover.ExploreKind.MOVIE) }
                        .filterNot { it.adult }
                        .sortedBy { it.date?.takeIf { d -> d.isNotBlank() } ?: "9999" }.map { it.meta }
                }.getOrNull()
            }.orEmpty()
            app.ember.tv.data.RelatedTitles(collection.str("name"), parts.takeIf { it.size > 1 }.orEmpty(), recommended)
        }.getOrNull()
    }

    /**
     * #425: a show's episode count per season (specials left out) and its last aired episode.
     * Finds the show from [tmdbId], or from [imdbId].
     */
    suspend fun showEpisodes(tmdbId: Long?, imdbId: String?): app.ember.tv.data.ShowEpisodes? {
        if (!available) return null
        return runCatching {
            val id = tmdbId ?: imdbId?.let { imdb ->
                Http.metadata("https://api.themoviedb.org/3/find/$imdb?api_key=$key&external_source=imdb_id")
                    .arr("tv_results").list().firstOrNull().long("id")
            } ?: return null
            val j = Http.metadata("https://api.themoviedb.org/3/tv/$id?api_key=$key")
            val seasons = j.arr("seasons").list().mapNotNull { s ->
                val n = s.int("season_number")?.takeIf { it > 0 } ?: return@mapNotNull null
                n to (s.int("episode_count") ?: 0)
            }.toMap()
            val last = j.obj("last_episode_to_air")?.let { e -> e.int("season_number")?.let { s -> e.int("episode_number")?.let { n -> s to n } } }
            app.ember.tv.data.ShowEpisodes(seasons, last)
        }.getOrNull()
    }

    /** IMDb id for a TMDB title. Stream addons look titles up by IMDb id. */
    suspend fun imdbFor(kind: Kind, id: Long): String? {
        if (!available) return null
        val type = if (kind == Kind.MOVIE) "movie" else "tv"
        return runCatching {
            Http.metadata("https://api.themoviedb.org/3/$type/$id/external_ids?api_key=${key}").str("imdb_id")
        }.getOrNull()?.takeIf { it.startsWith("tt") }
    }

    /**
     * "Hidden gems": well-rated movies that few people have rated.
     * Thresholds: rating 7.3+, 300 to 3,000 votes,
     * no documentaries or TV movies. A random page keeps the row from going stale.
     */
    suspend fun hiddenGems(): List<TrackedItem> {
        if (!available) return emptyList()
        val page = (1..5).random()
        val url = "https://api.themoviedb.org/3/discover/movie?api_key=${key}" +
            "&sort_by=vote_average.desc&vote_average.gte=7.3&vote_count.gte=300&vote_count.lte=3000" +
            "&without_genres=99,10770&page=$page"
        return Http.metadata(url).arr("results").list().mapNotNull { r ->
            val id = r.long("id") ?: return@mapNotNull null
            TrackedItem(
                key = "tmdb:gem:$id",
                title = r.str("title") ?: return@mapNotNull null,
                year = r.str("release_date")?.take(4)?.toIntOrNull(),
                kind = Kind.MOVIE,
                poster = r.str("poster_path")?.let { "https://image.tmdb.org/t/p/w342$it" },
                tmdbId = id,
                source = "TMDB",
            )
        }
    }
}
