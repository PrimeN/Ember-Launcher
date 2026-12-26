package app.ember.tv

import app.ember.tv.discover.ExploreKind
import app.ember.tv.discover.ExploreQuery
import app.ember.tv.discover.ExploreRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverLanguageAndPeopleTest {
    @Test fun languageShortsIndieAndReviewsReachTmdb() {
        val q = ExploreQuery(originalLanguage = "en", skipShorts = true, needReviews = true, skipIndie = true)
        val movie = ExploreRepository.parameters(q, ExploreKind.MOVIE, "US", 1, indieKeyword = 10183L)
        assertEquals("en", movie["with_original_language"])
        assertEquals("40", movie["with_runtime.gte"])
        assertEquals("20", movie["vote_count.gte"])
        assertEquals("10183", movie["without_keywords"])
        // Shows have no shorts filter.
        assertNull(ExploreRepository.parameters(q, ExploreKind.TV, "US", 1)["with_runtime.gte"])
        assertNull(ExploreRepository.parameters(ExploreQuery(), ExploreKind.MOVIE, "US", 1)["with_original_language"])
        assertEquals("Choose a language from the list.", ExploreQuery(originalLanguage = "English").error())
    }

    @Test fun samePersonDespiteAccentsAndMiddleNames() {
        assertTrue(ExploreRepository.sameName("Samuel L. Jackson", "Samuel Jackson"))
        assertTrue(ExploreRepository.sameName("Penélope Cruz", "Penelope Cruz"))
        assertFalse(ExploreRepository.sameName("Chris Evans", "Chris Pratt"))
        assertFalse(ExploreRepository.sameName("", "Chris Pratt"))
    }

    @Test fun anAddonsPlainIdIsNotTakenForTmdbs() {
        val meta = kotlinx.serialization.json.Json.parseToJsonElement("""{"app_extras":{"cast":[
            {"name":"A","character":"X","id":"76788"},{"name":"B","character":"Y","tmdb_id":"500"},{"name":"C","character":"Z","id":"tmdb:42"}]}}""")
        val people = app.ember.tv.data.AddonCast.people(meta)
        assertEquals(listOf(null, 500L, 42L), people.map { it.tmdbId })
        // TMDB's id wins when the names match.
        val combined = app.ember.tv.data.AddonCast.combine(listOf(app.ember.tv.data.Person("A", "X", tmdbId = 1)), listOf(app.ember.tv.data.Person("A", "X", tmdbId = 2)))
        assertEquals(2L, combined.first().tmdbId)
    }
}
