package app.ember.tv

import app.ember.tv.data.SubtitleFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** #642: a web page sent in place of a subtitle is caught, and its "-->" is not taken for SubRip. */
class SubtitleDownloadShapeTest {
    private val page = "<!DOCTYPE html><html><head><title>Download limit reached</title></head><body><!-- x --></body></html>".toByteArray()

    @Test fun webPageIsCaughtWithItsTitle() {
        assertEquals("Download limit reached", SubtitleFiles.webPage(page))
        assertNull(SubtitleFiles.webPage("1\n00:00:01,000 --> 00:00:02,000\nHi\n".toByteArray()))
    }

    @Test fun htmlCommentIsNotSubRip() {
        assertEquals("unknown", SubtitleFiles.format("file", "<div><!-- note --></div>".toByteArray()))
        assertEquals("srt", SubtitleFiles.format("file", "1\n00:00:01.000 --> 00:00:02.000\nHi\n".toByteArray()))
    }
}
