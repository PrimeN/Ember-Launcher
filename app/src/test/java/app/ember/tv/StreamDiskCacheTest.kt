package app.ember.tv

import app.ember.tv.player.StreamConfig
import app.ember.tv.player.StreamDiskCache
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
}
