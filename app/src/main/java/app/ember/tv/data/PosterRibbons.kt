package app.ember.tv.data

/**
 * #432: small corner tags Ember draws on posters from what it already knows about a title.
 * Nothing is fetched and no key is needed, so they work offline and with any poster.
 */
object PosterRibbons {
    enum class Kind(val id: String, val label: String, val example: String) {
        NEW("new", "New", "Released this year"),
        AGE("age", "Age rating", "PG-13, TV-MA"),
        KIND("kind", "Movie or series", "Series"),
        GENRE("genre", "Genre", "Comedy"),
        YEAR("year", "Year", "2019"),
        RUNTIME("runtime", "Running time", "2h 16m"),
        /** #569 */
        RATING("rating", "Rating", "★ 7.8"),
    }

    /** #568: which ribbon is the corner sash: the first that fits, none, or a kind's id. The rest are tags. */
    const val SASH_AUTO = "auto"
    const val SASH_NONE = "none"
    const val MAX_TAGS = 3

    /** #568: the sash and the tags under it for [meta]: every chosen kind that fits, in [Kind] order. */
    fun layout(meta: Meta, kinds: Set<Kind>, sash: String, thisYear: Int): Pair<Pair<Kind, String>?, List<Pair<Kind, String>>> {
        val all = Kind.entries.filter { it in kinds }.mapNotNull { k -> value(meta, k, thisYear)?.let { k to it } }
        val top = when (sash) {
            SASH_NONE -> null
            SASH_AUTO -> all.firstOrNull()
            else -> all.firstOrNull { it.first.id == sash }
        }
        return top to all.filter { it != top }.take(MAX_TAGS)
    }

    val DEFAULT = setOf(Kind.NEW, Kind.AGE, Kind.KIND)
    const val MAX_SHOWN = 2

    fun parse(csv: String?): Set<Kind> =
        csv?.split(',')?.mapNotNull { id -> Kind.entries.firstOrNull { it.id == id.trim() } }?.toSet() ?: DEFAULT

    fun write(kinds: Set<Kind>): String = Kind.entries.filter { it in kinds }.joinToString(",") { it.id }

    private val YEAR = Regex("""(19|20)\d{2}""")

    /**
     * #476: the one ribbon a poster's corner shows: the first kind, in [Kind] order, that this
     * title has. A sash across a corner has room for one.
     */
    fun top(meta: Meta, kinds: Set<Kind>, thisYear: Int): Pair<Kind, String>? =
        Kind.entries.filter { it in kinds }.firstNotNullOfOrNull { k -> of(meta, setOf(k), thisYear).firstOrNull()?.let { k to it } }

    /** The tags for [meta], in the order of [Kind], at most [MAX_SHOWN]. */
    fun of(meta: Meta, kinds: Set<Kind>, thisYear: Int): List<String> =
        Kind.entries.filter { it in kinds }.mapNotNull { k -> value(meta, k, thisYear) }.take(MAX_SHOWN)

    fun value(meta: Meta, k: Kind, thisYear: Int): String? {
        val year = meta.releaseInfo?.let { YEAR.find(it)?.value?.toIntOrNull() }
        return when (k) {
            Kind.NEW -> if (year != null && year >= thisYear) "New" else null
            Kind.AGE -> meta.ageRating?.trim()?.takeIf { it.isNotEmpty() && it.length <= 8 }
            Kind.KIND -> when (meta.type) { "movie" -> "Movie"; "series", "tv" -> "Series"; "anime" -> "Anime"; else -> null }
            Kind.GENRE -> meta.genres?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 14 }
            Kind.YEAR -> year?.toString()
            Kind.RUNTIME -> if (meta.type == "movie") meta.runtimeMinutes?.takeIf { it > 0 }?.let { m -> if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" } else null
            Kind.RATING -> (meta.imdbRating?.trim()?.toDoubleOrNull() ?: meta.tmdbScore)?.takeIf { it > 0 && it <= 10 }
                ?.let { "★ " + String.format(java.util.Locale.US, "%.1f", it) }
        }
    }
}
