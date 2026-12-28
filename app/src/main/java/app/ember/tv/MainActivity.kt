package app.ember.tv

import app.ember.tv.ui.LauncherNotice

import androidx.core.net.toUri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight

import app.ember.tv.data.launchInstalledApp
import app.ember.tv.ui.guardOpeningPress
import app.ember.tv.ui.sceneEnter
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** Everything (layout and text) at 95% of the TV's own size, before Settings > Appearance sizes. */
private const val BASE_SCALE = 0.95f

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels()
    private var tab by mutableStateOf(NavTabs.HOME)

    /** #442: this start went to the recovery page instead; nothing of Home was set up. */
    private var recovering = false
    /** #448: Home counts as started once it has drawn something; a Home still black after 30 s opens recovery. */
    private var blackSince = 0L
    private val settled = object : Runnable {
        override fun run() {
            if (!app.ember.tv.data.StartupGuard.homeStarting || isFinishing) return
            screenIsBlack { black ->
                val now = android.os.SystemClock.elapsedRealtime()
                when {
                    black == false -> app.ember.tv.data.StartupGuard.healthy(this@MainActivity)
                    black == true && blackSince == 0L -> { blackSince = now; window.decorView.postDelayed(this, app.ember.tv.data.StartupGuard.RECHECK_MS) }
                    black == true && now - blackSince >= app.ember.tv.data.StartupGuard.BLACK_MS -> openRecovery()
                    black == true -> window.decorView.postDelayed(this, app.ember.tv.data.StartupGuard.RECHECK_MS)
                    // The screen couldn't be read (an older TV, a secure surface): fall back to time on screen.
                    else -> app.ember.tv.data.StartupGuard.healthy(this@MainActivity)
                }
            }
        }
    }

    /** A 64×36 copy of this window, checked for an all-black screen; null when it can't be read. */
    private fun screenIsBlack(result: (Boolean?) -> Unit) {
        val view = window?.decorView
        if (view == null || view.width == 0 || view.height == 0) { result(null); return }
        val bitmap = runCatching { android.graphics.Bitmap.createBitmap(64, 36, android.graphics.Bitmap.Config.ARGB_8888) }.getOrNull() ?: run { result(null); return }
        runCatching {
            android.view.PixelCopy.request(window, bitmap, { code ->
                if (code != android.view.PixelCopy.SUCCESS) { result(null); return@request }
                val pixels = IntArray(64 * 36).also { bitmap.getPixels(it, 0, 64, 0, 0, 64, 36) }
                result(app.ember.tv.data.StartupGuard.looksBlack(pixels))
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        }.onFailure { result(null) }
    }

    /** #448: the recovery page, opened by the remote sequence or by a Home that stayed black. */
    private fun openRecovery() {
        runCatching { startActivity(app.ember.tv.data.StartupGuard.recoveryIntent(this)) }
    }
    private val recentKeys = ArrayDeque<Int>()

    /** #448: opening an app or a video from Home shows Home works, however soon it happens. */
    private fun startedWell() { if (app.ember.tv.data.StartupGuard.homeStarting) app.ember.tv.data.StartupGuard.healthy(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { st -> st.getString(STATE_EXTERNAL_KEY)?.let { externalPlayKey = it to st.getString(STATE_EXTERNAL_PROFILE) } }
        // Resume positions older than Settings › Player › Resume allows are let go of.
        val ctx = applicationContext
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.delay(15_000)
            runCatching { app.ember.tv.player.PositionStore.prune(ctx, app.ember.tv.data.Prefs(ctx).resumeKeepDays) }
        }
        // #442: after three failed starts in a row, the recovery page opens instead of Home.
        if (app.ember.tv.data.StartupGuard.needsRecovery(this)) {
            recovering = true
            runCatching { startActivity(app.ember.tv.data.StartupGuard.recoveryIntent(this)) }
            finish()
            return
        }
        app.ember.tv.data.StartupGuard.begin(this)
        app.ember.tv.ui.StartupHeroFocus.begin()
        // Remote sounds for every screen in this window (the activity's own dispatchKeyEvent is a
        // restricted androidx API); menus in their own windows are handled by TvDialog.
        val keys = window.callback
        window.callback = object : android.view.Window.Callback by keys {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN && app.ember.tv.ui.ScrollTiming.recording.value)
                    app.ember.tv.ui.ScrollTiming.event("key ${KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")}" +
                        (if (event.repeatCount > 0) " (held)" else ""))
                // #757: held-arrow repeats the screen can't follow are dropped, so focus doesn't jump.
                if (app.ember.tv.ui.RepeatThrottle.drop(event.keyCode, event.action, event.repeatCount, event.eventTime, android.os.SystemClock.uptimeMillis(), event.downTime)) {
                    if (app.ember.tv.ui.ScrollTiming.recording.value) app.ember.tv.ui.ScrollTiming.event("  held key skipped (screen still moving)")
                    return true
                }
                app.ember.tv.ui.HeldArrow.onKey(event)
                app.ember.tv.ui.Glint.onKey(event) // #759: the side the glint enters from
                // A key pressed while Home loads keeps your own focus (#100).
                if (event.action == KeyEvent.ACTION_DOWN) app.ember.tv.ui.StartupHeroFocus.keyPressed()
                // #448: Up Up Down Down Left Right Left Right opens the recovery page, even when Home draws nothing.
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    recentKeys.addLast(event.keyCode); while (recentKeys.size > app.ember.tv.data.StartupGuard.SECRET.size) recentKeys.removeFirst()
                    if (app.ember.tv.data.StartupGuard.secretEntered(recentKeys.toList())) { recentKeys.clear(); openRecovery() }
                }
                if(event.action==KeyEvent.ACTION_DOWN)when(event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        vm.startupPresentation.revealForInput()
                    }
                }
                if (backTwice(event)) return true
                // #931: an OK release whose press happened elsewhere (in a dialog that closed on it, say)
                // doesn't act here, so one press never opens or chooses twice.
                if (okReleaseWithoutPress(event)) return true
                val handled = keys.dispatchKeyEvent(event)
                // #931: the move click plays only when something moved; a softer one while held.
                app.ember.tv.ui.RemoteSounds.onKey(this@MainActivity, event, moved = handled)
                // #931: an arrow that couldn't move focus nudges the focused item that way.
                if (!handled && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) nudgeFor(event.keyCode)
                return handled
            }
        }
        // #931: presses kept while a row caught up are played once it has, one per frame.
        app.ember.tv.ui.RepeatThrottle.onPending = { playPendingSoon() }
        app.ember.tv.ui.RepeatThrottle.fastSideways = vm.prefs.fastSideways // #757
        app.ember.tv.ui.Glint.style = app.ember.tv.ui.Glint.normalize(vm.prefs.glint) // #759
        openVoiceSearch(intent) // #724: a cold start from the mic button
        setContent {
            // Interface and text size (Settings > Appearance): scales dp and sp for the whole app.
            val base = androidx.compose.ui.platform.LocalDensity.current
            val ui = app.ember.tv.ui.UiSizes.screen(vm.look.uiSize)
            val text = app.ember.tv.ui.UiSizes.text(vm.look.textSize)
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * ui * BASE_SCALE, base.fontScale * text),
                app.ember.tv.ui.LocalReadablePanelText provides vm.look.readablePanelText,
            ) {
            EmberTheme(vm.look.accent, vm.look.uiStyle) {
                // A tv-material Surface sets the text colour for everything inside it, dialogs included.
                // Without it, plain Text falls back to black on the dark background.
                Surface(
                    modifier = Modifier.fillMaxSize().startupInput(vm.startupPresentation).onPreviewKeyEvent { event ->
                        if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {vm.onUiInteraction();app.ember.tv.ui.RuntimeBudgets.input()}
                        false // Observe input without consuming or redirecting the remote event.
                    },
                    colors = SurfaceDefaults.colors(containerColor = Ink, contentColor = MaterialTheme.colorScheme.onSurface),
                ) {
                    // Screen margins (Settings > Appearance) for projectors and TVs that crop the edges.
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                        val m = app.ember.tv.data.ScreenMargins.fraction(vm.look.screenMargin)
                        // #755: no screen description when only Ember's own (or a launcher's) service is listening.
                        val quiet by app.ember.tv.ui.rememberQuietSemantics()
                        Box(Modifier.fillMaxSize().padding(horizontal = maxWidth * m, vertical = maxHeight * m)
                            .then(if (quiet) Modifier.clearAndSetSemantics {} else Modifier)) {
                            Root(vm, tab, onTab = { tab = it }, onLaunch = ::launchApp, onPlay = ::play, onPlayWith = ::playWith, onOpenOffer = ::openOffer, onPlayTrailer = ::playTrailer, onPlayChannel = ::playChannel)
                            if (vm.returnHint) vm.lastPlay?.let { app.ember.tv.ui.ReturnHint(it.request.title, app.ember.tv.player.QuickReturn.prompt(app.ember.tv.player.QuickReturn.key(vm.playerSettings.playbackConfig))) }
                        }
                    }
                }
            }
            }
        }
    }

    private var askedProfile = false

    // #241: what the phone remote can do on this screen.
    private val remoteScreen = object : app.ember.tv.remote.RemoteBridge.Screen {
        override fun play(request: PlayRequest) { this@MainActivity.play(request) }
        override fun playWith(request: PlayRequest, target: String) { this@MainActivity.playWith(request, target) }
        override fun search(query: String) { vm.closeDetails(); tab = NavTabs.SEARCH; vm.search.setQuery(query, immediate = true) }
        override fun home() { vm.closeDetails(); tab = NavTabs.HOME }
    }

    /** #724: the remote's mic button, caught by the Home button service, opens Search and listens. */
    private fun openVoiceSearch(intent: Intent?): Boolean {
        if (intent?.action != ACTION_VOICE_SEARCH) return false
        // Home is exported for the system; only Ember's own Home button service may start a voice search.
        if (runCatching { intent.getStringExtra(EXTRA_VOICE_TOKEN) }.getOrNull() != voiceToken) return false
        // #737: Google already heard it: search without showing Search; one clear match opens its page directly,
        // and Search shows only when Ember isn't sure. Nothing heard: Search listens itself.
        val said = intent.getStringExtra(EXTRA_HEARD)?.takeIf { it.isNotBlank() }
        // #744: with the Search tab hidden, only a clear match can open (its page needs no Search tab).
        val searchShown = NavTabs.SEARCH in vm.visibleTabs
        if (said == null && !searchShown) return false
        vm.closeDetails()
        vm.collections.closeFolder()
        vm.quickPanel = false
        heardJob?.cancel()
        if (said == null) { tab = NavTabs.SEARCH; vm.search.requestVoice(); return true }
        heardJob = lifecycleScope.launch {
            val query = app.ember.tv.ui.VoiceMatch.query(said)
            val profile = vm.profiles.profileId
            val startingTab = tab
            vm.submitSearch(query)
            val request = app.ember.tv.ui.VoiceMatch.Request(said, vm.search.generation, profile)
            val match = app.ember.tv.ui.VoiceMatch.awaitMatch(request, vm.search) { vm.profiles.profileId }
            if (!request.isCurrent(vm.search, vm.profiles.profileId) || vm.details != null || tab != startingTab) return@launch
            if (match != null) vm.openDetails(match) else if (searchShown) tab = NavTabs.SEARCH
        }
        return true
    }
    private var heardJob: kotlinx.coroutines.Job? = null

    override fun onPause() {
        onScreen = false
        leftScreenAt = android.os.SystemClock.elapsedRealtime()
        window?.decorView?.removeCallbacks(settled)
        if (LauncherNotice.sink != null) LauncherNotice.sink = null
        super.onPause()
    }

    override fun onDestroy() {
        app.ember.tv.ui.ScrollTiming.stop(this)
        if (recovering) { super.onDestroy(); return }
        if (app.ember.tv.remote.RemoteBridge.screen === remoteScreen) app.ember.tv.remote.RemoteBridge.screen = null
        if (isFinishing) app.ember.tv.remote.PhoneRemote.release(vm)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        onScreen = true
        // #442: Home that stays up a few seconds has started properly.
        blackSince = 0L
        window.decorView.postDelayed(settled, app.ember.tv.data.StartupGuard.SETTLE_MS)
        app.ember.tv.remote.RemoteBridge.screen = remoteScreen
        // #331: messages from TV tools show as Ember's notice while Ember is in front.
        LauncherNotice.sink = vm::showNotice
        app.ember.tv.remote.PhoneRemote.sync(this, vm, app.ember.tv.ui.phonePageAccent(vm.look.accent))
        app.ember.tv.ui.Art.update(this)
        app.ember.tv.ui.RemoteSounds.warm(this)
        // #564: the films-in-cinemas list is read again once it's a day old, even if Ember never restarts.
        vm.refreshInCinemas()
        if (!askedProfile) {
            askedProfile = true
            vm.profiles.askProfileIfWanted()
        }
        vm.onLauncherResume()
        // #428: a source that failed before it played is followed by the next ready one.
        vm.nextAfterDeadLink()?.let { playWith(it, Prefs.PLAYER_BUILTIN) }
        offerReturn()
    }

    // ---- "Back to …" (Settings > Player > Leaving the player) ----
    private fun rememberPlay(req: PlayRequest, target: String) {
        vm.lastPlay = app.ember.tv.player.LastPlay(req, target, System.currentTimeMillis())
        vm.returnReady = false; vm.returnHint = false
    }
    private fun returnAvailable(): Boolean {
        val last = vm.lastPlay ?: return false
        val saved = runCatching { app.ember.tv.player.PositionStore(this, app.ember.tv.data.LocalActivity.scope(this, last.request.profileId)).get(last.request.resumeKey) }.getOrNull()
        return app.ember.tv.player.QuickReturn.available(last, vm.playerSettings.playbackConfig.quickReturn, System.currentTimeMillis(), saved) &&
            (last.request.profileId == null || last.request.profileId == vm.profiles.profileId)
    }
    private var hintedFor = 0L
    private var returnJob: kotlinx.coroutines.Job? = null
    /** Back on Home after a video: once the player has saved where it stopped, offer to go back. */
    private fun offerReturn() {
        returnJob?.cancel()
        returnJob = lifecycleScope.launch {
            // The player saves its position as it closes, which can be just after Home appears.
            kotlinx.coroutines.delay(1500)
            vm.returnReady = returnAvailable()
            val last = vm.lastPlay ?: return@launch
            if (!vm.returnReady) { if (System.currentTimeMillis() - last.at > app.ember.tv.player.QuickReturn.WINDOW_MS) vm.lastPlay = null; return@launch }
            if (hintedFor == last.at) return@launch
            hintedFor = last.at
            vm.returnHint = true
            kotlinx.coroutines.delay(8000)
            vm.returnHint = false
        }
    }
    private var lastBack = 0L
    /**
     * "Press Back twice": only on the Home page with nothing open over it, so a double press while
     * leaving a title or a menu never starts a video. The first press still does what Back does.
     */
    private var okPressed = false
    private fun okReleaseWithoutPress(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_DPAD_CENTER && event.keyCode != KeyEvent.KEYCODE_ENTER && event.keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) return false
        if (event.action == KeyEvent.ACTION_DOWN) { if (event.repeatCount == 0) okPressed = true; return false }
        if (event.action != KeyEvent.ACTION_UP) return false
        val orphan = !okPressed
        okPressed = false
        return orphan
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // A press that began while another window had focus isn't ours to finish.
        if (!hasFocus) okPressed = false
    }

    private fun nudgeFor(keyCode: Int) {
        val (dx, dy) = app.ember.tv.ui.EdgeNudge.offset(keyCode) ?: return
        nudgeJob?.cancel()
        // #934: the nudge animates by screen frames, so it runs where Compose's frame clock is.
        nudgeJob = lifecycleScope.launch(androidx.compose.ui.platform.AndroidUiDispatcher.Main) { app.ember.tv.ui.EdgeNudge.play(dx, dy) }
    }
    private var nudgeJob: kotlinx.coroutines.Job? = null

    private var pendingScheduled = false
    private fun playPendingSoon() {
        if (pendingScheduled) return
        pendingScheduled = true
        android.view.Choreographer.getInstance().postFrameCallback { playPending() }
    }
    private fun playPending() {
        pendingScheduled = false
        val now = android.os.SystemClock.uptimeMillis()
        val key = app.ember.tv.ui.RepeatThrottle.nextPending(now)
        if (key != null) {
            app.ember.tv.ui.RepeatThrottle.replaying = true
            try { window.callback.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 1)) }
            finally { app.ember.tv.ui.RepeatThrottle.replaying = false }
        }
        if (app.ember.tv.ui.RepeatThrottle.pending > 0) playPendingSoon()
    }

    private fun backTwice(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK || event.action != KeyEvent.ACTION_UP || event.isCanceled) return false
        val atRest = tab == NavTabs.HOME && vm.details == null && !vm.quickPanel && vm.pin.pinPrompt == null
        if (!atRest || !vm.returnReady || app.ember.tv.player.QuickReturn.key(vm.playerSettings.playbackConfig) != "back") { lastBack = 0L; return false }
        val now = android.os.SystemClock.uptimeMillis()
        if (lastBack != 0L && now - lastBack <= app.ember.tv.player.QuickReturn.DOUBLE_PRESS_MS) {
            lastBack = 0L
            returnToLast()
            return true
        }
        lastBack = now
        return false
    }
    /** Plays the last title again from where it stopped, with the same player. */
    private fun returnToLast() {
        val last = vm.lastPlay?.takeIf { returnAvailable() } ?: run { vm.returnReady = false; return }
        vm.returnHint = false
        playWith(app.ember.tv.player.QuickReturn.request(last), last.target)
    }

    /** Pressing the Home button while the launcher is open returns to the Home tab. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (openVoiceSearch(intent)) return
        val home = intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)
        if (home) {
            app.ember.tv.ui.StartupHeroFocus.keyPressed()
            vm.homeFocusRequest = Any()
        }
        tab = NavTabs.HOME
        vm.closeDetails()
        vm.collections.closeFolder()
        if (home) app.ember.tv.ui.FocusMemory.state.clear()
        vm.quickPanel = false
        vm.homeFeatureAction = null
        vm.pendingAppLaunch = null
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if(event.actionMasked==android.view.MotionEvent.ACTION_DOWN)app.ember.tv.ui.RuntimeBudgets.input()
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN || event.actionMasked == android.view.MotionEvent.ACTION_MOVE) vm.onUiInteraction()
        return super.dispatchTouchEvent(event)
    }

    /** The remote's search key opens Search and starts voice input, when Search is in the menu. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // The remote's Settings or Menu button opens Ember's settings, unless they are left to the
        // TV (Settings > Appearance > Remote's Settings button), e.g. for a projector's own menu.
        // #931: with Item options, Menu opens the focused item's options, as a long OK press does.
        if (keyCode == KeyEvent.KEYCODE_MENU && vm.look.remoteSettingsKey == "options") {
            if (event?.repeatCount == 0) app.ember.tv.ui.FocusedOptions.open()
            return true
        }
        if ((keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS) &&
            vm.look.remoteSettingsKey != "tv" && vm.details == null
        ) {
            vm.openSettingsGuarded { tab = NavTabs.SETTINGS }
            return true
        }
        // The remote's Play key on Home goes back to the video you left (when Back to … is offered).
        if ((keyCode == KeyEvent.KEYCODE_MEDIA_PLAY || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) && event?.repeatCount == 0 &&
            vm.details == null && vm.returnReady && vm.pin.pinPrompt == null &&
            app.ember.tv.player.QuickReturn.key(vm.playerSettings.playbackConfig) == "play"
        ) {
            returnToLast()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SEARCH && NavTabs.SEARCH in vm.visibleTabs) {
            vm.closeDetails()
            tab = NavTabs.SEARCH
            vm.search.requestVoice()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun launchApp(app: AppEntry) {
        startedWell()
        if (!vm.appAccess.canLaunch(app.pkg)) return
        val owner=vm.profiles.profileId
        val open={if(owner==vm.profiles.profileId && vm.appAccess.canLaunch(app.pkg))launchInstalledApp({startActivity(app.intent);vm.recordAppLaunch(app.pkg)}) {
            vm.showNotice(getString(R.string.launcher_app_unavailable,app.label));vm.refreshApps(force=true)
        }}
        withAppPin(app.pkg,app.label){open()}
    }

    private fun withAppPin(pkg:String,label:String,action:()->Unit) {
        val owner=vm.profiles.profileId
        val guarded={if(owner==vm.profiles.profileId)action()}
        if(pkg in vm.launcherExtras.options.lockedApps) {
            if(vm.pin.pinSet)vm.pin.withPin("Enter the PIN to open $label"){guarded()}
            else vm.showNotice("Set the administrator PIN to unlock this app.")
        } else guarded()
    }

    /** Plays with the default player chosen in Settings. Torrent sources always go to a torrent app. */
    private fun play(req: PlayRequest) {
        startedWell()
        if(!playbackAllowed(req))return
        if (!req.stream.isDirect) {
            openTorrent(req)
            return
        }
        when (val pref = vm.playing.playerPref) {
            Prefs.PLAYER_BUILTIN -> playBuiltIn(req)
            Prefs.PLAYER_ASK -> vm.playing.askPlayer(req)
            else -> playExternal(req, pref)
        }
    }

    /** Plays with a player picked in the chooser: "builtin" or an app's package name. */
    private fun playWith(req: PlayRequest, target: String) {
        startedWell()
        if(!playbackAllowed(req))return
        if (target == Prefs.PLAYER_BUILTIN) playBuiltIn(req) else playExternal(req, target)
    }

    private fun playBuiltIn(req: PlayRequest) {
        if(!playbackAllowed(req))return
        // Resume or Start over (Settings > Player > Resume).
        var r = req
        if (!r.resumeDecided) {
            val label = vm.resumeLabel(r)
            if (label != null) {
                when (vm.playerSettings.playbackConfig.resume) {
                    "start" -> r = r.copy(startOver = true)
                    "resume" -> Unit
                    else -> {
                        vm.resumeAsk = r to label
                        return
                    }
                }
            }
        }
        val intent = r.toIntent(this)
        // Picture-in-picture: the player gets its own task so pressing Home keeps it playing in a window.
        if (vm.playerSettings.playbackConfig.pip) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        rememberPlay(r, Prefs.PLAYER_BUILTIN)
        startActivity(intent)
    }

    private fun playExternal(req:PlayRequest,pkg:String) {
        if(!playbackAllowed(req))return
        withAppPin(pkg,vm.apps.firstOrNull {it.pkg==pkg}?.label ?: "player"){playExternalUnlocked(req,pkg)}
    }
    /** The request an external player is showing, for its result (position and duration). */
    private var externalPlay: PlayRequest? = null
    /** Its resume key and profile, kept with the activity's state: the TV may end Ember while the player is in front. */
    private var externalPlayKey: Pair<String, String?>? = null
    private val externalPlayer = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        (externalPlay?.let { it.resumeKey to it.profileId } ?: externalPlayKey)?.let { (key, profile) -> recordExternalResult(key, profile, result.data) }
        externalPlay = null
        externalPlayKey = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        (externalPlay?.let { it.resumeKey to it.profileId } ?: externalPlayKey)?.let { (key, profile) ->
            outState.putString(STATE_EXTERNAL_KEY, key)
            outState.putString(STATE_EXTERNAL_PROFILE, profile)
        }
    }

    /**
     * MX-compatible players ("position", "duration", "end_by") and VLC ("extra_position",
     * "extra_duration") report where playback stopped. That feeds In progress and Resume the same
     * way the built-in player does; a player that reports nothing still leaves the title in progress.
     */
    private fun recordExternalResult(resumeKey: String, profileId: String?, data: Intent?) {
        val scope = app.ember.tv.data.LocalActivity.scope(this, profileId)
        @Suppress("DEPRECATION") fun number(vararg keys: String) = keys.firstNotNullOfOrNull { k -> (data?.extras?.get(k) as? Number)?.toLong() }
        val position = number("position", "extra_position")?.takeIf { it >= 0 }
        val duration = number("duration", "extra_duration")?.takeIf { it > 0 }
        val positions = app.ember.tv.player.PositionStore(this, scope)
        when {
            data?.getStringExtra("end_by") == "playback_completion" -> {
                LocalLibrary.finished(resumeKey, scope); positions.clear(resumeKey)
            }
            position != null && duration != null -> {
                LocalLibrary.progress(resumeKey, position.toFloat() / duration, duration, scope)
                if (position >= duration * app.ember.tv.data.FINISHED_AT) positions.clear(resumeKey) else positions.put(resumeKey, position, duration)
            }
            else -> LocalLibrary.playedElsewhere(resumeKey, scope)
        }
    }

    private fun playExternalUnlocked(req: PlayRequest, pkg: String) {
        if(!playbackAllowed(req))return
        // Started for a result (no new task), so the player can report where it stopped.
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(req.stream.url), "video/*")
            .setPackage(pkg)
            .putExtra("return_result", true) // MX-compatible result protocol
            .putExtra("title", req.title) // read by VLC and MX Player
        // The addon's request headers: MX-compatible players read "headers" as name, value, name, value...
        if (req.stream.headers.isNotEmpty()) intent.putExtra("headers", req.stream.headers.flatMap { listOf(it.key, it.value) }.toTypedArray())
        val codes = PlayRequest.deviceLanguageCodes()
        req.subtitles.firstOrNull { it.lang.lowercase() in codes }?.let { sub ->
            intent.putExtra("subtitles_location", sub.url) // VLC
            intent.putExtra("subs", arrayOf(sub.url.toUri())) // MX Player
            intent.putExtra("subs.name", arrayOf(sub.lang))
        }
        // Resume where the built-in player or an earlier external play stopped (MX-compatible "position", VLC "from_start").
        app.ember.tv.player.PositionStore(this, app.ember.tv.data.LocalActivity.scope(this, req.profileId)).get(req.resumeKey)
            ?.takeIf { (position, duration) -> !req.startOver && position > 0 && position < duration * app.ember.tv.data.FINISHED_AT }
            ?.let { (position, _) -> intent.putExtra("position", position.toInt()).putExtra("from_start", false) }
        launchInstalledApp({ externalPlay = req; rememberPlay(req, pkg); externalPlayer.launch(intent) }) {
            externalPlay = null
            vm.showNotice(getString(R.string.launcher_player_unavailable))
            vm.refreshApps(force=true)
        }
    }

    /**
     * Opens a Where to watch offer in its service's TV app: Watchmode's app link, then its web
     * link aimed at the app, then the app's home screen. If the app is missing, opens the store page.
     */
    /** Plays a live channel in the built-in player; channel up and down move through [list]. */
    private fun playChannel(list: List<app.ember.tv.iptv.Channel>, index: Int) {
        startedWell()
        if(!vm.liveAllowed || index !in list.indices)return
        val profile = vm.profiles.profileId
        val session = app.ember.tv.iptv.LiveSession(list, list[index].key,
            available = { if (vm.profiles.profileId == profile && vm.liveAllowed) vm.iptv.visibleChannels else emptyList() },
            onSelected = { vm.iptv.played(it) }, onGuide = { vm.iptv.requestGuide(it) },
            programmes = { channel, at -> vm.iptv.nowNext(channel, at) },
            sourceName = { channel -> vm.iptv.sources.firstOrNull { it.id == channel.sourceId }?.name ?: "IPTV" },
            history = { vm.iptv.recent })
        val token = app.ember.tv.iptv.LiveSessions.put(session)
        startActivity(android.content.Intent(this, app.ember.tv.player.PlayerActivity::class.java)
            .putExtra(app.ember.tv.player.PlayerActivity.EXTRA_LIVE, true)
            .putExtra(app.ember.tv.player.PlayerActivity.EXTRA_LIVE_SESSION, token))
    }

    /**
     * Plays a trailer. With the experimental in-app option on, Ember finds the YouTube streams and
     * plays them in its own player; if that fails (YouTube changes often), the YouTube app opens instead.
     */
    private fun playTrailer(videoId: String) {
        startedWell()
        val content=vm.details?.meta ?: return
        if(!vm.contentAllowed(content))return
        val owner=vm.profiles.profileId
        if (!vm.playerSettings.playbackConfig.trailersInApp) {
            openTrailerInYouTube(videoId)
            return
        }
        val title = vm.details?.meta?.name?.let { "$it · Trailer" } ?: "Trailer"
        vm.showNotice("Loading trailer…")
        lifecycleScope.launch {
            runCatching { app.ember.tv.trailer.YouTubeTrailers.streams(videoId) }
                .onSuccess { s ->
                    if(vm.profiles.profileId!=owner || !vm.contentAllowed(content))return@onSuccess
                    startActivity(app.ember.tv.player.PlayerActivity.trailerIntent(this@MainActivity, s.videoUrl, s.audioUrl, title)
                        .putExtra(PlayRequest.EXTRA_PROFILE,owner).putExtra(PlayRequest.EXTRA_CONTENT_TYPE,content.type)
                        .putExtra(PlayRequest.EXTRA_GENRES,content.genres?.toTypedArray()).putExtra(PlayRequest.EXTRA_AGE_RATING,content.ageRating)
                        .putExtra(PlayRequest.EXTRA_ADULT,content.adult==true))
                }
                .onFailure {
                    if(vm.profiles.profileId!=owner || !vm.contentAllowed(content))return@onFailure
                    vm.showNotice("Could not play the trailer here; opening YouTube.")
                    openTrailerInYouTube(videoId)
                }
        }
    }

    /** Opens a YouTube trailer in the TV's YouTube app (or SmartTube, or a browser). */
    private fun openTrailerInYouTube(videoId: String) {
        val tries = listOf(
            Intent(Intent.ACTION_VIEW, "vnd.youtube:$videoId".toUri()),
            Intent(Intent.ACTION_VIEW, "https://www.youtube.com/watch?v=$videoId".toUri()),
        )
        for (intent in tries) {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // try the next way
            }
        }
        vm.showNotice("Install YouTube to watch trailers.")
    }

    private fun openOffer(o:Offer) {
        startedWell()
        if(vm.details?.meta?.let(vm::contentAllowed)!=true)return
        val installed=vm.watch.offerPackages(o).first
        if(installed!=null) {
            if(vm.appAccess.canLaunch(installed))withAppPin(installed,o.name){openOfferUnlocked(o)}
        } else openOfferUnlocked(o)
    }
    private fun openOfferUnlocked(o: Offer) {
        if(vm.details?.meta?.let(vm::contentAllowed)!=true)return
        val (installed, store) = vm.watch.offerPackages(o)
        val tries = ArrayList<Intent>()
        if (installed != null) {
            o.androidUrl?.let { tries += Intent(Intent.ACTION_VIEW, it.toUri()).setPackage(installed) }
            o.webUrl?.let { tries += Intent(Intent.ACTION_VIEW, it.toUri()).setPackage(installed) }
            packageManager.getLeanbackLaunchIntentForPackage(installed)?.let { tries += it }
            packageManager.getLaunchIntentForPackage(installed)?.let { tries += it }
        } else if (store != null) {
            tries += Intent(Intent.ACTION_VIEW, "market://details?id=$store".toUri())
        }
        // Addon links can be app links (netflix://...) that the app opens without a known package (#73).
        if(installed==null)o.androidUrl?.takeIf { o.type == "link" }?.let { tries += Intent(Intent.ACTION_VIEW, it.toUri()) }
        if(installed==null)o.webUrl?.let { tries += Intent(Intent.ACTION_VIEW, it.toUri()) }
        for (intent in tries) {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // try the next way
            }
        }
        vm.showNotice("Could not open ${o.name}. Install its app from the Play Store.")
    }

    private fun openTorrent(req: PlayRequest) {
        if(!playbackAllowed(req))return
        val hash = req.stream.infoHash ?: return
        val intent = Intent(Intent.ACTION_VIEW, "magnet:?xt=urn:btih:$hash&dn=${Uri.encode(req.title)}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            vm.showNotice("No app on this TV opens torrent links. Pick a Direct or Cached source instead.")
        }
    }
    private fun playbackAllowed(req:PlayRequest):Boolean =
        app.ember.tv.data.KidsContentPolicy.playbackAllowed(vm.profile,req.profileId,req.contentMeta)

    companion object {
        const val ACTION_VOICE_SEARCH = "app.ember.tv.VOICE_SEARCH"
        /** #725: what Google's listening screen heard, when Ember read it. */
        const val EXTRA_HEARD = "app.ember.tv.HEARD"
        const val EXTRA_VOICE_TOKEN = "app.ember.tv.VOICE_TOKEN"
        private const val STATE_EXTERNAL_KEY = "externalPlay.key"
        private const val STATE_EXTERNAL_PROFILE = "externalPlay.profile"
        /** New each process: Ember's own voice requests carry it, another app's cannot. */
        internal val voiceToken: String = java.util.UUID.randomUUID().toString()
        @Volatile var leftScreenAt = 0L
        /** #724: Ember's Home screen is in front (the mic setting "While Ember is on screen"). */
        @Volatile var onScreen = false
        /**
         * #738: until when Ember's own voice search is listening. Its listening box comes from Google's speech app,
         * which the Home button service must not take for Google Assistant's screen and close.
         */
        @Volatile var ownVoiceUntil = 0L
    }
}
