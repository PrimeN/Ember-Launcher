package app.ember.tv

import app.ember.tv.ui.path

import app.ember.tv.ui.SettingsTab

import androidx.core.net.toUri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight

import app.ember.tv.data.launchInstalledApp
import app.ember.tv.ui.guardOpeningPress
import app.ember.tv.ui.sceneEnter
import app.ember.tv.ui.pageEnter
import app.ember.tv.ui.keptPage
import app.ember.tv.ui.pageFocusFence
import app.ember.tv.ui.MediaDialog
import app.ember.tv.ui.TvTokens

import app.ember.tv.ui.detailsFocusGroup
import app.ember.tv.ui.MenuActionRow
import app.ember.tv.ui.CompactActionMenu
import app.ember.tv.ui.AppManagement
import app.ember.tv.data.mediaKey
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.ember.tv.R

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import app.ember.tv.ui.noticeAnnouncement
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.tv.material3.Text
import app.ember.tv.data.LightNavigation
import app.ember.tv.data.AppEntry
import app.ember.tv.data.LocalLibrary
import app.ember.tv.data.Meta
import app.ember.tv.data.NavTabs
import app.ember.tv.data.Prefs
import app.ember.tv.player.PlayRequest
import app.ember.tv.player.PlayerApp
import app.ember.tv.streaming.Offer
import app.ember.tv.ui.AppsScreen
import app.ember.tv.ui.Chip
import app.ember.tv.ui.DetailsScreen
import app.ember.tv.ui.initialNavigationFocus
import app.ember.tv.ui.startupInput
import app.ember.tv.ui.EmberTheme
import app.ember.tv.ui.Ink
import app.ember.tv.ui.Mute
import app.ember.tv.ui.Panel
import app.ember.tv.ui.PanelHi
import app.ember.tv.ui.SettingsScreen
import app.ember.tv.ui.DiscoverScreen
import app.ember.tv.ui.LibraryScreen
import app.ember.tv.ui.SearchScreen
import app.ember.tv.ui.WatchlistScreen
import androidx.lifecycle.compose.currentStateAsState
import app.ember.tv.ui.sceneContent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import app.ember.tv.ui.AppMove
import app.ember.tv.ui.AppMoveSession

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun Root(
    vm: HomeViewModel, tab: String, onTab: (String) -> Unit,
    onLaunch: (AppEntry) -> Unit, onPlay: (PlayRequest) -> Unit,
    onPlayWith: (PlayRequest, String) -> Unit, onOpenOffer: (Offer) -> Unit,
    onPlayTrailer: (String) -> Unit,
    onPlayChannel: (List<app.ember.tv.iptv.Channel>, Int) -> Unit,
) {
    val navigation = remember(vm.profiles.profileId) { app.ember.tv.ui.NavigationFocus() }
    val reduced = app.ember.tv.ui.rememberReduceMotion()
    var titleActions by remember(vm.profiles.profileId) { mutableStateOf<Meta?>(null) }
    // Artwork belongs to the page (tab) that presented it, so the navigation glass and backdrop of
    // Live, Apps or Settings never keep the Home banner's picture.
    val noArtwork = remember { app.ember.tv.ui.ReadyArtwork(null, null) }
    var presentedArt by remember(vm.profiles.profileId) { mutableStateOf(tab to noArtwork) }
    val currentTab by rememberUpdatedState(tab)
    val backdropArt = presentedArt.second.takeIf { presentedArt.first == tab } ?: noArtwork
    val renderOptions = app.ember.tv.ui.rememberDeviceRenderOptions(vm.look.contentDensity, vm.look.navigationGlass, vm.look.artworkQuality,vm.look.devicePerformance,vm.look.customPerformance,app.ember.tv.ui.RuntimeBudgets.slowAuto).let {it.copy(glassMethod=vm.look.navigationGlassMethod)}
    // Card artwork reads this directly; set before the rows below are drawn.
    app.ember.tv.ui.Art.ultra = renderOptions.ultra
    val performanceContext=androidx.compose.ui.platform.LocalContext.current
    androidx.lifecycle.compose.LifecycleStartEffect(performanceContext,vm.look.devicePerformance) {
        val stop=if(vm.look.devicePerformance=="auto" && performanceContext is android.app.Activity)app.ember.tv.ui.RuntimeBudgets.observe(performanceContext) else ({})
        onStopOrDispose {stop()}
    }
    // Per page and profile: within a page the last glass sample stays until the next is ready (#40).
    val glassBitmap = app.ember.tv.ui.rememberGlassBitmap(backdropArt, renderOptions, Triple(navigation, tab, vm.profiles.profileId))
    val lifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val internet=app.ember.tv.ui.rememberLightInternet()
    DisposableEffect(performanceContext) {val stop=app.ember.tv.home.StartupEvents.watch(performanceContext);onDispose {stop()}}
    val startupPulse by app.ember.tv.home.StartupEvents.events.collectAsState()
    LaunchedEffect(internet,lifecycle) {if(internet && lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))vm.weather.refreshWeather()}
    LaunchedEffect(startupPulse,lifecycle,vm.apps.size,vm.profiles.profileId,vm.profiles.showProfilePicker,vm.pin.pinPrompt) {
        if(!lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) || vm.profiles.showProfilePicker || vm.pin.pinPrompt!=null)return@LaunchedEffect
        val event=app.ember.tv.home.StartupEvents.pending(performanceContext) ?: return@LaunchedEffect
        val config=vm.launcherExtras.options
        if(config.destination=="app" && vm.apps.isEmpty())return@LaunchedEffect
        app.ember.tv.home.StartupEvents.consume(performanceContext,event)
        // #465: back on Home after Ember updated itself.
        if(event.first=="update"){vm.showNotice("Ember updated to ${app.ember.tv.BuildConfig.VERSION_NAME}.");return@LaunchedEffect}
        if(!config.startup(event.first,vm.profiles.profile.kids))return@LaunchedEffect
        val owner=vm.profiles.profileId
        when(config.destination) {
            "app"->vm.apps.firstOrNull {it.pkg==config.target && vm.appAccess.canLaunch(it.pkg)}?.let(onLaunch)
                ?: vm.showNotice("The startup app is unavailable. Home remains available.")
            "input"->{val inputs=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){app.ember.tv.device.DeviceInputs.list(performanceContext,true)}
                if(owner==vm.profiles.profileId && inputs.any {it.id==config.target})app.ember.tv.device.DeviceInputs.open(performanceContext,config.target,true)}
            "last-input" -> {
                val id = app.ember.tv.device.DeviceInputs.lastSelected(performanceContext)
                val available = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    id != null && app.ember.tv.device.DeviceInputs.list(performanceContext).any { it.id == id && it.connected != false }
                }
                if (owner == vm.profiles.profileId && !vm.profiles.profile.kids) {
                    if (available && id != null) app.ember.tv.device.DeviceInputs.open(performanceContext, id)
                    else vm.showNotice("The last TV input is unavailable. Home remains available.")
                }
            }
            "presentation"->if(config.slides.isNotEmpty())app.ember.tv.home.PresentationActivity.start(performanceContext)
        }
    }

    val windowFocused = app.ember.tv.ui.rememberWindowFocused()
    LaunchedEffect(vm) {
        // Give composition/layout a frame to present cached content before automatic refresh.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        vm.onUiPresented()
    }
    LaunchedEffect(vm, lifecycle, windowFocused) {
        vm.onUiActive(windowFocused && lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    }
    LaunchedEffect(lifecycle, tab) {
        if (!lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) vm.explore.background()
        else if (tab == NavTabs.HOME) {
            vm.awaitUiPresentation()
            vm.explore.refreshHome { vm.sections.sectionOn(it) }
            vm.refreshWidgets()
        }
    }
    val interactive = windowFocused && lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
        !vm.quickPanel && !vm.profiles.showProfilePicker && !vm.profiles.showProfileMenu && vm.profiles.setupRequested==null &&
        vm.link == null && vm.pin.pinPrompt == null && vm.resumeAsk == null && vm.playing.chooser == null
    val startup=vm.startupPresentation
    val startupDialog=vm.profiles.showProfilePicker || vm.profiles.showProfileMenu || vm.profiles.setupRequested!=null ||
        vm.link!=null || vm.pin.pinPrompt!=null || vm.resumeAsk!=null || vm.playing.chooser!=null || vm.quickPanel
    LaunchedEffect(startup.stage,navigation.startup.established,windowFocused,lifecycle,startupDialog,tab,vm.details!=null) {
        if(windowFocused && lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
            (navigation.startup.established || app.ember.tv.ui.Ui.light || tab==NavTabs.SETTINGS || vm.details!=null || startupDialog))
            startup.controlsReady()
    }
    // Home never waits behind the startup curtain for more than a moment after its first frame (#33),
    // whatever the focus handoff is doing.
    LaunchedEffect(startup.frameShown) {
        if(startup.frameShown && !startup.ready) {kotlinx.coroutines.delay(app.ember.tv.state.StartupPresentation.MAX_CURTAIN_MS);startup.revealForInput()}
    }
    LaunchedEffect(vm.profiles.profileId,app.ember.tv.data.WatchedStore.version,lifecycle) {
        if(lifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))vm.reloadWatched()
    }
    androidx.compose.runtime.CompositionLocalProvider(
        app.ember.tv.ui.LocalInternetStatus provides internet,
        app.ember.tv.ui.LocalAppArtwork provides vm.personalHomes.current.artwork,
        app.ember.tv.ui.LocalNavigationFocus provides navigation,
        app.ember.tv.ui.LocalFocusProfile provides vm.profiles.profileId,
        app.ember.tv.ui.LocalTitleActions provides { titleActions = it },
        app.ember.tv.ui.LocalReduceMotion provides reduced,
        app.ember.tv.ui.LocalRenderOptions provides renderOptions,
        app.ember.tv.ui.LocalFolderArt provides vm.collections,
        // #919: Widen on focus and trailers in cards.
        app.ember.tv.ui.LocalCardTrailerSettings provides app.ember.tv.ui.CardExpandSettings(vm.look.posterExpand, vm.look.posterExpandSeconds, vm.look.cardTrailers, vm.look.cardTrailerSound),
        app.ember.tv.ui.LocalTileLabelsOff provides vm.look.tileLabelsOff,
        app.ember.tv.ui.LocalHeroArtworkMode provides vm.look.heroArtworkMode,
        app.ember.tv.ui.LocalGlassBitmap provides glassBitmap.bitmap,
        app.ember.tv.ui.LocalGlassPreblurred provides glassBitmap.preblurred,
        app.ember.tv.ui.LocalGlassOrigin provides glassBitmap.origin,
        app.ember.tv.ui.LocalBackdropArtwork provides backdropArt,
        app.ember.tv.ui.LocalArtworkPresented provides { presentedArt = currentTab to it },
        app.ember.tv.ui.LocalSceneInteractive provides interactive,
        app.ember.tv.ui.LocalSceneInteractiveState provides androidx.compose.runtime.rememberUpdatedState(interactive),
        app.ember.tv.ui.LocalWatchedUi provides app.ember.tv.ui.WatchedUi(vm.look.showWatchedBadges,vm.look.blurUnwatchedEpisodes,vm::isWatched,vm::isEpisodeWatched,ready=vm.watchedReady),
        app.ember.tv.ui.LocalCardFocusStyle provides vm.look.cardFocusStyle,
        app.ember.tv.ui.LocalRibbonKinds provides (if (vm.look.posterRibbons) vm.look.ribbonKinds else emptySet()),
        app.ember.tv.ui.LocalRibbonSash provides vm.look.ribbonSash,
        app.ember.tv.ui.LocalTitleFocusColours provides vm.look.titleFocusColours,
        app.ember.tv.ui.LocalAppFocusGlow provides vm.look.appFocusGlow,
        app.ember.tv.ui.LocalProfileMenu provides app.ember.tv.ui.ProfileMenuConfig(
            profiles = vm.profiles.all,
            actions = app.ember.tv.ui.profileMenuActions(vm.profiles.profile, NavTabs.LIBRARY in vm.visibleTabs),
            onOpenChanged = { vm.profiles.showProfileMenu = it },
            onSwitch = vm.profiles::switchProfile,
            onPicker = { vm.profiles.showProfilePicker = true },
            onAction = { action ->
                action.settings?.let(vm::openSettingsPage)
                action.page?.let { page ->
                    // Recheck at activation after a possible profile edit.
                    if (vm.profiles.personalOn && (page != NavTabs.LIBRARY || page in vm.visibleTabs)) {
                        vm.closeDetails()
                        vm.collections.closeFolder()
                        onTab(page)
                    }
                }
            },
        ),
    ) {
        val focusPresence = remember { app.ember.tv.ui.FocusPresence() }
        Box(Modifier.fillMaxSize().onFocusChanged { focusPresence.any = it.hasFocus }
            .then(if(!startup.ready)Modifier.clearAndSetSemantics {} else Modifier)) {
        androidx.compose.runtime.CompositionLocalProvider(app.ember.tv.ui.LocalFocusPresence provides focusPresence) {
        app.ember.tv.ui.FocusBackdropHost(vm,
            scope = listOf(vm.profiles.profile, tab, vm.collections.open?.first?.id, vm.collections.open?.second?.id, vm.serverBrowser.library?.ref),
            // Search and Live TV paint their own theme-coloured background (#120, #137), not the focused tile's.
            enabled = vm.details == null && tab != NavTabs.SEARCH && tab != NavTabs.LIVE,
            glow = app.ember.tv.data.FocusBackground.glowPage(vm.look.mediaFocusBackground, tab, vm.look.uiStyle == app.ember.tv.data.InterfaceStyles.LIGHT)) {
            // #560: a channel picked on a Home widget plays like one picked on the Live TV page.
            androidx.compose.runtime.LaunchedEffect(vm.playChannelRequest) {
                vm.playChannelRequest?.let { (list, index) -> vm.playChannelRequest = null; onPlayChannel(list, index) }
            }
            RootContent(vm, tab, onTab, onLaunch, onPlay, onPlayWith, onOpenOffer, onPlayTrailer, onPlayChannel)
        }
        }
        }
        app.ember.tv.ui.StartupCurtain(startup)
        titleActions?.let { selected -> app.ember.tv.ui.TitleActions(selected, vm) { titleActions = null } }
    }
}
@Composable
private fun RootContent(
    vm: HomeViewModel,
    tab: String,
    onTab: (String) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onPlay: (PlayRequest) -> Unit,
    onPlayWith: (PlayRequest, String) -> Unit,
    onOpenOffer: (Offer) -> Unit,
    onPlayTrailer: (String) -> Unit,
    onPlayChannel: (List<app.ember.tv.iptv.Channel>, Int) -> Unit,
) {
    val settingsLifecycle by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val settingsVisible=tab==NavTabs.SETTINGS || vm.quickPanel || vm.look.settingsDestination!=null || vm.homeFeatureAction?.startsWith("edit:")==true
    LaunchedEffect(vm.profiles.profile,settingsVisible,settingsLifecycle,vm.settingsAllowed) {
        if(!settingsVisible || !settingsLifecycle.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))vm.revokeSettingsAccess()
        if(settingsVisible && !vm.settingsAllowed) {
            vm.quickPanel=false;vm.look.settingsDestination=null
            if(vm.homeFeatureAction?.startsWith("edit:")==true)vm.homeFeatureAction=null
            if(tab==NavTabs.SETTINGS)onTab(NavTabs.HOME)
        }
    }
    LaunchedEffect(vm.look.settingsDestination) {
        vm.look.settingsDestination?.let { page ->
            vm.look.settingsDestination = null
            vm.look.settingsJump = page
            vm.quickPanel = false
            vm.closeDetails()
            vm.collections.closeFolder()
            onTab(NavTabs.SETTINGS)
        }
    }
    val discoveryInteractive = app.ember.tv.ui.LocalSceneInteractive.current
    LaunchedEffect(tab, vm.profiles.profileId, vm.explore.saved, vm.sections.layout, vm.watch.watchRegion, discoveryInteractive, vm.widgets.revision) {
        if (tab != NavTabs.DISCOVER || !discoveryInteractive) vm.explore.pause()
        if (tab == NavTabs.HOME && discoveryInteractive) { vm.explore.refreshHome { vm.sections.sectionOn(it) }; vm.refreshWidgets() }
    }
    val navigationContext = androidx.compose.ui.platform.LocalContext.current
    var options by remember { mutableStateOf<AppEntry?>(null) }
    var moving by remember { mutableStateOf<AppEntry?>(null) }
    LaunchedEffect(vm.apps, vm.profiles.profile, vm.look.uiStyle, vm.visibleTabs, options?.pkg, moving?.pkg) {
        if (options?.let { !vm.canManageHomeItem(it.pkg) } == true) options = null
        if (moving?.let { !vm.canManageHomeItem(it.pkg) } == true) moving = null
    }
    val launchApp:(AppEntry)->Unit={app->if(options==null && moving==null)onLaunch(app)}
    app.ember.tv.ui.HomeFeatureDialogs(vm,onLaunch)
    LaunchedEffect(vm.pendingAppLaunch) {vm.pendingAppLaunch?.let {vm.pendingAppLaunch=null;vm.quickPanel=false;onLaunch(it)}}
    var pageProfile by remember { mutableStateOf(vm.profiles.profileId) }
    LaunchedEffect(vm.profiles.profileId) {
        if (pageProfile != vm.profiles.profileId) {
            pageProfile = vm.profiles.profileId
            options = null
            moving = null
            AppMove.session = null
            vm.quickPanel = false
            onTab(NavTabs.HOME)
        }
    }

    // Always handle Back: on Android 11 and older, letting it through would close the launcher itself.
    // On Home itself, Back can start the screensaver or the clock (Settings › Home), unless quick return uses Back.
    val backContext = androidx.compose.ui.platform.LocalContext.current
    BackHandler {
        // #931: Back works in steps first: the row to its start, the page to its top, focus to the tab.
        if (app.ember.tv.ui.BackSteps.take()) return@BackHandler
        if (tab != NavTabs.HOME) onTab(NavTabs.HOME)
        else if (!vm.quickPanel && vm.pin.pinPrompt == null && app.ember.tv.player.QuickReturn.key(vm.playerSettings.playbackConfig) != "back")
            when (vm.launcherExtras.options.homeBack) {
                "screensaver" -> app.ember.tv.ui.QuickActions.screensaver(backContext)
                "clock" -> app.ember.tv.ui.QuickActions.screensaver(backContext, clockOnly = true)
            }
    }
    // Kept here so Home returns to the same place after a title screen closes.
    // #763 (after NuvioTVLauncher): rows half a screen above and below stay built, so the first move down from the
    // top doesn't build the whole next row in the frame the scroll starts.
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    val homeState = rememberLazyListState(cacheWindow = remember {
        androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(aheadFraction = .5f, behindFraction = .5f) })
    val pageState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    val d = vm.details
    val homeFocusRequest = vm.homeFocusRequest
    val homeNavigation = app.ember.tv.ui.LocalNavigationFocus.current!!
    val homeVisible = tab == NavTabs.HOME && d == null && vm.collections.open == null && discoveryInteractive
    val lightHome = app.ember.tv.ui.Ui.light
    LaunchedEffect(homeFocusRequest, homeVisible, lightHome, homeNavigation) {
        if (homeFocusRequest == null || !homeVisible) return@LaunchedEffect
        options = null
        moving = null
        AppMove.session = null
        homeNavigation.pendingContent = null
        // The system delivers Home before onResume. Wait for the visible Home layout to attach.
        withFrameNanos { }
        homeState.scrollToItem(0)
        val entry = if (lightHome) app.ember.tv.ui.LIGHT_ENTRY else app.ember.tv.ui.HERO_ENTRY
        app.ember.tv.ui.requestSettingsFocus(
            request = {
                homeNavigation.requestTarget(NavTabs.HOME, entry) ||
                    if (lightHome) homeNavigation.requestTarget(NavTabs.HOME, app.ember.tv.ui.LIGHT_TOP_ENTRY)
                    else homeNavigation.requestTab(app.ember.tv.ui.navigationTabForPage(NavTabs.HOME, vm.visibleTabs)) ||
                        homeNavigation.requestPage(NavTabs.HOME)
            },
            frame = { withFrameNanos { } },
            fallback = {},
        )
        if (vm.homeFocusRequest === homeFocusRequest) vm.homeFocusRequest = null
    }
    // #959
    if (vm.tuneUpOffer) app.ember.tv.ui.TuneUpOffer(start = { vm.tuneUpOffer = false; vm.tuneUpOpen = true }, later = { vm.tuneUpOffer = false })
    if (vm.tuneUpOpen) app.ember.tv.ui.TuneUpGuide { vm.tuneUpOpen = false }
    // #933: a genre's top titles; hidden under a title opened from it, and back after it.
    if (d == null) vm.genrePage?.let { key ->
        val tile = vm.genreShelf.firstOrNull { it.key == key }
        if (tile == null) LaunchedEffect(key) { vm.genrePage = null }
        else app.ember.tv.ui.GenrePage(tile, vm::isSaved, close = { vm.genrePage = null }, open = vm::openDetails)
    }
    if (d != null) {
        BackHandler { vm.backFromDetails() } // #921
        val navigation = app.ember.tv.ui.LocalNavigationFocus.current!!
        val detailsFocus = navigation.page("details")
        val mediaLayout = vm.look.mediaPageLayout
        val detailsListState = remember(d.meta.mediaKey(), mediaLayout) { androidx.compose.foundation.lazy.LazyListState() }
        val detailsDim by remember(detailsListState) { derivedStateOf {
            if (detailsListState.firstVisibleItemIndex > 0) 1f
            else (detailsListState.firstVisibleItemScrollOffset / 240f).coerceIn(0f, 1f)
        } }
        // #150: the theme's own night page colour, so the media page matches Home.
        val detailsBackground=if(mediaLayout == app.ember.tv.data.MediaPageLayouts.EMBER_X)app.ember.tv.ui.EmberXColors.Background
            else app.ember.tv.ui.emberColorScheme(vm.look.accent,false,app.ember.tv.ui.Ui.isOled).background
        // #695: the title's own colour, when Settings asks for it and the picture has a clear one.
        val artworkColor = app.ember.tv.ui.rememberLightPalette(d.meta.background ?: d.meta.poster, vm.look.accentFromArtwork,
            androidx.compose.ui.graphics.Color.Unspecified)
        val artworkAccent = remember(artworkColor, vm.look.accentFromArtwork) {
            if (vm.look.accentFromArtwork) app.ember.tv.ui.artworkAccent(artworkColor) else null }
        val baseScheme = app.ember.tv.ui.emberColorScheme(vm.look.accent,false,app.ember.tv.ui.Ui.isOled)
        DisposableEffect(artworkAccent) {
            app.ember.tv.ui.ArtworkAccentHolder.color = artworkAccent?.let { android.graphics.Color.argb(255,(it.red*255).toInt(),(it.green*255).toInt(),(it.blue*255).toInt()) }
            onDispose { app.ember.tv.ui.ArtworkAccentHolder.color = null }
        }
        androidx.compose.runtime.CompositionLocalProvider(app.ember.tv.ui.LocalArtworkAccent provides artworkAccent) {
        app.ember.tv.ui.MediaPageLayoutScope(mediaLayout) {
        MaterialTheme(typography = app.ember.tv.ui.EmberTypography, colorScheme =baseScheme.copy(primary=artworkAccent ?: baseScheme.primary,background=detailsBackground,
            surface=detailsBackground,onSurface=androidx.compose.ui.graphics.Color.White,onBackground=androidx.compose.ui.graphics.Color.White)) {
        Box(Modifier.fillMaxSize().background(detailsBackground)) {
            // #668: Ember fills the screen with the picture, then turns it to blurred glass as the page scrolls down.
            val heroPage = mediaLayout == app.ember.tv.data.MediaPageLayouts.MODERN
            if (heroPage) {
                app.ember.tv.ui.ModernBackdrop(d.meta,dim=0f,backgroundColor=detailsBackground,heightFraction=1f,fade=false,blur=detailsDim)
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0E0E14).copy(alpha=.58f*detailsDim)))
                // #694: the lower picture darkens to the very bottom edge behind the synopsis and buttons;
                // it gives way to the glass view's own dimming as you scroll down.
                Box(Modifier.fillMaxSize().alpha(1f-detailsDim).background(androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to androidx.compose.ui.graphics.Color.Transparent,.4f to androidx.compose.ui.graphics.Color.Transparent,
                    .75f to androidx.compose.ui.graphics.Color.Black.copy(alpha=.45f),1f to androidx.compose.ui.graphics.Color.Black.copy(alpha=.78f))))
            } else app.ember.tv.ui.ModernBackdrop(d.meta,dim=detailsDim,backgroundColor=detailsBackground,heightFraction=1f)
            app.ember.tv.ui.MediaPageRightFade(detailsBackground)
            Column(Modifier.fillMaxSize().sceneEnter("details:${d.meta.mediaKey()}")) {
                // #683: no on-screen Back; every remote has one.
                if(mediaLayout != app.ember.tv.data.MediaPageLayouts.MODERN)
                    Box(Modifier.fillMaxWidth().padding(start=TvTokens.Space.Page.dp,end=TvTokens.Space.Page.dp,top=12.dp,bottom=4.dp)) {
                        app.ember.tv.ui.EmberLogo(28.dp,
                            androidx.compose.ui.graphics.Color.White, Modifier.align(androidx.compose.ui.Alignment.CenterEnd))
                    }
                Box(Modifier.fillMaxWidth().weight(1f).detailsFocusGroup(detailsFocus,
                    restore={runCatching {navigation.preferred("details")?.requestFocus()==true}.getOrDefault(false)},
                    back={true})) {
                    androidx.compose.runtime.CompositionLocalProvider(app.ember.tv.ui.LocalFocusScene provides "details") {
                    LaunchedEffect(d.meta.id) { vm.loadMyRating(d.meta) }
                    DetailsScreen(
                        modifier = Modifier,
                        d = d,
                        onOpenPersonTitle = vm::openDetails,
                        onOpenFromPerson = vm::openFromPerson,
                        reopenPerson = vm.reopenPerson, onPersonReopened = { vm.reopenPerson = null },
                        filterPersonTitles = vm::filterPersonTitles,
                        unfinished = { vm.unfinished(it) },
                        personProfileKey = vm.profiles.profileId,
                        listState = detailsListState,
                        saved = vm.isSaved(d.meta),
                        isContinue = vm.isContinueItem(d.meta),
                        onToggleSaved = { vm.toggleWatchlist(d.meta) },
                        onRemoveContinue = {
                            vm.removeFromContinue(d.meta)
                            vm.closeDetails()
                        },
                        onSeason = vm::selectSeason,
                        onEpisode = vm::selectEpisode,
                        onMoreEpisodes = vm::moreServerEpisodes,
                        formatSource = vm.sourceFormat::formatSource,
                        hiddenReason = { vm.sourceFormat.sourceRules.reason(it) },
                        onEditSourceRules = { vm.openSettingsPage("HIDE_SOURCES") },
                        sourcePresets = vm.sourceFormat.sourcePresets.map { it.name },
                        activeSourcePreset = vm.sourceFormat.activePreset,
                        onSourcePreset = vm.sourceFormat::applyPreset,
                        sourceRules = vm.sourceFormat.sourceRules,
                        onSourceRules = vm.sourceFormat::updateSourceRules,
                        badgesFor = vm.sourceFormat::badgesFor,
                        hiddenBadgeCategories = vm.sourceFormat.activeBadgeCategoriesOff,
                        onPlayTrailer = onPlayTrailer,
                        ratingSources = if (vm.metadata.ratingsOn) vm.metadata.ratingSources.filter { it.id !in vm.metadata.ratingsOff } else emptyList(),
                        onPlay = { s -> vm.playRequest(s)?.let(onPlay) },
                        playButton = vm.playerSettings.playRules.enabled,
                        playbackLabel = vm.primaryPlaybackLabel,
                        watched = vm.detailsWatched,
                        onMarkWatched = vm::markWatched,
                        onMarkEpisodes = { ep, earlier -> vm.markEpisodes(ep, earlier) },
                        hasAddons = vm.addons.isNotEmpty(),
                        onRetrySources = vm.title::retrySources,
                        best = remember(d.streams,d.serverStreams,vm.playerSettings.playRules,vm.sourceFormat.sourceRules) {vm.playerSettings.bestSource(d)},
                        bestReason = remember(d.streams,d.serverStreams,d.loadingStreams,vm.playerSettings.playRules) {
                            if (d.loadingStreams) null else app.ember.tv.data.PlayPicker.reason(d.streams, d.serverStreams, vm.playerSettings.rulesFor(d))
                        },
                        onPlayWith = { s ->
                            val req = vm.playRequest(s) ?: return@DetailsScreen
                            // Torrent sources can only go to a torrent app, so there is nothing to choose.
                            if (s.isDirect) vm.playing.askPlayer(req) else onPlay(req)
                        },
                        offers = d.offers.filter { vm.watch.offerEnabled(it) } + d.addonLinks,
                        offersCredit = vm.watch.offersCredit,
                        onOpenOffer = onOpenOffer,
                        offerInstalled = { vm.watch.offerPackages(it).first != null },
                        autoLoad = vm.collections.autoPage,
                        canRate = vm.canRate(d.meta),
                        myRating = vm.myRating?.takeIf { it.first == d.meta.id }?.second,
                        onRate = { vm.rateTitle(d.meta, it) },
                    )
                    }
                }
            }
        }
        } } }
    } else if (vm.collections.open != null) {
        // A Collection folder; its titles open the title screen above, and Back returns here.
        androidx.compose.runtime.CompositionLocalProvider(app.ember.tv.ui.LocalMediaFocusKind provides app.ember.tv.ui.FocusTileKind.COLLECTION) {
          app.ember.tv.ui.ArtworkPageContent {
            app.ember.tv.ui.FolderScreen(vm, onOpenTitle = vm::openDetails)
          }
        }
    } else {
      // Keeps the rows' sideways scroll (and other saved state) while a title screen is open, so the
      // card it was opened from is still there to take focus back.
      pageState.SaveableStateProvider("main") {
        val tabs = vm.visibleTabs
        val current = app.ember.tv.ui.resolveNavigationPage(tab,tabs,vm.profiles.personalOn)
        var lastScene by remember { mutableStateOf(current) }
        val currentTabIndex = tabs.indexOf(current)
        val previousTabIndex = tabs.indexOf(lastScene)
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        val pageDirection = if (currentTabIndex < 0 || previousTabIndex < 0) 0
            else currentTabIndex.compareTo(previousTabIndex) * if (rtl) -1 else 1
        androidx.compose.runtime.SideEffect { lastScene = current }
        LaunchedEffect(current) {
            when (current) {
                NavTabs.DISCOVER -> Unit // Discover owns section visibility and starts only its visible section.
                NavTabs.LIBRARY -> {
                    vm.openLibrary()
                    vm.openMedia()
                }
            }
        }
        // Modern look: the featured title's artwork fills the top of Home, behind the menu. Further
        // down the page it follows the focused card, dimmed.
        // The banner remembers which title it shows, not a position: when the rows refresh and the
        // banner's list changes order, the same title (and its loaded picture) stays on screen.
        val returnFocus = app.ember.tv.ui.FocusMemory.state
        val profileId = vm.profiles.profileId
        val returnOrigin by remember(profileId, current) { androidx.compose.runtime.derivedStateOf { returnFocus.returningTo(profileId, current) } }
        var heroKey by androidx.compose.runtime.saveable.rememberSaveable(profileId) { mutableStateOf<String?>(null) }
        LaunchedEffect(returnOrigin) {
            val origin = returnOrigin
            if (origin?.row == "hero") heroKey = origin.item
        }
        val heroIndex = vm.heroItems.indexOfFirst { it.mediaKey() == heroKey }.coerceAtLeast(0)
        var ambient by remember(vm.profiles.profile) { mutableStateOf<Meta?>(null) }
        var presentedHero by remember(vm.profiles.profile) { mutableStateOf<Meta?>(null) }
        var pendingAmbient by remember(vm.profiles.profile) { mutableStateOf<Meta?>(null) }
        // #429: a Continue watching card you stay on has its sources looked up before you open it.
        LaunchedEffect(pendingAmbient) {
            val m = pendingAmbient ?: return@LaunchedEffect
            delay(600)
            if (vm.isContinueItem(m)) vm.warmSources(m)
        }
        LaunchedEffect(pendingAmbient, homeState) {
            if (pendingAmbient != null) {
                delay(180)
                snapshotFlow { homeState.isScrollInProgress }.first { !it }
            }
            ambient = pendingAmbient
        }
        val light = app.ember.tv.ui.Ui.light
        LaunchedEffect(current) {
            if (app.ember.tv.ui.ScrollTiming.recording.value) app.ember.tv.ui.ScrollTiming.event("tab $current")
        }
        // Floating Settings opens as a panel over the current page instead of switching to it.
        val tabClick: (String) -> Unit = { id ->
            when {
                vm.homeFocusRequest != null -> Unit
                id == NavTabs.SCREENSAVER -> app.ember.tv.ui.QuickActions.screensaver(navigationContext)
                id == NavTabs.QUICK -> vm.openSettingsGuarded {vm.quickPanel = true}
                id == NavTabs.SETTINGS -> vm.openSettingsGuarded { onTab(id) }
                else -> onTab(id)
            }
        }
        val navigation = app.ember.tv.ui.LocalNavigationFocus.current!!
        val searchTabFocus = navigation.tab(NavTabs.SEARCH)
        val enterPage = navigation.pendingContent
        LaunchedEffect(enterPage, current, discoveryInteractive, homeFocusRequest) {
            if (enterPage == null) return@LaunchedEffect
            if (homeFocusRequest != null || enterPage != current || !discoveryInteractive) {
                navigation.pendingContent = null
                return@LaunchedEffect
            }
            app.ember.tv.ui.requestSettingsFocus(
                request = { navigation.requestContent(current) },
                frame = { withFrameNanos { } },
                fallback = {},
            )
            if (navigation.pendingContent == enterPage) navigation.pendingContent = null
        }
        // Start-up and TV wake (#103): the window can come back with nothing focused. Android then
        // spends the first D-pad press giving the view focus, and the next one searches from nowhere
        // and lands on the top-left tab (Search). Put focus on the page's default target instead.
        var contentHasFocus by remember { mutableStateOf(false) }
        // #931: Back's page steps: Home scrolled down goes back to the top (and the hero); then focus in
        // a page goes up to its tab. After that, Back does what it always did.
        val backPage by androidx.compose.runtime.rememberUpdatedState(current)
        val backTab by androidx.compose.runtime.rememberUpdatedState(app.ember.tv.ui.navigationTabForPage(current, tabs))
        val backLight by androidx.compose.runtime.rememberUpdatedState(light)
        val backFocus by androidx.compose.runtime.rememberUpdatedState(contentHasFocus)
        androidx.compose.runtime.SideEffect { navigation.activeTab = backTab }
        DisposableEffect(navigation, homeState) {
            app.ember.tv.ui.BackSteps.page = {
                when {
                    backLight || backPage == NavTabs.SETTINGS -> false
                    backPage == NavTabs.HOME && backFocus && (homeState.firstVisibleItemIndex > 0 || homeState.firstVisibleItemScrollOffset > 0) -> {
                        vm.homeFocusRequest = Any(); true
                    }
                    backFocus -> navigation.requestTab(backTab)
                    else -> false
                }
            }
            onDispose { app.ember.tv.ui.BackSteps.page = null }
        }
        val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
        val rootView = androidx.compose.ui.platform.LocalView.current
        val focusPage by androidx.compose.runtime.rememberUpdatedState(current)
        // #130: the same recovery when the focused item disappeared (removed, cleared) and nothing
        // nearer took focus back: rows, grids and settings sections try first, within two frames.
        val presence = app.ember.tv.ui.LocalFocusPresence.current
        val anythingFocused = presence?.any ?: contentHasFocus
        LaunchedEffect(windowFocused, anythingFocused, returnOrigin, homeFocusRequest, enterPage) {
            if (!windowFocused || anythingFocused || returnOrigin != null || homeFocusRequest != null || enterPage != null)
                return@LaunchedEffect
            repeat(3) { androidx.compose.runtime.withFrameNanos { } }
            if (contentHasFocus || presence?.any == true) return@LaunchedEffect
            if (!rootView.hasFocus()) rootView.requestFocus()
            val page = focusPage
            // In order: Home's last card, the page's tab, the page's last target, the page itself
            // (Settings has no tab). A target that was removed fails and the next one is tried.
            val targets = listOfNotNull(
                if (page == NavTabs.HOME) navigation.preferred(NavTabs.HOME) else null,
                navigation.tab(app.ember.tv.ui.navigationTabForPage(page, tabs)).takeIf { !light },
                navigation.preferred(page).takeIf { !light && page != NavTabs.HOME },
                navigation.page(page).takeIf { !light })
            targets.firstOrNull { runCatching { it.requestFocus() }.getOrDefault(false) }
        }
        val artworkRevision by app.ember.tv.data.ArtworkCaches.revision.collectAsState()
        val homePanel = remember(vm.profiles.profileId, artworkRevision) { app.ember.tv.ui.HomePanelBackdrop() }
        val pageBackdrop = remember(current, vm.profiles.profileId) { app.ember.tv.ui.PageBackdropState() }
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            if (key.action == android.view.KeyEvent.ACTION_DOWN && key.repeatCount == 0 &&
                key.keyCode in android.view.KeyEvent.KEYCODE_DPAD_UP..android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                returnFocus.clear()
                navigation.pendingContent = null
            }
            false
        }.onFocusChanged { contentHasFocus = it.hasFocus }.initialNavigationFocus(navigation,
            app.ember.tv.ui.navigationTabForPage(current,tabs),
            enabled=discoveryInteractive && homeFocusRequest == null,available=!light && current!=NavTabs.SETTINGS)) {
          app.ember.tv.ui.PageBackdropHost(pageBackdrop) {
            if (light && current == NavTabs.HOME) {
                app.ember.tv.ui.LightHome(vm, homeState, tabs, tabClick, onOpenTitle = vm::openDetails, onLaunch = launchApp, onAppOptions = { options = it })
            } else {
            if (current == NavTabs.HOME) {
                val hero = vm.heroItems
                val atTop by remember { derivedStateOf {
                    homeState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }?.let {
                        app.ember.tv.ui.HeroLayout.visibleFraction(it.offset, it.size, homeState.layoutInfo.viewportStartOffset, homeState.layoutInfo.viewportEndOffset) >= 0.5f
                    } == true
                } }
                val heroMeta = if (vm.heroOn) hero.getOrNull(heroIndex) else null
                // #703: with Home's details panel on, the rows sit on the plain page instead of a second copy of the artwork.
                val shown = if (atTop) heroMeta ?: ambient else if (vm.look.homeDetailsPanel) null else ambient
                // #708: Home's details panel artwork, from the top of the screen (under the menu) to the panel's bottom.
                if (!atTop && homePanel.subject != null) key(homePanel) {
                    app.ember.tv.ui.HomePanelArt(homePanel, Modifier.fillMaxWidth()
                        .height(with(androidx.compose.ui.platform.LocalDensity.current) { homePanel.bottomPx.toDp() }))
                }
                else if (app.ember.tv.ui.LocalFocusBackdrop.current?.tile == null &&
                    app.ember.tv.data.FocusBackground.idleArtwork(atTop && vm.heroOn, vm.look.mediaFocusBackground))
                    app.ember.tv.ui.ModernBackdrop(shown, dim = if (atTop && vm.heroOn) 0f else 0.55f, heightFraction = if(app.ember.tv.ui.Ui.emberX)1f else app.ember.tv.data.HeroBanner.BACKDROP_FRACTION, shade = if (atTop && vm.heroOn) .82f else 1f, onPresented = { presentedHero = it })
            }
            if (current == NavTabs.SEARCH || current == NavTabs.LIVE) app.ember.tv.ui.SearchBackdrop()
        // #873, #893: on Home the top bar scrolls away with the page, as far as the page has moved from its top.
        val homeBarScroll: (() -> Float)? = if (current == NavTabs.HOME && !light) ({
            if (homeState.firstVisibleItemIndex > 0) Float.MAX_VALUE else homeState.firstVisibleItemScrollOffset.toFloat()
        }) else null
        androidx.compose.runtime.SideEffect { app.ember.tv.ui.NotificationDot.on = vm.launcherExtras.options.notifications && !vm.profiles.profile.kids }
        app.ember.tv.ui.LauncherNavbarFrame(vm.look.navbarStyle,vm.look.uiStyle,vm.look.menuPosition,tabs,current,
            vm.weather.weatherText,vm.profiles.profile,tabClick,{vm.profiles.showProfilePicker=true},scrolled=homeBarScroll) { side ->
            Box(Modifier.fillMaxSize().pageEnter(current, direction = pageDirection).sceneContent(current, app.ember.tv.ui.navigationTabForPage(current, tabs), side, enabled = !light)) {
                app.ember.tv.ui.ArtworkPageContent {
                // #891: the last few pages opened stay built, parked out of sight, so going back to one is instant
                // instead of rebuilding it. Parked pages stay measured, but they are not placed or focused.
                val recentPages = remember { ArrayDeque<String>() }
                recentPages.remove(current); recentPages.addFirst(current)
                val keptPages = if (app.ember.tv.ui.RuntimeBudgets.pressured) 1 else
                    app.ember.tv.ui.LocalRenderOptions.current.keptPages
                while (recentPages.size > keptPages) recentPages.removeLast()
                val interactiveHere = app.ember.tv.ui.LocalSceneInteractive.current
                // #945: a kept page whose tab focus rests on is drawn, unseen, before it opens.
                val warm = navigation.focusedTab?.takeIf { it != current && it in recentPages && !light }
                recentPages.toList().forEach { page -> key(page) {
                val active = page == current
                Box(Modifier.keptPage(active, warm = page == warm).pageFocusFence(active) { navigation.content(current).requestFocus() }) { // #931
                pageState.SaveableStateProvider("page:$page") {
                androidx.compose.runtime.CompositionLocalProvider(app.ember.tv.ui.LocalFocusScene provides page,
                    app.ember.tv.ui.LocalSceneInteractive provides (interactiveHere && active),
                    app.ember.tv.ui.LocalSceneInteractiveState provides androidx.compose.runtime.rememberUpdatedState(interactiveHere && active),
                    app.ember.tv.ui.LocalPageBackdrop provides pageBackdrop.takeIf { active }) {
                when (page) {
                    NavTabs.HOME -> {
                        app.ember.tv.ui.ModernHome(
                            vm, homeState, heroIndex, onHeroIndex = { heroKey = vm.heroItems.getOrNull(it)?.mediaKey() }, onAmbient = { pendingAmbient = it },
                            onOpenTitle = vm::openDetails, onLaunch = launchApp, onAppOptions = { options = it },
                            onList = { onTab(it) },
                            onSeeAll = { r -> if (vm.seeAll(r)) onTab(NavTabs.DISCOVER) },
                            interactive = options == null && moving == null,
                            presentedHero = presentedHero, panelBackdrop = homePanel,
                        )
                    }
                    NavTabs.WATCHLIST, NavTabs.PROGRESS, NavTabs.RECENT -> app.ember.tv.ui.ListScreen(vm, page, onOpen = vm::openDetails)
                    NavTabs.LIVE -> app.ember.tv.ui.IptvLiveScreen(vm, onOpen = vm::openDetails, onPlayChannel = onPlayChannel)
                    NavTabs.DISCOVER -> DiscoverScreen(vm, onOpen = vm::openDetails)
                    NavTabs.LIBRARY -> LibraryScreen(vm, onOpen = vm::openDetails)
                    NavTabs.APPS -> AppsScreen(vm, onLaunch = launchApp, onAppOptions = { options = it })
                    NavTabs.SEARCH -> if (light) app.ember.tv.ui.LightSearchScreen(vm, launchApp, onAppOptions = { options = it })
                        else SearchScreen(vm, onOpen = vm::openDetails, onLaunch = launchApp, onAppOptions = { options = it },
                            autoFocus = false, navigationUp = searchTabFocus.takeIf { !side })
                    else -> SettingsScreen(vm)
                }
                } } } } }
                }
            }
        }
            }
          }
        }
      }
        // Let both lists place the originating card before the page recovery target takes over.
        val focusReturn = app.ember.tv.ui.FocusMemory.state
        LaunchedEffect(focusReturn.returning, focusReturn.item, focusReturn.target) {
            if (focusReturn.returning) {
                delay(1500)
                focusReturn.clear()
            }
        }
    }

    val returnTo = vm.lastPlay?.takeIf { vm.returnReady && vm.playerSettings.playbackConfig.quickReturn }
    if (vm.quickPanel) app.ember.tv.ui.QuickPanel(vm, onClose = { vm.quickPanel = false },
        onReturn = returnTo?.let { last -> last.request.title to { vm.returnHint = false; onPlayWith(app.ember.tv.player.QuickReturn.request(last), last.target) } },
        onSettings = { vm.openSettingsGuarded { vm.closeDetails(); vm.collections.closeFolder(); onTab(NavTabs.SETTINGS) } })
    if (vm.profiles.showProfilePicker) app.ember.tv.ui.ProfilePicker(vm) {
        // "Profile settings" opens the full Settings straight at Profiles.
        vm.profiles.showProfilePicker = false
        vm.openSettingsGuarded {
            vm.look.settingsJump = "PROFILES"
            vm.closeDetails()
            vm.collections.closeFolder()
            onTab(NavTabs.SETTINGS)
        }
    }

    vm.profiles.setupRequested?.let {id->
        vm.profiles.all.firstOrNull {it.id==id}?.let {profile->
            app.ember.tv.ui.KidsSetupDialog(vm,profile,close={vm.profiles.setupRequested=null},onReady=vm.profiles::switchProfile)
        }
    }
    vm.link?.let { LinkDialog(it, onCancel = vm::cancelLink) }
    vm.playing.chooser?.let { req ->
        PlayerChooserDialog(
            players = vm.playing.players,
            onPick = { target ->
                vm.playing.dismissChooser()
                onPlayWith(req, target)
            },
            onCancel = vm.playing::dismissChooser,
        )
    }

    vm.pin.pinPrompt?.let { (reason, _) ->
        app.ember.tv.ui.PinPad(reason, onDone = { vm.pin.enterPin(it) }, onCancel = { vm.pin.pinPrompt = null }, vm = vm)
    }

    vm.resumeAsk?.let { (req, label) ->
        ResumeDialog(
            label = label,
            onResume = {
                vm.resumeAsk = null
                onPlayWith(req.copy(resumeDecided = true), Prefs.PLAYER_BUILTIN)
            },
            onStartOver = {
                vm.resumeAsk = null
                onPlayWith(req.copy(resumeDecided = true, startOver = true), Prefs.PLAYER_BUILTIN)
            },
            onCancel = { vm.resumeAsk = null },
        )
    }

    vm.notice?.let { msg ->
        val undo = vm.localUndo?.takeIf { it.profile == vm.profiles.profileId && it.message == msg }
        var undoFocused by remember(undo?.id) { mutableStateOf(false) }
        val accessibility = androidx.compose.ui.platform.LocalAccessibilityManager.current
        LaunchedEffect(msg, undo?.id, undoFocused, accessibility) {
            if (undoFocused) return@LaunchedEffect
            val base = if (undo != null) 8000L else 3500L
            delay(accessibility?.calculateRecommendedTimeoutMillis(base, containsText = true, containsControls = undo != null) ?: base)
            vm.clearNotice()
        }
        Box(Modifier.fillMaxSize().padding(bottom = 28.dp), contentAlignment = Alignment.BottomCenter) {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                msg,
                fontSize = 15.sp,
                modifier = Modifier
                    .background(PanelHi, RoundedCornerShape(12.dp))
                    .noticeAnnouncement()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )
            if (undo != null) Chip("Undo", modifier = Modifier.onFocusChanged { undoFocused = it.isFocused }) { vm.undoLocalChange() }
            }
        }
    }
    options?.takeIf { vm.canManageHomeItem(it.pkg) }?.let { app -> AppOptionsDialog(app, app.pkg in vm.hidden, vm, onMove = {
        options = null
        // #456: the app jiggles where it is and moves with the arrows; where it isn't on screen
        // (or the Apps page is sorted or searched), the mover dialog opens instead.
        AppMove.session = AppMoveSession(app, save = { vm.setAppOrder(it) }) { placed -> if (placed) vm.showNotice("App order saved.") }
    }) { options = null } }
    AppMove.session?.let { session ->
        LaunchedEffect(session) {
            delay(400)
            if (AppMove.session === session && !session.attached) {
                AppMove.session = null
                moving = session.app
            }
        }
    }
    moving?.takeIf { vm.canManageHomeItem(it.pkg) }?.let { movedApp -> app.ember.tv.ui.AppMoveDialog(movedApp, vm) { moving = null } }
}
