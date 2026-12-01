package app.ember.tv

import app.ember.tv.player.NativeDeinterlacing
import app.ember.tv.player.PlaybackConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class NativeDeinterlacingTest {
    @Test fun defaultIsOffAndSavedModesRoundTrip() {
        assertEquals("off", Json.decodeFromString<PlaybackConfig>("{}").deinterlacing)
        for (mode in listOf("off", "auto", "always")) {
            val config = PlaybackConfig(deinterlacing = mode)
            assertEquals(mode, Json.decodeFromString<PlaybackConfig>(Json.encodeToString(config)).deinterlacing)
        }
        assertEquals("no", NativeDeinterlacing.mode("off"))
        assertEquals("auto", NativeDeinterlacing.mode("auto"))
        assertEquals("yes", NativeDeinterlacing.mode("always"))
        assertEquals("no", NativeDeinterlacing.mode("unsupported-future-mode"))
    }

    @Test fun defaultRetainsZeroCopyAndCpuFiltersGetReadableFramesWithoutOverridingSoftwareChoice() {
        assertEquals("mediacodec,mediacodec-copy", NativeDeinterlacing.decoder(false, "off"))
        for (mode in listOf("auto", "always")) assertEquals("mediacodec-copy", NativeDeinterlacing.decoder(false, mode))
        for (mode in listOf("off", "auto", "always")) assertEquals("no", NativeDeinterlacing.decoder(true, mode))
    }
}
