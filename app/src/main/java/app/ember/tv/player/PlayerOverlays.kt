package app.ember.tv.player

import app.ember.tv.iptv.*
import app.ember.tv.R
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import app.ember.tv.tracker.Kind
import kotlinx.coroutines.launch
import java.util.Locale

// PlayerActivity's skip-intro markers, sound timing, info panel and subtitle panel.
/** Server markers take priority; eligible IMDb titles can fall back to the public IntroDB lookup. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.loadMarkers() {
    metadataLoads.reset()
    markers = emptyList()
    markersFromIntroDb = false
    markerSource = null
    autoSkipped.clear()
    showSkip(null)
    controls.trickplay = null
    chapters = emptyList()
    chapterMarkers = emptyList(); markerChapterState = null
    val ref = serverRef
    val s = servers
    val sourceId = serverPlayback?.sourceId
    if (advanced && !trailer && ref != null && s != null) {
        metadataLoads.load({ s.trickplay(ref, sourceId) }) { controls.trickplay = it }
        metadataLoads.load({ s.chapters(ref) }) { chapters = it }
    }
    // #589: loaded even with Skip intro off, so Up next can still come at the credits.
    if (trailer) return
    val query = if ((config.theIntroDb || config.introDb) && !live) IntroDbQuery.from(item) else null
    var source: String? = null
    metadataLoads.load({ resolveMarkers(
        server = { if (ref != null && s != null) s.markers(ref) else emptyList() },
        database = {
            query?.let { q ->
                (if (config.theIntroDb) theIntroDbClient.markers(q) else emptyList()).also { if (it.isNotEmpty()) source = "TheIntroDB" }
                    .ifEmpty { if (config.introDb) introDbClient.markers(q).also { if (it.isNotEmpty()) source = "IntroDB" } else emptyList() }
            }.orEmpty()
        },
    ) }) { markers = it.markers; markersFromIntroDb = it.introDb; markerSource = source }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.checkMarkers() {
    val p = player ?: return
    if (subsInitialized && p.playbackState==Player.STATE_READY) subs.onReady()
    serverPlayback?.takeIf { it.parts.size > 1 }?.let { transport ->
        val index = playbackEngine?.compatibility?.partIndex ?: transport.seek(p.currentPosition)?.first ?: p.currentPeriodIndex.coerceIn(transport.parts.indices)
        if (index != serverPartIndex) {
            serverPartIndex = index
            val part = transport.parts[index]
            if (subsInitialized) subs.startSearch(part.url, app.ember.tv.data.Subtitles.Query(
                imdb = item.imdbId, movie = item.kind == Kind.MOVIE, season = item.season, episode = item.episode,
                release = item.title, hash = null, size = null), part.subtitles, preserve = true, headers = sourceHeaders)
        }
    }
    // #227: with automatic play on, Up next shows by itself at the credits, or near the end without them.
    val external = if (markers.isEmpty() || markersFromIntroDb && !config.introDb && !config.theIntroDb) emptyList()
        else if (markersFromIntroDb) IntroDbSegments.forRuntime(markers, p.duration) else markers
    // Without server or IntroDB timings, the file's own chapters named Intro, Recap or Credits.
    val eligible = external.ifEmpty {
        val state = chapters to p.duration
        if (markerChapterState != state) { chapterMarkers = ChapterMarkers.from(chapters, p.duration); markerChapterState = state }
        chapterMarkers
    }
    val credits = eligible.firstOrNull { it.kind == "credits" }
    val due = UpNextTiming.due(p.currentPosition, p.duration, credits?.startMs, credits?.endMs, prefs.countdown, prefs.upNextLead)
    if (!due) upNextDismissed = false
    val autoNext = (prefs.autoplay || prefs.upNextManual) && fileQueue == null && nextEpisodes.isNotEmpty() && liveSession == null && !trailer
    if (autoNext && due && !ended && !upNextDismissed && upNextInitialized && !upNextUi.visible) nextEpisodes.firstOrNull()?.let { showUpNext(it) }
    if (eligible.isEmpty() || ended || config.skipIntro == "off") return showSkip(null)
    val pos = p.currentPosition
    // The card replaces the credits' Next episode button when automatic play is on.
    val m = eligible.firstOrNull { pos >= it.startMs && pos < it.endMs - 1_000 }?.takeUnless { it.kind == "credits" && autoNext }
    if (m != null && m.kind != "credits" && config.skipIntro == "auto" && m !in autoSkipped) {
        autoSkipped += m
        p.seekTo(m.endMs)
        Toast.makeText(this, if (m.kind == "recap") getString(R.string.pl_skipped_the_recap) else getString(R.string.pl_skipped_the_intro), Toast.LENGTH_SHORT).show()
        return showSkip(null)
    }
    showSkip(m)
}

/** When the Up next card is due by itself (#227). */
internal object UpNextTiming {
    /** Without credit markers, this long before the end on top of the countdown. */
    const val MARGIN_MS = 5_000L
    fun due(position: Long, duration: Long, creditsStart: Long?, creditsEnd: Long?, countdownSeconds: Int, leadSeconds: Int = 0): Boolean {
        if (duration <= 0 || position < 0) return false
        if (creditsStart != null) return position >= creditsStart && (creditsEnd == null || position < creditsEnd + 60_000)
        // #583: a chosen lead, else the countdown plus a margin.
        return duration - position <= if (leadSeconds > 0) leadSeconds * 1000L else countdownSeconds * 1000L + MARGIN_MS
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.showSkip(m: app.ember.tv.mediaserver.Marker?) {
    if (!skipButtonInitialized) return
    val previous = skipTarget
    skipTarget = m
    if (advanced) {
        // The advanced controls draw their own pill.
        skipButton.visibility = View.GONE
        // #591: a new pill gets the first d-pad press again.
        if (m == null || m != previous) controls.skipGrabbed = false
        controls.skipLabel = m?.let {
            when (it.kind) {
                "recap" -> getString(R.string.pl_skip_recap)
                "credits" -> if (nextEpisodes.isNotEmpty()) getString(R.string.ui_next_episode) else getString(R.string.pl_skip_credits)
                else -> getString(R.string.ui_skip_intro)
            }
        }
        return
    }
    if (m == null) {
        skipButton.visibility = View.GONE
        return
    }
    skipButton.text = when (m.kind) {
        "recap" -> getString(R.string.pl_action_arrow, getString(R.string.pl_skip_recap))
        "credits" -> getString(R.string.pl_action_arrow, getString(if (nextEpisodes.isNotEmpty()) R.string.ui_next_episode else R.string.pl_skip_credits))
        else -> getString(R.string.pl_action_arrow, getString(R.string.ui_skip_intro))
    }
    skipButton.visibility = View.VISIBLE
}

/** OK while the Skip button shows: jump past the marker; in the credits, go to the next episode. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.doSkip() {
    val p = player ?: return
    val m = skipTarget ?: return
    if (m.kind == "credits") {
        // Ending the video starts the usual "Up next" countdown (or closes the player).
        val d = p.duration
        if (d > 0) p.seekTo(d) else p.seekTo(m.endMs)
    } else {
        p.seekTo(m.endMs)
    }
    showSkip(null)
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.shiftSound(deltaMs: Int?) {
    val now = (audioDelay.us / 1000).toInt()
    val next = if (deltaMs == null) 0 else (now + deltaMs).coerceIn(-1000, 1000)
    audioDelay.us = next * 1000L
    playbackEngine?.compatibility?.audioDelay(next.toLong())
    updateSoundLabel()
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.keepSound() {
    val ms = (audioDelay.us / 1000).toInt()
    config = if (bluetoothOutput) config.copy(bluetoothDelayMs = ms) else config.copy(audioDelayMs = ms)
    saveConfig()
    Toast.makeText(this, if(bluetoothOutput) "Bluetooth timing saved" else getString(R.string.pl_sound_timing_saved_for_all_videos), Toast.LENGTH_SHORT).show()
    updateSoundLabel()
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.updateSoundLabel() {
    if (!soundLabelInitialized) return
    val ms = (audioDelay.us / 1000).toInt()
    val state = when {
        ms == 0 -> getString(R.string.pl_sound_in_step)
        ms > 0 -> getString(R.string.pl_sound_later, ms)
        else -> getString(R.string.pl_sound_earlier, -ms)
    }
    val timing = getString(R.string.pl_sound_timing, state)
    soundLabel.text = if (ms != config.outputDelay(bluetoothOutput)) getString(R.string.pl_label_pair, timing, getString(R.string.pl_this_video_only)) else timing
}

/** Switches the display to a refresh rate (and optionally resolution) that fits the video, once per title. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.matchDisplayMode(p: ExoPlayer) {
    // Standard asks Media3 for seamless-only switches; Compatibility picks one of the display's seamless rates here.
    val seamless = config.frameRate == "seamless" && playbackEngine?.compatibility != null
    if ((config.frameRate != "always" && !seamless) || modeApplied) return
    val f = p.videoFormat ?: return
    modeApplied = true
    if (!seamless) {
        // Nuvio's frame-rate matching: snapped rate, exact > double > 2:2:3 pulldown cadence,
        // resolution floor at 720p, waits for the switch; the original mode returns on exit.
        val fps = app.ember.tv.player.nuvio.FrameRateUtils.snapToStandardRate(f.frameRate)
        if (fps <= 0f) return
        val wanted = p.playWhenReady
        val position = p.currentPosition
        val started = resumed
        p.playWhenReady = false
        displaySettle?.cancel()
        val user = DisplayHoldWatch(p)
        displaySettle = lifecycleScope.launch {
            try {
                val at = android.os.SystemClock.elapsedRealtime()
                val switched = app.ember.tv.player.nuvio.FrameRateUtils.matchFrameRateAndWait(
                    this@matchDisplayMode, fps, f.width, f.height, config.matchResolution) != null
                if (isFinishing) return@launch
                if (switched) DisplaySettle.await(this@matchDisplayMode, at)
                user.close()
                if (switched && started && !user.sought) p.seekTo(position)
                p.playWhenReady = user.playWhenReady ?: wanted
            } finally { user.close() }
        }
        return
    }
    val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
    display ?: return
    if (Playback.applyMode(this, Playback.modeFor(display, f.frameRate, f.width, f.height, false, true))) holdForDisplaySwitch(p)
}

/** #427: holds playback while the TV switches mode and its HDMI sound link comes back, then plays from where it was. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.holdForDisplaySwitch(p: ExoPlayer) {
    if (!p.playWhenReady) return
    val at = android.os.SystemClock.elapsedRealtime()
    val started = resumed
    val position = p.currentPosition
    p.playWhenReady = false
    displaySettle?.cancel()
    val user = DisplayHoldWatch(p)
    displaySettle = lifecycleScope.launch {
        try {
            DisplaySettle.await(this@holdForDisplaySwitch, at)
            if (isFinishing) return@launch
            user.close()
            if (started && !user.sought) p.seekTo(position)
            p.playWhenReady = user.playWhenReady ?: true
        } finally { user.close() }
    }
}

/** A play, pause or seek the viewer makes while a display switch holds playback; those win over the hold's own restore. */
private class DisplayHoldWatch(private val p: Player) : Player.Listener {
    var playWhenReady: Boolean? = null; private set
    var sought = false; private set
    private var open = true
    init { p.addListener(this) }
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { this.playWhenReady = playWhenReady }
    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) sought = true
    }
    fun close() { if (open) { open = false; p.removeListener(this) } }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.infoText(): String {
    val p = player ?: return ""
    val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
    val mode = display?.mode?.let { m -> getString(R.string.pl_info_display, "${m.physicalWidth}×${m.physicalHeight} @ ${String.format(Locale.US, "%.3f", m.refreshRate).trimEnd('0').trimEnd('.')} Hz") }
    val buffer = getString(R.string.pl_info_buffered, ((p.bufferedPosition - p.currentPosition) / 1000).coerceAtLeast(0))
    return listOfNotNull(
        Playback.describeVideo(p.videoFormat, videoDecoder, hdr10PlusMetadata && playbackEngine?.compatibility == null, playbackEngine?.compatibility != null),
        Playback.describeAudio(p.audioFormat, audioDecoder, passthrough()),
        mode,
        buffer,
        getString(R.string.pl_info_hide),
    ).joinToString("\n")
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.showInfo(hideAfterMs: Long = 0) {
    panel.visibility = View.VISIBLE
    refreshSubtitlePanel()
    handler.removeCallbacks(infoUpdater)
    handler.post(infoUpdater)
    handler.removeCallbacks(hideInfo)
    if (hideAfterMs > 0) {
        handler.postDelayed(hideInfo, hideAfterMs)
    } else {
        // Opened by hand: give the remote to the subtitle buttons.
        subList.getChildAt(0)?.requestFocus()
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.hidePanel() {
    if (!panelInitialized) return
    panel.visibility = View.GONE
    panel.scrollTo(0,0)
    view.requestFocus()
}

/** Rebuilds the subtitle choices: off, the video's own tracks, then downloads (best first). */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.refreshSubtitlePanel() {
    if (!subListInitialized || !subsInitialized) return
    val hadFocus = subList.findFocus() != null
    subStatus.text = subs.status ?: ""
    subStatus.visibility = if (subs.status == null) View.GONE else View.VISIBLE
    subList.removeAllViews()
    val sel = subs.selection
    fun add(label: String, chosen: Boolean, action: () -> Unit) {
        subList.addView(styled(Button(this)).apply {
            text = if (chosen) getString(R.string.pl_chosen_option, label) else label
            isAllCaps = false
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setOnClickListener {
                subsTouched = true
                action()
            }
        })
    }
    add(getString(R.string.ui_off), sel is SubtitleController.Selection.Off) { subs.selectOff() }
    subs.embedded().forEach { (g, t, label) ->
        add(getString(R.string.pl_in_the_video, label), sel == SubtitleController.Selection.Embedded(g, t)) { subs.selectEmbedded(g, t) }
    }
    subs.candidates.take(24).forEach { c ->
        val chosen = sel is SubtitleController.Selection.External && sel.candidate == c
        val label = listOfNotNull(
            if (c.hashMatch) "★" else null,
            c.languageName,
            if (c.forced) "Forced" else null, if (c.hearingImpaired) getString(R.string.pl_hi) else null,
            c.provider,
            c.release?.take(60),
        ).joinToString(" · ")
        add(label, chosen) { subs.selectExternal(c) }
    }
    val subtitleTiming = getString(R.string.pl_subtitle_timing, String.format(Locale.US, "%+.1f s", subs.engine.offsetMs / 1000.0))
    timingLabel.text = if (sel is SubtitleController.Selection.External) subtitleTiming
        else getString(R.string.pl_label_pair, subtitleTiming, getString(R.string.pl_for_downloaded))
    updateSoundLabel()
    if (hadFocus && panelVisible) subList.getChildAt(0)?.requestFocus()
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.shiftSubtitles(deltaMs: Long?) {
    if (!subsInitialized) return
    subs.engine.offsetMs = if (deltaMs == null) 0 else subs.engine.offsetMs + deltaMs
    player?.subtitleDelayMilliseconds = subs.engine.offsetMs
    playbackEngine?.compatibility?.subtitleDelay(subs.engine.offsetMs)
    refreshSubtitlePanel()
    updateSubtitleSheet()
}

/** Fills the advanced Subtitles sheet: off, the video's own tracks, then the best downloads. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.updateSubtitleSheet() {
    if (!advanced || !subsInitialized) return
    val (rows, acts) = subtitleChoices()
    subtitleActions = acts
    controls.subtitleRows = subtitleRowInfo()
    controls.subtitleOptions = rows
    controls.subtitleNext = subs.nextLanguage()?.let(app.ember.tv.data.Subtitles::languageName)
    controls.subtitleStatus = subs.status
    controls.subtitleShift = subs.engine.offsetMs
    changed()
}

/** #474: the two-line rows for the subtitle sheets, in the same order as [subtitleChoices]. */
internal fun PlayerActivity.subtitleRowInfo(): List<SubtitleRow> {
    if (!subsInitialized) return emptyList()
    val sel = subs.selection
    val out = ArrayList<SubtitleRow>()
    out += SubtitleRow("None")
    out += subs.embeddedRows()
    subs.candidates.take(12).forEach { c ->
        out += SubtitleRow(
            c.languageName,
            tags = listOfNotNull(if (c.hashMatch) "MATCH" else null, if (c.hearingImpaired) "SDH" else null, if (c.machine) "AUTO" else null),
            detail = c.release?.take(60) ?: SubtitleRow.formatOf(c.url),
            source = c.provider,
        )
    }
    if (sel is SubtitleController.Selection.Manual) out += SubtitleRow(sel.label, source = "Added")
    return out
}

/** #249: the subtitle choices and what each does: for the TV's sheet and the phone remote alike. */
internal fun PlayerActivity.subtitleChoices(): Pair<List<Pair<String, Boolean>>, List<() -> Unit>> {
    if (!subsInitialized) return emptyList<Pair<String, Boolean>>() to emptyList()
    val sel = subs.selection
    val rows = ArrayList<Pair<String, Boolean>>()
    val acts = ArrayList<() -> Unit>()
    rows += getString(R.string.ui_off) to (sel is SubtitleController.Selection.Off); acts += { subs.selectOff() }
    subs.embedded().forEach { (g, t, label) ->
        rows += getString(R.string.pl_in_the_video, label) to (sel == SubtitleController.Selection.Embedded(g, t)); acts += { subs.selectEmbedded(g, t) }
    }
    subs.candidates.take(12).forEach { c ->
        val label = listOfNotNull(if (c.hashMatch) "★" else null, c.languageName, if (c.forced) "Forced" else null, if (c.hearingImpaired) getString(R.string.pl_hi) else null, c.provider).joinToString(" · ")
        rows += label to (sel is SubtitleController.Selection.External && sel.candidate == c); acts += { subs.selectExternal(c) }
    }
    if(sel is SubtitleController.Selection.Manual){rows+=sel.label to true;acts+={}}
    return rows to acts
}

/** #431: a file much shorter or longer than the title pauses and asks (a sample, trailer, fake or wrong episode). */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.checkFileLength(p: ExoPlayer) {
    if (live || trailer || fileQueue != null || !prefs.lengthCheck) return
    val runtime = intent?.getIntExtra(PlayRequest.EXTRA_RUNTIME, -1)?.takeIf { it > 0 } ?: return
    val episode = intent?.getIntExtra(PlayRequest.EXTRA_EPISODE, -1)?.let { it > 0 } == true
    val duration = p.duration.takeIf { it != androidx.media3.common.C.TIME_UNSET } ?: return
    if (!FileLength.suspicious(duration, runtime, episode)) return
    p.playWhenReady = false
    val what = if (episode) "the episode" else "the film"
    val url = intent?.getStringExtra(PlayRequest.EXTRA_URL)
    showPlayerActions("This file may not be $what", buildList {
        add(PlayerDialogAction("Play anyway", Icons.Outlined.PlayArrow) { p.playWhenReady = true })
        if (url != null) add(PlayerDialogAction("Try the next source", Icons.Outlined.SkipNext) {
            app.ember.tv.data.DeadLinks.report(resumeKey, url, startOver, force = true); finish()
        })
        add(PlayerDialogAction("Close", Icons.Outlined.Close, destructive = true) { finish() })
    }, message = "It runs ${FileLength.minutes(duration)}, but $what runs about ${FileLength.minutes(runtime * 60_000L)}. It could be a sample, a trailer, a fake or the wrong file.") { p.playWhenReady = true }
}
