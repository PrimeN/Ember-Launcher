package app.ember.tv

import app.ember.tv.data.SearchFilter
import app.ember.tv.data.SearchPresentation
import app.ember.tv.discover.ExploreRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPeopleTest {
    private val people = listOf(ExploreRef(1, "Christopher Nolan"), ExploreRef(2, "Chris Evans"), ExploreRef(3, "Jean-Luc Godard"))

    @Test fun underAllOnlyNamesMatchingEveryWordShow() {
        assertEquals(listOf(1L, 2L), SearchPresentation.namedPeople("chris", people).map { it.id })
        assertEquals(listOf(1L), SearchPresentation.namedPeople("nolan chris", people).map { it.id })
        assertEquals(listOf(3L), SearchPresentation.namedPeople("luc", people).map { it.id })
        assertTrue(SearchPresentation.namedPeople("inception", people).isEmpty())
        assertTrue(SearchPresentation.namedPeople("  ", people).isEmpty())
    }

    @Test fun thePeopleFilterHasNoTitles() {
        assertTrue(SearchPresentation.results(emptyList(), listOf(app.ember.tv.data.Meta(id = "x", type = "movie", name = "X")), SearchFilter.PEOPLE, false).isEmpty())
    }
}
