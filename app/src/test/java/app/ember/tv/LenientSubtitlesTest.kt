package app.ember.tv

import app.ember.tv.data.SubtitleFiles
import app.ember.tv.player.LenientSubtitles
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** #646: files Media3 rejects still show, and a gzip body is unpacked. */
class LenientSubtitlesTest {
    @Test fun readsLooseSubRip() {
        val cues = LenientSubtitles.parse("00:00:01.5 --> 00:00:03,000\r<i>Hello</i>\r\r2\n00:01:00,000-->00:01:02,000\nThere\n")
        assertEquals(2, cues.size)
        assertEquals(1_500_000L, cues[0].startTimeUs)
        assertEquals("Hello", cues[0].cues[0].text.toString())
        assertEquals(60_000_000L, cues[1].startTimeUs)
    }

    @Test fun unpacksGzip() {
        val plain = "1\n00:00:01,000 --> 00:00:02,000\nHi\n".toByteArray()
        val packed = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        assertArrayEquals(plain, SubtitleFiles.gunzipIfPacked(packed))
        assertArrayEquals(plain, SubtitleFiles.gunzipIfPacked(plain))
    }
}
