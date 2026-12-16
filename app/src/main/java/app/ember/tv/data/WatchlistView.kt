package app.ember.tv.data

/** #584: the watchlist page's order and filter. Pure, so it can be tested. */
object WatchlistView {
    val SORTS = listOf("added" to "Added", "watched" to "Last watched", "name" to "A–Z", "unwatched" to "Not watched first", "year" to "Newest")
    val FILTERS = listOf("all" to "All", "movies" to "Movies", "shows" to "Shows", "progress" to "In progress", "unwatched" to "Not watched")

    /**
     * [recent]: media keys, most recently watched first. [progress]: media keys part-way through.
     * [watched]: whether a title is marked watched.
     */
    fun apply(items: List<Meta>, sort: String, filter: String, recent: List<String>, progress: Set<String>, watched: (Meta) -> Boolean): List<Meta> {
        val kept = when (filter) {
            "movies" -> items.filter { it.type == "movie" }
            "shows" -> items.filter { it.type != "movie" }
            "progress" -> items.filter { it.mediaKey() in progress }
            "unwatched" -> items.filterNot(watched)
            else -> items
        }
        return when (sort) {
            "watched" -> {
                val rank = recent.withIndex().associate { (i, k) -> k to i }
                kept.withIndex().sortedWith(compareBy({ rank[it.value.mediaKey()] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
            }
            "name" -> kept.sortedBy { it.name.lowercase().removePrefix("the ").trim() }
            "unwatched" -> kept.withIndex().sortedWith(compareBy({ watched(it.value) }, { it.index })).map { it.value }
            "year" -> kept.withIndex().sortedWith(compareBy({ -(year(it.value) ?: 0) }, { it.index })).map { it.value }
            else -> kept
        }
    }

    private val yearPattern = Regex("(19|20)\\d{2}")
    private fun year(m: Meta): Int? = m.releaseInfo?.let { yearPattern.find(it)?.value?.toInt() }
}
