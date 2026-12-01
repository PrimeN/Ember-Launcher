package app.ember.tv

import app.ember.tv.data.Episode
import app.ember.tv.state.nextToWatch
import org.junit.Assert.assertEquals
import org.junit.Test

class NextToWatchTest {
    private fun ep(s: Int, e: Int) = Episode("$s:$e", s, e, "", null, null)
    private val show = listOf(ep(0, 1), ep(1, 1), ep(1, 2), ep(2, 1), ep(2, 2))

    @Test fun nothingWatchedOpensTheFirstEpisode() = assertEquals(ep(1, 1), nextToWatch(show) { false })
    @Test fun opensTheEpisodeAfterTheLastWatched() = assertEquals(ep(1, 2), nextToWatch(show) { it == ep(1, 1) })
    @Test fun aFinishedSeasonOpensTheNextSeason() = assertEquals(ep(2, 1), nextToWatch(show) { it.season == 1 })
    @Test fun everythingWatchedOpensTheFirstEpisode() = assertEquals(ep(1, 1), nextToWatch(show) { true })
    @Test fun specialsAloneStillOpen() = assertEquals(ep(0, 1), nextToWatch(listOf(ep(0, 1))) { false })
}
