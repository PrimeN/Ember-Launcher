package app.ember.tv

import app.ember.tv.data.Meta
import app.ember.tv.discover.ExploreRepository.PersonCredit
import app.ember.tv.discover.KnownFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class KnownForTest {
    private fun credit(id: String, type: String = "movie", votes: Int = 5000, rating: Double = 7.5, role: String? = "Hero", order: Int? = 0,
        episodes: Int? = null, genres: List<Int> = emptyList(), crew: Boolean = false, department: String = "Acting") =
        PersonCredit(Meta(id = id, type = type, name = id, tmdbId = id.hashCode().toLong()), null, 20.0, rating, votes, role, department, crew, order, episodes, genres)

    @Test fun talkShowsGuestSpotsAndSelfAreLeftOut() {
        val picked = KnownFor.pick(listOf(
            credit("Film"), credit("Talk", type = "series", votes = 9000, genres = listOf(10767), episodes = 40),
            credit("Guest", type = "series", votes = 9000, episodes = 1), credit("Doc", role = "Himself"),
            credit("B", votes = 3000), credit("C", votes = 2500), credit("D", votes = 2000), credit("E", votes = 1500), credit("F", votes = 1000),
        ), "Acting").map { it.meta.name }
        assertFalse("Talk" in picked); assertFalse("Guest" in picked); assertFalse("Doc" in picked)
    }

    @Test fun leadRolesInWidelySeenFilmsComeFirst() {
        val picked = KnownFor.pick(listOf(
            credit("Small part", votes = 20000, order = 25), credit("Lead", votes = 15000, order = 0),
            credit("Obscure lead", votes = 40, order = 0), credit("A", votes = 900), credit("B", votes = 800),
            credit("C", votes = 700), credit("D", votes = 600),
        ), "Acting").map { it.meta.name }
        assertEquals("Lead", picked.first()); assertFalse("Obscure lead" in picked)
    }
}
