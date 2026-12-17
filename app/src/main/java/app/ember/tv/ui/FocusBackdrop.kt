package app.ember.tv.ui

import androidx.core.graphics.scale
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import app.ember.tv.HomeViewModel
import app.ember.tv.data.*
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal enum class FocusTileKind { APP, MEDIA, COLLECTION }
internal data class FocusTile(val kind: FocusTileKind, val id: String, val artwork: String?, val poster:String?=null)
internal data class FocusTileImage(val drawable: Drawable, val key: String)

internal class FocusBackdropState {
    var tile by mutableStateOf<FocusTile?>(null); private set
    var image by mutableStateOf<FocusTileImage?>(null); private set
    fun focus(next: FocusTile, loaded: FocusTileImage?) { tile = next; image = loaded }
    fun loaded(owner: FocusTile, loaded: FocusTileImage) { if (tile == owner) image = loaded }
    fun clear() { tile = null; image = null }
}
internal val LocalFocusBackdrop = compositionLocalOf<FocusBackdropState?> { null }
internal val LocalMediaFocusKind = compositionLocalOf { FocusTileKind.MEDIA }
private val LocalFocusImageModes = compositionLocalOf { FocusBackground.COLORS to FocusBackground.COLORS }
internal val LocalPhotoBackground = compositionLocalOf { false }

internal fun focusUsesArtwork(tile:FocusTile?,media:String,collections:String)=when(tile?.kind) {
    FocusTileKind.MEDIA->media==FocusBackground.ARTWORK
    FocusTileKind.COLLECTION->collections==FocusBackground.ARTWORK
    else->false
}

/** Only content over a photo changes contrast; navigation and floating Day surfaces stay light. */
@Composable internal fun ArtworkPageContent(content:@Composable ()->Unit) {
    val photo=LocalPhotoBackground.current
    val night=LocalNight.current || photo
    val inherited=androidx.tv.material3.MaterialTheme.colorScheme
    val accent=LocalAccentIndex.current
    val oled=Ui.isOled
    val scheme=remember(inherited,accent,photo,oled) {if(photo)emberColorScheme(accent,false,oled) else inherited}
    CompositionLocalProvider(LocalNight provides night) {
        androidx.tv.material3.MaterialTheme(typography = app.ember.tv.ui.EmberTypography, colorScheme =scheme) {
            val text=androidx.tv.material3.LocalTextStyle.current
            val readable=remember(text,photo) {if(photo)text.merge(androidx.compose.ui.text.TextStyle(shadow=
                androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha=.9f),androidx.compose.ui.geometry.Offset(0f,1f),3f))) else text}
            androidx.tv.material3.ProvideTextStyle(readable) {
                CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides scheme.onSurface,content=content)
            }
        }
    }
}

/** Each visible tile retains only its existing drawable; no second network request for a palette. */
internal class FocusTileBinding(private val state: FocusBackdropState?, private val tile: FocusTile) {
    var image by mutableStateOf<FocusTileImage?>(null); private set
    fun focused() { state?.focus(tile, image) }
    fun loaded(drawable: Drawable, key: String = tile.id) {
        image = FocusTileImage(drawable, key)
        state?.loaded(tile, image!!)
    }
}
@Composable internal fun rememberFocusTile(kind: FocusTileKind, id: String, artwork: String? = null, poster:String?=null): FocusTileBinding {
    val state = LocalFocusBackdrop.current
    return remember(state, kind, id, artwork,poster) { FocusTileBinding(state, FocusTile(kind, id, artwork,poster)) }
}
@Composable internal fun rememberMediaFocus(meta: Meta) =
    rememberFocusTile(LocalMediaFocusKind.current, meta.mediaKey(), meta.background?.takeIf { it.isNotBlank() } ?: meta.poster,meta.poster)
@Composable internal fun rememberAppFocus(app: AppEntry, bitmap: Bitmap?, kind: String = "banner"): FocusTileBinding {
    val binding = rememberFocusTile(FocusTileKind.APP, "${app.pkg}:${app.artworkVersion}")
    val resources = LocalResources.current
    LaunchedEffect(binding, bitmap, resources, kind) { if(bitmap!=null)binding.loaded(bitmap.toDrawable(resources), "${app.pkg}:${app.artworkVersion}:$kind") }
    return binding
}
internal fun Modifier.focusBackdrop(binding: FocusTileBinding) = onFocusChanged { if (it.hasFocus) binding.focused() }

/**
 * #849: card pictures stay graphics-chip (hardware) bitmaps, which are uploaded while they decode on a
 * loader thread. A software bitmap is uploaded when it is first shown, and the image loader does that
 * on the main thread, which stalled scrolling. Colours are read from a small copy instead ([FocusColors]).
 */
@Composable internal fun tileNeedsSoftwarePixels():Boolean = false

/**
 * Software tile pixels can be sampled without copying a large hardware bitmap. Only collection
 * images use the configuration-scoped icon cache ([iconCache]); posters, landscape cards and people
 * use the main image loader and its larger memory cache (#29).
 */
@Composable internal fun tileImageRequest(model: Any?,fade:Boolean=false,iconCache:Boolean=false): Any? {
    val context = LocalContext.current
    val enabled = tileNeedsSoftwarePixels()
    val duration=if(fade)PolishMotion.duration(TvTokens.Motion.Image,LocalRenderOptions.current,LocalReduceMotion.current) else 0
    val remote = iconCache && IconArtworkCache.remote(model)
    val epoch = if (remote) IconArtworkCache.epoch else ""
    return remember(context, model, enabled,duration,epoch) {
        if(model==null || !remote && !enabled && duration==0)model else {
            val builder=if(model is ImageRequest)model.newBuilder() else ImageRequest.Builder(context).data(model)
            if(enabled)builder.allowHardware(false)
            if(remote)IconArtworkCache.configure(builder, model, epoch)
            builder.crossfade(duration).build()
        }
    }
}

/** Colors only: bounded cache holds at most 128 integers, never full-size bitmaps. */
private object FocusColors {
    /** About a 1280 × 720 picture: larger graphics-chip pictures are not copied back to read a colour. */
    private const val MAX_READBACK_PIXELS = 1280 * 720
    // #761: colours are a few bytes each; keeping more means going back along a row never works one out again.
    private val colors = object : LinkedHashMap<String, Int>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > 400
    }
    fun cached(key: String): Int? = synchronized(colors) { colors[key] }
    suspend fun resolve(key: String, drawable: Drawable): Int? = withContext(Dispatchers.Default) {
        synchronized(colors) { colors[key] }?.let { return@withContext it }
        val small = runCatching {
            if (drawable is BitmapDrawable) {
                val bitmap = drawable.bitmap
                if (bitmap.config == Bitmap.Config.HARDWARE) {
                    // #849: card-sized only; a full-screen picture is not read back.
                    if (bitmap.width * bitmap.height > MAX_READBACK_PIXELS) return@runCatching null
                    val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return@runCatching null
                    copy.scale(48, 48).also { if (it !== copy) copy.recycle() }
                } else bitmap.scale(48, 48)
            } else drawable.constantState?.newDrawable()?.mutate()?.toBitmap(48, 48)
        }.getOrNull() ?: return@withContext null
        try {
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            TilePalette.color(pixels)?.also { synchronized(colors) { colors[key] = it } }
        } finally {
            if (drawable !is BitmapDrawable || small !== drawable.bitmap) small.recycle()
        }
    }
}

/** Scope resets on page/profile/folder changes; canceled work cannot tint a different page. */
@Composable internal fun FocusBackdropHost(vm: HomeViewModel, scope: Any, enabled: Boolean, glow: Boolean = false, content: @Composable () -> Unit) {
    val accessRevision by app.ember.tv.data.ArtworkCaches.revision.collectAsState()
    val state = remember(scope, enabled, accessRevision) { FocusBackdropState() }
    CompositionLocalProvider(LocalFocusBackdrop provides state.takeIf { enabled },
        LocalFocusImageModes provides (vm.look.mediaFocusBackground to vm.look.collectionFocusBackground),
        LocalPhotoBackground provides (enabled && focusUsesArtwork(state.tile,vm.look.mediaFocusBackground,vm.look.collectionFocusBackground))) {
        Box(Modifier.fillMaxSize()) {
            if (enabled) key(state) { FocusBackdropLayer(state, vm.look.appFocusColors, vm.look.mediaFocusBackground, vm.look.collectionFocusBackground, glow) }
            content()
        }
    }
}

@Composable internal fun FocusBackdropLayer(state: FocusBackdropState, apps: Boolean, media: String, collections: String, glow: Boolean = false) {
    val tile = state.tile
    val image = state.image
    val requestedMode = when (tile?.kind) {
        FocusTileKind.APP -> if (apps) FocusBackground.COLORS else FocusBackground.OFF
        FocusTileKind.MEDIA -> media
        FocusTileKind.COLLECTION -> collections
        null -> FocusBackground.OFF
    }
    val analysis=LocalRenderOptions.current.colorAnalysis
    val mode=if(requestedMode==FocusBackground.COLORS && !analysis)FocusBackground.OFF else requestedMode
    // #136: a glow page keeps Search's background behind it; tile colours and artwork still draw on top.
    if (glow) SearchBackdrop()
    val base = if(mode==FocusBackground.ARTWORK)Color(0xFF111215) else Ink
    var color by remember(state) { mutableStateOf<Int?>(null) }
    var artwork by remember(state) { mutableStateOf<FocusTile?>(null) }
    var settled by remember(state) { mutableStateOf<Triple<FocusTile?, String, String?>?>(null) }
    val interactive = LocalSceneInteractive.current
    val sink = LocalArtworkPresented.current
    LaunchedEffect(tile, mode, image, interactive) {
        if (!interactive) return@LaunchedEffect
        val selection = Triple(tile, mode, image?.key.takeIf { mode == FocusBackground.COLORS })
        if (selection == settled) return@LaunchedEffect
        if (tile == null) { color = null; artwork = null; settled = null; return@LaunchedEffect }
        // Clear previous hero sampling when displaying a gradient or a new optional backdrop.
        if (mode != FocusBackground.ARTWORK) sink(ReadyArtwork(null, null))
        if (mode == FocusBackground.OFF) { color = null; artwork = null; settled = selection; return@LaunchedEffect }
        val colorKey = image?.let { "${tile.kind}:${tile.id}:${it.key}" }
        // #761: a colour already worked out shows at once; only a new one waits for focus to settle.
        if (!(mode == FocusBackground.COLORS && colorKey != null && FocusColors.cached(colorKey) != null)) delay(180)
        // #860: and neither changes while the rows are still gliding.
        if (MotionActivity.moving) snapshotFlow { MotionActivity.moving }.first { !it }
        // Retain the previous settled tint during scrolling rather than flashing grey between tiles.
        color = if (mode == FocusBackground.COLORS && image != null && colorKey != null)
            FocusColors.resolve(colorKey, image.drawable) else null
        artwork = tile.takeIf { mode == FocusBackground.ARTWORK }
        settled = selection
    }
    if (tile == null) return
    if (mode == FocusBackground.GLOW || (glow && mode == FocusBackground.OFF)) { if (!glow) SearchBackdrop(); return }
    val render = LocalRenderOptions.current
    val millis = render.animationMillis(if (render.lowPower) 0 else 240, LocalReduceMotion.current)
    val strength = if (Ui.isDay) .22f else .55f
    val glowColor = lerp(base, color?.let(::Color) ?: base, strength)
    // #846: each colour's gradient is painted once and then only faded and settled in
    // scale over the previous one, so a focus change moves a finished picture instead of repainting it.
    var shown by remember(state, base) { mutableStateOf(glowColor) }
    var under by remember(state, base) { mutableStateOf(glowColor) }
    var blending by remember(state, base) { mutableStateOf(false) }
    val reveal = remember(state, base) { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(glowColor, millis) {
        if (glowColor == shown) return@LaunchedEffect
        // A change mid-fade starts from what is on screen now.
        under = if (blending) lerp(under, shown, reveal.value) else shown
        shown = glowColor
        blending = true
        reveal.snapTo(0f)
        try { reveal.animateTo(1f, tween(millis)) } finally { if (reveal.value >= 1f) { under = shown; blending = false } }
    }
    // #871: on a theme-background page the focused tile's colour washes over the theme's glows instead of
    // covering them; artwork still takes the whole page.
    val over = glow && mode != FocusBackground.ARTWORK
    val edge = if (over) base.copy(alpha = 0f) else base
    Box(Modifier.fillMaxSize().then(if (over) Modifier else Modifier.background(base))) {
        if (blending) BackdropGlow(under, edge, Modifier)
        BackdropGlow(shown, edge, Modifier.graphicsLayer {
            alpha = reveal.value
            val settle = 1f + SETTLE_SCALE * (1f - reveal.value)
            scaleX = settle; scaleY = settle
        })
        if (mode == FocusBackground.ARTWORK) artwork?.let { selected ->
            FocusArtworkBackdrop(selected, image.takeIf { selected == tile })
        }
        // Join the page at its bottom edge without spreading a white veil over the artwork.
        val join = remember(base) { Brush.verticalGradient(0f to Color.Transparent,.70f to Color.Transparent,.88f to base.copy(alpha=.24f),1f to base) }
        Box(Modifier.fillMaxSize().background(join))
    }
}

/** How much larger a new backdrop colour starts before it settles. */
private const val SETTLE_SCALE = .03f

/** One colour's backdrop gradient, recorded once for that colour. */
@Composable private fun BackdropGlow(color: Color, base: Color, modifier: Modifier) {
    // #882: drawn with dithering, so the dark fade shows no steps.
    Box(modifier.fillMaxSize().drawWithCache {
        val paint = android.graphics.Paint().apply {
            isDither = true
            shader = android.graphics.RadialGradient(size.width / 2f, size.height / 2f, 1800f,
                color.toArgb(), base.toArgb(), android.graphics.Shader.TileMode.CLAMP)
        }
        onDrawBehind { drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) } }
    })
}

@Composable internal fun FocusBackgroundSettings(vm: HomeViewModel) {
    ToggleRow("App colours", "Use the focused app's colours behind the page.", vm.look.appFocusColors) { vm.look.updateAppFocusColors(!vm.look.appFocusColors) }
    TextBackgroundChoice("Media rows", vm.look.mediaFocusBackground, vm.look::updateMediaFocusBackground)
    TextBackgroundChoice("Collections", vm.look.collectionFocusBackground, vm.look::updateCollectionFocusBackground)
}
@Composable private fun TextBackgroundChoice(label: String, value: String, onChange: (String) -> Unit) {
    androidx.tv.material3.Text(label, color = Fg)
    // #223: the page behind a focused card in each mode.
    PictureChoice("focusbg", FocusBackground.choices, FocusBackground.normalize(value), onChange)
}
