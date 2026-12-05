package app.ember.tv.player

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.exoplayer.ExoPlayer
import app.ember.tv.player.nuvio.SeekThumbnails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * #420: seek thumbnails for streamed files (debrid, addon links), where no server made any.
 * Nuvio's seek-thumbnail engine ([SeekThumbnails]) makes them in the background while the film
 * plays, so they are ready before a seek: the file is opened during the first buffering, pictures
 * are taken every 10 seconds (whole film first, then filled in), only while playback has enough
 * buffered, and kept on disk for the next visit. The spot being previewed goes first.
 */
class StreamSeekThumbs(context: Context, url: String, headers: Map<String, String>, titleKey: String,
    player: () -> ExoPlayer?, allowUhdHdr: Boolean) {
    private val job = scope.launch {
        SeekThumbnails.startWhenEligible(context, url, titleKey, player, headers, allowUhdHdr)
    }

    /** The picture for a grid time: the nearest one made so far, or null. */
    fun thumbFor(atMs: Long): Bitmap? = SeekThumbnails.thumbFor(atMs)

    /** #611: Ember's own picture for exactly this spot, or null (no nearest stand-in). */
    fun exactFor(atMs: Long): Bitmap? = SeekThumbnails.exactFor(atMs)

    /** The spot being previewed is made next. */
    fun request(times: List<Long>) { times.firstOrNull()?.let { SeekThumbnails.notePriority(it) } }

    fun close() {
        job.cancel()
        SeekThumbnails.stopSession()
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        const val GRID_MS = 10_000L

        /** True when a picture is all but black (or unreadable): sampled on an 8×8 grid. */
        fun blank(b: Bitmap): Boolean = runCatching {
            if (b.width <= 0 || b.height <= 0) return true
            var brightest = 0
            for (y in 0 until 8) for (x in 0 until 8) {
                val c = b.getPixel((b.width * (x * 2 + 1)) / 16, (b.height * (y * 2 + 1)) / 16)
                brightest = maxOf(brightest, ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) / 3)
            }
            brightest < 18
        }.getOrDefault(true)

        /** The grid time for a position. */
        fun snap(positionMs: Long): Long = (positionMs.coerceAtLeast(0) + GRID_MS / 2) / GRID_MS * GRID_MS

        /** Streams the reader can open: plain files over HTTP(S), not playlists or live streams. */
        fun supported(url: String?, live: Boolean): Boolean {
            if (url == null || live) return false
            val lower = url.lowercase()
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
            val path = lower.substringBefore('?')
            return listOf(".m3u8", ".mpd", ".ism").none { path.endsWith(it) } && "/manifest" !in path
        }

        /** The three grid times around a preview position: before, at, after. */
        fun strip(positionMs: Long, durationMs: Long): List<Long> {
            val at = snap(positionMs).coerceAtMost(durationMs.coerceAtLeast(0))
            return listOf(at - GRID_MS, at, at + GRID_MS).map { it.coerceIn(0, durationMs.coerceAtLeast(0)) }.distinct()
        }
    }
}
