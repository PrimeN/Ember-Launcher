package app.ember.tv

import app.ember.tv.data.Meta
import app.ember.tv.ui.VoiceMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceMatchTest {
    private val farFromHome = Meta(id = "tt6320628", imdbId = "tt6320628", name = "Spider-Man: Far From Home", releaseInfo = "2019")
    private val dune84 = Meta(id = "tt0087182", imdbId = "tt0087182", name = "Dune", releaseInfo = "1984")
    private val dune21 = Meta(id = "tt1160419", imdbId = "tt1160419", name = "Dune", releaseInfo = "2021")

    @Test fun commandWordsAreDropped() {
        assertEquals("Spider-Man Far From Home", VoiceMatch.query("Play Spider-Man Far From Home"))
        assertEquals("Dune", VoiceMatch.query("watch Dune"))
        assertEquals("Play", VoiceMatch.query("Play"))
    }

    @Test fun oneClearMatchOpens() {
        assertEquals(farFromHome, VoiceMatch.pick("play spiderman far from home".replace("spiderman", "spider man"), listOf(farFromHome, dune21)))
        // The same title from two addons is still one match.
        assertEquals("tt6320628", VoiceMatch.pick("Spider-Man: Far From Home", listOf(farFromHome, farFromHome.copy(id = "tmdb:429617")))?.imdbId)
    }

    @Test fun severalOrNoneStayAsResults() {
        assertNull(VoiceMatch.pick("Dune", listOf(dune84, dune21)))
        assertEquals(dune21, VoiceMatch.pick("Dune 2021", listOf(dune84, dune21)))
        assertNull(VoiceMatch.pick("Spider-Man", listOf(farFromHome)))
    }
}
