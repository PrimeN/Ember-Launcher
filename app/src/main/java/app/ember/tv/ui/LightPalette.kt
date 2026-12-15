package app.ember.tv.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import app.ember.tv.data.ArtworkCaches
import app.ember.tv.data.TilePalette
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal val LocalLightTint = staticCompositionLocalOf { Color(0xFFBFD4FF) }

internal data class PaletteKey(val profile: String, val revision: Long, val source: String)

internal object LightPalettes {
    private val colors = object : LinkedHashMap<PaletteKey, Color>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PaletteKey, Color>?) = size > 400
    }
    private class Flight(val result: Deferred<Color?>, var users: Int = 0)
    private val flights = mutableMapOf<PaletteKey, Flight>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val workers = Semaphore(2)
    private val warmWorker = Semaphore(1)

    fun cached(key: PaletteKey?): Color? = synchronized(colors) { colors[key] }

    suspend fun warm(key: PaletteKey, displayed: Bitmap): Color? {
        if (!warmWorker.tryAcquire()) return null
        return try {
            resolve(key, displayed) { null }
        } finally {
            warmWorker.release()
        }
    }

    suspend fun resolve(key: PaletteKey, displayed: Bitmap?, fallback: suspend () -> Color?): Color? {
        cached(key)?.let { return it }
        val flight = synchronized(flights) {
            cached(key)?.let { return it }
            flights.getOrPut(key) {
                Flight(scope.async(start = CoroutineStart.LAZY) {
                    workers.withPermit {
                        if (RuntimeBudgets.pressured || ArtworkCaches.revision.value != key.revision) return@withPermit null
                        val image = if (displayed != null) paletteFromBitmap(displayed) else fallback()
                        ensureActive()
                        if (image != null && ArtworkCaches.revision.value == key.revision) {
                            synchronized(colors) { colors[key] = image }
                        }
                        image
                    }
                })
            }.also { it.users++ }
        }
        try {
            return flight.result.await()
        } finally {
            synchronized(flights) {
                if (--flight.users == 0) {
                    flights.remove(key)
                    flight.result.cancel()
                }
            }
        }
    }
}

internal fun paletteBitmap(drawable: Drawable?): Bitmap? =
    (drawable as? BitmapDrawable)?.bitmap?.takeUnless { it.isRecycled || it.config == Bitmap.Config.HARDWARE }

internal fun paletteFromBitmap(bitmap: Bitmap): Color? = runCatching {
    val sample = bitmap.scale(32, 32)
    try {
        val pixels = IntArray(32 * 32)
        sample.getPixels(pixels, 0, 32, 0, 0, 32, 32)
        TilePalette.color(pixels)?.let(::Color)
    } finally {
        if (sample !== bitmap) sample.recycle()
    }
}.getOrNull()

private suspend fun loadPalette(context: Context, source: String): Color? {
    val drawable = (context.imageLoader.execute(ImageRequest.Builder(context).data(source).size(32, 32)
        .allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()) as? SuccessResult)?.drawable ?: return null
    paletteBitmap(drawable)?.let { return paletteFromBitmap(it) }
    return runCatching {
        val bitmap = drawable.toBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try { paletteFromBitmap(bitmap) }
        finally { bitmap.recycle() }
    }.getOrNull()
}

/** Warm only decoded tiles off focus. Use a shared software request when the focused image needs one. */
@Composable
internal fun rememberLightPalette(
    key: String?,
    enabled: Boolean,
    base: Color,
    displayed: Drawable? = null,
    focused: Boolean = true,
): Color {
    val context = LocalContext.current.applicationContext
    val profile = LocalFocusProfile.current
    val revision by ArtworkCaches.revision.collectAsState()
    val paletteKey = key?.let { PaletteKey(profile, revision, it) }
    val bitmap = paletteBitmap(displayed)
    val latestFocus by rememberUpdatedState(focused)
    var color by remember(paletteKey, base) { mutableStateOf(LightPalettes.cached(paletteKey) ?: base) }

    // A software fallback belongs to the current focus. An already decoded bitmap can warm
    // independently while the tile remains composed.
    val fallbackFocused = focused.takeIf { bitmap == null }
    LaunchedEffect(paletteKey, enabled, bitmap, displayed != null, fallbackFocused) {
        if (!enabled || paletteKey == null || fallbackFocused == false) return@LaunchedEffect
        LightPalettes.cached(paletteKey)?.let { color = it; return@LaunchedEffect }
        val source = if (displayed == null && paletteKey.source.startsWith("http"))
            cardArt(paletteKey.source, true, uhd = false) else paletteKey.source
        if (!latestFocus && bitmap != null) {
            kotlinx.coroutines.withTimeoutOrNull(600) { snapshotFlow { latestFocus }.first { it } }
            if (!latestFocus) {
                // A single warm job leaves a worker available for the tile that owns focus.
                LightPalettes.warm(paletteKey, bitmap)?.let { color = it; return@LaunchedEffect }
            }
        }
        if (bitmap != null && !latestFocus) snapshotFlow { latestFocus }.first { it }
        if (bitmap == null) delay(80)
        LightPalettes.resolve(paletteKey, bitmap) { loadPalette(context, source) }?.let { color = it }
    }
    return if (enabled) color else base
}
