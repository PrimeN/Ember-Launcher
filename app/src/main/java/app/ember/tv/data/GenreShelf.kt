package app.ember.tv.data

/**
 * #933: the Genres widget. Each genre's top titles across your Home catalogs: a title on more of
 * them ranks higher; ties go to the one placed higher in a catalog, then to the one seen first.
 */
object GenreShelf {
    const val LIMIT = 100
    /** A genre needs this many titles to get a tile. */
    const val MIN_TITLES = 4
    /** Tile looks: the genre's top posters fanned out, or its icon over a blurred backdrop. */
    const val FAN = "fan"
    const val ICON = "icon"
    val looks = listOf(FAN to "Poster fan", ICON to "Icon over backdrop")
    fun look(value: String?) = if (value == ICON) ICON else FAN

    data class Tile(val key: String, val label: String, val items: List<Meta>)

    /** #936: Anime is a genre of its own, right after Animation. */
    const val ANIME = "anime"
    private val animeIds = listOf("kitsu:", "mal:", "anilist:", "anidb:")

    /** A title from an anime catalog counts as Anime, also when its genres don't say so. */
    fun isAnime(meta: Meta) = meta.type.equals("anime", true) || animeIds.any { meta.id.startsWith(it, true) }

    private val genreOrder: List<Pair<String, String>> get() = app.ember.tv.discover.ExploreGenres.all.flatMap { g ->
        if (g.key == "animation") listOf(g.key to g.label, ANIME to "Anime") else listOf(g.key to g.label)
    }

    /** The genre (one of [app.ember.tv.discover.ExploreGenres]) a catalog's genre name belongs to, or null. */
    fun keyFor(name: String): String? {
        val n = name.trim().lowercase().replace('-', ' ').replace(" and ", " & ")
        return when {
            n.isEmpty() -> null
            n == "action" || n == "adventure" || n == "action & adventure" -> "action"
            n == "anime" || n == "japanese animation" -> ANIME
            n == "animation" || n == "animated" -> "animation"
            n == "comedy" -> "comedy"
            n == "crime" -> "crime"
            n == "documentary" -> "documentary"
            n == "drama" -> "drama"
            n == "family" -> "family"
            n == "fantasy" || n == "sci fi" || n == "science fiction" || n == "sci fi & fantasy" || n == "science fiction & fantasy" -> "fantasy"
            n == "history" || n == "historical" -> "history"
            n == "horror" -> "horror"
            n == "music" || n == "musical" -> "music"
            n == "mystery" -> "mystery"
            n == "romance" -> "romance"
            n == "thriller" || n == "suspense" -> "thriller"
            n == "war" || n == "war & politics" -> "war"
            n == "western" -> "western"
            n == "kids" || n == "children" -> "kids"
            n == "news" -> "news"
            n == "reality" || n == "reality tv" -> "reality"
            n == "soap" -> "soap"
            n == "talk" || n == "talk show" -> "talk"
            else -> null
        }
    }

    /** One tile per genre with at least [min] titles, in the usual genre order; [rows] are your Home catalogs' titles. */
    fun build(rows: List<List<Meta>>, limit: Int = LIMIT, min: Int = MIN_TITLES): List<Tile> {
        class Seen(val meta: Meta, val first: Int) { var lists = 0; var best = Int.MAX_VALUE }
        val seen = LinkedHashMap<String, Seen>()
        var order = 0
        for (row in rows) {
            val inRow = HashSet<String>()
            row.forEachIndexed { place, meta ->
                val key = meta.mediaKey()
                val entry = seen.getOrPut(key) { Seen(meta, order++) }
                if (inRow.add(key)) entry.lists++
                if (place < entry.best) entry.best = place
            }
        }
        val ranked = seen.values.sortedWith(compareByDescending<Seen> { it.lists }.thenBy { it.best }.thenBy { it.first })
        val byGenre = LinkedHashMap<String, MutableList<Meta>>()
        for (entry in ranked) {
            val keys = entry.meta.genres.orEmpty().mapNotNull(::keyFor).toSet() + listOfNotNull(ANIME.takeIf { isAnime(entry.meta) })
            for (k in keys) byGenre.getOrPut(k) { ArrayList() }.let { if (it.size < limit) it += entry.meta }
        }
        return genreOrder.mapNotNull { (key, label) ->
            byGenre[key]?.takeIf { it.size >= min }?.let { Tile(key, label, it) }
        }
    }
}
