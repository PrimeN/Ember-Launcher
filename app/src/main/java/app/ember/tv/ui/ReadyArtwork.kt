package app.ember.tv.ui

import androidx.core.graphics.drawable.toDrawable

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalConfiguration
import app.ember.tv.data.Meta
import app.ember.tv.data.PosterConfig
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import app.ember.tv.data.mediaKey
import app.ember.tv.data.ApiKeys
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.roundToInt

data class ReadyArtwork(val meta: Meta?, val drawable: Drawable?,val focus:HeroFocus?=null,val viewport:HeroViewport?=null,val source:String?=null, val requestSize: Pair<Int, Int>? = null, val loadElapsedMs: Long = 0)

/**
 * #788: the hero's measured size, per height fraction, so the banners fetched ahead ask for exactly the picture the
 * hero will show (the image cache keys on size), and a hero shown again starts at its measured size, not the estimate.
 */
internal object HeroMeasure {
    private val sizes = androidx.compose.runtime.mutableStateMapOf<Float, IntSize>()
    fun record(fraction: Float, size: IntSize) { if (size.width > 0 && size.height > 0 && sizes[fraction] != size) sizes[fraction] = size }
    fun of(fraction: Float): IntSize? = sizes[fraction]
}

@Composable
private fun heroSize(options: RenderOptions, heightFraction: Float, measured: IntSize = IntSize.Zero): Pair<Int, Int> {
    val known = measured.takeIf { it.width > 0 && it.height > 0 } ?: HeroMeasure.of(heightFraction)
    if (known != null) return options.heroSize(known.width, known.height)
    val view=LocalView.current
    // Before the first layout the view has no size yet; the window's size (pixels) stands in.
    val window=androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val width=view.width.takeIf {it>0} ?: window.width.coerceAtLeast(1)
    val height=view.height.takeIf {it>0} ?: window.height.coerceAtLeast(1)
    return options.heroSize(width, (height * heightFraction.coerceIn(.5f, 1f)).toInt())
}

/**
 * The picture on screen right now loads through its own request lane (#56). It shares the app
 * loader's memory and disk caches (and its fetchers), so a prefetched or already shown picture
 * is reused; only the network queue differs.
 */
internal object HeroImages {
    private var base: coil.ImageLoader? = null
    private var loader: coil.ImageLoader? = null
    /** Follows the app's loader, so a replaced one (tests, Clear cache) is never served stale. */
    @Synchronized fun loader(context: android.content.Context): coil.ImageLoader {
        val current = context.imageLoader
        loader?.takeIf { base === current }?.let { return it }
        return current.newBuilder().okHttpClient { app.ember.tv.data.Net.heroArtworkClient() }.build()
            .also { base = current; loader = it }
    }
}

/** Display and prefetch must use the same bounds, precision and memory-cache identity. */
internal fun heroRequest(context:android.content.Context,url:String,size:Pair<Int,Int>,options:RenderOptions):ImageRequest =
    ImageRequest.Builder(context).data(url).size(size.first,size.second)
        .precision(coil.size.Precision.EXACT).scale(coil.size.Scale.FIT)
        .allowHardware(options.hardwareHero).allowRgb565(!options.preciseHero)
        // Coil only uses GPU memory when the requested config is HARDWARE; asking for ARGB_8888
        // here would keep the "gpu" hero on the Java heap despite allowHardware(true).
        .bitmapConfig(if(options.hardwareHero)Bitmap.Config.HARDWARE else if(options.preciseHero)Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565)
        .memoryCacheKey("ember-hero:${options.heroStorageKey}:${size.first}x${size.second}:$url").build()

/** Keep visible loads and lookahead in the same provider order. */
internal fun heroCandidates(meta: Meta?, backgrounds: List<String>, addonFirst: Boolean): List<Pair<String, Boolean>> {
    val original = listOfNotNull(
        meta?.background?.takeIf(String::isNotBlank)?.let { it to true },
        meta?.poster?.takeIf(String::isNotBlank)?.let { it to false },
    )
    val enhanced = backgrounds.filter(String::isNotBlank).map { it to true }
    return (if (addonFirst) original + enhanced else enhanced + original).distinctBy { it.first }.take(4)
}

/**
 * Keep the displayed scene intact until the replacement is decoded. Cancellation wins.
 * A full-screen picture can take seconds to download and decode, so the card-size picture the Home
 * rows already use (usually cached) is shown first and the sharp one replaces it when it is ready.
 * A sharp picture already in memory is shown at once.
 */
@Composable
fun rememberReadyArtwork(
    meta: Meta?,
    heightFraction: Float = if (Ui.emberX) 1f else app.ember.tv.data.HeroBanner.BACKDROP_FRACTION,
    measured: IntSize = IntSize.Zero,
): ReadyArtwork {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val options = LocalRenderOptions.current
    val artworkMode = LocalHeroArtworkMode.current
    val size = heroSize(options, heightFraction, measured)
    if (meta != null && app.ember.tv.mediaserver.ServerRef.of(meta) != null) {
        val artwork = rememberServerReadyArtwork(meta, size)
        SideEffect { if (artwork.meta?.mediaKey() == meta.mediaKey()) ArtworkResolution.record(artwork) }
        return artwork
    }
    val revision by app.ember.tv.data.ArtworkCaches.revision.collectAsState()
    val identity = LocalNavigationFocus.current to revision
    var ready by remember(identity) { mutableStateOf(ReadyArtwork(null, null)) }
    val decoration = rememberHeroDecoration(meta)
    val key = meta?.mediaKey()
    // Low freezes the background for this selection. Metadata warms the next selection and
    // logos can appear now, without canceling/restarting a large image already in flight.
    val hasFallback = !meta?.background.isNullOrBlank() || !meta?.poster.isNullOrBlank()
    val selectedBackgrounds = if (!options.progressiveHero && hasFallback) remember(identity,key,meta?.background,ApiKeys.revision,artworkMode) { decoration.backgrounds } else decoration.backgrounds
    val addonFirst = app.ember.tv.data.AddonMetadata.first
    val decorated = meta?.copy(logo = if (addonFirst) meta.logo ?: decoration.logo else decoration.logo ?: meta.logo)
    val latest by rememberUpdatedState(decorated)
    val candidates = heroCandidates(meta, selectedBackgrounds, addonFirst)
    val latestCandidates by rememberUpdatedState(candidates)
    LaunchedEffect(identity, decorated) {
        val displayed = ready.meta
        if (displayed != null && displayed.mediaKey() == key && decorated != null)
            ready = ready.copy(meta = decorated.copy(background = displayed.background))
    }
    LaunchedEffect(identity, key, candidates, options, size) {
        val first = candidates.firstOrNull()
        if (first == null || meta == null) {
            if (meta != null && ready.drawable != null) delay(250)
            ready = ReadyArtwork(latest, null)
            return@LaunchedEffect
        }
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val (raw, wide) = first
        suspend fun shown(background: String?, drawable: Drawable?, requested: Pair<Int, Int>? = size): ReadyArtwork {
            val value=latest ?: meta
            val art = framedArtwork(ReadyArtwork(value.copy(background=background,
                backgroundFocusX=value.backgroundFocusX.takeIf {background==value.background},backgroundFocusY=value.backgroundFocusY.takeIf {background==value.background}),drawable, requestSize = requested),options)
            return art.copy(loadElapsedMs = android.os.SystemClock.elapsedRealtime() - startedAt)
        }
        val request = heroRequest(context,heroArtworkUrl(raw,options,wide),size,options)
        val loader = HeroImages.loader(context)
        val cached = request.memoryCacheKey?.let { loader.memoryCache?.get(it) }?.bitmap
        if (cached != null) { ready = shown(if(wide)raw else null, cached.toDrawable(resources)); return@LaunchedEffect }
        val previewUrl = cardArt(raw, wide, uhd = false)
        if (!options.progressiveHero) {
            // Reuse an already visible card immediately, without a second fetch/decode on Low.
            loader.memoryCache?.get(coil.memory.MemoryCache.Key(previewUrl))?.bitmap?.let { card ->
                ready = shown(if(wide)raw else null, card.toDrawable(resources), null)
            }
        }
        // Economy/Low and providers with only one URL do not compete with a second request.
        suspend fun sharpImage(): ReadyArtwork? {
            for ((candidate, landscape) in latestCandidates) {
                val image = (loader.execute(heroRequest(context,heroArtworkUrl(candidate,options,landscape),size,options)) as? SuccessResult)?.drawable
                ensureActive()
                if (image != null) return shown(if(landscape)candidate else null,image)
            }
            return null
        }
        val sharp = if (!options.progressiveHero || previewUrl == heroArtworkUrl(raw,options,wide)) sharpImage() else loadHeroArtwork(
            preview = {
                // Give the prioritized request a head start. A warm hit cancels the preview entirely.
                delay(80)
                (loader.execute(ImageRequest.Builder(context).data(previewUrl)
                    .size(640, 360).allowHardware(false).build()) as? SuccessResult)?.drawable?.let { shown(if(wide)raw else null, it, 640 to 360) }
            },
            sharp = ::sharpImage,
            publishPreview = { preview ->
                if (ready.meta?.mediaKey() != key) ready = preview
            },
        )
        ensureActive()
        if (sharp != null) {
            ready = sharp.copy(meta = (latest ?: meta).copy(background = sharp.meta?.background))
        } else if (ready.meta?.mediaKey() != key) {
            // Bridge failures briefly while preserving the previous image and its matching title.
            if (ready.drawable != null) delay(500)
            ready = ReadyArtwork(latest, null)
        }
    }
    SideEffect { if (ready.meta?.mediaKey() == key) ArtworkResolution.record(ready) }
    return ready
}

@Composable
fun PrefetchHeroArtwork(items: List<Meta>, index: Int, enabled: Boolean = true,
    heightFraction: Float = if (Ui.emberX) 1f else app.ember.tv.data.HeroBanner.BACKDROP_FRACTION) {
    val context = LocalContext.current
    val options=LocalRenderOptions.current
    val size = heroSize(options, heightFraction)
    val active = LocalSceneInteractive.current && !RuntimeBudgets.pressured
    val count = options.prefetchCount
    val identity = LocalNavigationFocus.current
    val locale = LocalConfiguration.current.locales[0]?.toLanguageTag() ?: "en"
    val revision = ApiKeys.revision
    val artworkMode = LocalHeroArtworkMode.current
    LaunchedEffect(identity,items,index,active,enabled,count,options,size,locale,revision,artworkMode) {
        if (!active || !enabled || items.size < 2 || options.heroPrefetchCount==0) return@LaunchedEffect
        delay(if(options.lowPower)600 else 300)
        coroutineScope {
            (1..minOf(if(options.lowPower)1 else options.heroPrefetchCount,items.size-1)).map {step->async {
                val original = items[(index+step).mod(items.size)]
                val server = app.ember.tv.mediaserver.ServerRef.of(original) != null
                val backgrounds = if (server || app.ember.tv.data.AddonMetadata.complete(original)) emptyList()
                    else HeroArtworkState.load(context, original, locale, revision, artworkMode).backgrounds
                if (count > 0) {
                    val candidate = if (server) original.background?.takeIf(String::isNotBlank)?.let { it to true }
                        else heroCandidates(original, backgrounds, app.ember.tv.data.AddonMetadata.first).firstOrNull()
                    candidate?.let { (url, wide) ->
                        context.imageLoader.execute(heroRequest(context, heroArtworkUrl(url, options, wide), size, options))
                    }
                }
            }}.awaitAll()
        }
    }
}

// Focused rows can use either slot. Unfocused rows together can occupy only one.
private val rowArtworkSlots = Semaphore(2)
private val unfocusedRowArtworkSlots = Semaphore(1)

/** Warm the leading edge of a visible row, including during horizontal movement while focused. */
@Composable
fun PrefetchRowArtwork(items: List<Meta>, state: androidx.compose.foundation.lazy.LazyListState, wide: Boolean,
    width: androidx.compose.ui.unit.Dp, visible: Boolean = true, whileScrolling: Boolean = false, focused: Boolean = false) {
    val context = LocalContext.current
    val identity = LocalNavigationFocus.current
    val options = LocalRenderOptions.current
    val count = options.prefetchCount
    val active = visible && LocalSceneInteractive.current && !RuntimeBudgets.pressured
    val candidates by remember(state, items.size, count, active, whileScrolling) {
        derivedStateOf {
            val layout = state.layoutInfo
            val shown = layout.visibleItemsInfo
            if (!active || (!whileScrolling && state.isScrollInProgress) || shown.isEmpty()) IntRange.EMPTY
            else rowLookahead(shown.first().index, shown.last().index, items.size, count, state.lastScrolledBackward)
        }
    }
    val uhd = Art.uhd && !options.lowPower
    val software = tileNeedsSoftwarePixels()
    // #851: the same focused size the visible cards decode at, so a preloaded picture serves them.
    val zoom = options.cardFocusScale(TvTokens.Focus.Card, LocalCardFocusStyle.current, LocalReduceMotion.current)
    val widthPx = with(androidx.compose.ui.platform.LocalDensity.current) { width.toPx() * zoom }
    val posters = app.ember.tv.data.Posters.config
    val keyRevision = app.ember.tv.data.Posters.keyRev
    for (index in candidates) {
        val meta = items[index]
        val url = rowArtworkUrl(meta, wide, uhd, posters) ?: continue
        val size = rowArtworkSize(widthPx, wide, meta)
        androidx.compose.runtime.key(meta.mediaKey()) {
            LaunchedEffect(context, identity, url, size, software, keyRevision, focused) {
                val request = ImageRequest.Builder(context).data(url)
                    .size(size.first, size.second).scale(coil.size.Scale.FILL).precision(coil.size.Precision.INEXACT)
                    .allowHardware(!software).build()
                if (focused) rowArtworkSlots.withPermit { context.imageLoader.execute(request) }
                else unfocusedRowArtworkSlots.withPermit {
                    rowArtworkSlots.withPermit { context.imageLoader.execute(request) }
                }
            }
        }
    }
}

internal fun rowLookahead(first: Int, last: Int, size: Int, count: Int, backward: Boolean): IntProgression {
    if (first < 0 || last < first || size <= 0 || count <= 0) return IntRange.EMPTY
    return if (backward) (first - 1).coerceAtMost(size - 1) downTo (first - count).coerceAtLeast(0)
    else (last + 1)..minOf(last + count, size - 1)
}

internal fun baseTileArtwork(meta: Meta, wide: Boolean, uhd: Boolean): String? =
    (if (wide) meta.background?.takeIf(String::isNotBlank) else meta.poster)?.let { cardArt(it, wide, uhd) }

internal fun rowArtworkUrl(meta: Meta, wide: Boolean, uhd: Boolean, config: PosterConfig): String? {
    if (wide) {
        val landscape = app.ember.tv.data.Posters.landscapeUrl(meta, config) ?: baseTileArtwork(meta, true, uhd)
        if (landscape != null) return landscape
    }
    val posters = app.ember.tv.data.Posters
    if (app.ember.tv.mediaserver.ServerRef.of(meta) != null)
        return app.ember.tv.mediaserver.ServerImagePolicy.posters(meta, app.ember.tv.data.HeroArtwork(), posters.url(meta, config)).firstOrNull()
    val cachedId = if (config.provider == PosterConfig.BETTER)
        app.ember.tv.data.PosterIds.key(meta)?.let(app.ember.tv.data.PosterIds::cached)?.takeIf(String::isNotBlank) else null
    val withIds = if (cachedId == null) meta else meta.copy(imdbId = cachedId)
    return posters.url(withIds, config) ?: baseTileArtwork(meta, false, uhd)
}

/** A failed sharp request must not cancel a still-useful preview. Sharp success wins. */
internal suspend fun <T : Any> loadHeroArtwork(preview: suspend () -> T?, sharp: suspend () -> T?, publishPreview: (T) -> Unit): T? = coroutineScope {
    val quick = launch { preview()?.let { ensureActive(); publishPreview(it) } }
    val full = sharp()
    ensureActive()
    if (full != null) quick.cancelAndJoin() else quick.join()
    full
}

/** Match the dp dimensions the wide or shaped poster card uses, before rounding either axis. */
internal fun rowArtworkSize(widthPx: Float, wide: Boolean, meta: Meta? = null): Pair<Int, Int> {
    val width = widthPx * (if (wide) 1f else meta?.cardWidthScale ?: 1f)
    val height = width * (if (wide) 9f / 16f else meta?.cardRatio ?: 1.5f)
    return width.roundToInt().coerceAtLeast(1) to height.roundToInt().coerceAtLeast(1)
}
