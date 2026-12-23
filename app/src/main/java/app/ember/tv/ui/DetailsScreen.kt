package app.ember.tv.ui


import androidx.compose.runtime.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.stringResource
import app.ember.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import app.ember.tv.data.Person
import app.ember.tv.data.appearance
import app.ember.tv.data.mediaKey
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.focusable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.ember.tv.DetailsUi
import app.ember.tv.data.Episode
import app.ember.tv.data.SourceKind
import app.ember.tv.data.StreamOption
import app.ember.tv.streaming.Offer
import coil.compose.AsyncImage
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.tv.material3.Icon

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DetailsScreen(
    modifier: Modifier = Modifier,
    d: DetailsUi,
    /** #471: why a hidden source is hidden, for the list of hidden ones. */
    hiddenReason: (StreamOption) -> String? = { null },
    onEditSourceRules: (() -> Unit)? = null,
    /** #585: saved filter presets, the one in use, and switching. */
    sourcePresets: List<String> = emptyList(),
    activeSourcePreset: String? = null,
    onSourcePreset: (String) -> Unit = {},
    listState: LazyListState,
    saved: Boolean,
    isContinue: Boolean,
    onToggleSaved: () -> Unit,
    onRemoveContinue: () -> Unit,
    onSeason: (Int) -> Unit,
    onEpisode: (Episode) -> Unit,
    onMoreEpisodes: () -> Unit,
    onPlay: (StreamOption) -> Unit,
    onPlayWith: (StreamOption) -> Unit,
    /** Where to watch on services that are on. */
    offers: List<Offer> = emptyList(),
    onOpenOffer: (Offer) -> Unit = {},
    /** True when the service's TV app is installed; otherwise its row opens the store. */
    offerInstalled: (Offer) -> Boolean = { true },
    /** Name and description from the Stremio format templates, or null for the built-in layout. */
    formatSource: (StreamOption) -> Pair<String, String>? = { null },
    /** Image badges for a source (Settings > Stremio > Badges); empty for Ember's text tags. */
    badgesFor: (StreamOption) -> List<app.ember.tv.data.BadgeFilter> = { emptyList() },
    /** Hidden Detailed categories also suppress native fallback chips; other modes pass an empty set. */
    hiddenBadgeCategories: Set<String> = emptySet(),
    /** Credit for the Where to watch data, e.g. "Data from JustWatch, via TMDB". */
    offersCredit: String? = null,
    /** Rating services that are on, in the user's order. */
    ratingSources: List<app.ember.tv.data.RatingSource> = emptyList(),
    /** Plays a YouTube trailer by video id. */
    onPlayTrailer: (String) -> Unit = {},
    /** One-press play: show the Play button, and the source it plays (null while looking or when none fits). */
    playButton: Boolean = false,
    best: StreamOption? = null,
    /** Why the Play button couldn't pick a source, when it couldn't (#145). */
    bestReason: String? = null,
    playbackLabel: String = "Play",
    watched: Boolean = false,
    /** Marks the movie, or the chosen episode, as watched. */
    onMarkWatched: () -> Unit = {},
    /** #579: hold OK on an episode: true marks it and earlier ones watched, false it and later ones unwatched. */
    onMarkEpisodes: (Episode, Boolean) -> Unit = { _, _ -> },
    hasAddons: Boolean = false,
    onRetrySources: () -> Unit = {},
    onOpenPersonTitle: (app.ember.tv.data.Meta) -> Unit = {},
    /** #921: a title chosen on a person's page, so Back can return to that page. */
    onOpenFromPerson: (app.ember.tv.data.Meta, Person) -> Unit = { m, _ -> onOpenPersonTitle(m) },
    /** #921: a person's page to open again after Back returned here. */
    reopenPerson: Person? = null, onPersonReopened: () -> Unit = {},
    filterPersonTitles: suspend (List<app.ember.tv.data.Meta>) -> List<app.ember.tv.data.Meta> = { it },
    /** #475: More like this without the titles you've finished, when that's on. */
    unfinished: (List<app.ember.tv.data.Meta>) -> List<app.ember.tv.data.Meta> = { it },
    personProfileKey: String = "default",
    /** "Load more as I scroll" (#109): more episodes load near the end of a season. */
    autoLoad: Boolean = true,
    /** Rating on your trackers (#84): shown when a connected tracker takes ratings. */
    canRate: Boolean = false,
    myRating: Int? = null,
    onRate: (Int?) -> Unit = {},
    /** #663: the Hide sources rules, edited from the sources panel's filter button. */
    sourceRules: app.ember.tv.data.SourceRules = app.ember.tv.data.SourceRules(),
    onSourceRules: (((app.ember.tv.data.SourceRules) -> app.ember.tv.data.SourceRules) -> Unit)? = null,
) {
    val meta = d.meta
    var filters by remember(meta.id) { mutableStateOf(false) }
    // #667: hidden sections leave the list (and the Play button) too.
    val allOffers = offers
    val offers = if (app.ember.tv.data.SourceRules.SERVICES in sourceRules.groups) emptyList() else allOffers
    val hideYourMedia = app.ember.tv.data.SourceRules.YOUR_MEDIA in sourceRules.groups
    val sectionCounts = SourceSectionCounts(d.serverStreams.size, allOffers.size, d.streams.size + d.hiddenStreams.size)
    val filterButton = remember { FocusRequester() }
    var filtersInPanel by remember { mutableStateOf(false) }
    val closeFilters = { filters = false; runCatching { filterButton.requestFocus() }; Unit }
    var rating by remember(meta.id) { mutableStateOf(false) }
    var synopsis by remember(meta.id) { mutableStateOf(false) }
    var more by remember(meta.id) { mutableStateOf(false) }
    var episodeMenu by remember(meta.id) { mutableStateOf<Episode?>(null) }
    // Server sources: holding OK opens player choice, playback quality and server actions.
    var serverOptions by remember(meta.id) { mutableStateOf<StreamOption?>(null) }
    var qualitySource by remember(meta.id) { mutableStateOf<StreamOption?>(null) }
    var serverActions by remember(meta.id) { mutableStateOf<String?>(null) }
    var person by remember(meta.id) { mutableStateOf<Person?>(null) }
    // #921: whether the open person's page came from About and more, so closing it goes back there.
    var personFromMore by remember(meta.id) { mutableStateOf(false) }
    LaunchedEffect(reopenPerson, meta.id) { reopenPerson?.let { person = it; onPersonReopened() } }
    val sourceKeys = remember(d.streams) { sourceRowKeys(d.streams) }
    val serverKeys = remember(d.serverStreams) { sourceRowKeys(d.serverStreams) }
    val hiddenKeys = remember(d.hiddenStreams) { sourceRowKeys(d.hiddenStreams) }
    var showHidden by remember(meta.mediaKey()) { mutableStateOf(false) }
    // Same for every source of this title, so worked out once.
    val runtimeLabel = meta.runtimeMinutes?.let { m -> if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" }
    // Put the remote on the first button when the screen opens, so something is selected.
    val firstButton = remember { FocusRequester() }
    val sourcesFocus = remember {FocusRequester()}
    var sourcesHeadingFocused by remember(meta.mediaKey()) {mutableStateOf(false)}
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latestDetails by androidx.compose.runtime.rememberUpdatedState(d)
    val availability = mediaSourcePresentation(d,offers.size)
    val service = offers.firstOrNull(offerInstalled)
    // #713: a service needn't wait for slow addons; only for your own server, and not past 3 seconds.
    var serviceWaitOver by remember(d.meta.id, d.episode?.id) { mutableStateOf(false) }
    LaunchedEffect(d.meta.id, d.episode?.id) { kotlinx.coroutines.delay(3_000); serviceWaitOver = true }
    val primaryTarget = detailsPlaybackTarget(playButton,best!=null,offers.size,d.loadingServer && !serviceWaitOver,service!=null,
        best?.let(app.ember.tv.data.PlayPicker::owned)==true)
    val playbackAction = detailsPlaybackPresentation(playbackLabel,primaryTarget,best,availability,service?.name,
        if(!playButton)null else bestReason)
    var headerHeightPx by remember(meta.mediaKey()) { mutableIntStateOf(0) }
    var headerActionsFocused by remember(meta.mediaKey()) { mutableStateOf(false) }
    var headingFocused by remember(meta.mediaKey()) { mutableStateOf(false) }
    val headingFocus = remember { FocusRequester() }
    val flix=isEmberX
    var panelSources by remember(meta.mediaKey()){androidx.compose.runtime.mutableStateOf(meta.type=="movie")}
    var panelNeedsFocus by remember(meta.mediaKey()){androidx.compose.runtime.mutableStateOf(false)}
    val episodePanelFocus=remember {FocusRequester()}
    val episodeTargets=remember(meta.mediaKey()) {mutableMapOf<String,FocusRequester>()}
    val seasonFocus=remember {FocusRequester()}
    var seasonMenu by remember(meta.mediaKey()){androidx.compose.runtime.mutableStateOf(false)}
    var episodeQuery by remember(meta.mediaKey(),d.season){androidx.compose.runtime.mutableStateOf("")}
    val returnToEpisodes:()->Unit={
        d.episode?.let {ep ->
            if(episodeQuery.isNotBlank() && !ep.title.contains(episodeQuery,true) && ep.episode.toString()!=episodeQuery.trim())episodeQuery=""
        }
        panelSources=false;panelNeedsFocus=true
    }
    if(seasonMenu)OptionMenu("Season",d.seasons.map {season->MenuOption("Season $season",selected=season==d.season){onSeason(season);panelSources=false;panelNeedsFocus=true}}) {seasonMenu=false}

    LaunchedEffect(meta.mediaKey()) {
        withFrameNanos { }
        runCatching { firstButton.requestFocus() }
    }
    // Room for the focus zoom (FocusEdge.CARD) at the list's edges.
    val bringMargin = with(LocalDensity.current) { FocusEdge.CARD.toPx() }
    val bringSpec = remember(bringMargin) { DetailsBringIntoViewSpec(bringMargin) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
      BoxWithConstraints(Modifier.fillMaxSize()) {
        val largeText = LocalDensity.current.fontScale > 1.25f
        val split=app.ember.tv.data.MediaPageLayouts.split(LocalMediaPageLayout.current,maxWidth.value,LocalDensity.current.fontScale,maxHeight.value)
        androidx.compose.runtime.SideEffect { filtersInPanel = split }
        val detailsWidth=maxWidth
    val sourceItems:androidx.compose.foundation.lazy.LazyListScope.()->Unit={
            // ---- sources: streaming services, then your media servers, then addons ----
            val sources = availability
            item(key = "sourcesHeader") {
                Column(Modifier.padding(horizontal = if(split)0.dp else TvTokens.Space.Page.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ui_sources) + if (sources.total > 0) " · ${sources.total} found" else "", fontSize = TvTokens.Type.Section.sp, fontWeight = FontWeight.SemiBold,
                            modifier=Modifier.focusRequester(sourcesFocus).semantics {heading()}
                                .onFocusChanged {sourcesHeadingFocused=it.isFocused}.focusable()
                                .border(if(sourcesHeadingFocused)2.dp else 0.dp,if(sourcesHeadingFocused)Ring else Color.Transparent,RoundedCornerShape(8.dp))
                                .padding(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        // #663: filters beside refresh; a dot when some are on.
                        if (onSourceRules != null && (d.streams.isNotEmpty() || d.hiddenStreams.isNotEmpty() || d.serverStreams.isNotEmpty() || allOffers.isNotEmpty())) Focusable(onClick = { filters = true },
                            modifier = Modifier.focusRequester(filterButton).size(42.dp).semantics { contentDescription = "Filter sources" }, radius = TvTokens.Shape.Pill,
                            container = Wash, focusedContainer = PillColor, focusedContent = OnPillColor, outline = false) {
                            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.FilterList, contentDescription = null, modifier = Modifier.size(22.dp))
                                if (sourceRules.active) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Ring))
                            }
                        }
                        if (hasAddons) Focusable(onClick = onRetrySources,
                            modifier = Modifier.size(42.dp).semantics { contentDescription = "Refresh sources" }, radius = TvTokens.Shape.Pill,
                            container = Wash, focusedContainer = PillColor, focusedContent = OnPillColor, outline = false) {
                            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(22.dp))
                            }
                        }
                        }
                    }
                    // #660: no "Hold OK on a source" hint here; it took room the sources need.
                    // #661: no subtitle languages line.
                    // #662: no Play best; the Play button plays the best source.
                    // #585: switch filter presets here.
                    if (sourcePresets.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Filters", color = Mute, fontSize = 13.sp)
                        sourcePresets.forEach { p -> Chip(p, selected = p == activeSourcePreset, maxLines = 1) { onSourcePreset(p) } }
                    }
                    // #471: what the hide rules left out, one press away.
                    if (d.hiddenStreams.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Chip(if (showHidden) "Hide ${d.hiddenStreams.size} filtered" else "Show ${d.hiddenStreams.size} filtered",
                            selected = showHidden, modifier = Modifier.testTag("sources_show_hidden")) { showHidden = !showHidden }
                        if (onEditSourceRules != null) Chip("Edit filters", onClick = onEditSourceRules)
                    }
                    sources.message?.let { Text(it, color = Mute, fontSize = 14.sp) }
                    if (sources.total == 0 && sources.loading) {if(flix)Text(stringResource(R.string.tx_finding_sources),color=Mute) else LoadingCards()}
                    if (app.ember.tv.mediaserver.ServerRef.of(meta) != null && d.serverStreams.isEmpty() && !d.loadingServer) {
                        Chip("Retry server connection", onClick = onRetrySources)
                    }
                }
            }

            // Sources in a fixed order: your servers, then streaming apps, then addon links.
            if (d.serverStreams.isNotEmpty() && !hideYourMedia) {
                item(key = "grp:servers") {
                    GroupHeader("Your media", null, contentPadding=if(split)0.dp else TvTokens.Space.Page.dp)
                }
                itemsIndexed(d.serverStreams, key = { i, _ -> "srv:${serverKeys[i]}" }) { _, s ->
                    Column(Modifier.padding(horizontal = if(split)0.dp else TvTokens.Space.Page.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SourceRow(s, formatSource(s), badgesFor(s), runtimeLabel, hiddenBadgeCategories, onClick = { onPlay(s) },
                            onLongClick = { if (s.serverPlayback != null) serverOptions = s else onPlayWith(s) })
                    }
                }
            }

            // Only your own services: no section at all when none of them has the title.
            if (offers.isNotEmpty()) {
                item(key = "grp:services") { GroupHeader("Streaming services", offersCredit, contentPadding=if(split)0.dp else TvTokens.Space.Page.dp) }
                items(offers, key = { "offer:${it.externalId ?: it.serviceId}" }) { o ->
                    Box(Modifier.padding(horizontal = if(split)0.dp else TvTokens.Space.Page.dp)) {
                        ServiceRow(o, installed = offerInstalled(o)) { onOpenOffer(o) }
                    }
                }
            }


            if (d.streams.isNotEmpty()) {
                item(key = "grp:addons") {
                    GroupHeader("Addons", null, contentPadding=if(split)0.dp else TvTokens.Space.Page.dp)
                }
                itemsIndexed(d.streams, key = { i, _ -> "src:${sourceKeys[i]}" }) { _, s ->
                    Box(Modifier.padding(horizontal = if(split)0.dp else TvTokens.Space.Page.dp)) {
                        SourceRow(s, formatSource(s), badgesFor(s), runtimeLabel, hiddenBadgeCategories, onClick = { onPlay(s) }, onLongClick = { onPlayWith(s) })
                    }
                }
            }
            if (showHidden && d.hiddenStreams.isNotEmpty()) {
                item(key = "grp:hidden") {
                    GroupHeader("Filtered out", "Your filters hide these. They still play if you pick one.", contentPadding=if(split)0.dp else TvTokens.Space.Page.dp)
                }
                itemsIndexed(d.hiddenStreams, key = { i, _ -> "hid:${hiddenKeys[i]}" }) { _, s ->
                    Column(Modifier.padding(horizontal = if(split)0.dp else TvTokens.Space.Page.dp).graphicsLayer { alpha = .62f }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        hiddenReason(s)?.let { Text("Hidden: $it", color = Mute, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp)) }
                        SourceRow(s, formatSource(s), badgesFor(s), runtimeLabel, hiddenBadgeCategories, onClick = { onPlay(s) }, onLongClick = { onPlayWith(s) })
                    }
                }
            }
    }

        // #668: on Ember the hero fills the screen.
        val heroPage = !split && !flix && LocalMediaPageLayout.current == app.ember.tv.data.MediaPageLayouts.MODERN
        val headerHeight = when {
            split -> (maxHeight-24.dp).coerceAtLeast(280.dp)
            heroPage -> (maxHeight-12.dp).coerceAtLeast(280.dp)
            else -> (maxHeight * 0.78f).coerceIn(280.dp,420.dp)
        }
        val headerFraction = if (split || largeText || maxWidth < 760.dp) 1f else 0.64f
        val viewportHeight = with(LocalDensity.current) { maxHeight.roundToPx() }
        val topPadding = with(LocalDensity.current) { 8.dp.roundToPx() }
        val tallHeader = headerHeightPx > 0 && headerHeightPx + topPadding > viewportHeight
        val navigation = LocalNavigationFocus.current
        val scene = LocalFocusScene.current
        DisposableEffect(navigation, scene, tallHeader) {
            if (scene != null && tallHeader) navigation?.register(scene, "details-heading", headingFocus)
            onDispose { if (scene != null) navigation?.unregister(scene, "details-heading", headingFocus) }
        }
        val pageScroll = remember(listState, bringSpec, heroPage) {
            DetailsPageScrollSpec(listState, bringSpec, heroPage,
                { headerActionsFocused }, { headingFocused }, { sourcesHeadingFocused })
        }
        Row(Modifier.fillMaxSize()) {
        // Rows sit in the page-margin columns; they may draw out to the screen edge.
        CompositionLocalProvider(LocalRowBleed provides ROW_BLEED, LocalBringIntoViewSpec provides pageScroll) {
        LazyColumn(
            state = listState,
            modifier = modifier.weight(1f).fillMaxSize().clipToBounds().focusGroup(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // ---- header ----
            item(key = "header") {
                // The header grows with long titles and wrapped buttons inside the content viewport.
                Box(Modifier.fillMaxWidth().heightIn(min = headerHeight).onSizeChanged { headerHeightPx = it.height }) {
                        val playPrimary: () -> Unit = {when(primaryTarget) {
                                DetailsPlaybackTarget.SOURCE -> best?.let(onPlay)
                                DetailsPlaybackTarget.SERVICE -> service?.let(onOpenOffer)
                                DetailsPlaybackTarget.CHOOSE -> scope.launch {
                                    panelSources = true
                                    if (split) {
                                        panelNeedsFocus = true
                                    } else {
                                        listState.animateScrollToItem(detailsSourceHeaderIndex(latestDetails, heroPage))
                                        // The heading can join the list a few frames after the scroll ends.
                                        repeat(10) {
                                            withFrameNanos { }
                                            if (runCatching { sourcesFocus.requestFocus() }.getOrDefault(false)) return@launch
                                        }
                                    }
                                }
                            }}
                    // #690: the Ember page, laid out like Apple TV's: logo top left, ratings top right,
                    // two equal-width button rows bottom left, details and synopsis bottom right.
                    if(heroPage) {
                      // #754: the ratings pill and the buttons share one glass tint.
                      val glassGroup = remember(meta.mediaKey()) { GlassGroup() }
                      CompositionLocalProvider(LocalGlassGroup provides glassGroup) {
                        val pad=TvTokens.Space.Page.dp
                        val radius = HERO_BUTTON_RADIUS
                        val shape = RoundedCornerShape(radius.dp)
                        // #694: the logo and the ratings share one top line.
                        DetailsHeroTitle(meta,largeText,Modifier.align(Alignment.TopStart).padding(start=pad,top=24.dp)
                            .fillMaxWidth(.34f).semantics { heading() },logoHeight=80.dp,top=true)
                        val shown = ratingSources.filter { d.ratings[it.id] != null }
                        // #694: the same glass as the buttons, and their corners.
                        if(shown.isNotEmpty())FrostedPill(Modifier.align(Alignment.TopEnd).padding(end=pad,top=24.dp),shape) {
                            Row(Modifier.navigationGlass(shape).padding(horizontal=18.dp,vertical=8.dp),
                                horizontalArrangement=Arrangement.spacedBy(18.dp),verticalAlignment=Alignment.CenterVertically) {
                                shown.forEach { src ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        RatingIcon(src)
                                        Text(d.ratings.getValue(src.id), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        // #694: the synopsis sits right beside the buttons, its last line level with Play, with more room.
                        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start=pad,end=pad,bottom=40.dp),
                            horizontalArrangement=Arrangement.spacedBy(36.dp),verticalAlignment=Alignment.Bottom) {
                            Column(Modifier.weight(.4f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                d.episode?.let {ep ->
                                    Text(stringResource(R.string.tx_s_e, ep.season, ep.episode)+ep.title.takeIf {it.isNotBlank()}?.let {" - $it"}.orEmpty(),
                                        fontSize=26.sp,lineHeight=30.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis,
                                        modifier=Modifier.padding(bottom=6.dp))
                                }
                                DetailsHeroActions(saved,watched,meta.type in setOf("movie","series","anime","tv","show"),playbackAction,d.credits?.trailer!=null,firstButton,
                                    onWatched=onMarkWatched,onSaved=onToggleSaved,onMore={more=true},
                                    onPlay=playPrimary,onTrailer={d.credits?.trailer?.let(onPlayTrailer)},radius=radius,
                                    modifier=Modifier.fillMaxWidth().onFocusChanged {headerActionsFocused=it.hasFocus})
                            }
                            Column(Modifier.weight(.6f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                val facts=TitleInfoLine.parts(null,d.episode?.released ?: meta.releaseInfo,meta.genres,meta.runtime,d.facts,maxGenres=3)
                                Row(horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
                                    meta.ageRating?.trim()?.takeIf {it.isNotEmpty()}?.let {
                                        Text(it,fontSize=13.sp,fontWeight=FontWeight.SemiBold,
                                            modifier=Modifier.border(1.dp,Fg,RoundedCornerShape(4.dp)).padding(horizontal=5.dp,vertical=1.dp))
                                    }
                                    Text((facts+listOfNotNull(best?.quality,best?.audio).filter(String::isNotBlank)).distinct().joinToString("   "),
                                        fontSize=15.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                                detailsSynopsis(d)?.let {
                                    ReadableDescription(it,fontSize=17.sp,lineHeight=22.sp,maxLines=4)
                                }
                            }
                        }
                      } // LocalGlassGroup
                    } else {
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).padding(start=(if(flix)EmberXLayout.Gutter else TvTokens.Space.Page).dp,end=(if(flix)EmberXLayout.Gutter else TvTokens.Space.Page).dp,top=4.dp,bottom=if(heroPage)40.dp else 12.dp).fillMaxWidth(headerFraction),
                        verticalArrangement = Arrangement.spacedBy(if(flix)4.dp else 6.dp),
                    ) {
                        // Oversized headers need a real focus stop above the actions so their
                        // title can be reached without keeping an offscreen button focused.
                        DetailsHeroTitle(meta,largeText,Modifier.semantics { heading() }
                            .focusRequester(headingFocus).onFocusChanged {
                                headingFocused=it.isFocused
                                if(it.isFocused && scene!=null)navigation?.focused(scene,"details-heading")
                            }.focusable(tallHeader)
                            .border(if(headingFocused)2.dp else 0.dp,if(headingFocused)Ring else Color.Transparent,RoundedCornerShape(8.dp)))
                        d.episode?.let {ep ->
                            Text(stringResource(R.string.tx_s_e, ep.season, ep.episode)+ep.title.takeIf {it.isNotBlank()}?.let {" · $it"}.orEmpty(),
                                fontSize=if(flix)14.sp else 18.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                        }
                        Text(TitleInfoLine.text(meta.type,d.episode?.released ?: meta.releaseInfo,meta.genres.takeUnless {flix},meta.runtime,d.facts),fontSize=14.sp,color=Mute,maxLines=2,overflow=TextOverflow.Ellipsis)
                        val shown = ratingSources.filter { d.ratings[it.id] != null }
                        if (shown.isNotEmpty()) {
                            ButtonRow(spacing = 18.dp) {
                                shown.forEach { src ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        RatingIcon(src)
                                        Text(d.ratings.getValue(src.id), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        if(flix) {
                            meta.genres?.takeIf {it.isNotEmpty()}?.let {genres->
                                Text(stringResource(R.string.tx_genres),fontSize=TvTokens.Type.Caption.sp,letterSpacing=1.sp,color=EmberXColors.Muted,modifier=Modifier.padding(top=6.dp))
                                ButtonRow(spacing=6.dp) {genres.take(4).forEach {genre->EmberXMetadataPill(genre)}}
                            }
                            val cast=d.credits?.people.orEmpty().filterNot {it.isCrew}.take(3)
                            if(cast.isNotEmpty()) {
                                Text(stringResource(R.string.tx_cast),fontSize=TvTokens.Type.Caption.sp,letterSpacing=1.sp,color=EmberXColors.Muted,modifier=Modifier.padding(top=8.dp))
                                ButtonRow(spacing=6.dp) {cast.forEach {actor->EmberXMetadataPill(actor.name){person=actor}}}
                            }
                            val directors=d.credits?.people.orEmpty().filter {it.role?.contains("director",true)==true}.take(2)
                            if(directors.isNotEmpty()) {
                                Text(stringResource(R.string.tx_directors),fontSize=TvTokens.Type.Caption.sp,letterSpacing=1.sp,color=EmberXColors.Muted,modifier=Modifier.padding(top=8.dp))
                                ButtonRow(spacing=6.dp) {directors.forEach {director->EmberXMetadataPill(director.name){person=director}}}
                            }
                        }
                        detailsSynopsis(d)?.let {
                            ReadableDescription(it,fontSize=if(flix)14.sp else 15.sp,lineHeight=19.sp,maxLines=if(flix)2 else 3,modifier=Modifier.padding(top=if(flix)6.dp else 0.dp))
                        }
                        DetailsActions(saved,watched,meta.type in setOf("movie","series","anime","tv","show"),playbackAction,d.credits?.trailer!=null,firstButton,
                            onWatched=onMarkWatched,onSaved=onToggleSaved,onMore={more=true},
                            onPlay=playPrimary,onTrailer={d.credits?.trailer?.let(onPlayTrailer)},
                            modifier=Modifier.padding(top=8.dp).fillMaxWidth().onFocusChanged {headerActionsFocused=it.hasFocus}.focusGroup())

                    }
                    }
                    // #668: a small arrow: there is more below.
                    // #678: only when something lies below.
                    val more=d.episodes.isNotEmpty() || d.seasons.isNotEmpty() || !d.credits?.people.isNullOrEmpty() || d.related!=null ||
                        d.credits?.trailer!=null || d.streams.isNotEmpty() || d.hiddenStreams.isNotEmpty() || d.serverStreams.isNotEmpty() || offers.isNotEmpty() || d.loadingStreams
                    if(heroPage && more)Icon(Icons.Outlined.KeyboardArrowDown,contentDescription=null,tint=Color.White.copy(alpha=.8f),
                        modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=6.dp).size(30.dp))
                }
            }
            // #668: the glass view opens on the logo (or the title), centred.
            if(heroPage)item(key="glassTitle") {
                // #680: tight to the content below; the logo keeps its size, a name takes only its own height.
                // #682: the logo keeps its size but gives back the room above (the list's top padding) and
                // most of the gap below, so the seasons sit right under it.
                Box(Modifier.fillMaxWidth().layout { m, c ->
                    val p = m.measure(c); val top = 8.dp.roundToPx(); val bottom = 14.dp.roundToPx()
                    layout(p.width, (p.height - top - bottom).coerceAtLeast(0)) { p.place(0, -top) }
                },contentAlignment=Alignment.Center) {
                    // #669: centred across the page and larger.
                    DetailsHeroTitle(meta,largeText,Modifier.fillMaxWidth(),centered=true,logoHeight=96.dp)
                }
            }

            if(!split) {
            // ---- seasons and episodes ----
            if (d.loadingEpisodes) {
                item(key = "eploading") { Box(Modifier.padding(horizontal = TvTokens.Space.Page.dp)) { LoadingCards(wide = true) } }
            }
            if (d.seasons.size > 1) {
                item(key = "seasons") {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
                    Column(Modifier.padding(horizontal = TvTokens.Space.Page.dp)) {
                        val seasonRow: @Composable () -> Unit = {
                            BleedLazyRow(Modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = bleedPadding(6.dp, 6.dp)) {
                                items(d.seasons, key = { it }) { s ->
                                    Chip(stringResource(R.string.ui_season_n, s), selected = s == d.season) { onSeason(s) }
                                }
                            }
                        }
                        // #687: the Ember page's buttons already say "Season n"; no heading above them.
                        if (heroPage) seasonRow() else Section(stringResource(R.string.ui_season)) { seasonRow() }
                    }
                    }
                }
            }
            if (d.episodes.isNotEmpty()) {
                item(key = "episodes") {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
                    val inSeason = d.episodes.filter {it.season==d.season}.distinctBy {it.id}
                    val state = rememberLazyListState()
                    LaunchedEffect(d.season) {
                        val i = inSeason.indexOfFirst { it.id == d.episode?.id }
                        if (i > 0) state.scrollToItem(i)
                    }
                    Column(Modifier.padding(horizontal = TvTokens.Space.Page.dp)) {
                        Section(
                            stringResource(R.string.ui_episodes),
                            // #686: only when the episode playing from here is in another season than the one shown.
                            d.episode?.takeIf { it.season != d.season }?.let { "Showing sources for S${it.season} · E${it.episode}" },
                        ) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val episodeWidth=CardSizes.width(maxWidth,if(largeText)3.25f else 5.25f,14.dp,14.dp)
                            LazyRow(
                                Modifier.screenBleed(state),
                                state = state,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                // Room for a focused card's zoom at the row's ends.
                                contentPadding = bleedPadding(14.dp, glowRoom(14.dp)),
                            ) {
                                items(inSeason, key = { it.id }) { ep ->
                                    EpisodeCard(ep,selected=ep.id==d.episode?.id,width=episodeWidth,watched=LocalWatchedUi.current.episode(meta,ep),onLongClick={episodeMenu=ep}) {onEpisode(ep)}
                                }
                                // More episodes load on their own near the end of the season (#109).
                                if (d.episodeCursor != null && (!autoLoad || d.loadingEpisodes)) item(key = "more") {
                                    if (autoLoad) Box(Modifier.width(episodeWidth).height(episodeWidth * 9f / 16f).background(PanelHi, RoundedCornerShape(12.dp)))
                                    else Chip(if (d.loadingEpisodes) "Loading…" else "More episodes") { onMoreEpisodes() }
                                }
                            }
                            AutoLoadMore(state, inSeason.size, autoLoad && d.episodeCursor != null && !d.loadingEpisodes) { onMoreEpisodes() }
                            }
                            d.episode?.let { ep -> ep.overview?.let { ep to it } }?.let { (ep, plot) ->
                                Text(
                                    "E${ep.episode} · ${ep.title}: $plot",
                                    fontSize = 13.sp,
                                    color = Mute,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(0.75f),
                                )
                            }
                        }
                    }
                    }
                }
            }

            }
            // #655: no Director/Writers lines here: directors lead the cast row, writers are in About and more.
            val people = d.credits?.people.orEmpty()
            // #653: Cast and crew, More like this, Collection and Trailer as tabs over one row.
            item(key="related") {
                CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
                    DetailsTabs(people,{ person = it },d.related,meta,filterPersonTitles,unfinished,onOpenPersonTitle,d.credits?.trailer,onPlayTrailer)
                }
            }

            if(!split)sourceItems()
        }
        }
        if(split) {
            // #573: a slimmer panel, about a quarter of the screen, so the page leads.
            val panelWidth=(detailsWidth*.3f).coerceIn(300.dp,420.dp)
            val episodeList=rememberLazyListState()
            val sourceList=rememberLazyListState()
            val inSeason=remember(d.episodes,d.season,episodeQuery) {d.episodes.filter {it.season==d.season &&
                (episodeQuery.isBlank() || it.title.contains(episodeQuery,true) || it.episode.toString()==episodeQuery.trim())}.distinctBy {it.id}}
            val rightList=if(panelSources || d.episodes.isEmpty() && d.seasons.isEmpty())sourceList else episodeList
            LaunchedEffect(d.season){episodeList.scrollToItem(0)}
            LaunchedEffect(d.episode?.id){sourceList.scrollToItem(0)}
            // Previous/Next keep focus so they can be pressed again (#122); only when the pressed one
            // disappears (first or last episode) does focus move, to the other one.
            val previousFocus=remember {FocusRequester()}
            val nextFocus=remember {FocusRequester()}
            var stepped by remember(meta.mediaKey()) {mutableStateOf<Boolean?>(null)}
            LaunchedEffect(d.episode?.id) {
                val forward=stepped ?: return@LaunchedEffect
                stepped=null
                withFrameNanos { }
                val (pressed,other)=if(forward)nextFocus to previousFocus else previousFocus to nextFocus
                if(!runCatching {pressed.requestFocus()}.getOrDefault(false) && !runCatching {other.requestFocus()}.getOrDefault(false))
                    runCatching {seasonFocus.requestFocus()}
            }
            LaunchedEffect(panelSources,panelNeedsFocus) {
                if(panelNeedsFocus) {
                    val selected=inSeason.indexOfFirst {it.id==d.episode?.id}
                    if(!panelSources && selected>=0)episodeList.scrollToItem(selected)
                    requestSettingsFocus({
                        if(panelSources)sourcesFocus.requestFocus()
                        else (d.episode?.id?.let {episodeTargets[it]} ?: episodePanelFocus).requestFocus()
                    },{withFrameNanos { }}) {runCatching {seasonFocus.requestFocus()}}
                    panelNeedsFocus=false
                }
            }
            androidx.activity.compose.BackHandler(enabled=panelSources && meta.type!="movie" && (d.episodes.isNotEmpty() || d.seasons.isNotEmpty()),onBack=returnToEpisodes)
            // #665: the filters open in the panel itself, at its size.
            androidx.activity.compose.BackHandler(enabled=filters,onBack=closeFilters)
            if(filters && onSourceRules!=null) Column(Modifier.width(panelWidth).fillMaxHeight().padding(start=6.dp,end=24.dp,top=4.dp,bottom=16.dp)
                .glassSurface(RoundedCornerShape(20.dp)).padding(12.dp)) {
                SourceFilterContent(d.streams + d.hiddenStreams, sectionCounts, sourceRules, onSourceRules, closeFilters)
            } else Column(Modifier.width(panelWidth).fillMaxHeight().padding(start=6.dp,end=24.dp,top=4.dp,bottom=16.dp)
                .glassSurface(RoundedCornerShape(20.dp)).padding(12.dp)
                .semantics {contentDescription="Episodes and playback sources"},verticalArrangement=Arrangement.spacedBy(10.dp)) {
                val hasEpisodes=d.episodes.isNotEmpty() || d.seasons.isNotEmpty()
                if(hasEpisodes)ButtonRow(spacing=6.dp) {
                    if(panelSources)GlassControl("Episodes",Icons.AutoMirrored.Outlined.ArrowBack,
                        Modifier.focusRequester(seasonFocus),onClick=returnToEpisodes)
                    else {
                        GlassControl("Season ${d.season ?: d.seasons.firstOrNull() ?: 1}",null,
                            Modifier.focusRequester(seasonFocus),dropdown=true) {seasonMenu=true}
                        if(d.episode!=null)GlassControl("Sources",null,dropdown=true) {panelSources=true;panelNeedsFocus=true}
                    }
                }
                if(panelSources) d.episode?.let {ep ->
                    EmberXEpisodeRow(ep,false,LocalWatchedUi.current.episode(meta,ep),onClick=returnToEpisodes)
                }
                if(!panelSources && hasEpisodes)TvTextField(episodeQuery,{episodeQuery=it.take(120)},Modifier.fillMaxWidth(),placeholder="Search episodes",glass=true)
                if(!panelSources)AutoLoadMore(episodeList,d.episodes.count {it.season==d.season},autoLoad && d.episodeCursor!=null && !d.loadingEpisodes) {onMoreEpisodes()}
                LazyColumn(state=rightList,modifier=Modifier.fillMaxWidth().weight(1f).focusRequester(episodePanelFocus),verticalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(3.dp)) {
                    if(!panelSources && hasEpisodes) {
                        if(d.loadingEpisodes && d.episodes.none {it.season==d.season})item {LoadingListRows()}
                        items(inSeason,key={it.id}) {episode->
                            val target=remember(meta.mediaKey(),episode.id) {episodeTargets.getOrPut(episode.id){FocusRequester()}}
                            EmberXEpisodeRow(episode,episode.id==d.episode?.id,LocalWatchedUi.current.episode(meta,episode),
                                Modifier.focusRequester(target),onLongClick={episodeMenu=episode}) {onEpisode(episode);panelSources=true;panelNeedsFocus=true}
                        }
                        if(inSeason.isEmpty() && !d.loadingEpisodes)item {Text(stringResource(R.string.tx_no_matching_episodes),color=Mute,fontSize=13.sp)}
                        if(d.episodeCursor!=null && (!autoLoad || d.loadingEpisodes))item(key="more") {if(autoLoad)LoadingListRows(2) else Chip(if(d.loadingEpisodes)"Loading…" else "More episodes",onClick=onMoreEpisodes)}
                    } else sourceItems()
                }
                if(panelSources && d.episode!=null) {
                    val ordered=remember(d.episodes,d.season) {d.episodes.filter {it.season==d.season}.distinctBy {it.id}.sortedBy {it.episode}}
                    val index=ordered.indexOfFirst {it.id==d.episode.id}
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        ordered.getOrNull(index-1)?.takeIf {index>0}?.let {ep ->
                            GlassControl("Previous",Icons.AutoMirrored.Outlined.ArrowBack,Modifier.focusRequester(previousFocus).testTag("episode_previous")) {stepped=false;onEpisode(ep)}
                        }
                        ordered.getOrNull(index+1)?.takeIf {index>=0}?.let {ep ->
                            GlassControl("Next",Icons.AutoMirrored.Outlined.ArrowForward,Modifier.focusRequester(nextFocus).testTag("episode_next")) {stepped=true;onEpisode(ep)}
                        }
                    }
                }
            }
        }
        }
      }
    } // LocalBringIntoViewSpec
    serverOptions?.let { s -> s.serverPlayback?.let { playback ->
        OptionMenu("Source options", listOf(
            MenuOption("Play with…", icon=Icons.Outlined.PlayArrow) { onPlayWith(s) },
            MenuOption("Playback quality", icon=Icons.Outlined.Tune) { qualitySource = s },
            MenuOption("Server actions", icon=Icons.Outlined.Dns) { serverActions = playback.ref.value },
        )) { serverOptions = null }
    } }
    if (filters && onSourceRules != null && !filtersInPanel) SourceFilterSheet(d.streams + d.hiddenStreams, sectionCounts, sourceRules, onSourceRules, closeFilters)
    qualitySource?.let { ServerQualityDialog(it, onPlay) { qualitySource = null } }
    serverActions?.let { ServerActionsDialog(it) { serverActions = null } }
    if (synopsis) SynopsisDialog(meta.name, meta.description.orEmpty()) { synopsis = false }
    episodeMenu?.let { ep ->
        val labels = listOf("Mark this and earlier watched", "Mark this and later unwatched")
        CompactActionMenu("S${ep.season} · E${ep.episode} ${ep.title}", labels, { episodeMenu = null }) { first ->
            MenuActionRow(labels[0], Modifier.focusRequester(first), Icons.Outlined.Visibility) { episodeMenu = null; onMarkEpisodes(ep, true) }
            MenuActionRow(labels[1], Modifier, Icons.Outlined.VisibilityOff) { episodeMenu = null; onMarkEpisodes(ep, false) }
        }
    }
    if(more) {
        // #616: a details sheet: title, story, rating, actions, top cast and titles like it.
        val similarAll by produceState(emptyList<app.ember.tv.data.Meta>(), d.related) { value = d.related?.moreLikeThis?.let { filterPersonTitles(it) }.orEmpty() }
        val similar = unfinished(similarAll).filter { it.tmdbId == null || it.tmdbId != meta.tmdbId }
        val extras = buildList {
            if(canRate) add(SheetAction(if(myRating!=null)"Your rating $myRating/10" else "Rate") {more=false;rating=true})
        }
        // #636: the show's logo opens About the series, in place of its own button.
        val aboutSeries = if(!d.episode?.overview.isNullOrBlank() && !meta.description.isNullOrBlank()) ({ more=false; synopsis=true }) else null
        // #637: the shown episode's directors and writers.
        val episodeCrew by produceState(emptyList<app.ember.tv.data.Person>(), meta.tmdbId, meta.imdb, d.episode?.season, d.episode?.episode) {
            val ep = d.episode ?: return@produceState
            value = app.ember.tv.tracker.Tmdb.episodeCrew(meta.tmdbId, meta.imdb, ep.season, ep.episode)
        }
        TitleInfoSheet(d, ratingSources,
            extras = extras, moreLikeThis = similar,
            onPerson = { p -> more=false; personFromMore=true; person=p }, onOpen = { m -> more=false; onOpenPersonTitle(m) }, close = { more=false },
            onTitle = aboutSeries, episodeCrew = episodeCrew)
    }
    if(rating)MediaDialog("Rate · ${meta.name}",{rating=false}) {
        Text(stringResource(R.string.tx_1_is_the_lowest_10_the),color=Mute,fontSize=14.sp)
        ButtonRow(spacing=6.dp) {
            (1..10).forEach {n-> Chip(n.toString(),n==myRating) {rating=false;onRate(n)} }
        }
        if(myRating!=null)Chip("Clear my rating") {rating=false;onRate(null)}
    }
    person?.let { selected -> key(selected,personProfileKey) {
        PersonDialog(selected,meta,{person=null; if(personFromMore) { personFromMore=false; more=true }},filterPersonTitles) { title -> person=null;personFromMore=false;onOpenFromPerson(title,selected) }
    } }

}

/** #419: "Collection | More like this" tabs over one row of landscape cards, as on the title's page. */
@Composable
private fun DetailsTabs(people:List<app.ember.tv.data.Person>,onPerson:(app.ember.tv.data.Person)->Unit,
    related:app.ember.tv.data.RelatedTitles?,current:app.ember.tv.data.Meta,
    filter:suspend (List<app.ember.tv.data.Meta>)->List<app.ember.tv.data.Meta>,unfinished:(List<app.ember.tv.data.Meta>)->List<app.ember.tv.data.Meta>,
    open:(app.ember.tv.data.Meta)->Unit,trailer:String?,playTrailer:(String)->Unit) {
    val collection by produceState(emptyList<app.ember.tv.data.Meta>(),related) {value=related?.let {filter(it.collection)}.orEmpty()}
    val similarAll by produceState(emptyList<app.ember.tv.data.Meta>(),related) {value=related?.let {filter(it.moreLikeThis)}.orEmpty()}
    val similar=unfinished(similarAll)
    // #677: every YouTube trailer, teaser and clip TMDB knows, else the one the page has.
    val videos by produceState(emptyList<Pair<String,String>>(),current.tmdbId,current.imdb) {
        value=app.ember.tv.tracker.Tmdb.videos(current.type=="movie",current.tmdbId,current.imdb)
    }
    val trailers=videos.ifEmpty {listOfNotNull(trailer?.let {it to "Trailer"})}
    // #654: directors lead the cast row, a line after them. #656: with no director, the creators, else
    // whoever the crew list names first, each under their own role.
    val directors=remember(people) {
        val crew=people.filter {it.isCrew}.distinctBy {it.name}
        fun role(p:app.ember.tv.data.Person)=p.role.orEmpty().lowercase(java.util.Locale.ROOT)
        crew.filter {p->role(p).let {"director" in it && "photography" !in it && "art " !in it && "casting" !in it}}.map {it.copy(role="Director")}
            .ifEmpty {crew.filter {"creat" in role(it)}.map {it.copy(role=if(it.role.isNullOrBlank())"Creator" else it.role)}}
            .ifEmpty {crew.take(3)}
    }
    val cast=remember(people) {people.filterNot {it.isCrew}}
    val tabs=buildList {
        if(directors.isNotEmpty() || cast.isNotEmpty())add("Cast and crew")
        if(similar.isNotEmpty())add("More like this")
        if(collection.isNotEmpty())add("Collection")
        if(trailers.isNotEmpty())add("Trailer")
    }
    if(tabs.isEmpty())return
    // #672: remembered by name, so tabs that arrive later don't move you off the one you're on.
    var chosen by remember {mutableStateOf(tabs.first())}
    val tab=tabs.indexOf(chosen).takeIf {it>=0} ?: 0
    val shown=tabs[tab]
    val firstTab=remember {FocusRequester()}
    Column(Modifier.padding(horizontal=TvTokens.Space.Page.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        // #657: coming down from the buttons always lands on the first tab (Cast and crew), not the one underneath.
        Row(Modifier.focusProperties {onEnter={if(requestedFocusDirection==androidx.compose.ui.focus.FocusDirection.Down)runCatching {firstTab.requestFocus()}}}
            .focusGroup(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            tabs.forEachIndexed {i,label->
                if(i>0)Text("|",color=Mute,fontSize=TvTokens.Type.Section.sp)
                val on=i==tab
                Focusable(onClick={chosen=label},modifier=(if(i==0)Modifier.focusRequester(firstTab) else Modifier).onFocusChanged {if(it.isFocused)chosen=label}.semantics {selected=on},
                    radius=TvTokens.Shape.Pill,container=Color.Transparent,focusedContainer=PillColor,focusedContent=OnPillColor,
                    outline=false,focusedScale=TvTokens.Focus.Control) {
                    Text(label,Modifier.padding(horizontal=10.dp,vertical=4.dp),fontSize=TvTokens.Type.Section.sp,
                        fontWeight=if(on)FontWeight.SemiBold else FontWeight.Medium,color=if(on)androidx.tv.material3.LocalContentColor.current else Mute)
                }
            }
            if(shown=="Collection")related?.collectionName?.let {Text(it,color=Mute,fontSize=TvTokens.Type.Caption.sp,modifier=Modifier.padding(start=8.dp))}
        }
        when(shown) {
            "Cast and crew"->BleedLazyRow(Modifier,horizontalArrangement=Arrangement.spacedBy(18.dp),contentPadding=bleedPadding(4.dp,glowRoom(10.dp)),
                verticalAlignment=Alignment.Top) {
                items(directors,key={"dir|${it.name}"}) {p->PersonCard(p) {onPerson(p)}}
                if(directors.isNotEmpty() && cast.isNotEmpty())item(key="dir|line") {
                    Box(Modifier.padding(top=20.dp).width(1.dp).height(96.dp).background(Mute.copy(alpha=.5f)))
                }
                items(cast,key={"cast|${it.name}|${it.role}"}) {p->PersonCard(p) {onPerson(p)}}
            }
            "Trailer"->BleedLazyRow(Modifier,horizontalArrangement=Arrangement.spacedBy(16.dp),contentPadding=bleedPadding(4.dp,glowRoom(8.dp))) {
                items(trailers,key={"trailer:${it.first}"}) {(id,name)->TrailerCard(id,name) {playTrailer(id)}}
            }
            else->{
                val list=if(shown=="Collection")collection else similar
                BleedLazyRow(Modifier,horizontalArrangement=Arrangement.spacedBy(16.dp),contentPadding=bleedPadding(4.dp,glowRoom(8.dp))) {
                    items(list,key={"related:$shown:${it.mediaKey()}"}) {m->
                        val here=m.tmdbId!=null && m.tmdbId==current.tmdbId
                        Box {
                            WideCard(m,saved=false,width=248.dp) {if(!here)open(m)}
                            if(here)Text("Now viewing",fontSize=12.sp,color=Color.White,modifier=Modifier.align(Alignment.TopStart).padding(8.dp)
                                .background(Scrims.Strong,RoundedCornerShape(8.dp)).padding(horizontal=6.dp,vertical=2.dp))
                        }
                    }
                }
            }
        }
    }
}

/** #653: the trailer as a wide card with its YouTube picture; OK plays it. */
@Composable
private fun TrailerCard(id:String,name:String,onClick:()->Unit) {
    // #658: the same size as the More like this and Collection cards (248 wide, 16:9).
    Focusable(onClick=onClick,modifier=Modifier.width(248.dp).height(248.dp*9f/16f),radius=TvTokens.Shape.Card,container=PanelHi,outline=true,focusedScale=TvTokens.Focus.Card) {
        Box(Modifier.fillMaxSize()) {
            ArtworkImage("https://img.youtube.com/vi/$id/hqdefault.jpg","Trailer",Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.align(Alignment.Center).size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Scrims.Strong),contentAlignment=Alignment.Center) {
                androidx.compose.foundation.Image(Icons.Outlined.PlayArrow,null,colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(Color.White),modifier=Modifier.size(30.dp))
            }
            Text(name,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=14.sp,color=Color.White,fontWeight=FontWeight.SemiBold,modifier=Modifier.align(Alignment.BottomStart).padding(10.dp)
                .background(Scrims.Strong,RoundedCornerShape(8.dp)).padding(horizontal=8.dp,vertical=3.dp))
        }
    }
}

