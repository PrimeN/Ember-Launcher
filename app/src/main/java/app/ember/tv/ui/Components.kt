package app.ember.tv.ui

import androidx.compose.ui.zIndex
import androidx.compose.foundation.relocation.bringIntoViewRequester

import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.drawText
import app.ember.tv.data.TileLabels

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import app.ember.tv.R

import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import app.ember.tv.data.resumeLabel
import app.ember.tv.data.spokenLabel
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.compose.ui.layout.onSizeChanged
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.ember.tv.data.AppEntry
import app.ember.tv.data.Meta
import app.ember.tv.data.mediaKey
import coil.compose.AsyncImage

/** #466: how far a focused item may grow past each side. */
internal object FocusEdge {
    val CONTROL = 6.dp
    val CARD = 14.dp
    /** The largest scale that keeps a [widthPx]-wide item within [edgePx] of its edges; no cap until measured. */
    fun cap(widthPx: Int, edgePx: Float): Float = if (widthPx <= 0) Float.MAX_VALUE else 1f + 2f * edgePx / widthPx
}

/**
 * A focusable box that grows when focused, with a white outline and soft glow. [focusedContainer] and
 * [focusedContent] change the fill and text colour while focused (used by the modern pills).
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    radius: Int = TvTokens.Shape.Card,
    container: Color = Panel,
    focusedContainer: Color = container,
    focusedContent: Color = Fg,
    outline: Boolean = true,
    focusedScale: Float = TvTokens.Focus.Card,
    enabled: Boolean = true,
    card: Boolean = false,
    /** #417: artwork whose colour tints the focus ring and glow when Title colours is on. */
    tintArt: String? = null,
    displayedArt: android.graphics.drawable.Drawable? = null,
    /** An app tile's own colour, for its focus ring and glow when App glow is on. */
    glowColor: Color? = null,
    /** A stable identity for return focus (a title's or app's key); positional by default. */
    focusKey: String? = null,
    content: @Composable () -> Unit,
) {
    val navigation = LocalNavigationFocus.current
    val scene = LocalFocusScene.current.takeUnless { androidx.compose.ui.platform.LocalView.current.parent is androidx.compose.ui.window.DialogWindowProvider }
    @Suppress("DEPRECATION")
    val itemId = focusKey ?: androidx.compose.runtime.currentCompositeKeyHash.toString()
    val requester = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.DisposableEffect(navigation, scene, itemId) {
        if (scene != null) navigation?.register(scene, itemId, requester)
        onDispose { if (scene != null) navigation?.unregister(scene, itemId, requester) }
    }
    val focusModifier = if (navigation != null && scene != null) {
        modifier.focusRequester(requester).onFocusChanged { if (it.isFocused) navigation.focused(scene, itemId) }
    } else modifier
    var cardFocused by remember {mutableStateOf(false)}
    // #931: the remote's Menu button can open the focused item's options (its long press).
    val optionsOwner = remember { Any() }
    val latestOptions by androidx.compose.runtime.rememberUpdatedState(onLongClick)
    androidx.compose.runtime.DisposableEffect(cardFocused, onLongClick != null) {
        if (cardFocused && onLongClick != null) FocusedOptions.set(optionsOwner) { latestOptions?.invoke() }
        else FocusedOptions.clear(optionsOwner)
        onDispose { FocusedOptions.clear(optionsOwner) }
    }
    val titleColours = LocalTitleFocusColours.current
    val tileGlow = LocalAppFocusGlow.current
    val sampled = if (card && tintArt != null && (titleColours || tileGlow)) {
        val color = rememberLightPalette(tintArt, true, Ring, displayedArt, focused = cardFocused)
        color.takeIf { cardFocused }?.let(::focusTint)
    } else null
    val titleTint=sampled.takeIf { titleColours }
    val ownTint = if (card && cardFocused) glowColor?.let(::focusTint) else null
    // Tile glow: every focused card glows, in its app's or artwork's colour, else the accent.
    val appTint = if (card && cardFocused && tileGlow) (ownTint ?: sampled ?: Ring) else null
    val ring = titleTint ?: ownTint ?: Ring
    val render=LocalRenderOptions.current
    val reduceFeedback=LocalReduceMotion.current || RuntimeBudgets.pressured
    val reduced=reduceFeedback || !render.animationsEnabled
    val style=LocalCardFocusStyle.current
    val motion=card && app.ember.tv.data.CardFocusStyle.animated(style,render.lowPower,reduced)
    val pulseOutline = enabled && card && outline &&
        // #947: only the focused card asks whether its page is open, so opening a page doesn't rebuild every card.
        app.ember.tv.data.CardFocusStyle.pulse(style, render.lowPower, reduced, cardFocused, cardFocused && LocalSceneInteractive.current)
    // #466: a wide row or button grows only a few dp past its edges, so lists and panels that clip
    // never cut it off; small controls and cards keep their full zoom.
    var widthPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val edgePx = with(androidx.compose.ui.platform.LocalDensity.current) { (if (card) FocusEdge.CARD else FocusEdge.CONTROL).toPx() }
    val cap = FocusEdge.cap(widthPx, edgePx)
    val cardScale=minOf(render.cardFocusScale(focusedScale,style,reduceFeedback), cap)
    val content = Fg
    val pill = PillColor
    val cornerDp = if(isEmberX && radius==TvTokens.Shape.Card)EmberXLayout.Radius else radius
    val shape = remember(cornerDp) { RoundedCornerShape(cornerDp.dp) }
    Surface(
        enabled = enabled,
        onClick = onClick,
        onLongClick = onLongClick,
        // #885: the pulsing ring is drawn outside the card, above its neighbours.
        // #931: an arrow that can't move on nudges the focused item that way.
        modifier = focusModifier.edgeNudge { cardFocused }.zIndex(if (appTint != null || pulseOutline) 1f else 0f)
            .then(if (pulseOutline) Modifier.pulseRing(ring, with(androidx.compose.ui.platform.LocalDensity.current) { cornerDp.dp.toPx() }, cardScale) else Modifier)
            .onFocusChanged {cardFocused=it.isFocused}
            .onSizeChanged { if (it.width != widthPx) widthPx = it.width }.semantics(mergeDescendants = true) {
            this.role = role
            if (onLongClick != null) onLongClick("Options") { onLongClick(); true }
        },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            contentColor = content,
            focusedContainerColor = focusedContainer,
            focusedContentColor = focusedContent,
            pressedContainerColor = if (focusedContainer == pill) pill.copy(alpha = ThemeLadders.PRESSED_FOCUS) else focusedContainer,
            pressedContentColor = focusedContent,
            disabledContainerColor = container,
            disabledContentColor = DisabledInk,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if(card)cardScale else minOf(render.focusScale(focusedScale,reduced), cap),
            pressedScale=if(card && cardScale>1f){if(render.lowPower || render.automaticEffectsReduced).99f else .98f} else 1f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = if (!pulseOutline && (card || outline)) Border(
                border = BorderStroke(2.dp, if (card) ring.copy(alpha = 1f) else ControlStateCue.edge(focusedContainer)),
                shape=shape,
            ) else Border.None,
        ),
        // An explicit Glow style gets one soft accent halo. Other styles never add a dark ring.
        // #417: with Title colours, every animated style also gets a faint halo in the title's colour.
        glow = if(card && outline && motion && style==app.ember.tv.data.CardFocusStyle.GLOW) {
            ClickableSurfaceDefaults.glow(focusedGlow=androidx.tv.material3.Glow(elevationColor=ring.copy(alpha=.22f),elevation=4.dp))
        } else if(card && appTint!=null) {
            // App glow: a halo in the app's own colour, as Nuvio KE's cards (its alpha .55, raised above the neighbours).
            ClickableSurfaceDefaults.glow(focusedGlow=androidx.tv.material3.Glow(elevationColor=appTint.copy(alpha=.55f),elevation=TILE_GLOW_ELEVATION))
        } else if(card && outline && motion && titleTint!=null) {
            ClickableSurfaceDefaults.glow(focusedGlow=androidx.tv.material3.Glow(elevationColor=titleTint.copy(alpha=.16f),elevation=3.dp))
        } else ClickableSurfaceDefaults.glow(),
    ) {
        // #759: the glint, when one is chosen, over the focused item only.
        val radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { cornerDp.dp.toPx() }
        Box(Modifier.focusGlint(cardFocused, radiusPx, shape), propagateMinConstraints = true) {
            // #851: card pictures decode at their focused size.
            if (card) androidx.compose.runtime.CompositionLocalProvider(LocalArtworkZoom provides cardScale) { content() } else content()
        }
    }
}

/** The enclosing settings section's title, so a control without its own label can name itself (#270). */
internal val LocalSettingsSection = androidx.compose.runtime.compositionLocalOf<String?> { null }

@Composable
fun Section(title: String, subtitle: String? = null, id: String? = null, info: String? = null, content: @Composable () -> Unit) {
    // A control that removes itself (Remove, Clear…) hands focus to the section's first control (#130).
    // #269: every section can be reached from Search, by its id or else its title.
    val anchor = id ?: title
    RecordSettingOption(title)
    Column(Modifier.settingsAnchor(anchor).rescueFocusInside(), verticalArrangement = Arrangement.spacedBy(TvTokens.Space.Row.dp)) {
        // The explanation sits under the title, so long notes never squeeze it.
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // #388: a longer explanation sits behind a small info button beside the title.
            if (info == null) Text(title, fontSize = TvTokens.Type.Section.sp, fontWeight = FontWeight.SemiBold)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontSize = TvTokens.Type.Section.sp, fontWeight = FontWeight.SemiBold)
                SettingInfoButton(title, info)
            }
            if (subtitle != null) Text(subtitle, fontSize = TvTokens.Type.Compact.sp, color = Mute, lineHeight = 18.sp)
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalSettingsSection provides title, LocalSettingsAnchor provides anchor) { content() }
    }
}

/**
 * A pill with a switch for something that is on or off: [label] then the switch (only the switch
 * when [label] is empty). Replaces the old "Name: on" / "Name: off" chips.
 */
@Composable
/**
 * [locked] (#102): shown off and dimmed because it can't be changed here; it still takes focus,
 * and [onClick] should say why.
 */
fun SwitchChip(label: String, on: Boolean, modifier: Modifier = Modifier, locked: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val shownOn = on && !locked
    Focusable(
        onClick = onClick,
        role = Role.Switch,
        modifier = modifier.semantics {
            role = Role.Switch
            toggleableState = if (shownOn) ToggleableState.On else ToggleableState.Off
            stateDescription = if (locked) "Off, not available" else if (on) "On" else "Off"
        }.onFocusChanged { focused = it.isFocused || it.hasFocus }.then(if (locked) Modifier.alpha(0.5f) else Modifier),
        radius = TvTokens.Shape.Pill,
        container = Wash,
        focusedContainer = PillColor,
        focusedContent = OnPillColor,
        outline = false,
        focusedScale = TvTokens.Focus.Control,
    ) {
        Row(
            Modifier.padding(start = if (label.isEmpty()) 10.dp else 18.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (label.isNotEmpty()) Text(label, fontSize = TvTokens.Type.Label.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            // #884: on is a solid track in the theme's colour with a dark knob; off is a faint track with a
            // light knob. On the focused (pale) pill, on turns to the pill's own dark ink so it still stands out.
            val onAccent = MaterialTheme.colorScheme.onPrimary
            val track = when {
                shownOn && focused -> OnPillColor
                shownOn -> accent
                focused -> OnPillColor.copy(alpha = 0.22f)
                else -> Fg.copy(alpha = ThemeLadders.HOVER)
            }
            val knob = when {
                shownOn && focused -> PillColor
                shownOn -> onAccent
                focused -> OnPillColor.copy(alpha = .65f)
                else -> Fg.copy(alpha = .85f)
            }
            Box(
                Modifier.width(40.dp).height(22.dp).clip(RoundedCornerShape(50)).background(track),
                contentAlignment = if (shownOn) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(Modifier.padding(3.dp).size(16.dp).clip(CircleShape).background(knob))
            }
        }
    }
}

/**
 * Landscape card art (Settings > Posters and ratings > Landscape cards): the backdrop, or RPDB's
 * backdrop with ratings (Tier 2 keys), falling back to the title's own backdrop, then its poster.
 */
@Composable
fun LandscapeImage(meta: Meta, modifier: Modifier = Modifier, onImage: (Drawable, String) -> Unit = { _, _ -> }) {
    val c = app.ember.tv.data.Posters.config
    val own = baseTileArtwork(meta, wide = true, uhd = Art.uhd && !LocalRenderOptions.current.lowPower)
    val rated = app.ember.tv.data.Posters.landscapeUrl(meta, c)
    var ratedFailed by remember(rated) { mutableStateOf(false) }
    // Media servers now always offer a backdrop URL (parent/series fallback); one that does not
    // exist must fall back to the poster rather than leave the wide card blank.
    var ownFailed by remember(own) { mutableStateOf(false) }
    val art = rated?.takeUnless { ratedFailed } ?: own?.takeUnless { ownFailed }
    if (art != null) {
        ArtworkImage(
            model = art,
            description = meta.name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
            onError = { if (art == rated) ratedFailed = true else ownFailed = true },
            onSuccess = { onImage(it, art) },
        )
    } else {
        PosterImage(meta, modifier, onImage = onImage)
    }
}

/**
 * The name on a landscape card: the title's logo when there is one,
 * else the name in text. The name shows while the logo loads and stays if it fails.
 */
@Composable
fun LandscapeTitle(meta: Meta, fontSize: androidx.compose.ui.unit.TextUnit, logoHeight: androidx.compose.ui.unit.Dp, logoWidth: androidx.compose.ui.unit.Dp) {
    val logo = app.ember.tv.data.Posters.logoUrl(meta)
    var state by remember(logo) { mutableIntStateOf(if (logo == null) 2 else 0) } // 0 loading, 1 shown, 2 none
    if (state != 2) {
        Box(Modifier.height(logoHeight).width(logoWidth), contentAlignment = Alignment.BottomStart) {
            AsyncImage(
                model = logo,
                contentDescription = meta.name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                modifier = Modifier.fillMaxSize().alpha(if (state == 1) 1f else 0f),
                onSuccess = { state = 1 },
                onError = { state = 2 },
            )
            if (state == 0) Text(meta.name, fontSize = fontSize, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else {
        Text(meta.name, fontSize = fontSize, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// The parameter order is established across the app; positional selected/modifier calls depend on it.
@Suppress("ModifierParameter")
@Composable
fun Chip(label: String, selected: Boolean = false, modifier: Modifier = Modifier, centered: Boolean = false, maxLines: Int = 2, onClick: () -> Unit) {
    // Selection uses a persistent accent fill; focus uses the brighter navigation pill.
    Focusable(
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected },
        radius = if(isEmberX)EmberXLayout.Radius else TvTokens.Shape.Pill,
        container = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .38f) else Wash,
        focusedContainer = PillColor,
        focusedContent = OnPillColor,
        outline = false,
        focusedScale = TvTokens.Focus.Control,
    ) {
        Row((if(centered)Modifier.fillMaxWidth() else Modifier).padding(horizontal=18.dp,vertical=8.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=if(centered)Arrangement.Center else Arrangement.Start) {
            Text(label,fontSize=TvTokens.Type.Label.sp,fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Medium,
                maxLines=maxLines,softWrap=maxLines>1,overflow=TextOverflow.Ellipsis,
                textAlign=if(centered)androidx.compose.ui.text.style.TextAlign.Center else null)
        }
    }
}

@Composable
fun AppTile(app: AppEntry, modifier: Modifier = Modifier, dim: Boolean = false, onClick: () -> Unit, onLongClick: () -> Unit, width: androidx.compose.ui.unit.Dp = 150.dp) {
    val bitmap=rememberAppArtwork(app, width = width)
    val image=remember(bitmap){bitmap?.asImageBitmap()}
    val backdrop = rememberAppFocus(app, bitmap)
    Focusable(onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.appMove(app.pkg).width(width).height(width * 0.5625f).focusBackdrop(backdrop),card=true,glowColor=rememberAppGlow(bitmap),focusKey="app:${app.pkg}") {
        if(image!=null)Image(
            bitmap = image,
            contentDescription = app.label + if (dim) " (hidden)" else "",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = if (dim) 0.4f else 1f,
        ) else ArtworkPlaceholder(app.label,Modifier.fillMaxSize())
    }
}

/**
 * The row a title card sits in, provided by row containers. The same title can sit in two rows, so a
 * card's return-focus key is its row and its title; without a row, cards keep positional keys.
 */
internal val LocalCardRow = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

/** A title card's stable return-focus key within its row, or null outside a keyed row. */
@Composable
internal fun cardFocusKey(mediaKey: String): String? = LocalCardRow.current?.let { "title:$it/$mediaKey" }

@Composable
fun TitleCard(meta: Meta, saved: Boolean, width: androidx.compose.ui.unit.Dp = 150.dp, onLongClick: (() -> Unit)? = null,
    /** #919: in a grid the widened card is drawn over its neighbours, towards [widenLeft], instead of pushing them along. */
    inGrid: Boolean = false, widenLeft: Boolean = false, onClick: () -> Unit) {
    val actions = LocalTitleActions.current
    // Square and landscape art keep their shape instead of being cropped to a portrait poster (#72).
    @Suppress("NAME_SHADOWING") val width = width * meta.cardWidthScale
    val backdrop = rememberMediaFocus(meta)
    val mediaKey = meta.mediaKey()
    // #919: Widen on focus. A poster that keeps focus opens out into a landscape card the same height.
    val expand = LocalCardTrailerSettings.current
    val canWiden = LocalCardExpand.current && expand.widen && meta.cardWidthScale == 1f
    var focused by remember { mutableStateOf(false) }
    val widened = rememberHeldFocus(focused, expand.seconds, canWiden)
    val artHeight = width * meta.cardRatio
    val wideWidth = artHeight * 16f / 9f
    val shownWidth = if (canWiden && !inGrid) {
        val w by androidx.compose.animation.core.animateDpAsState(if (widened) wideWidth else width, androidx.compose.animation.core.tween(280, easing = SoftEase), label = "widen")
        w
    } else width
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(widened) { if (widened && !inGrid) { kotlinx.coroutines.delay(300); bring.bringIntoView() } }
    Column(modifier = Modifier.width(shownWidth).then(if (canWiden) Modifier.bringIntoViewRequester(bring).zIndex(if (widened) 2f else 0f) else Modifier),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
        Focusable(onClick = onClick, onLongClick = onLongClick ?: actions?.let { action -> { action(meta) } }, modifier = Modifier.restoreFocus(mediaKey).mediaSemantics(meta, saved).focusBackdrop(backdrop)
            .then(if (canWiden) Modifier.onFocusChanged { focused = it.hasFocus } else Modifier),card=true,
            tintArt = backdrop.image?.key ?: meta.poster ?: meta.background, displayedArt = backdrop.image?.drawable, focusKey = cardFocusKey(mediaKey)) {
            // #426: a watched title in a dimmed Home row.
            val dim = LocalDimWatched.current && LocalWatchedUi.current.title(meta)
            Box(Modifier.clearAndSetSemantics { }.then(if (dim) Modifier.alpha(0.4f) else Modifier)) {
                if (canWiden && !inGrid && (widened || shownWidth > width)) {
                    Box(Modifier.width(shownWidth).height(artHeight)) { WidenedPosterArt(meta, wideWidth, artHeight, trailer = widened && shownWidth >= wideWidth, onImage = backdrop::loaded) }
                } else PosterImage(meta, Modifier.width(width).height(artHeight), onImage = backdrop::loaded)
                meta.safeProgress?.let { progress ->
                    // #856: the track and its fill drawn as one piece.
                    val fill = MaterialTheme.colorScheme.primary
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).drawBehind {
                        drawRect(Color(0x66000000))
                        drawRect(fill, size = size.copy(width = size.width * progress.coerceIn(0f, 1f)))
                    })
                }
                // #476: the ribbon takes the top-right corner. #477: watched and saved are small icons top-left.
                PosterRibbons(meta, Modifier.matchParentSize())
                CornerMarks(LocalWatchedUi.current.badge(meta), saved, Modifier.align(Alignment.TopStart))
            }
        }
        // #919: in a grid the wide card opens over the neighbouring posters; the focused poster stays where it is.
        if (canWiden && inGrid && widened) WidenedOverlay(meta, width, artHeight, wideWidth, widenLeft)
        }
        // Labels under tiles > Titles (#43): off removes the title and its line; the card keeps
        // its spoken name through mediaSemantics.
        // #932: a Numbered row drawn With the name puts the number before it, labels on or off.
        val rank = LocalCardRank.current
        if (rank != null) RankName(rank, meta.name, if (width < 120.dp) 12.sp else 13.sp)
        else if (tileLabelShown(TileLabels.MEDIA)) Text(meta.name, fontSize = if (width < 120.dp) 12.sp else 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        if (tileLabelShown(TileLabels.MEDIA)) (meta.resumeLabel() ?: meta.badge)?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = TvTokens.Type.Caption.sp, color = Mute, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { }) }
    }
}

@Composable
fun TitleRow(items: List<Meta>, isSaved: (Meta) -> Boolean, onSeeAll: (() -> Unit)? = null, onFocused: ((Meta)->Unit)? = null,
    /** A stable id for this row among its page's rows, so its cards keep their own return focus. */
    rowKey: String? = null, onOpen: (Meta) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    val w = CardSizes.width(maxWidth, CardSizes.POSTER, 14.dp, 6.dp)
    // Catalogs sometimes list the same title twice; duplicate keys would crash the row.
    val unique = remember(items) { items.distinctBy { it.mediaKey() } }
    val keeper = rememberFocusKeeper(remember(unique) { unique.map { it.mediaKey() } })
    androidx.compose.runtime.CompositionLocalProvider(LocalCardRow provides (rowKey ?: LocalCardRow.current)) {
    LazyRow(
        modifier = Modifier.focusKeeperList(keeper),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(vertical = glowRoom(10.dp), horizontal = 6.dp),
    ) {
        itemsIndexed(unique, key = { _, m -> m.mediaKey() }) { index, m ->
            Box(Modifier.focusKeeperItem(keeper, m.mediaKey(), index).onFocusChanged {if(it.hasFocus)onFocused?.invoke(m)}) {TitleCard(m, isSaved(m), width = w) { onOpen(m) }}
        }
        if (onSeeAll != null) item(key = "seeall") { SeeAllCard(w, w * 1.5f, onSeeAll) }
    }
    }
    }
}

/** The last card of a row: opens the whole catalog in Discover. */
@Composable
fun SeeAllCard(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    // #950: a tile in the theme's colour with a round arrow, so it reads as part of the row.
    val accent = MaterialTheme.colorScheme.primary
    val tile = androidx.compose.ui.graphics.lerp(PanelHi, accent, .38f)
    val small = width < 120.dp
    Focusable(onClick = onClick, modifier = Modifier.width(width).height(height), container = tile) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (small) 8.dp else 12.dp, Alignment.CenterVertically)) {
            Box(Modifier.size(if (small) 36.dp else 46.dp).background(accent, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowForward, null,
                    Modifier.size(if (small) 20.dp else 24.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
            Text(stringResource(R.string.tx_see_all).trimEnd('›', ' '), fontSize = if (small) 13.sp else 15.sp, fontWeight = FontWeight.SemiBold, color = Fg)
        }
    }
}

/** How far an app's glow reaches; app rows keep this much room above and below so it isn't cut off. */
internal val TILE_GLOW_ELEVATION = 24.dp


/**
 * A row's or grid's room above and below its cards: enough for Tile glow when it is on. #881: room for
 * the focused card's zoom as well as the glow's whole soft edge, so the glow fades out instead of
 * stopping at a line where the row ends.
 */
@Composable internal fun glowRoom(default: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    if (LocalAppFocusGlow.current) maxOf(default, TILE_GLOW_ELEVATION * 2) else default

/** How many cards fit across a row or grid, so rows show enough titles on any screen. */
object CardSizes {
    /**
     * Landscape cards (titles, apps, collection folders) across a row: five and a quarter, so the
     * next one peeks in and shows the row goes on.
     */
    const val WIDE = 5.25f
    /** Posters (2:3) across a row: about twice as tall as a landscape card. */
    const val POSTER = 7.25f
    /** Posters across a grid (Discover, collections, search), whole cards only. */
    const val POSTER_GRID = 7

    /** Card width so [count] cards with [gap] between them (and [padding] at the start) fill [available]. */
    fun width(available: androidx.compose.ui.unit.Dp, count: Float, gap: androidx.compose.ui.unit.Dp, padding: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
        ((available - padding * 2 - gap * (count - 1f)) / count).coerceAtLeast(60.dp)
}

/** A grid of title cards that fills the page, with an optional item after the last card (e.g. "Load more"). */
@Composable
fun TitleGrid(
    items: List<Meta>,
    isSaved: (Meta) -> Boolean,
    onOpen: (Meta) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    densityDelta: Int = 0,
    /** Hold OK on a card (e.g. options to remove it from a list). */
    onLongPress: ((Meta) -> Unit)? = null,
    state: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
    focusScope: String? = null,
    /** #919: cards here may widen when focus stays on them (Discover). */
    widenOnFocus: Boolean = false,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    val columns = (LocalRenderOptions.current.columns(maxWidth.value, androidx.compose.ui.platform.LocalDensity.current.fontScale) + densityDelta).coerceIn(3, 12)
    val unique = remember(items) { items.distinctBy { it.mediaKey() } }
    val row = focusScope ?: LocalCardRow.current
    val returning = rememberReturning(row)
    val index = if (returning == null) -1 else unique.indexOfFirst { it.mediaKey() == returning.item }
    LaunchedEffect(state, returning, index) {
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index)
    }
    // A title removed from the grid (hold OK › Remove) hands focus to the one in its place (#130).
    val keeper = rememberFocusKeeper(remember(unique) { unique.map { it.mediaKey() } })
    var focusedKey by remember { mutableStateOf<String?>(null) }
    LazyVerticalGrid(
        // Eight posters across, like the rows.
        columns = GridCells.Fixed(columns),
        state = state,
        modifier = Modifier.fillMaxSize().focusKeeperList(keeper),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(vertical = glowRoom(10.dp), horizontal = 6.dp),
    ) {
        gridItemsIndexed(unique, key = { _, m -> m.mediaKey() }) { index, m ->
            androidx.compose.runtime.CompositionLocalProvider(LocalCardRow provides row, LocalCardExpand provides widenOnFocus) {
                // #919: the focused card draws above its neighbours, so a widened card opens over them.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.zIndex(if (focusedKey == m.mediaKey()) 1f else 0f)
                    .onFocusChanged { if (it.hasFocus) focusedKey = m.mediaKey() else if (focusedKey == m.mediaKey()) focusedKey = null }
                    .focusKeeperItem(keeper, m.mediaKey(), index)) {
                    TitleCard(m, isSaved(m), width = maxWidth, onLongClick = onLongPress?.let { f -> { f(m) } }, inGrid = true,
                        widenLeft = index % columns >= columns / 2) { onOpen(m) }
                }
            }
        }
        if (footer != null) {
            item(key = "footer", span = { GridItemSpan(maxLineSpan) }) { footer() }
        }
    }
    }
}

/**
 * Card-sized artwork: rows ask for smaller images than the full-screen banner, which loads and
 * scrolls faster and uses less memory. TMDB posters at 342 px wide and backdrops at 780 px;
 * metahub images at "medium". Other links are left as they are.
 */
fun cardArt(url: String, wide: Boolean, uhd: Boolean = Art.uhd): String =
    sizedArtworkUrl(url, wide, if (uhd) { if (wide) 1280 else 780 } else { if (wide) 780 else 342 })

/** Picture sizes for the screen: [uhd] when the TV's display mode is 4K or more. */
object Art {
    /** The TV shows a 4K picture (so the Ultra profile is offered). */
    private val shows4K = androidx.compose.runtime.mutableStateOf(false)
    val display4K: Boolean get() = shows4K.value
    /** The Ultra profile is in effect (set from the active performance profile). */
    @Volatile var ultra = false
    /** 4K card artwork: a 4K display with the Ultra profile. */
    val uhd: Boolean get() = display4K && ultra

    /** Reads the current display mode (called when Ember comes to the front). */
    fun update(activity: android.app.Activity) {
        val display = if (android.os.Build.VERSION.SDK_INT >= 30) activity.display else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
        shows4K.value = (display?.mode?.physicalWidth ?: 0) >= 3000
    }
}

/**
 * A title's poster, enhanced by RPDB or Better Posters when one is chosen in Settings > Posters.
 * If the enhanced image cannot be loaded, the addon's own poster is shown instead.
 */
@Composable
fun PosterImage(meta: Meta, modifier: Modifier = Modifier, config: app.ember.tv.data.PosterConfig = app.ember.tv.data.Posters.config, onImage: (Drawable, String) -> Unit = { _, _ -> }) {
    if(app.ember.tv.mediaserver.ServerRef.of(meta)!=null) {
        ServerPosterImage(meta,modifier,config,onImage)
        return
    }
    // #479: a title with only a TMDB id gets its IMDb id looked up once, so Discover, Explore and
    // Spark show the same rating posters as Home.
    val idKey = remember(meta.id, meta.imdbId, meta.tmdbId, config.provider) { if (config.provider == app.ember.tv.data.PosterConfig.BETTER) app.ember.tv.data.PosterIds.key(meta) else null }
    var lookedUp by remember(idKey) { mutableStateOf(idKey?.let { app.ember.tv.data.PosterIds.cached(it) }) }
    if (idKey != null && lookedUp == null) LaunchedEffect(idKey) { lookedUp = app.ember.tv.data.PosterIds.resolve(idKey).orEmpty() }
    val withIds = if (!lookedUp.isNullOrEmpty()) meta.copy(imdbId = lookedUp) else meta
    val enhanced = remember(withIds.id, withIds.imdbId, withIds.tmdbId, config, app.ember.tv.data.Posters.keyRev) { app.ember.tv.data.Posters.url(withIds, config) }
    var failed by remember(enhanced) { mutableStateOf(false) }
    // #557: rating-poster services make a poster on first request and can be slow or busy; a failed
    // one is asked for twice more, the addon's poster showing meanwhile, before giving up on it.
    var attempt by remember(enhanced) { mutableIntStateOf(0) }
    var waiting by remember(enhanced) { mutableStateOf(false) }
    if (waiting) LaunchedEffect(enhanced, attempt) { kotlinx.coroutines.delay(2_000L * attempt); waiting = false }
    val model = if (enhanced != null && !failed && !waiting) enhanced else baseTileArtwork(meta, wide = false, uhd = Art.uhd && !LocalRenderOptions.current.lowPower)
    androidx.compose.runtime.key(attempt) {
        ArtworkImage(
            model = model,
            description = meta.name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
            onError = { if (model == enhanced) { if (attempt < 2) { attempt++; waiting = true } else failed = true } },
            onSuccess = { onImage(it, model.orEmpty()) },
        )
    }
}

/**
 * A rating service's icon, loaded once and cached. Wikimedia asks for a
 * descriptive User-Agent. The bundled copy shows while it loads and if it cannot.
 */
@Composable
fun RatingIcon(source: app.ember.tv.data.RatingSource, height: Int = 22) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val request = remember(source.iconUrl) {
        coil.request.ImageRequest.Builder(context)
            .data(source.iconUrl.takeIf { it.isNotBlank() } ?: source.fallbackIcon)
            .addHeader("User-Agent", app.ember.tv.data.Net.CONTACT_AGENT)
            .build()
    }
    val fallback = androidx.compose.ui.res.painterResource(source.fallbackIcon)
    AsyncImage(
        model = request,
        contentDescription = source.label,
        placeholder = fallback,
        error = fallback,
        contentScale = ContentScale.Fit,
        modifier = Modifier.width((source.iconWidth * height / 22).dp).height(height.dp),
    )
}


/**
 * A row of buttons that wraps onto the next line when they do not fit, instead of squeezing the
 * last ones or running off the side.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ButtonRow(
    modifier: Modifier = Modifier,
    spacing: androidx.compose.ui.unit.Dp = 10.dp,
    content: @Composable () -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) { content() }
}

/** Spoken card information is attached to its action, while artwork/text children stay silent. */
@Composable
fun Modifier.mediaSemantics(meta: Meta, saved: Boolean): Modifier {
    val watched=LocalWatchedUi.current.let {it.showBadges && it.title(meta)}
    return semantics {
    contentDescription = meta.spokenLabel(saved)+if(watched)", Watched" else ""
    meta.safeProgress?.let { progressBarRangeInfo = ProgressBarRangeInfo(it.coerceIn(0f, 1f), 0f..1f) }
}
}

/**
 * #417: a title's colour made fit for a focus ring: saturated enough to read as that title, and
 * bright enough to stand out on dark pages (dark or grey artwork is lifted toward white).
 */
internal fun focusTint(color: Color): Color {
    val r = color.red; val g = color.green; val b = color.blue
    val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
    val hue = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val saturation = (if (max == 0f) 0f else d / max).coerceIn(0.35f, 0.85f)
    return Color.hsv(hue, saturation, max.coerceAtLeast(0.88f))
}

/** #476, #568: the sash and tags for [meta]; null when ribbons are off or none applies. */
@Composable
internal fun rememberRibbons(meta: Meta): Pair<Pair<app.ember.tv.data.PosterRibbons.Kind, String>?, List<Pair<app.ember.tv.data.PosterRibbons.Kind, String>>>? {
    val kinds = LocalRibbonKinds.current
    if (kinds.isEmpty()) return null
    val sash = LocalRibbonSash.current
    val year = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }
    return remember(meta, kinds, sash, year) { app.ember.tv.data.PosterRibbons.layout(meta, kinds, sash, year) }.takeIf { it.first != null || it.second.isNotEmpty() }
}

/** #568: the corner sash and, under it, the other ribbons as small tags. Fill the card with [modifier]. */
@Composable
internal fun PosterRibbons(meta: Meta, modifier: Modifier = Modifier) {
    val (sash, tags) = rememberRibbons(meta) ?: return
    sash?.let { PosterRibbon(it, modifier) }
    if (tags.isEmpty()) return
    // #856: the tags are drawn in the card's own drawing pass: one node per card instead
    // of a measured box, a column and a row, bar and text per tag.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val edges = tags.map { (kind, _) -> if (kind == app.ember.tv.data.PosterRibbons.Kind.NEW) TextBadgeColors.New.second else ribbonEdge(kind) }
    val newFill = TextBadgeColors.New.first; val newInk = TextBadgeColors.New.second
    val hasSash = sash != null
    Box(modifier.clearAndSetSemantics { }.drawWithCache {
        val base = minOf(size.width, size.height)
        val shown = if (size.width < 120.dp.toPx()) tags.take(2) else tags
        val edge = 3.dp.toPx(); val pad = 6.dp.toPx(); val gap = 4.dp.toPx(); val minHeight = 20.dp.toPx()
        val corner = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx())
        var y = if (hasSash) base * .52f else 6.dp.toPx()
        val pills = shown.mapIndexed { index, (kind, text) ->
            val new = kind == app.ember.tv.data.PosterRibbons.Kind.NEW
            val layout = measurer.measure(text, androidx.compose.ui.text.TextStyle(fontFamily = EmberFont, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = if (new) newInk else Color.White), maxLines = 1, softWrap = false)
            val width = edge + pad * 2 + layout.size.width
            val height = maxOf(minHeight, layout.size.height + 4.dp.toPx())
            val box = androidx.compose.ui.geometry.Rect(size.width - 6.dp.toPx() - width, y, size.width - 6.dp.toPx(), y + height)
            y += height + gap
            val shape = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(box, corner)) }
            Triple(Triple(box, shape, layout), if (new) newFill else Color(0xE6101114), edges[index])
        }
        onDrawBehind {
            pills.forEach { (piece, fill, edgeColour) ->
                val (box, shape, layout) = piece
                clipPath(shape) {
                    drawRect(fill, box.topLeft, box.size)
                    drawRect(edgeColour, box.topLeft, androidx.compose.ui.geometry.Size(edge, box.height))
                }
                drawText(layout, topLeft = androidx.compose.ui.geometry.Offset(box.left + edge + pad, box.top + (box.height - layout.size.height) / 2f))
            }
        }
    })
}

/** Each ribbon's edge colour; "New" takes the theme's accent. */
@Composable
private fun ribbonEdge(kind: app.ember.tv.data.PosterRibbons.Kind): Color = when (kind) {
    app.ember.tv.data.PosterRibbons.Kind.NEW -> MaterialTheme.colorScheme.primary
    app.ember.tv.data.PosterRibbons.Kind.AGE -> Color(0xFFF2B84B)
    app.ember.tv.data.PosterRibbons.Kind.KIND -> Color(0xFF3FA9F5)
    app.ember.tv.data.PosterRibbons.Kind.GENRE -> Color(0xFFB37FEB)
    app.ember.tv.data.PosterRibbons.Kind.YEAR -> Color(0xFF9AA0A6)
    app.ember.tv.data.PosterRibbons.Kind.RUNTIME -> Color(0xFF2EC4B6)
    app.ember.tv.data.PosterRibbons.Kind.RATING -> Color(0xFFF5C518)
}

/**
 * #476: a real corner ribbon: a dark sash across the card's top-right corner with a coloured line
 * along each edge and its text running along the sash. It's sized from the card, so it looks the
 * same on small posters and wide cards. Fill the card with [modifier] (matchParentSize).
 */
@Composable
internal fun PosterRibbon(ribbon: Pair<app.ember.tv.data.PosterRibbons.Kind, String>, modifier: Modifier = Modifier) {
    val edge = ribbonEdge(ribbon.first)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.Canvas(modifier.clearAndSetSemantics { }) {
        val base = minOf(size.width, size.height)
        val near = base * .30f   // where the sash's inner edge meets the card's edges, from the corner
        val far = base * .50f    // and its outer edge
        val w = size.width
        val band = androidx.compose.ui.graphics.Path().apply {
            moveTo(w - far, 0f); lineTo(w - near, 0f); lineTo(w, near); lineTo(w, far); close()
        }
        drawPath(band, Color(0xE6101114))
        val line = (base * .012f).coerceAtLeast(1.5f)
        drawLine(edge, androidx.compose.ui.geometry.Offset(w - near, 0f), androidx.compose.ui.geometry.Offset(w, near), line)
        drawLine(edge, androidx.compose.ui.geometry.Offset(w - far, 0f), androidx.compose.ui.geometry.Offset(w, far), line)
        // The text along the middle of the sash, as large as fits.
        val mid = (near + far) / 2f
        val room = mid * 1.414f * .84f
        val thick = (far - near) / 1.414f
        var px = thick * .62f
        val style = androidx.compose.ui.text.TextStyle(fontFamily = EmberFont, color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp)
        var text = measurer.measure(ribbon.second, style.copy(fontSize = (px / density).sp), maxLines = 1)
        if (text.size.width > room) {
            px *= room / text.size.width
            text = measurer.measure(ribbon.second, style.copy(fontSize = (px / density).sp), maxLines = 1)
        }
        val center = androidx.compose.ui.geometry.Offset(w - mid / 2f, mid / 2f)
        rotate(45f, pivot = center) {
            drawText(text, topLeft = androidx.compose.ui.geometry.Offset(center.x - text.size.width / 2f, center.y - text.size.height / 2f))
        }
    }
}
