package app.ember.tv

import app.ember.tv.data.CalendarFeed
import app.ember.tv.data.Meta
import app.ember.tv.data.SourcePreset
import app.ember.tv.data.SourceRules
import app.ember.tv.data.WatchlistView
import app.ember.tv.data.mediaKey
import app.ember.tv.mediaserver.Marker
import app.ember.tv.player.IntroDbQuery
import app.ember.tv.player.IntroDbSegments
import app.ember.tv.player.SubtitleSync
import app.ember.tv.player.UpNextTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCalendarSyncTest {
    @Test fun theIntroDbCreditsWithoutAnEndRunToTheEnd() {
        val body = """{"tvdb_id":1,"type":"tv","intro":[{"start_ms":null,"end_ms":60000}],"recap":[],"credits":[{"start_ms":2400000,"end_ms":null}],"preview":[]}"""
        val markers = IntroDbSegments.parseTheIntroDb(body)
        assertEquals(listOf(Marker("intro", 0, 60_000), Marker("credits", 2_400_000, IntroDbSegments.OPEN_END)), markers)
        assertEquals(Marker("credits", 2_400_000, 2_600_000), IntroDbSegments.forRuntime(markers, 2_600_000).last())
        assertEquals("https://api.theintrodb.org/v4/media?imdb_id=tt0944947&season=1&episode=2", IntroDbQuery("tt0944947", 1, 2).theIntroDbUrl())
        assertTrue(IntroDbSegments.parseTheIntroDb("not json").isEmpty())
    }

    @Test fun upNextLeadOverridesTheAutomaticTime() {
        assertTrue(UpNextTiming.due(2_540_000, 2_600_000, null, null, 10, leadSeconds = 60))
        assertTrue(!UpNextTiming.due(2_540_000, 2_600_000, null, null, 10))
    }

    @Test fun watchlistSortsAndFilters() {
        val a = Meta(id = "a", type = "movie", name = "The Zebra", releaseInfo = "2001")
        val b = Meta(id = "b", type = "series", name = "Apple", releaseInfo = "2020")
        val c = Meta(id = "c", type = "movie", name = "Mango", releaseInfo = "1999")
        val items = listOf(a, b, c)
        assertEquals(listOf(b, c, a), WatchlistView.apply(items, "name", "all", emptyList(), emptySet()) { false })
        assertEquals(listOf(a, c), WatchlistView.apply(items, "added", "movies", emptyList(), emptySet()) { false })
        assertEquals(listOf(c, a, b), WatchlistView.apply(items, "watched", "all", listOf(c.mediaKey(), a.mediaKey()), emptySet()) { false })
        assertEquals(listOf(b, a, c), WatchlistView.apply(items, "year", "all", emptyList(), emptySet()) { false })
        assertEquals(listOf(b), WatchlistView.apply(items, "added", "unwatched", emptyList(), emptySet()) { it.type == "movie" })
    }

    @Test fun presetsReplaceByNameAndKeepTheNewestEight() {
        var list = SourcePreset.save(emptyList(), "4K only", SourceRules(qualities = setOf("SD")))
        list = SourcePreset.save(list, "4k ONLY", SourceRules(cam = true))
        assertEquals(1, list.size); assertTrue(list[0].rules.cam)
        repeat(10) { list = SourcePreset.save(list, "p$it", SourceRules()) }
        assertEquals(SourcePreset.MAX, list.size); assertEquals("p9", list.last().name)
    }

    @Test fun subtitlesLineUpWithAShiftAndAFrameRateChange() {
        val reference = (0 until 200).map { 5_000L + it * 3_700L + (it % 7) * 410L }
        // The same lines, 2.5 s early.
        val early = reference.map { it - 2_500 }
        val shifted = SubtitleSync.align(early, reference)
        assertNotNull(shifted)
        assertEquals(1f, shifted!!.speed); assertTrue(kotlin.math.abs(shifted.offsetMs - 2_500) <= 100)
        // Timed for 25 fps against a 23.976 video: times run 4.27% fast.
        val pal = reference.map { (it * 0.95904).toLong() }
        val fixed = SubtitleSync.align(pal, reference)!!
        assertEquals(0.95904f, fixed.speed)
        assertNull(SubtitleSync.align(reference.take(5), reference))
        assertEquals(listOf(1_500L, 62_250L), SubtitleSync.starts("1\n00:00:01,500 --> 00:00:03,000\nHi\n\n2\n00:01:02,250 --> 00:01:04,000\nBye\n"))
        assertEquals(listOf(1_500L), SubtitleSync.starts("Dialogue: 0,0:00:01.50,0:00:03.00,Default,,0,0,0,,Hi"))
    }

    @Test fun calendarIsValidIcsWithFoldedLines() {
        val ics = CalendarFeed.ics(listOf(CalendarFeed.Entry("trakt-1-1-2", "A Show, With Commas; And More", 1, 2, "A very long episode title that goes on and on past the folding limit", 1_767_225_600_000, 50)), 1_767_000_000_000)
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n")); assertTrue(ics.endsWith("END:VCALENDAR\r\n"))
        assertTrue(ics.contains("DTSTART:20260101T000000Z")); assertTrue(ics.contains("DTEND:20260101T005000Z"))
        assertTrue(ics.contains("A Show\\, With Commas\\; And More"))
        assertTrue(ics.split("\r\n").all { it.toByteArray().size <= 75 })
    }
}
