package app.ember.tv.ui

import app.ember.tv.openHomeShortcut

import app.ember.tv.data.TileLabels

import app.ember.tv.isSaved
import app.ember.tv.resumeLabel
import app.ember.tv.toggleWatchlist
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.CompositionLocalProvider

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search as IcSearch
import androidx.compose.material.icons.outlined.Settings as IcSettings
import androidx.compose.material.icons.outlined.Home as IcHome
import androidx.compose.material.icons.outlined.BookmarkBorder as IcBookmarkBorder
import androidx.compose.material.icons.outlined.LiveTv as IcLiveTv
import androidx.compose.material.icons.outlined.Explore as IcExplore
import androidx.compose.material.icons.outlined.VideoLibrary as IcVideoLibrary
import androidx.compose.material.icons.outlined.Dns as IcDns
import androidx.compose.material.icons.outlined.Apps as IcApps
import androidx.compose.material.icons.outlined.Tune as IcTune
import androidx.compose.material.icons.outlined.Circle as IcCircle
import androidx.compose.material.icons.outlined.Wallpaper as IcScreensaver
import androidx.compose.material.icons.outlined.Person as IcProfile

import androidx.compose.ui.res.stringResource
import app.ember.tv.R

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.ember.tv.data.resumeLabel
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.ember.tv.HomeViewModel
import androidx.compose.ui.input.key.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import app.ember.tv.data.HeroBanner
import app.ember.tv.data.CatalogRow
import app.ember.tv.data.AppEntry
import app.ember.tv.data.Meta
import app.ember.tv.data.mediaKey
import app.ember.tv.data.NavTabs
import app.ember.tv.iptv.Channel
import app.ember.tv.iptv.IptvController
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

/*
 * The modern look (Settings > Appearance > Interface):
 * full-bleed artwork behind the top of Home, pill tabs, wide 16:9 cards,
 * a row of app banners, and live cards with a LIVE badge. Light Home provides the apps-first layout.
 */

internal val CardW = 268.dp
private val CardH = 151.dp

// ---------------------------------------------------------------- Top bar

/**
 * Full-bleed artwork behind the top of the screen, faded into the background at the bottom and
 * left so text stays readable. [dim] goes from 0 (full picture) to 1 (almost hidden).
 */
@Composable
fun ModernBackdrop(meta: Meta?, dim: Float, backgroundColor: Color = Ink, heightFraction: Float = .78f, shade: Float = 1f, onPresented: (Meta?) -> Unit = {},
    /** #668: full-screen use: no fade into the page at the bottom, and a blur (0..1) for the glass view. */
    fade: Boolean = true, blur: Float = 0f) {
    var artworkBounds by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val art = rememberReadyArtwork(meta, heightFraction, artworkBounds)
    val presented by androidx.compose.runtime.rememberUpdatedState(onPresented)
    val sink = LocalArtworkPresented.current
    var viewport by remember {mutableStateOf<HeroViewport?>(null)}
    var displayedArt by remember(LocalFocusProfile.current) { mutableStateOf<ReadyArtwork?>(null) }
    LaunchedEffect(displayedArt, viewport) {
        val visible = displayedArt ?: return@LaunchedEffect
        presented(visible.meta)
        sink(visible.copy(viewport = viewport))
    }
    // Low replaces the full-screen picture directly rather than blending two large layers.
    val duration = PolishMotion.duration(TvTokens.Motion.Hero,LocalRenderOptions.current,LocalReduceMotion.current)
    val a by animateFloatAsState(1f - 0.75f * dim, tween(duration), label = "backdrop")
    // #142: the picture and its shading fade out to transparent at the bottom, so they blend into
    // whatever lies below (the page colour, theme glow or tile colours) instead of ending in a line.
    val fadeFrom = HeroFade.start(Ui.isDay && !LocalNight.current)
    Box(Modifier.fillMaxWidth().fillMaxHeight(heightFraction.coerceIn(.5f, 1f))
        .heroBottomFade(fade, fadeFrom) { a }
        .onGloballyPositioned {coordinates->
        val position=coordinates.positionInRoot()
        artworkBounds = coordinates.size
        HeroMeasure.record(heightFraction, coordinates.size) // #788
        viewport=HeroViewport(position.x,position.y,coordinates.size.width.toFloat(),coordinates.size.height.toFloat())
    }) {
        HeroPictureFade(art, crossfade = duration > 0, onPresented = { displayedArt = it }) { layer ->
            if (layer.drawable == null) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Panel, PanelHi))))
            else FramedHeroImage(layer, Modifier.fillMaxSize())
        }
        // #762: the blurred copy the glass already uses, faded in over the picture (no blur on Lighter boxes).
        val options = LocalRenderOptions.current
        val blurred = LocalGlassBitmap.current.takeIf { LocalGlassPreblurred.current && !options.lowPower && !options.solidSurfaces }
        if (blur > 0f && blurred != null) {
            val image = remember(blurred) { blurred.asImageBitmap() }
            androidx.compose.foundation.Image(image, null, Modifier.fillMaxSize().graphicsLayer { alpha = blur.coerceIn(0f, 1f) },
                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
        HeroArtworkShade(backgroundColor,shade,joinPage=false)
    }
}

/** Keep the opaque part on the main canvas and composite only the band that fades out. */
internal fun Modifier.heroBottomFade(fade: Boolean, start: Float, opacity: () -> Float): Modifier = drawWithCache {
    val bounds = Rect(0f, 0f, size.width, size.height)
    val split = (size.height * start).toInt().toFloat()
    val band = Rect(0f, split, size.width, size.height)
    val mask = Brush.verticalGradient(0f to Color.Black, start to Color.Black, 1f to Color.Transparent)
    val paint = Paint()
    onDrawWithContent {
        val alpha = opacity()
        if (alpha >= 1f) {
            if (!fade) drawContent()
            else {
                clipRect(bottom = split) { this@onDrawWithContent.drawContent() }
                clipRect(top = split) {
                    drawContext.canvas.withSaveLayer(band, paint) {
                        this@onDrawWithContent.drawContent()
                        drawRect(mask, blendMode = BlendMode.DstIn)
                    }
                }
            }
        } else if (alpha > 0f) {
            // Applying dim to the whole group keeps overlapping artwork and shade at the same opacity.
            paint.alpha = alpha
            drawContext.canvas.withSaveLayer(bounds, paint) {
                this@onDrawWithContent.drawContent()
                if (fade) drawRect(mask, blendMode = BlendMode.DstIn)
            }
            paint.alpha = 1f
        }
    }
}

/** Where the Home hero starts fading out (#142), as a fraction of its height. */
internal object HeroFade {
    fun start(day: Boolean) = if (day) .78f else .58f
}

// ---------------------------------------------------------------- Home

/**
 * Modern Home: the featured title over the backdrop, then Continue watching, Your apps and the
 * rows. [heroIndex] is shared with the backdrop drawn behind; [onAmbient] reports the focused
 * card so the backdrop can follow it further down the page.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ModernHome(
    vm: HomeViewModel,
    state: LazyListState,
    heroIndex: Int,
    onHeroIndex: (Int) -> Unit,
    onAmbient: (Meta?) -> Unit,
    onOpenTitle: (Meta) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onAppOptions: (AppEntry) -> Unit,
    onList: (String) -> Unit = {},
    onSeeAll: (CatalogRow) -> Unit = {},
    interactive: Boolean = true,
    presentedHero: Meta? = null,
    panelBackdrop: HomePanelBackdrop,
) {
    val hero = vm.heroItems
    // #699: what the details panel shows; set by focusing a title or a collection folder.
    var panelSubject by remember(vm.profiles.profileId) { mutableStateOf<HomePanelSubject?>(null) }
    // #700: rows that aren't titles (apps, inputs, channels, banners) clear it, so the panel steps aside there.
    val focusTitle: (Meta?) -> Unit = { m -> panelSubject = m?.let(HomePanelSubject::Title); onAmbient(m) }
    val wide = vm.look.modernCards != "poster"
    val blocks = vm.homeBlocks
    // Widgets showing things on this TV: other apps' Continue watching is read only while one is on Home.
    var appsRefresh by remember { mutableIntStateOf(0) }
    AppsContinueLoader(vm, appsRefresh)
    TvInputsLoader(vm)
    val listingsPermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { appsRefresh++ }
    val heroPosition = remember(blocks) { HeroLayout.index(blocks.map { it.key }) }
    val returning = rememberReturning(null, anyRow = true)
    val returnRow = returning?.row?.let { key -> blocks.indexOfFirst { it.key == key } }
        ?.takeIf { it >= 0 }?.plus(if (blocks.firstOrNull() is HomeViewModel.HomeBlock.Hero) 0 else 1)
    LaunchedEffect(state, returning, returnRow) {
        if (returnRow != null && state.layoutInfo.visibleItemsInfo.none { it.index == returnRow }) {
            state.scrollToItem(returnRow)
        }
    }
    val heroVisible by remember(state) { derivedStateOf {
        state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }?.let {
            HeroLayout.visibleFraction(it.offset, it.size, state.layoutInfo.viewportStartOffset, state.layoutInfo.viewportEndOffset) >= 0.75f
        } == true
    } }
    var focusedCarousel by remember { mutableStateOf<String?>(null) }
    var heroHasFocus by remember {mutableStateOf(false)}
    ReleaseHiddenHeroFocus(state,heroHasFocus)
    val heroFits=remember {mutableStateOf(true)}
    val defaultBring=androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    // Reserve row space from focus immediately. Only presentation waits for scrolling to settle.
    val panelShown = vm.look.homeDetailsPanel && !heroHasFocus && panelSubject != null
    val render = LocalRenderOptions.current
    val reduceMotion = LocalReduceMotion.current
    val reduceScrollMotion = reduceMotion || !render.animationsEnabled
    val panelDuration = PolishMotion.duration(TvTokens.Motion.Text, render, reduceMotion)
    val panelTransition = updateTransition(panelShown, label = "Home details panel")
    val panelVisible = panelShown || panelTransition.currentState || panelTransition.isRunning
    val panelClip = panelTransition.animateFloat(transitionSpec = { tween(panelDuration) }, label = "Home list clip") {
        if (it) 1f else 0f
    }
    val latestPanelSubject by androidx.compose.runtime.rememberUpdatedState(panelSubject)
    var settledPanelSubject by remember(vm.profiles.profileId) { mutableStateOf<HomePanelSubject?>(null) }
    LaunchedEffect(state, panelShown, panelSubject?.key) {
        if (!panelShown) {
            settledPanelSubject = null
            return@LaunchedEffect
        }
        delay(100)
        snapshotFlow { state.isScrollInProgress }.first { !it }
        settledPanelSubject = latestPanelSubject
    }
    val presentedSubject = settledPanelSubject?.let {
        if (it.key == panelSubject?.key) panelSubject else it
    }
    val panelTitle = (presentedSubject as? HomePanelSubject.Title)?.meta?.takeIf { panelShown }
    val panelDecoration = rememberHeroDecoration(panelTitle)
    val decoratedSubject = panelTitle?.let { HomePanelSubject.Title(panelDecoration.applyTo(it)) } ?: presentedSubject
    var homeTop by remember { mutableStateOf(0f) }
    DisposableEffect(panelBackdrop) {
        onDispose {
            panelBackdrop.subject = null
            panelBackdrop.shownSubject = null
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { homeTop = it.positionInWindow().y }) {
        // #893: the top bar is drawn over Home and scrolls away with it; Home starts below it.
        val topInset = LocalTopBarInset.current
        val viewHeight = maxHeight - topInset
        val panelHeight = viewHeight * .48f
        val density = androidx.compose.ui.platform.LocalDensity.current
        val topInsetPx = with(density) { topInset.toPx() }
        val panelPx = with(density) { panelHeight.toPx() }
        val panelInsetPx = with(density) { (panelHeight + 36.dp).toPx() }
        // #899: with the bar drawn over Home, rows past the hero keep the bar's own top margin.
        val rowTopPx = if (topInset > 0.dp) with(density) { 27.dp.toPx() } else 0f
        val heroFadePx = with(density) { 64.dp.toPx() }
        val heroGonePx = rowTopPx + with(density) { 14.dp.toPx() } // the first row's top margin and the list spacing
        val bring = remember(state, defaultBring, heroPosition, panelInsetPx, rowTopPx) {
            HomeBringIntoViewSpec(state, defaultBring, { heroHasFocus }, { heroFits.value }, heroPosition, { focusedCarousel },
                panelInset = { if (vm.look.homeDetailsPanel && !heroHasFocus && panelSubject != null) panelInsetPx else 0f },
                topMargin = { rowTopPx })
        }
        androidx.compose.runtime.SideEffect {
            if (panelShown && decoratedSubject != null) panelBackdrop.subject = decoratedSubject
            else if (!panelVisible) panelBackdrop.subject = null
            panelBackdrop.bottomPx = homeTop + topInsetPx + panelPx
        }
        val heroHeight = HeroLayout.height(viewHeight.value,androidx.compose.ui.platform.LocalDensity.current.fontScale).dp
        androidx.compose.runtime.SideEffect {heroFits.value=heroHeight<=viewHeight}
        CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides HomeFocusScrollHandled,
            LocalRowBleed provides ROW_BLEED) {
        LazyColumn(
            state = state,
            // #708: rows that scroll up past the panel are hidden there, so its artwork shows through.
            modifier = Modifier.fillMaxSize().homeFocusScroll(state, bring, vertical = true, reducedMotion = reduceScrollMotion)
                .clipToBounds().drawWithContent {
                    val inset = panelPx * panelClip.value
                    if (inset > 0f) clipRect(top = topInsetPx + inset) { this@drawWithContent.drawContent() } else drawContent()
                },
            contentPadding = PaddingValues(start = (if(isEmberX)EmberXLayout.Gutter else TvTokens.Space.Page).dp, end = (if(isEmberX)EmberXLayout.Gutter else TvTokens.Space.Page).dp, top = 4.dp + topInset, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Settings > Home layout decides which sections show and in what order.
            if (blocks.firstOrNull() !is HomeViewModel.HomeBlock.Hero) item(key = "top") { Spacer(Modifier.height(8.dp)) }
            items(blocks, key = { it.key }) { b ->
                // Only the vertical list clears the hero; horizontal rows keep their own pivot.
                CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides defaultBring, LocalCardRow provides b.key) {
                when (b) {
                    is HomeViewModel.HomeBlock.Hero -> Box(Modifier.homeFocusAnchor(heroHeight <= viewHeight).graphicsLayer {
                        // #899: the hero's last sliver above the first row fades out, so its buttons and dots never peek.
                        if (rowTopPx > 0f) {
                            val layout = state.layoutInfo
                            val item = layout.visibleItemsInfo.firstOrNull { it.key == b.key }
                            alpha = if (item == null) 1f
                                else ((item.offset + item.size - layout.viewportStartOffset - heroGonePx) / heroFadePx).coerceIn(0f, 1f)
                        }
                    }) {
                        ModernHero(hero, heroIndex, onHeroIndex, heroHeight, vm::isSaved, vm::toggleWatchlist, onOpenTitle,
                            presented = presentedHero, rotating = interactive && LocalSceneInteractive.current && heroVisible && !state.isScrollInProgress,
                            onFocus = { onAmbient(null) }, onFocusState = { heroHasFocus = it })
                    }
                    is HomeViewModel.HomeBlock.Apps -> ModernSection(stringResource(R.string.ui_your_apps)) {
                        HomeFolderLinks(vm)
                        AppsGrid(vm, shape = vm.look.appIcons, onLaunch = onLaunch, onAppOptions = onAppOptions, onFocus = { focusTitle(null) })
                    }
                    // #183: holding OK on a title in a widget row also offers the widget's own actions.
                    is HomeViewModel.HomeBlock.Row -> WidgetActions(vm, b.widget) { if (b.widget?.style == app.ember.tv.data.HomeWidgets.HERO) ModernSection(b.row.displayTitle) {
                        // #161: a banner of its own, with its own artwork; the main hero keeps the page backdrop.
                        WidgetHero(b.key, b.row.items, minOf(heroHeight * .82f, viewHeight * .7f), vm::isSaved, vm::toggleWatchlist, onOpenTitle,
                            rotating = interactive && LocalSceneInteractive.current && widgetRotationReady(state, b.key), onFocus = { focusTitle(null) })
                    } else if (b.widget?.style == app.ember.tv.data.HomeWidgets.CAROUSEL) {
                        // #167, #201: the whole page, edge to edge, a title at a time; its name sits on the picture.
                        DisposableEffect(b.key) {
                            onDispose { if (focusedCarousel == b.key) focusedCarousel = null }
                        }
                        val carouselHeight = viewHeight * WidgetLook.CAROUSEL_HEIGHT - 4.dp
                        Box(Modifier.homeFocusAnchor()) {
                            WidgetCarousel(b.key, b.row.items, carouselHeight, vm::isSaved, onOpenTitle,
                                rotating = interactive && LocalSceneInteractive.current && widgetRotationReady(state, b.key),
                                onFocus = { focusTitle(null) },
                                onFocusState = { focused ->
                                    if (focused) focusedCarousel = b.key
                                    else if (focusedCarousel == b.key) focusedCarousel = null
                                },
                                title = b.row.displayTitle, bleed = (if(isEmberX)EmberXLayout.Gutter else TvTokens.Space.Page).dp)
                        }
                    } else androidx.compose.runtime.CompositionLocalProvider(LocalDimWatched provides (vm.look.watchedOnHome == "dim" && (b.key.startsWith("addon:") || b.widget != null))) { ModernSection(b.row.displayTitle, b.row.addonName.takeIf { it.isNotBlank() && vm.look.rowAddonLabels }) {
                        // #161: one of your widgets draws in its own style and card shape.
                        val look = WidgetLook.of(b.widget, wide, b.shape)
                        val rowOnScreen by remember(state, b.key) {
                            derivedStateOf {
                                val layout = state.layoutInfo
                                layout.visibleItemsInfo.any {
                                    it.key == b.key && it.offset < layout.viewportEndOffset &&
                                        it.offset + it.size > layout.viewportStartOffset
                                }
                            }
                        }
                        MediaRow(
                            b.row.items, look.wide, isSaved = { b.saved || vm.isSaved(it) }, onFocus = focusTitle, onOpen = onOpenTitle,
                            onSeeAll = if (vm.canSeeAll(b.row)) ({ onSeeAll(b.row) }) else null,
                            numbered = look.numbered, rankStyle = look.rank, prefetchVisible = rowOnScreen, homeScroll = true,
                        )
                    } } }
                    is HomeViewModel.HomeBlock.Collection -> CollectionRow(b.collection, animations = vm.collections.heroPreviews && !vm.profiles.profile.kids,
                        onMove = if (vm.profiles.profile.kids) null else ({ f, delta -> vm.collections.moveFolder(b.collection, f, delta) }),
                        onDelete = if (vm.profiles.profile.kids) null else ({ f -> if (f == null) vm.collections.remove(b.collection.id) else vm.collections.removeFolder(b.collection.id, f.id) }),
                        onFocus = { f -> panelSubject = HomePanelSubject.Folder(f, b.collection) }) { f -> vm.collections.openFolder(b.collection, f) }
                    is HomeViewModel.HomeBlock.Shortcuts -> ListButtons(vm, b.ids, onList)
                    // #184: a loading widget holds the room its style will take.
                    is HomeViewModel.HomeBlock.Loading -> ModernSection(b.title) {
                        when (b.widget?.style) {
                            app.ember.tv.data.HomeWidgets.CAROUSEL -> LoadingPanel(viewHeight * WidgetLook.CAROUSEL_HEIGHT)
                            app.ember.tv.data.HomeWidgets.HERO -> LoadingPanel(minOf(heroHeight * .82f, viewHeight * .7f))
                            else -> LoadingCards(WidgetLook.of(b.widget, wide).wide)
                        }
                    }
                    // #177: a widget that could not load says so here instead of going missing.
                    is HomeViewModel.HomeBlock.Notice -> ModernSection(b.title) {
                        RecoveryPanel("This widget could not load", b.text, "Widget settings") { vm.openSettingsPage("WIDGETS") }
                    }
                    is HomeViewModel.HomeBlock.AppList -> ModernSection(b.title) {
                        RecentAppsRow(vm, b.apps, onLaunch, onAppOptions) { focusTitle(null) }
                    }
                    is HomeViewModel.HomeBlock.Inputs -> ModernSection(b.title) {
                        TvInputsRow(vm, b.inputs) { focusTitle(null) }
                    }
                    // #933: the Genres widget.
                    is HomeViewModel.HomeBlock.Genres -> ModernSection("Genres") {
                        GenreShelfRow(b.tiles, vm.genreTiles, onFocus = { focusTitle(null) }) { vm.genrePage = it.key }
                    }
                    is HomeViewModel.HomeBlock.Channels -> ModernSection(b.title) {
                        LiveChannelsRow(vm, b.channels) { focusTitle(null) }
                    }
                    is HomeViewModel.HomeBlock.AppMedia -> ModernSection(b.title) {
                        AppMediaRow(vm, b.items, onLaunch) { focusTitle(null) }
                    }
                    is HomeViewModel.HomeBlock.AppMediaPermission -> ModernSection(b.title) {
                        RecoveryPanel("Show what you are watching in your apps",
                            "Netflix, YouTube and other apps share their Continue watching with Android TV. Allow Ember to read it for this row.",
                            "Allow") { listingsPermission.launch(app.ember.tv.light.LightMediaProvider.PERMISSION) }
                    }
                    is HomeViewModel.HomeBlock.Pinned -> ModernSection("Your shortcuts") {
                        BleedLazyRow(Modifier,horizontalArrangement=Arrangement.spacedBy(10.dp),contentPadding=bleedPadding(6.dp,6.dp)) {
                            items(b.items,key={it.id}) {shortcut->
                                Focusable(onClick={vm.openHomeShortcut(shortcut)?.let(onList)},onLongClick={vm.homeShortcuts.toggle(shortcut)},modifier=Modifier.width(180.dp).height(68.dp)) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(shortcut.label,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        Text(when(shortcut.kind){"server"->"Media library";"network"->"Network folder";else->"Collection"},fontSize=TvTokens.Type.Caption.sp,color=Mute)
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
            // Catalog rows come through homeBlocks (Settings > Home layout > Your catalogs), so they are not listed again here.
            item(key = "status") { HomeRecovery(vm) }
            item(key = "end") {
                Text(
                    stringResource(R.string.ui_no_sponsored_rows_everything_here_comes),
                    color = Mute,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        panelTransition.AnimatedVisibility(visible = { it },
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(panelDuration)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(panelDuration)),
        ) {
            panelBackdrop.shownSubject?.let { HomeDetailsPanel(it, Modifier.fillMaxWidth().height(panelHeight)) }
        }
        }
    }
}

@Composable
fun ModernSection(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    // #898: the same title and row spacing as a collection row: the title 2 dp above the row, which keeps
    // its glow room above and below its cards. #889: the title draws over the row, so glow passes under it.
    // #900: the title sits 40% closer to the cards: the row moves up under it by 40% of the 2 dp and the
    // row's glow room above its cards. The room below the cards is unchanged.
    val room = glowRoom(12.dp)
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { (2.dp - (2.dp + room) * .4f).roundToPx() }
    androidx.compose.ui.layout.Layout(content = {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 4.dp)) {
            Text(title, fontSize = TvTokens.Type.Section.sp, fontWeight = FontWeight.Medium, color = Fg)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = Mute)
        }
        Box { content() }
    }) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val header = measurables[0].measure(loose)
        val body = measurables[1].measure(loose)
        val bodyTop = header.height + gap
        val height = (bodyTop + body.height).coerceAtLeast(header.height)
        layout(maxOf(header.width, body.width), height) {
            // The row first, then the title over it.
            body.place(0, bodyTop)
            header.place(0, 0)
        }
    }
}

/** The featured title: large name, a details line, the description, two pill buttons and page dots. */
@Composable
internal fun ModernHero(
    items: List<Meta>, index: Int, onIndex: (Int) -> Unit, height: Dp,
    isSaved: (Meta) -> Boolean, onToggleSaved: (Meta) -> Unit, onOpen: (Meta) -> Unit,
    onFocus: () -> Unit, rotating: Boolean, presented: Meta? = null,
    onFocusState:(Boolean)->Unit={},
) {
    if (items.isEmpty()) return
    androidx.compose.runtime.DisposableEffect(Unit){onDispose {onFocusState(false)}}
    val reduceMotion = LocalReduceMotion.current
    val render = LocalRenderOptions.current
    val focusBackdrop = LocalFocusBackdrop.current
    var focused by remember { mutableStateOf(false) }
    val watchFocus = remember { FocusRequester() }
    // Entering Home from the menu lands on Watch now while nothing on Home was focused yet (#66):
    // geometric search from a centred menu tab otherwise picks the first row's card below it.
    val heroNavigation = LocalNavigationFocus.current
    val heroScene = LocalFocusScene.current
    androidx.compose.runtime.DisposableEffect(heroNavigation, heroScene, watchFocus) {
        if (heroNavigation != null && heroScene != null) {
            heroNavigation.register(heroScene, HERO_ENTRY, watchFocus)
            if (heroNavigation.preferred(heroScene) == null) heroNavigation.focused(heroScene, HERO_ENTRY)
        }
        onDispose { if (heroNavigation != null && heroScene != null) heroNavigation.unregister(heroScene, HERO_ENTRY, watchFocus) }
    }
    // First load (#100): the hero arrives after the rows, so it takes focus when it appears.
    val heroInteractive = LocalSceneInteractive.current
    LaunchedEffect(watchFocus, heroInteractive) {
        if (heroInteractive && StartupHeroFocus.waiting() && claimStartupFocus(watchFocus) && heroNavigation != null && heroScene != null)
            heroNavigation.focused(heroScene, HERO_ENTRY)
    }
    val saveFocus = remember { FocusRequester() }
    val safe = HeroBanner.index(index, items.size)
    val inFront = rememberInFront() // #766
    LaunchedEffect(items, focused, safe, rotating, reduceMotion, presented?.mediaKey(), inFront) {
        if (inFront && items.size > 1 && !focused && rotating && !reduceMotion && (presented == null || presented.mediaKey() == items[safe].mediaKey())) {
            delay(8000)
            onIndex(HeroBanner.next(safe, items.size))
        }
    }
    val meta = presented?.takeIf { shown -> items.any { it.mediaKey() == shown.mediaKey() } } ?: items[safe]
    val shown = HeroBanner.displayIndex(index,items,presented)
    val heroRtl=androidx.compose.ui.platform.LocalLayoutDirection.current==androidx.compose.ui.unit.LayoutDirection.Rtl
    PrefetchHeroArtwork(items, safe, enabled = rotating)
    // Artwork retains a neutral readability scrim in Day mode; the surrounding page stays light.
    CompositionLocalProvider(LocalNight provides true) {
    MaterialTheme(typography = app.ember.tv.ui.EmberTypography, colorScheme =emberColorScheme(LocalAccentIndex.current,false,Ui.isOled)) {
    Box(Modifier.fillMaxWidth().height(height).clipToBounds()) {
        Column(Modifier.align(Alignment.BottomStart)
            .fillMaxWidth(HeroLayout.textFraction(androidx.compose.ui.platform.LocalDensity.current.fontScale))
            .padding(start = 4.dp, top = 24.dp, bottom = 44.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val latestMeta by androidx.compose.runtime.rememberUpdatedState(meta)
            Crossfade(targetState = meta.mediaKey(), animationSpec = tween(PolishMotion.duration(TvTokens.Motion.Text,render,reduceMotion)), label = "heroText") { key ->
                val original = remember(key) { meta }
                val title = latestMeta.takeIf { it.mediaKey() == key } ?: original
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeroTitle(title, expanded = !render.lowPower)
                    Text(TitleInfoLine.text(title.type, title.releaseInfo, title.genres, title.runtime),
                        fontSize = 14.sp, color = Fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ReadableDescription(title.description.orEmpty(),minLines=3)
                }
            }
            // The actions remain mounted during artwork/text transitions, so paging retains focus.
            val sideNav = LocalSideNavigation.current
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp).onFocusChanged {
                    focused = it.hasFocus
                    onFocusState(it.hasFocus)
                    if (it.hasFocus) { focusBackdrop?.clear(); onFocus() }
                }) {
                DetailsActionButton("Watch now", Icons.Outlined.PlayArrow, text = "Watch now", width = 148.dp,
                    modifier = Modifier.focusRequester(watchFocus).focusProperties { if(heroRtl)left=saveFocus else right=saveFocus }.restoreFocus(meta.mediaKey())
                        .onPreviewKeyEvent { event ->
                            if (event.key != heroEdgeKey(previous=true,rtl=heroRtl) || items.size <= 1 || sideNav) false else {
                                if (HeroBanner.pageOnPress(event.type == KeyEventType.KeyDown, event.nativeKeyEvent.repeatCount, items.size))
                                    onIndex(HeroBanner.previous(safe, items.size))
                                true
                            }
                        }) { onOpen(meta) }
                val saved = isSaved(meta)
                DetailsActionButton(if (saved) "Remove from watchlist" else "Add to watchlist",
                    if (saved) Icons.Outlined.Check else Icons.Outlined.Add, selected = saved, width = 44.dp,
                    modifier = Modifier.focusRequester(saveFocus).focusProperties { if(heroRtl)right=watchFocus else left=watchFocus }.onPreviewKeyEvent { event ->
                        if (event.key != heroEdgeKey(previous=false,rtl=heroRtl) || items.size <= 1) false else {
                            if (HeroBanner.pageOnPress(event.type == KeyEventType.KeyDown, event.nativeKeyEvent.repeatCount, items.size))
                                onIndex(HeroBanner.next(safe, items.size))
                            true
                        }
                    }) { onToggleSaved(meta) }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
            .clearAndSetSemantics { contentDescription = "Featured title ${shown + 1} of ${items.size}" },
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, _ ->
                Box(Modifier.size(width = if (i == shown) 16.dp else 4.dp, height = 3.dp).clip(CircleShape)
                    .background(if (i == shown) Fg else Fg.copy(alpha = .4f)))
            }
        }
    }
    } }
}

@Composable
private fun widgetRotationReady(state: LazyListState, key: String): Boolean {
    val ready by remember(state, key) {
        derivedStateOf {
            if (state.isScrollInProgress || MotionActivity.moving) false
            else {
                val layout = state.layoutInfo
                layout.visibleItemsInfo.firstOrNull { it.key == key }?.let { shownFraction(layout, it) >= .5f } == true
            }
        }
    }
    return ready
}

// ---------------------------------------------------------------- Cards

/** A row of wide 16:9 cards, or of posters when Settings > Appearance says so. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MediaRow(items: List<Meta>, wide: Boolean, isSaved: (Meta) -> Boolean, onFocus: (Meta?) -> Unit = {}, onSeeAll: (() -> Unit)? = null,
    /** A Numbered row widget (#161): a rank on each card. */
    numbered: Boolean = false, prefetchVisible: Boolean = true,
    /** #932: how a Numbered row shows its numbers, one of [app.ember.tv.data.HomeWidgets.ranks]. */
    rankStyle: String = app.ember.tv.data.HomeWidgets.RANK_CORNER,
    /** A stable id for this row among its page's rows, so its cards keep their own return focus. */
    rowKey: String? = null, homeScroll: Boolean = false, onOpen: (Meta) -> Unit) {
    // Six landscape cards or eight posters across the row (CardSizes), whatever the screen.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = if (wide) 16.dp else 14.dp
        val uniqueItems = remember(items) { items.distinctBy { it.mediaKey() } }
        val baseWidth = CardSizes.width(maxWidth, if(isEmberX && !wide)EmberXLayout.posterCount(maxWidth.value,androidx.compose.ui.platform.LocalDensity.current.fontScale) else LocalRenderOptions.current.count(wide), gap, 4.dp)
        // #852: when Home builds this row ahead of a move down, it prepares every card that will show,
        // not Compose's default of two, so the next row is filled before focus arrives.
        val across = kotlin.math.ceil(LocalRenderOptions.current.count(wide)).toInt() + 1
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        val rowState=androidx.compose.foundation.lazy.rememberLazyListState(
            prefetchStrategy = remember(across) { androidx.compose.foundation.lazy.LazyListPrefetchStrategy(nestedPrefetchItemCount = across) })
        val w = baseWidth
        var rowFocused by remember { mutableStateOf(false) }
        PrefetchRowArtwork(uniqueItems, rowState, wide, w, prefetchVisible, focused = rowFocused, whileScrolling = homeScroll && rowFocused)
        // Remove from Continue Watching (or marking it watched) hands focus to the next card (#130).
        val seeAllKey = "seeall"
        val rememberSeeAll = homeScroll && onSeeAll != null
        val keys = remember(uniqueItems, rememberSeeAll) {
            val mediaKeys = uniqueItems.map { it.mediaKey() }
            if (rememberSeeAll) mediaKeys + seeAllKey else mediaKeys
        }
        val keeper = rememberFocusKeeper(keys)
        val defaultBring = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        val scroll = if (homeScroll) {
            val alignment = remember(rowState, direction) { HomeMediaRowBringIntoViewSpec(rowState, direction) }
            Modifier.homeFocusScroll(rowState, alignment, vertical = false,
                reducedMotion = LocalReduceMotion.current || !LocalRenderOptions.current.animationsEnabled, direction = direction)
        } else Modifier
        val row = rowKey ?: LocalCardRow.current
        val profile = LocalFocusProfile.current
        val returning = rememberReturning(row)
        val returnIndex = if (returning == null) -1 else uniqueItems.indexOfFirst { it.mediaKey() == returning.item }
        LaunchedEffect(rowState, returning, returnIndex) {
            if (returnIndex >= 0 && rowState.layoutInfo.visibleItemsInfo.none { it.index == returnIndex }) {
                rowState.scrollToItem(returnIndex)
            }
        }
        var selected by androidx.compose.runtime.saveable.rememberSaveable(profile, row) { mutableStateOf<String?>(null) }
        val repeatOwner = remember { Any() }
        val interactive = LocalSceneInteractive.current
        if (homeScroll && interactive && rowFocused) {
            DisposableEffect(repeatOwner, rowState, keeper) {
                RepeatThrottle.focusedRow(repeatOwner) { rowState.waitingForFocusedCard(keeper.key) }
                onDispose { RepeatThrottle.clearRow(repeatOwner) }
            }
        }
        // #931: Back's first step returns a row scrolled along to its first card.
        if (interactive && rowFocused) {
            val backScope = androidx.compose.runtime.rememberCoroutineScope()
            val currentKeys by androidx.compose.runtime.rememberUpdatedState(keys)
            DisposableEffect(repeatOwner, rowState, keeper) {
                BackSteps.row(repeatOwner) {
                    val first = currentKeys.firstOrNull()
                    if (first == null || keeper.key == first) false
                    else {
                        backScope.launch {
                            rowState.animateScrollToItem(0)
                            androidx.compose.runtime.withFrameNanos { }
                            runCatching { keeper.requesters[first]?.requestFocus() }
                        }
                        true
                    }
                }
                onDispose { BackSteps.clearRow(repeatOwner) }
            }
        }
        if (homeScroll && interactive && returning != null && returnIndex < 0) {
            LaunchedEffect(rowState, returning, returnIndex) {
                delay(900)
                if (!FocusMemory.state.returning || FocusMemory.state.target != returning) return@LaunchedEffect
                val nearest = rowState.layoutInfo.visibleItemsInfo.firstOrNull { it.key in keeper.requesters }
                if (nearest != null && runCatching { keeper.requesters[nearest.key]?.requestFocus() == true }.getOrDefault(false)) {
                    FocusMemory.state.clear()
                }
            }
        }
        val rowFocus = if (homeScroll) Modifier.onFocusChanged { rowFocused = it.hasFocus }.focusProperties {
            onEnter = {
                if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Up ||
                    requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Down) {
                    val key = selected
                    // #853: focus coming from the row above or below lands only on a card
                    // that is wholly on screen, never on one cut off (and faded) at the edge.
                    val layout = rowState.layoutInfo
                    val remembered = layout.visibleItemsInfo.firstOrNull { it.key == key }
                    val target = when {
                        key == null || remembered == null -> null
                        shownFraction(layout, remembered) >= .5f -> key
                        else -> wholeCards(layout).minByOrNull { kotlin.math.abs(it.index - remembered.index) }?.key
                    }
                    if (target != null) runCatching { keeper.requesters[target]?.requestFocus() }
                }
            }
        } else Modifier
        CompositionLocalProvider(
            LocalCardRow provides row,
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides if (homeScroll) HomeFocusScrollHandled else defaultBring,
        ) {
        LazyRow(
            state=rowState,
            // #857: TalkBack hears where it is: one row of so many titles, and each title's place in it.
            // #931: its ends hold focus.
            modifier = Modifier.rowEnds().screenBleed(rowState).then(scroll).then(rowFocus).focusKeeperList(keeper)
                .semantics { collectionInfo = androidx.compose.ui.semantics.CollectionInfo(rowCount = 1, columnCount = uniqueItems.size) },
            horizontalArrangement = Arrangement.spacedBy(gap),
            contentPadding = bleedPadding(4.dp, glowRoom(12.dp)),
        ) {
            itemsIndexed(uniqueItems, key = { _, m -> m.mediaKey() }) { index, m ->
                Box(Modifier.focusKeeperItem(keeper, m.mediaKey(), index) { if (homeScroll) selected = m.mediaKey() }
                    .semantics { collectionItemInfo = androidx.compose.ui.semantics.CollectionItemInfo(0, 1, index, 1) }) {
                    val card: @Composable () -> Unit = {
                        if (wide) {
                            WideCard(m, isSaved(m), width = w, onFocus = { onFocus(m) }) { onOpen(m) }
                        } else {
                            // #919: Home rows may widen a focused poster.
                            Box(Modifier.onFocusChanged { if (it.hasFocus) onFocus(m) }) {
                                CompositionLocalProvider(LocalCardExpand provides true) { TitleCard(m, isSaved(m), width = w) { onOpen(m) } }
                            }
                        }
                    }
                    // #202, #932: the rank in the row's style; on the picture's corner by default.
                    if (numbered) RankedCard(index + 1, rankStyle, w, if (wide) w * 9f / 16f else w * m.cardRatio, card) else card()
                }
            }
            if (onSeeAll != null) item(key = seeAllKey) {
                val focus = if (rememberSeeAll) {
                    Modifier.focusKeeperItem(keeper, seeAllKey, uniqueItems.size) { selected = seeAllKey }
                } else Modifier
                Box(focus) { SeeAllCard(w, if (wide) w * 9f / 16f else w * 1.5f, onSeeAll) }
            }
        }
        }
    }
}

/** A Material icon (outlined), tinted like the text beside it. */
@Composable
internal fun MaterialGlyph(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, size: androidx.compose.ui.unit.Dp = 20.dp) {
    androidx.compose.foundation.Image(
        icon,
        contentDescription = null,
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(color),
        modifier = Modifier.size(size),
    )
}


/**
 * Full-screen artwork at a size that stays sharp on a 4K screen: Cinemeta/metahub backdrops are
 * asked for in "large" (1920 px wide) rather than "medium", and TMDB images in "original".
 */
fun sharpArt(url: String): String = url
    .replace("/background/medium/", "/background/large/")
    .replace("/background/small/", "/background/large/")
    .replace(tmdbSized, "image.tmdb.org/t/p/original/")

private val tmdbSized = Regex("""image\.tmdb\.org/t/p/w\d+/""")


/** Home's default entry point from the menu: the hero's Watch now button (#66). */
internal const val HERO_ENTRY = "hero-watch-now"

/** #853: how much of a row's card is on screen, from 0 to 1. */
internal fun shownFraction(layout: androidx.compose.foundation.lazy.LazyListLayoutInfo, item: androidx.compose.foundation.lazy.LazyListItemInfo): Float {
    if (item.size <= 0) return 0f
    val start = maxOf(item.offset, layout.viewportStartOffset)
    val end = minOf(item.offset + item.size, layout.viewportEndOffset)
    return ((end - start).coerceAtLeast(0)).toFloat() / item.size
}

/** #853: the cards (nearly) wholly on screen; the one peeking in at the edge shows far less. */
internal fun wholeCards(layout: androidx.compose.foundation.lazy.LazyListLayoutInfo): List<androidx.compose.foundation.lazy.LazyListItemInfo> =
    layout.visibleItemsInfo.filter { shownFraction(layout, it) >= .9f }
