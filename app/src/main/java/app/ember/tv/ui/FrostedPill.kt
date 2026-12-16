package app.ember.tv.ui

import app.ember.tv.data.toHex
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import app.ember.tv.data.ArtworkDiskCache
import app.ember.tv.data.ArtworkCaches
import app.ember.tv.data.CacheKind
import app.ember.tv.data.CachePolicy

val LocalGlassBitmap = compositionLocalOf<Bitmap?> { null }
/** How long glass keeps its last sample while no artwork is published (#40). */
internal const val GLASS_SAMPLE_GRACE_MS = 1_000L
val LocalGlassPreblurred = compositionLocalOf { true }
internal val LocalGlassOrigin = compositionLocalOf { Offset.Zero }
internal data class GlassArtwork(val bitmap: Bitmap? = null, val preblurred: Boolean = true, val origin: Offset = Offset.Zero)

/** Completed, app-owned samples only. Visible surfaces may still hold an evicted sample. */
internal object FrostCache {
    private val entries = object : android.util.LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val preparation = Mutex()
    private val encoding = Dispatchers.Default.limitedParallelism(1)
    private data class Prepared(val bitmap: Bitmap, val diskKey: String? = null)
    @Volatile private var generation = 0
    fun clear() = synchronized(entries) { generation++; entries.evictAll() }
    fun clearRealm(realm: String) = synchronized(entries) {
        entries.snapshot().keys.filter {it.contains(":$realm:")}.forEach {entries.remove(it)}
    }
    fun get(key: String) = entries.get(key)
    fun put(key: String, value: Bitmap) { entries.put(key, value) }
    suspend fun prepare(source: Bitmap, mode: GlassMode, disk:ArtworkDiskCache?=null,realm:String="public",
        valid:suspend ()->Boolean={true},retain:Boolean=true, onPrepared: ((Bitmap) -> Unit)? = null,
        blur:(IntArray,Int,Int,Int)->IntArray=FrostBlur::apply): Bitmap? {
        val store = disk.takeIf { retain }
        val ticket = store?.stamp(realm)
        val stamp = generation
        fun current() = stamp == generation && !RuntimeBudgets.pressured &&
            (ticket == null || store.current(ticket))
        val prepared = withContext(Dispatchers.Default) {
            preparation.withLock {
                if (source.isRecycled || source.config == Bitmap.Config.HARDWARE || mode == GlassMode.TINT ||
                    !current() || !valid()
                ) return@withLock null
                val size = GlassPolicy.sampleSize(source.width, source.height) ?: return@withLock null
                val radius = GlassPolicy.radius(mode)
                val epoch = CachePolicy.epoch(CacheKind.IMAGES)
                val bucket = System.currentTimeMillis() / CachePolicy.config.millis(CacheKind.IMAGES)
                val key = "glass:${source.generationId}:$size:$radius:$realm:$epoch:$bucket:$ticket"
                if (retain) get(key)?.let { return@withLock Prepared(it) }

                var small: Bitmap? = null
                var result: Bitmap? = null
                try {
                    currentCoroutineContext().ensureActive()
                    small = source.scale(size.first, size.second)
                    val pixels = IntArray(size.first * size.second)
                    small.getPixels(pixels, 0, size.first, 0, 0, size.first, size.second)
                    // The identity represents the exact pixels passed to the blur algorithm.
                    val diskKey = if (ticket != null) {
                        val bytes = java.nio.ByteBuffer.allocate(pixels.size * 4 + 8).putInt(size.first).putInt(size.second)
                        bytes.asIntBuffer().put(pixels)
                        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes.array()).toHex()
                        "frost-v1:$realm:$radius:$digest"
                    } else null
                    val saved = if (diskKey != null && ticket != null) store.read(diskKey, ticket) else null
                    if (saved != null && ticket != null && diskKey != null) {
                        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeByteArray(saved, 0, saved.size, bounds)
                        if (bounds.outWidth == size.first && bounds.outHeight == size.second) {
                            result = android.graphics.BitmapFactory.decodeByteArray(saved, 0, saved.size,
                                android.graphics.BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
                        }
                        if (result == null && current()) store.remove(diskKey, ticket)
                    }
                    val reused = result != null
                    val complete = result ?: Bitmap.createBitmap(
                        blur(pixels, size.first, size.second, radius), size.first, size.second, Bitmap.Config.ARGB_8888,
                    ).also { result = it }
                    currentCoroutineContext().ensureActive()
                    val validSample = valid() && synchronized(entries) {
                        if (!current()) false else {
                            if (retain) put(key, complete)
                            true
                        }
                    }
                    if (!validSample) {
                        complete.recycle()
                        return@withLock null
                    }
                    Prepared(complete, diskKey.takeIf { !reused && Build.VERSION.SDK_INT >= 30 })
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    result?.recycle()
                    throw cancelled
                } catch (_: RuntimeException) {
                    result?.recycle()
                    null
                } catch (_: OutOfMemoryError) {
                    result?.recycle()
                    clear()
                    null
                } finally {
                    if (small != null && small !== source) small.recycle()
                }
            }
        } ?: return null

        // Publish on the caller's dispatcher. Encoding and persistence never hold the preparation lock.
        currentCoroutineContext().ensureActive()
        if (!valid() || !current()) return null
        onPrepared?.invoke(prepared.bitmap)
        val diskKey = prepared.diskKey
        if (diskKey != null && ticket != null) withContext(encoding) {
            if (!valid() || !current()) return@withContext
            try {
                val encoded = java.io.ByteArrayOutputStream()
                if (Build.VERSION.SDK_INT >= 30 &&
                    prepared.bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, encoded) && valid() && current()
                ) {
                    store.write(diskKey, encoded.toByteArray(), ticket)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                // Persistence is optional once the glass sample is on screen.
            } catch (_: OutOfMemoryError) {
                clear()
            }
        }
        return prepared.bitmap
    }
}

@Composable
internal fun rememberGlassBitmap(art: ReadyArtwork, options: RenderOptions, identity: Any?): GlassArtwork {
    val context = LocalContext.current
    val view = LocalView.current
    val lowRam = remember(context) { (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true }
    val mode = GlassPolicy.mode(options, Build.VERSION.SDK_INT, lowRam, RuntimeBudgets.pressured)
    val source = (art.drawable as? BitmapDrawable)?.bitmap
    val revision by ArtworkCaches.revision.collectAsState()
    val privateRef=ArtworkCaches.ref(art.meta,art.source)
    val privateSource=art.source ?: art.meta?.background ?: art.meta?.poster
    val point = remember { IntArray(2) }
    var origin by remember(view) { mutableStateOf(Offset.Zero) }
    SideEffect { view.getLocationOnScreen(point); origin = Offset(point[0].toFloat(), point[1].toFloat()) }
    // Kept across artwork changes on one page (#40): focus moves publish empty artwork before the
    // next backdrop loads, and clearing then made the glass flash flat and frosted on every move.
    // A new page or profile ([identity]), glass tier or access change starts empty.
    var sample by remember(identity, mode, revision) { mutableStateOf<Bitmap?>(null) }
    // Framing, layout and focus changes update draw transforms, not image processing.
    LaunchedEffect(identity, source, mode,privateRef,privateSource,revision) {
        if(mode==GlassMode.TINT) {sample=null;return@LaunchedEffect}
        // Empty artwork between two focused cards is brief; a backdrop that really closed (Library,
        // switching to a gradient) clears after the grace period.
        if(source==null) {kotlinx.coroutines.delay(GLASS_SAMPLE_GRACE_MS);sample=null;return@LaunchedEffect}
        app.ember.tv.data.CacheManagement.awaitReady()
        val realm=privateRef?.let {ArtworkCaches.realm(context,it) ?: return@LaunchedEffect}
        val allowed=realm==null || ArtworkCaches.persistenceAllowed(realm,privateSource)
        val disk=if(allowed)ArtworkCaches.blur(privateRef!=null) else null
        FrostCache.prepare(source,mode,disk,realm ?: "public",valid={
            privateRef == null || realm != null && ArtworkCaches.realm(context, privateRef) == realm &&
                (!allowed || ArtworkCaches.persistenceAllowed(realm, privateSource))
        }, retain = allowed, onPrepared = { sample = it })
    }
    return GlassArtwork(if (mode == GlassMode.TINT) null else sample, origin = origin)
}

/** Round transport controls retain their own shape within either interface. */
internal fun navigationGlassShape(emberX: Boolean, shape: Shape? = null): Shape =
    shape ?: if (emberX) androidx.compose.foundation.shape.RoundedCornerShape(EmberXLayout.Radius.dp) else CircleShape

@Composable
internal fun Modifier.navigationGlass(shape: Shape? = null, focused: Boolean = false): Modifier = glassSurface(navigationGlassShape(isEmberX, shape), focused = focused)

/** The material belongs to the control, so backgrounds are never painted twice. */
@Composable
fun FrostedPill(modifier: Modifier = Modifier, shape: Shape? = null, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clip(navigationGlassShape(isEmberX, shape)), content = content)
}
