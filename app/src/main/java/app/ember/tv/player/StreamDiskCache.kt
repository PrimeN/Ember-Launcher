package app.ember.tv.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * #593: the optional stream cache on the TV's storage (Settings › Player › Streaming, off by default).
 * The standard engine reads through a disk cache while a background download stays ahead of
 * playback; the compatibility engine uses MPV's own cache on disk. Everything is deleted when the
 * player closes and when the app starts.
 */
@OptIn(UnstableApi::class)
internal object StreamDiskCache {
    private const val MIB = 1024L * 1024
    /** Sizes offered, in MB; only those up to half the free space are shown. */
    private val SIZES = listOf(512, 1024, 2048, 4096, 8192)

    @Volatile private var cache: SimpleCache? = null
    private var cacheBytes = 0L
    /** The player that opened the cache; another player's close leaves it alone. */
    private var owner: Any? = null
    private var database: StandaloneDatabaseProvider? = null

    fun exoDir(c: Context) = File(c.cacheDir, "stream-cache")
    fun mpvDir(c: Context) = File(c.cacheDir, "mpv-cache").apply { mkdirs() }

    /** Free space where the cache would go. */
    fun freeBytes(c: Context): Long = runCatching { c.cacheDir.usableSpace }.getOrDefault(0L)

    /** Sizes (MB) that fit in half the free space. */
    fun choices(freeBytes: Long): List<Int> = SIZES.filter { it * MIB <= freeBytes / 2 }

    /** The size to start with when the option is turned on: 2 GB, or the largest that fits. */
    fun defaultSize(freeBytes: Long): Int? = choices(freeBytes).let { list -> list.lastOrNull { it <= 2048 } ?: list.firstOrNull() }

    /** #596/#597: only internet streams are cached; live TV and files on the TV, a drive or a share are not. */
    fun internet(uri: String): Boolean = uri.substringBefore(':').lowercase() in setOf("http", "https")
    fun cachesOnStorage(source: EngineSource): Boolean = !source.live && source.urls.isNotEmpty() && source.urls.all(::internet)

    fun label(mb: Int): String = if (mb >= 1024) "${mb / 1024} GB" else "$mb MB"

    @Synchronized private fun open(c: Context, bytes: Long, by: Any): SimpleCache {
        // #599: still in use by the player before (closing behind this one): keep it, at its size, until it's free.
        val held = cache
        if (held != null && owner != null && owner !== by) { owner = by; return held }
        owner = by
        cache?.takeIf { cacheBytes == bytes }?.let { return it }
        close(c, by)
        val db = database ?: StandaloneDatabaseProvider(c.applicationContext).also { database = it }
        return SimpleCache(exoDir(c), LeastRecentlyUsedCacheEvictor(bytes), db).also { cache = it; cacheBytes = bytes }
    }

    /** Releases the cache and deletes what it held. */
    @Synchronized fun close(c: Context, by: Any) {
        if (owner != null && owner !== by) return
        owner = null
        runCatching { cache?.release() }
        cache = null
        val db = database ?: StandaloneDatabaseProvider(c.applicationContext).also { database = it }
        runCatching { SimpleCache.delete(exoDir(c), db) }
        runCatching { exoDir(c).deleteRecursively() }
        runCatching { File(c.cacheDir, "mpv-cache").deleteRecursively() }
    }

    /** The player's reads go through the disk cache; null when the option is off. */
    fun wrap(c: Context, upstream: DataSource.Factory, megabytes: Int, by: Any): CacheDataSource.Factory? {
        if (megabytes <= 0) return null
        if (freeBytes(c) < 256 * MIB) return null
        return CacheDataSource.Factory()
            .setCache(open(c, megabytes * MIB, by))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** #602: space the cache holds now. */
    fun usedBytes(): Long = runCatching { cache?.cacheSpace }.getOrNull() ?: 0L

    /**
     * #602: how far from [positionMs] the video is on storage without a gap, as a playback time,
     * estimated from the file's length (bytes spread evenly over the running time). Null if unknown.
     */
    fun storedUntilMs(uri: Uri, positionMs: Long, durationMs: Long): Long? {
        val c = cache ?: return null
        val length = contentLength(uri) ?: return null
        if (durationMs <= 0) return null
        val from = (length * (positionMs.toDouble() / durationMs)).toLong().coerceIn(0, length)
        val stored = runCatching { c.getCachedLength(uri.toString(), from, length - from) }.getOrNull() ?: return null
        if (stored <= 0) return null
        return ((from + stored).toDouble() / length * durationMs).toLong().coerceAtMost(durationMs)
    }

    /** The file's length once the player has opened it, or null. */
    fun contentLength(uri: Uri): Long? = cache?.getContentMetadata(uri.toString())?.let(ContentMetadata::getContentLength)?.takeIf { it > 0 }

    /** MPV's options for its cache on disk; [megabytes] 0 adds none. */
    fun mpvOptions(c: Context, megabytes: Int, source: EngineSource): Map<String, String> = if (megabytes <= 0 || freeBytes(c) < 256 * MIB || !cachesOnStorage(source)) emptyMap() else linkedMapOf(
        "cache-on-disk" to "yes",
        "cache-dir" to mpvDir(c).absolutePath,
        "demuxer-max-bytes" to (megabytes * MIB * 3 / 4).toString(),
        "demuxer-max-back-bytes" to (megabytes * MIB / 4).toString(),
        "cache-secs" to "36000",
    )
}

/**
 * #593: downloads ahead of playback into the disk cache, from a little past the part the player
 * itself is reading, so a dropped connection or a seek forward is covered by what's on storage.
 */
@OptIn(UnstableApi::class)
internal class StreamPrefetcher(private val scope: CoroutineScope, private val source: CacheDataSource.Factory, private val megabytes: Int) {
    private var job: Job? = null
    /** The current download's writer, and whether it has been stopped; each start gets its own. */
    private class Run {
        val stopped = AtomicBoolean(false)
        val writer = AtomicReference<CacheWriter?>(null)
        fun stop() {
            stopped.set(true)
            runCatching { writer.get()?.cancel() }
        }
    }
    private var run: Run? = null

    /** Starts (or restarts, after a seek) from [fraction] of the way through [uri]: where the player has read to. */
    fun startAt(uri: Uri, fraction: Float, delayMs: Long = 1_500) {
        stop()
        val current = Run().also { run = it }
        job = scope.launch(Dispatchers.IO) {
            delay(delayMs)
            val length = StreamDiskCache.contentLength(uri) ?: return@launch
            // From where the player has read to, so what's stored runs on from it without a gap.
            val start = (length * fraction.coerceIn(0f, 1f)).toLong().coerceAtMost(length)
            val budget = megabytes * 1024L * 1024 * 4 / 5
            val spec = DataSpec.Builder().setUri(uri).setPosition(start).setLength(minOf(length - start, budget).takeIf { it > 0 } ?: return@launch).build()
            val w = CacheWriter(source.createDataSource(), spec, null, null)
            current.writer.set(w)
            // A stop that came while this was being set up did not see the writer.
            if (current.stopped.get() || !isActive) return@launch
            runCatching { w.cache() }
        }
    }

    fun stop() {
        run?.stop()
        run = null
        job?.cancel()
        job = null
    }
}

/**
 * #596: reads internet streams through the storage cache and everything else (files on the TV,
 * a drive or a network share) straight from where it is.
 */
@OptIn(UnstableApi::class)
internal class InternetOnlyCache(private val cached: DataSource.Factory, private val plain: DataSource.Factory) : DataSource.Factory {
    override fun createDataSource(): DataSource = Source(cached.createDataSource(), plain.createDataSource())

    private class Source(private val cached: DataSource, private val plain: DataSource) : DataSource {
        private var current: DataSource? = null
        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
            cached.addTransferListener(transferListener); plain.addTransferListener(transferListener)
        }
        override fun open(dataSpec: DataSpec): Long {
            val use = if (StreamDiskCache.internet(dataSpec.uri.toString())) cached else plain
            current = use
            return use.open(dataSpec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = current?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        override fun getUri(): Uri? = current?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()
        override fun close() { val c = current; current = null; c?.close() }
    }
}
