package app.ember.tv.player

import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import app.ember.tv.player.nuvio.MpvEngineHopPolicy
import app.ember.tv.player.nuvio.PlayerErrorRecoveryPolicy
import app.ember.tv.player.nuvio.PlayerErrorRecoveryPolicy.Route
import app.ember.tv.player.nuvio.PlayerErrorRecoveryPolicy.Rung
import app.ember.tv.player.nuvio.PlayerFreezeRecoveryPolicy
import app.ember.tv.player.nuvio.PlayerStallWatchdogPolicy
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Nuvio's playback recovery for the built-in engine, driven from Ember's player:
 * the onPlayerError ladder (PlayerErrorRecoveryPolicy), the stall watchdog, the first-frame
 * watchdog and the frozen-picture recovery. One instance per player screen; [reset] per stream.
 */
internal class NuvioPlaybackGuard {
    var url: String? = null
    var firstFrame = false
    var readyAtMs = 0L
    var autoRetries = 0
    var recoveries = 0
    var rangeRetried = false
    var mpvHopUsed = false
    var liveEdgeFixes = 0
    var blackRebuildDone = false
    var firstFrameHandled = false
    // Stall watchdog (buffering with no buffered progress).
    var stallBuffered = C.TIME_UNSET
    var stallSinceMs = 0L
    // Frozen picture (playing, position not moving).
    var freezePosition = C.TIME_UNSET
    var freezeSinceMs = 0L
    var freezeSeekAtMs: Long? = null
    var freezeFailoverDone = false
    // Nuvio Arc's late-video watch (picture stuck at a few fps after a seek).
    var lateJob: kotlinx.coroutines.Job? = null
    var lateBaselineFps: Float? = null
    var lateResyncPending = false
    var lateResyncFailed = false

    fun reset(newUrl: String?) {
        url = newUrl; firstFrame = false; readyAtMs = 0L; autoRetries = 0; recoveries = 0
        rangeRetried = false; mpvHopUsed = false; liveEdgeFixes = 0; blackRebuildDone = false; firstFrameHandled = false
        stallBuffered = C.TIME_UNSET; stallSinceMs = 0L
        freezePosition = C.TIME_UNSET; freezeSinceMs = 0L; freezeSeekAtMs = null; freezeFailoverDone = false
        lateJob?.cancel(); lateJob = null; lateBaselineFps = null; lateResyncPending = false; lateResyncFailed = false
    }

    companion object {
        const val FIRST_FRAME_TIMEOUT_MS = 12_000L
        const val MAX_AUTO_RETRIES = 2
        const val MAX_RECOVERIES_PER_STREAM = 5
        const val RETRY_DELAY_MS = 1_500L
        const val TICK_MS = 1_000L
    }
}

private fun PlayerActivity.guardFor(): NuvioPlaybackGuard {
    if (nuvioGuard.url != currentUrl) nuvioGuard.reset(currentUrl)
    return nuvioGuard
}

/** Player events the guard needs: the first frame and READY. */
@OptIn(UnstableApi::class)
internal fun PlayerActivity.nuvioGuardListener(): Player.Listener = object : Player.Listener {
    override fun onRenderedFirstFrame() { guardFor().firstFrame = true }
    override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { nuvioTrackFallback(tracks) }
    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) nuvioWatchLateVideo()
    }
    override fun onPlaybackStateChanged(state: Int) {
        val g = guardFor()
        if (state == Player.STATE_READY && g.readyAtMs == 0L) g.readyAtMs = SystemClock.elapsedRealtime()
    }
}

/** Nuvio's onPlayerError ladder. True when a rung took the error. */
@OptIn(UnstableApi::class)
internal fun PlayerActivity.nuvioRecover(error: PlaybackException): Boolean {
    if (playbackEngine?.compatibility != null) return false
    val p = player ?: return false
    val g = guardFor()
    if (nuvioFormatFallback(error, g)) return true
    val traits = PlayerErrorRecoveryPolicy.classify(error)
    val inBackground = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    val state = PlayerErrorRecoveryPolicy.StreamState(
        inBackground = inBackground,
        mapDv7ToHevcActive = codecs.dvAsHevc,
        manualDv81Mode2Active = false,
        experimentalDv7ToDv81Active = false,
        dv7Mode1AlreadyForced = false,
        rangeNotSatisfiableRetried = g.rangeRetried,
        renderedFirstFrame = g.firstFrame,
        mpvHopAvailable = mpvHopAllowed(g, error),
        liveEdgeFixAvailable = g.liveEdgeFixes < PlayerErrorRecoveryPolicy.MAX_LIVE_EDGE_FIXES,
        linkRefreshAvailable = false,
    )
    when (val route = PlayerErrorRecoveryPolicy.route(traits, state)) {
        Route.Background -> { retryReclaimedDecoder(p); return true }
        Route.LiveEdge -> { g.liveEdgeFixes++; p.seekToDefaultPosition(); p.prepare(); return true }
        is Route.Ladder -> {
            if (g.recoveries >= NuvioPlaybackGuard.MAX_RECOVERIES_PER_STREAM) return false
            for (rung in route.rungs) if (runRung(rung, error, traits, g)) { g.recoveries++; return true }
            return false
        }
    }
}

@OptIn(UnstableApi::class)
private fun PlayerActivity.mpvHopAllowed(g: NuvioPlaybackGuard, error: PlaybackException?): Boolean {
    val format = (error as? ExoPlaybackException)?.rendererFormat?.takeIf { MimeTypes.isVideo(it.sampleMimeType) } ?: player?.videoFormat
    return config.engine == "auto" && MpvEngineHopPolicy.hopAllowed(MpvEngineHopPolicy.GateInput(
        exoActive = playbackEngine != null && playbackEngine?.compatibility == null,
        firstFrameRendered = g.firstFrame,
        inBackground = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
        switchUsedForUrl = g.mpvHopUsed,
        videoMime = format?.sampleMimeType,
        videoCodecs = format?.codecs,
        dvSourceProfile = null,
        mpvBarred = false,
    ))
}

@OptIn(UnstableApi::class)
private fun PlayerActivity.runRung(rung: Rung, error: PlaybackException, traits: PlayerErrorRecoveryPolicy.ErrorTraits, g: NuvioPlaybackGuard): Boolean {
    val p = player ?: return false
    return when (rung) {
        Rung.DV_MODE1_AFTER_DECODER_FAILURE, Rung.DV_HDR10_AFTER_DECODER_FAILURE,
        Rung.DV_MODE1_AFTER_RUNTIME_CHECK, Rung.DV_HDR10_AFTER_RUNTIME_CHECK -> {
            if (codecs.dvAsHevc) return false
            codecs.dvAsHevc = true
            Toast.makeText(this, "Dolby Vision failed: playing the HDR10 picture", Toast.LENGTH_SHORT).show()
            rebuildAt(p, p.currentPosition)
            true
        }
        // The audio ladder: Ember's PCM, FFmpeg and software audio steps.
        Rung.AUDIO_LADDER_RENDERER_FAULT, Rung.AUDIO_LADDER_AUDIO_TRACK, Rung.AUDIO_LADDER_STUCK_NO_PROGRESS ->
            recover(error)
        Rung.DENIED_AUDIO_FFMPEG ->
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED && traits.audioRendererFailed && recover(error)
        Rung.AUDIO_TRACK_PCM ->
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED && recover(error)
        Rung.RANGE_416_FROM_START -> {
            g.rangeRetried = true
            rebuildAt(p, 0L)
            true
        }
        Rung.DEAD_SOURCE_HTTP_FAILOVER, Rung.MID_PLAY_CORRUPT_FAILOVER, Rung.MID_PLAY_SERVER_FAILOVER -> nuvioNextSource()
        Rung.STARTUP_EXHAUSTED_FAILOVER -> !g.firstFrame && nuvioNextSource()
        // Ember tries a link with no extension as HLS before the ladder; nothing else to probe here.
        Rung.PARSING_PROBE, Rung.MID_PLAY_LINK_REFRESH -> false
        Rung.AUTO_RETRY -> {
            if (!traits.retryable || g.autoRetries >= NuvioPlaybackGuard.MAX_AUTO_RETRIES) return false
            g.autoRetries++
            if (traits.videoDecoderUnsupported || traits.decodingFailed) recover(error) || run { retryLater(p); true }
            else { retryLater(p); true }
        }
        Rung.MPV_FORMAT_HOP -> {
            if (!mpvHopAllowed(g, error)) return false
            g.mpvHopUsed = true
            val mime = (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType?.takeIf(MimeTypes::isVideo)
            playbackEngine?.switch(automatic = true, videoMime = mime, unreadable = traits.unrecognizedContainer) == true
        }
    }
}

/** Same link, same place, after a short pause (Nuvio's auto-retry). */
@OptIn(UnstableApi::class)
private fun PlayerActivity.retryLater(p: androidx.media3.exoplayer.ExoPlayer) {
    Toast.makeText(this, getString(app.ember.tv.R.string.pl_the_connection_dropped_trying_again), Toast.LENGTH_SHORT).show()
    val at = p.currentPosition
    val visit = playbackVisit
    val media = p.currentMediaItem
    cancelRecovery()
    val retry = Runnable {
        pendingRecovery = null
        if (player === p && playbackVisit == visit && p.currentMediaItem == media) { p.seekTo(at); p.prepare() }
    }
    pendingRecovery = retry
    handler.postDelayed(retry, NuvioPlaybackGuard.RETRY_DELAY_MS)
}

@OptIn(UnstableApi::class)
private fun PlayerActivity.rebuildAt(p: androidx.media3.exoplayer.ExoPlayer, at: Long) {
    val wanted = p.playWhenReady
    p.stop(); p.seekTo(at); p.prepare(); p.playWhenReady = wanted
}

/** Nuvio's source failover: the title page plays the next ready source. */
internal fun PlayerActivity.nuvioNextSource(): Boolean {
    val original = intent?.getStringExtra(PlayRequest.EXTRA_URL) ?: return false
    if (trailer || fileQueue != null || serverPlayback != null || !prefs.skipDeadLinks) return false
    app.ember.tv.data.DeadLinks.report(resumeKey, original, startOver)
    Toast.makeText(this, "This source didn't work. Trying the next one…", Toast.LENGTH_SHORT).show()
    finish()
    return true
}

/** One watchdog tick (every second while the built-in engine plays). */
@OptIn(UnstableApi::class)
internal fun PlayerActivity.nuvioWatchdogTick() {
    if (playbackEngine?.compatibility != null || live) return
    val p = player ?: return
    val g = guardFor()
    val now = SystemClock.elapsedRealtime()
    // Stall watchdog: buffering whose buffered edge stopped moving.
    if (p.playbackState == Player.STATE_BUFFERING) {
        val buffered = p.bufferedPosition
        if (g.stallBuffered == C.TIME_UNSET || buffered > g.stallBuffered) { g.stallBuffered = buffered; g.stallSinceMs = now }
        else {
            val decision = PlayerStallWatchdogPolicy.evaluate(PlayerStallWatchdogPolicy.Input(
                bufferedPositionMs = buffered, playheadMs = p.currentPosition, durationMs = p.duration, stalledForMs = now - g.stallSinceMs))
            when (decision) {
                is PlayerStallWatchdogPolicy.Decision.SeekPastBufferedEdge -> { p.seekTo(decision.targetMs); g.stallBuffered = C.TIME_UNSET }
                PlayerStallWatchdogPolicy.Decision.KeepWaiting -> Unit
                else -> { g.stallBuffered = C.TIME_UNSET }
            }
        }
    } else g.stallBuffered = C.TIME_UNSET
    // First-frame watchdog: READY with a video track and no picture.
    if (!g.firstFrame && !g.firstFrameHandled && p.playbackState == Player.STATE_READY && p.playWhenReady &&
        g.readyAtMs > 0 && now - g.readyAtMs >= NuvioPlaybackGuard.FIRST_FRAME_TIMEOUT_MS &&
        p.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }) {
        when {
            !g.blackRebuildDone -> { g.blackRebuildDone = true; g.readyAtMs = 0L; rebuildAt(p, p.currentPosition) }
            mpvHopAllowed(g, null) -> { g.firstFrameHandled = true; g.mpvHopUsed = true; playbackEngine?.switch(automatic = true) }
            else -> { g.firstFrameHandled = true; nuvioNextSource() }
        }
    }
    // Frozen picture: playing, position not moving.
    if (g.firstFrame && p.isPlaying) {
        val pos = p.currentPosition
        if (pos != g.freezePosition) { g.freezePosition = pos; g.freezeSinceMs = now }
        when (PlayerFreezeRecoveryPolicy.evaluate(PlayerFreezeRecoveryPolicy.Input(
            stalledForMs = now - g.freezeSinceMs, nowMs = now, lastSeekAtMs = g.freezeSeekAtMs,
            failoverDone = g.freezeFailoverDone, errorShown = false))) {
            PlayerFreezeRecoveryPolicy.Decision.SEEK -> {
                g.freezeSeekAtMs = now
                p.seekTo((pos - PlayerFreezeRecoveryPolicy.SEEK_BACK_MS).coerceAtLeast(0L))
            }
            PlayerFreezeRecoveryPolicy.Decision.FAILOVER -> { g.freezeFailoverDone = true; nuvioNextSource() }
            PlayerFreezeRecoveryPolicy.Decision.NONE -> Unit
        }
    } else { g.freezePosition = C.TIME_UNSET }
}

/**
 * Nuvio Arc's format fallback: what ExoPlayer cannot show at all (WMV/ASF, RealMedia, OGM, DivX 3, a VC-1, AV1 or
 * 10-bit H.264 decoder that won't start, a reader that crashes on the file twice) goes to the compatibility engine.
 * One switch per stream, and only within Ember's automatic engine rules.
 */
@OptIn(UnstableApi::class)
private fun PlayerActivity.nuvioFormatFallback(error: PlaybackException, g: NuvioPlaybackGuard): Boolean {
    if (g.mpvHopUsed) return false
    val p = player ?: return false
    val format = (error as? ExoPlaybackException)?.rendererFormat?.takeIf { MimeTypes.isVideo(it.sampleMimeType) } ?: p.videoFormat
    val name = currentUrl?.let { runCatching { android.net.Uri.parse(it).path }.getOrNull() }
    val streamMime = p.currentMediaItem?.localConfiguration?.mimeType
    val policy = app.ember.tv.player.nuvio.UnsupportedFormatMpvFallbackPolicy
    val fatal = policy.shouldSwitchForFatalError(true, false, g.firstFrame, error.errorCode, format?.sampleMimeType,
        name, streamMime, format?.codecs, isLocalFile = currentUrl?.startsWith("http") != true)
    val crash = policy.loaderCrashStep(true, g.autoRetries > 0, false, error, streamMime, live) ==
        app.ember.tv.player.nuvio.UnsupportedFormatMpvFallbackPolicy.LoaderCrashStep.SWITCH_TO_MPV
    if (!fatal && !crash) return false
    g.mpvHopUsed = true
    return playbackEngine?.switch(automatic = true, videoMime = format?.sampleMimeType,
        unreadable = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED || crash) == true
}

/** Nuvio Arc: a video track no decoder takes, unsupported 10-bit H.264, or a transport stream with sound only. */
@OptIn(UnstableApi::class)
private fun PlayerActivity.nuvioTrackFallback(tracks: androidx.media3.common.Tracks) {
    if (playbackEngine?.compatibility != null || live || tracks.groups.isEmpty()) return
    val g = guardFor()
    if (g.mpvHopUsed) return
    val policy = app.ember.tv.player.nuvio.UnsupportedFormatMpvFallbackPolicy
    val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
    val audio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
    val first = video.firstOrNull()
    val format = first?.takeIf { it.length > 0 }?.getTrackFormat(0)
    val support = first?.takeIf { it.length > 0 }?.getTrackSupport(0) ?: C.FORMAT_HANDLED
    val selected = video.any { it.isSelected }
    val name = currentUrl?.let { runCatching { android.net.Uri.parse(it).path }.getOrNull() }
    val streamMime = player?.currentMediaItem?.localConfiguration?.mimeType
    val reason = when {
        policy.shouldSwitchForUnplayableVideoTrack(true, false, first != null, selected, support) -> true
        policy.shouldSwitchForHighBitDepthH264(true, false, format?.sampleMimeType, format?.codecs, support) -> true
        first == null && policy.shouldSwitchForMissingVideoTrack(true, false, audio, name, streamMime) -> true
        else -> false
    }
    if (!reason) return
    if (playbackEngine?.switch(automatic = true, videoMime = format?.sampleMimeType, unreadable = true) == true) g.mpvHopUsed = true
}

/**
 * Nuvio Arc's late-video watch: on some boxes a second seek close behind the first leaves the picture at a few
 * frames per second; one more seek to the same spot brings it back. Hardware decoders only, once per stream.
 */
@OptIn(UnstableApi::class)
private fun PlayerActivity.nuvioWatchLateVideo() {
    val g = guardFor()
    val afterResync = g.lateResyncPending
    g.lateResyncPending = false
    g.lateJob?.cancel(); g.lateJob = null
    val p = player ?: return
    if (g.lateResyncFailed || playbackEngine?.compatibility != null || live || !p.isCurrentMediaItemSeekable) return
    if (p.currentTracks.groups.none { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }) return
    val policy = app.ember.tv.player.nuvio.PlayerLateVideoPolicy
    g.lateJob = lifecycleScope.launch {
        run {
            kotlinx.coroutines.delay(policy.GRACE_MS)
            if (player !== p || !policy.isHardwareDecoder(videoDecoder)) return@launch
            var state = app.ember.tv.player.nuvio.PlayerLateVideoPolicy.State()
            val first = p.videoDecoderCounters ?: return@launch
            first.ensureUpdated()
            var lastRendered = first.renderedOutputBufferCount
            var lastDropped = first.droppedBufferCount
            var wasPlaying = false
            while (true) {
                kotlinx.coroutines.delay(policy.CHECK_MS)
                if (player !== p) return@launch
                val counters = p.videoDecoderCounters ?: return@launch
                counters.ensureUpdated()
                val playingNow = p.isPlaying && p.playbackState == Player.STATE_READY && p.playbackParameters.speed == 1f
                val sample = app.ember.tv.player.nuvio.PlayerLateVideoPolicy.Sample(playingNow && wasPlaying, (counters.renderedOutputBufferCount - lastRendered).coerceAtLeast(0),
                    (counters.droppedBufferCount - lastDropped).coerceAtLeast(0), g.lateBaselineFps)
                wasPlaying = playingNow
                lastRendered = counters.renderedOutputBufferCount
                lastDropped = counters.droppedBufferCount
                val step = policy.step(state, sample)
                state = step.state
                when (val decision = step.decision) {
                    app.ember.tv.player.nuvio.PlayerLateVideoPolicy.Decision.Continue -> Unit
                    app.ember.tv.player.nuvio.PlayerLateVideoPolicy.Decision.Stop -> return@launch
                    is app.ember.tv.player.nuvio.PlayerLateVideoPolicy.Decision.Healthy -> { g.lateBaselineFps = decision.fps; return@launch }
                    app.ember.tv.player.nuvio.PlayerLateVideoPolicy.Decision.Resync -> {
                        if (afterResync) { g.lateResyncFailed = true; return@launch }
                        g.lateResyncPending = true
                        p.seekTo(p.currentPosition + 1L)
                        return@launch
                    }
                }
            }
        }
    }
}
