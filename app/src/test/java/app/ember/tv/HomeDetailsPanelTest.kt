package app.ember.tv

import app.ember.tv.data.Meta
import app.ember.tv.ui.resumeLine
import app.ember.tv.ui.runtimeMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeDetailsPanelTest {
    @Test fun runtimes() {
        assertEquals(109, runtimeMinutes("1h49min"))
        assertEquals(110, runtimeMinutes("1h 50m"))
        assertEquals(110, runtimeMinutes("110 min"))
        assertEquals(60, runtimeMinutes("1h"))
        assertNull(runtimeMinutes("unknown"))
        assertNull(runtimeMinutes(null))
    }

    @Test fun resumeLineForEpisodesAndFilms() {
        assertEquals("S1 E1  •  30m left", resumeLine(Meta(id = "a", season = 1, episode = 1, runtime = "60 min", progress = .5f)))
        assertEquals("1h 2m left", resumeLine(Meta(id = "b", runtime = "2h 4m", progress = .5f)))
        assertNull(resumeLine(Meta(id = "c", runtime = "2h", progress = null)))
        assertNull(resumeLine(Meta(id = "d", runtime = "2h", progress = 1f)))
    }
}
