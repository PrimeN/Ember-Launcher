package app.ember.tv

import app.ember.tv.player.StreamConfig
import app.ember.tv.player.StreamDiskCache
import app.ember.tv.player.EngineSource
import app.ember.tv.data.CalendarFeed
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamDiskCacheTest {
    private val gb = 1024L * 1024 * 1024

    @Test fun offIsTheDefault() = assertEquals(0, StreamConfig().diskCacheMb)

    @Test fun sizesFollowHalfTheFreeSpace() {
        assertEquals(emptyList<Int>(), StreamDiskCache.choices(gb / 2))
        assertEquals(listOf(512, 1024), StreamDiskCache.choices(3 * gb))
        assertEquals(listOf(512, 1024, 2048, 4096, 8192), StreamDiskCache.choices(40 * gb))
        assertEquals(2048, StreamDiskCache.defaultSize(40 * gb))
        assertEquals(1024, StreamDiskCache.defaultSize(3 * gb))
        assertNull(StreamDiskCache.defaultSize(gb / 2))
        assertEquals("4 GB", StreamDiskCache.label(4096))
    }

    @Test fun onlyInternetStreamsAreCached() {
        assertTrue(StreamDiskCache.internet("https://x.example/a.mkv"))
        assertFalse(StreamDiskCache.internet("file:///sdcard/a.mkv"))
        assertFalse(StreamDiskCache.internet("smb://nas/a.mkv"))
        assertFalse(StreamDiskCache.internet("content://media/1"))
        assertTrue(StreamDiskCache.cachesOnStorage(EngineSource(listOf("https://x/a.mkv"), "A", "k")))
        assertFalse(StreamDiskCache.cachesOnStorage(EngineSource(listOf("https://x/live.m3u8"), "A", "k", live = true)))
        assertFalse(StreamDiskCache.cachesOnStorage(EngineSource(listOf("file:///a.mkv"), "A", "k")))
    }

    @Test fun filmsAreAllDayEvents() {
        val ics = CalendarFeed.ics(listOf(CalendarFeed.Entry("trakt-movie-1", "Film (2026)", null, null, null, 1_767_225_600_000, 0, allDay = true)), 1_767_000_000_000)
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20260101")); assertTrue(ics.contains("DTEND;VALUE=DATE:20260102"))
        assertTrue(ics.contains("SUMMARY:Film (2026) · film release"))
    }
}
