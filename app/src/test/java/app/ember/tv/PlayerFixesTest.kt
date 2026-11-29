package app.ember.tv

import android.graphics.Bitmap
import android.graphics.Color
import app.ember.tv.data.Meta
import app.ember.tv.data.PosterIds
import app.ember.tv.player.StreamSeekThumbs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** #479: black seek pictures are dropped; TMDB-only titles get an IMDb lookup for rating posters. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerFixesTest {
    @Test fun blackPicturesAreBlank() {
        val black = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val scene = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK); setPixel(36, 20, Color.rgb(200, 180, 160)) }
        assertTrue(StreamSeekThumbs.blank(black))
        assertFalse(StreamSeekThumbs.blank(scene))
    }

    @Test fun posterIdKeys() {
        assertNull(PosterIds.key(Meta(id = "tt0111161", type = "movie", name = "A")))
        assertEquals("movie:603", PosterIds.key(Meta(id = "tmdb:603", type = "movie", name = "B")))
        assertEquals("tv:1399", PosterIds.key(Meta(id = "x", type = "series", name = "C", tmdbId = 1399)))
        assertNull(PosterIds.key(Meta(id = "x", type = "movie", name = "D")))
    }
}
