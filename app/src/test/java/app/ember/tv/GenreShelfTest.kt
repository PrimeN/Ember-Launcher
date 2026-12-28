package app.ember.tv

import app.ember.tv.data.GenreShelf
import app.ember.tv.data.Meta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreShelfTest {
    private fun m(id: String, vararg genres: String) = Meta(id = "tt$id", type = "movie", name = "Title $id", genres = genres.toList())

    @Test fun catalogGenreNamesMeetTheUsualGenres() {
        assertEquals("fantasy", GenreShelf.keyFor("Sci-Fi"))
        assertEquals("fantasy", GenreShelf.keyFor("Science Fiction"))
        assertEquals("action", GenreShelf.keyFor("Adventure"))
        assertEquals("action", GenreShelf.keyFor("Action and Adventure"))
        assertEquals("reality", GenreShelf.keyFor("Reality-TV"))
        assertNull(GenreShelf.keyFor("Sport"))
        assertEquals("anime", GenreShelf.keyFor("Anime"))
        assertEquals("animation", GenreShelf.keyFor("Animation"))
    }

    /** #936: Anime has its own tile, after Animation; anime catalogs' titles count even without the genre. */
    @Test fun animeIsItsOwnGenre() {
        val kitsu = (1..4).map { Meta(id = "kitsu:$it", type = "anime", name = "Show $it", genres = listOf("Action")) }
        val tagged = Meta(id = "tt9", type = "series", name = "Tagged", genres = listOf("Anime"))
        val cartoons = (1..4).map { m("c$it", "Animation") }
        val tiles = GenreShelf.build(listOf(kitsu + tagged + cartoons))
        val keys = tiles.map { it.key }
        assertEquals(keys.indexOf("animation") + 1, keys.indexOf("anime"))
        assertEquals(5, tiles.first { it.key == "anime" }.items.size)
        assertEquals(4, tiles.first { it.key == "animation" }.items.size)
        assertEquals("Anime", tiles.first { it.key == "anime" }.label)
    }

    /** #933: a title on more of your catalogs ranks higher; then the higher place in a catalog. */
    @Test fun titlesOnMoreCatalogsComeFirst() {
        val a = m("1", "Comedy"); val b = m("2", "Comedy"); val c = m("3", "Comedy"); val d = m("4", "Comedy", "Drama")
        val tiles = GenreShelf.build(listOf(listOf(a, b, c, d), listOf(d, c), listOf(c)), min = 1)
        val comedy = tiles.first { it.key == "comedy" }
        assertEquals(listOf("tt3", "tt4", "tt1", "tt2"), comedy.items.map { it.id })
        assertEquals(listOf("tt4"), tiles.first { it.key == "drama" }.items.map { it.id })
    }

    @Test fun eachGenreKeepsItsTopHundredAndSparseGenresGetNoTile() {
        val many = (1..150).map { m("$it", "Horror") } + listOf(m("x", "Western"))
        val tiles = GenreShelf.build(listOf(many))
        assertEquals(GenreShelf.LIMIT, tiles.first { it.key == "horror" }.items.size)
        assertTrue(tiles.none { it.key == "western" })
        assertEquals(GenreShelf.FAN, GenreShelf.look("anything"))
        assertEquals(GenreShelf.ICON, GenreShelf.look(GenreShelf.ICON))
    }
}
