package app.ember.tv.discover

import app.ember.tv.data.mediaKey

/**
 * #614: a person's best known work. Talk shows, news, reality TV and appearances as themselves
 * are left out, as are guest spots in shows; lead roles and their main job (directing for a
 * director) count more; then what many people have seen and rated well.
 */
object KnownFor {
    /** TMDB TV genres that aren't someone's work: talk, news, reality. */
    private val NOT_WORK = setOf(10767, 10763, 10764)
    private val MAIN_JOBS = mapOf(
        "Directing" to setOf("Director"),
        "Writing" to setOf("Screenplay", "Writer", "Novel", "Story", "Creator"),
        "Production" to setOf("Producer", "Executive Producer", "Creator"),
        "Sound" to setOf("Original Music Composer", "Music"),
        "Camera" to setOf("Director of Photography"),
        "Editing" to setOf("Editor"),
    )

    fun pick(credits: List<ExploreRepository.PersonCredit>, department: String?, count: Int = 12): List<ExploreRepository.PersonCredit> {
        val work = credits.filter { c ->
            c.genres.none { it in NOT_WORK } &&
                !(!c.crew && c.role.orEmpty().let { r -> r.equals("Self", true) || r.startsWith("Himself", true) || r.startsWith("Herself", true) || r.contains("(uncredited)", true) }) &&
                !(!c.crew && c.meta.type != "movie" && (c.episodes ?: 99) < 3)
        }
        val ranked = work.map { it to score(it, department) }.filter { it.second > 0 }
            .groupBy { it.first.meta.mediaKey() }.map { (_, same) -> same.maxBy { it.second } }
        val famous = ranked.filter { it.first.votes >= 150 }
        val pool = if (famous.size >= 6) famous else ranked.filter { it.first.votes >= 20 }
        return pool.sortedByDescending { it.second }.take(count).map { it.first }
    }

    fun score(c: ExploreRepository.PersonCredit, department: String?): Double {
        val role = if (c.crew) {
            val main = MAIN_JOBS[c.department].orEmpty()
            when {
                c.role != null && c.role in main && c.department == department -> 1.0
                c.role != null && c.role in main -> .8
                else -> .35
            }
        } else {
            val billing = when (c.order) { null -> .7; in 0..2 -> 1.0; in 3..5 -> .85; in 6..10 -> .6; else -> .35 }
            val regular = if (c.meta.type != "movie") (if ((c.episodes ?: 0) >= 10) 1.0 else .75) else 1.0
            billing * regular * (if (department != null && department != "Acting") .7 else 1.0)
        }
        val reach = kotlin.math.ln(1.0 + c.votes) * c.rating.coerceIn(0.0, 10.0)
        return role * (reach + c.popularity.coerceAtMost(200.0) / 20)
    }
}
