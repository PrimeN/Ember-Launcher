package app.ember.tv

import app.ember.tv.data.Net
import app.ember.tv.player.ControlsState
import app.ember.tv.ui.rowArtworkSize
import app.ember.tv.ui.rowLookahead
import app.ember.tv.data.Meta
import org.junit.Assert.*
import org.junit.Test

class MenuArtworkRegressionTest {
    @Test fun imageTrafficHasIndependentBoundedSlotsButReusesConnections() {
        val api=Net.client(5,15)
        val images=Net.artworkClient(5,15)
        val moreImages=Net.artworkClient()
        assertNotSame(api.dispatcher,images.dispatcher)
        assertSame(images.dispatcher,moreImages.dispatcher)
        assertSame(api.connectionPool,images.connectionPool)
        assertSame(api.dns,images.dns)
        assertEquals(16,images.dispatcher.maxRequests)
        assertEquals(8,images.dispatcher.maxRequestsPerHost)
        assertNull(images.cache)
        assertEquals(5000,images.connectTimeoutMillis)
        assertEquals(15000,images.readTimeoutMillis)
    }
    @Test fun closingAPlayerMenuClearsItsLastTabAndFocusWithoutChangingPlayback() {
        val state=ControlsState()
        state.menu="options";state.menuTab="subtitles";state.menuRow="Language";state.menuFocus="Language"
        state.position=90_000;state.duration=600_000
        state.closeMenuSession()
        assertNull(state.menu);assertNull(state.menuRow)
        assertEquals("",state.menuFocus);assertEquals("playback",state.menuTab)
        assertEquals(90_000L,state.position);assertEquals(600_000L,state.duration)
    }
    @Test fun prefetchUsesActualCardPixelsAcrossPosterAndLandscapeSizes() {
        assertEquals(200 to 300,rowArtworkSize(200f,false))
        assertEquals(480 to 720,rowArtworkSize(480f,false))
        assertEquals(640 to 360,rowArtworkSize(640f,true))
        assertEquals(641 to 361,rowArtworkSize(641f,true))
        assertEquals(1 to 1,rowArtworkSize(0f,false))
        assertEquals(200 to 200, rowArtworkSize(200f, false, Meta(posterShape = "square")))
        assertEquals(533 to 300, rowArtworkSize(333f, false, Meta(posterShape = "landscape")))
    }
    @Test fun rowLookaheadFollowsDirectionAndStaysWithinMediaCards() {
        assertEquals(listOf(5, 6), rowLookahead(2, 4, 8, 2, backward = false).toList())
        assertEquals(listOf(1, 0), rowLookahead(2, 4, 8, 2, backward = true).toList())
        assertTrue(rowLookahead(0, 2, 8, 2, backward = true).isEmpty())
        assertTrue(rowLookahead(5, 8, 8, 2, backward = false).isEmpty())
    }
}
