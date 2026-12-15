package app.ember.tv.player

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*

import app.ember.tv.iptv.*
import app.ember.tv.R
import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import app.ember.tv.data.Episode
import app.ember.tv.mediaserver.ReportState
import app.ember.tv.tracker.Kind
import app.ember.tv.tracker.ScrobbleState
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive

// PlayerActivity's auto-play, file queue, next episode and media-server reporting.
// ---- auto-play ----
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.readNextEpisodes() {
    val ids = intent.getStringArrayExtra(PlayRequest.EXTRA_NEXT_IDS) ?: return
    val seasons = intent.getIntArrayExtra(PlayRequest.EXTRA_NEXT_SEASONS) ?: return
    val numbers = intent.getIntArrayExtra(PlayRequest.EXTRA_NEXT_NUMBERS) ?: return
    val titles = intent.getStringArrayExtra(PlayRequest.EXTRA_NEXT_TITLES) ?: emptyArray()
    val thumbs = intent.getStringArrayExtra(PlayRequest.EXTRA_NEXT_THUMBS) ?: emptyArray()
    for (i in ids.indices) {
        val s = seasons.getOrNull(i) ?: continue
        val n = numbers.getOrNull(i) ?: continue
        nextEpisodes += Episode(ids[i], s, n, titles.getOrNull(i) ?: getString(R.string.pl_episode_n, n), null, thumbs.getOrNull(i)?.takeIf { it.isNotBlank() })
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.playFile(media:QueueMedia) {
    savePosition();resumeKey=media.key;item=item.copy(key=resumeKey,title=media.title)
    resumed=false;ended=false;startOver=false;resumeFraction=-1f;audioUrl=null
    closeMenu();controls.sheet=null;controls.details=null
    controls.localUri=media.uri.takeIf {it.startsWith("content://")}
    if(subsInitialized)subs.config=subConfigFor(prefs.subtitleConfig)
    endVideoOnly()
    start(media.uri,media.title,emptyList(),media.title);refreshControlsTitle()
    platformSession?.nextAvailable(fileQueue?.let {it.index<it.items.lastIndex||it.repeat=="all"}==true)
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.showFileQueue() {
    val queue=fileQueue?:return
    showPlayerActions("Queue", queue.items.mapIndexed { index, media ->
        PlayerDialogAction(media.title, Icons.Outlined.PlayArrow, selected = index == queue.index) {
            val currentIndex = queue.items.indexOf(media)
            if (currentIndex >= 0) showPlayerActions(media.title, listOf(
                PlayerDialogAction("Play", Icons.Outlined.PlayArrow) { queue.select(queue.items.indexOf(media))?.let { playFile(it) } },
                PlayerDialogAction("Move earlier", Icons.Outlined.ArrowUpward) { val at = queue.items.indexOf(media); queue.move(at, at - 1); changed() },
                PlayerDialogAction("Move later", Icons.Outlined.ArrowDownward) { val at = queue.items.indexOf(media); queue.move(at, at + 1); changed() },
                PlayerDialogAction("Remove", Icons.Outlined.DeleteOutline, destructive = true) { queue.remove(queue.items.indexOf(media)); changed() },
            ))
        }
    })
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.onEpisodeEnded() {
    fileQueue?.let {q->val next=q.next(ended=true);if(next!=null)playFile(next) else finish();return}
    if (serverRef != null && nextEpisodes.isEmpty() && nextServerJob?.isActive == true) {
        lifecycleScope.launch { nextServerJob?.join(); onEpisodeEnded() }
        return
    }
    val next = nextEpisodes.firstOrNull()
    if (!prefs.autoplay || next == null) {
        finish()
        return
    }
    view.useController = false
    // #227: already counting down since the credits began; let it finish.
    if (upNextUi.visible) return
    showUpNext(next)
}

/** Shows the Up next card and starts its countdown (#225, #227): at the credits, near the end, or when the video ends. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.showUpNext(next: Episode) {
    controls.visible = false
    controls.sheet = null
    closeMenu()
    upNextUi.apply {
        series = seriesName; season = next.season; episode = next.episode; title = next.title
        // #228: the episode's own picture, else the show's.
        thumbnail = next.thumbnail ?: controls.details?.backdrop; rating = intent.getStringExtra(PlayRequest.EXTRA_AGE_RATING)
        seconds = prefs.countdown; finding = false; manual = !prefs.autoplay; visible = true
    }
    upNext.visibility = View.VISIBLE
    upNext.requestFocus()
    secondsLeft = prefs.countdown
    handler.removeCallbacks(tick)
    // #583: with automatic play off the card waits for OK.
    if (prefs.autoplay) handler.post(tick)
}

/** Back on a card shown before the end (#227): hide it and keep watching the credits; it returns when the video ends. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.dismissUpNext() {
    handler.removeCallbacks(tick)
    cancelNextEpisodeLookup()
    upNextUi.visible = false
    upNext.visibility = View.GONE
    upNextDismissed = true
    view.requestFocus()
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.playNext() {
    fileQueue?.let {q->q.next()?.let { playFile(it) };return}
    if (nextEpisodeJob?.isActive == true || upNextUi.finding) return
    handler.removeCallbacks(tick)
    val next = nextEpisodes.firstOrNull() ?: return finish()
    val revision = ++nextEpisodeRevision
    val visit = playbackVisit
    upNextUi.finding = true
    nextEpisodeJob = lifecycleScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
      try {
        // The search started during the countdown is used when it is for this episode; a fresh one otherwise, or if it found nothing.
        val early = nextSourcePrefetch?.takeIf { it.first == next }?.second
        if (early == null) nextSourcePrefetch?.second?.cancel()
        nextSourcePrefetch = null
        val found = early?.let { runCatching { it.await() }.getOrNull() }
            ?: runCatching { NextEpisodeLoader(this@playNext, servers).select(next, prevAddon, prevQuality, serverPlayback?.quality ?: app.ember.tv.mediaserver.ServerQuality.ORIGINAL, prevBingeGroup) }.getOrNull()
        // Leaving the player cancels the lookup; that is not a missing source.
        ensureActive()
        if (revision != nextEpisodeRevision || visit != playbackVisit || nextEpisodes.firstOrNull() != next) return@launch
        if (found == null || found.stream.url == null) {
            Toast.makeText(this@playNext, getString(R.string.pl_no_playable_source_for_the_next), Toast.LENGTH_LONG).show()
            finish()
            return@launch
        }
        val stream = found.stream
        rememberTracks()
        if (!ended) { savePosition(); scrobble(ScrobbleState.STOP, progress()) }
        nextEpisodes.removeAt(0)
        platformSession?.nextAvailable(nextEpisodes.isNotEmpty())
        startOver = false
        prevAddon = stream.addonName
        prevQuality = stream.quality
        prevBingeGroup = stream.bingeGroup
        sourceHash = stream.videoHash?.let { it to stream.videoSize }
        serverReport(ReportState.STOP)
        serverRef = stream.serverRef
        serverPlayback = stream.serverPlayback
        serverLifecycle = app.ember.tv.mediaserver.ServerReportLifecycle()
        if (liveSession == null) applyStreamHeaders(stream.headers)
        reportedPlaying = false
        // #610: the key Ember opens this episode with elsewhere (its server link for a media-server show).
        val nextKey = next.serverRef ?: next.id
        app.ember.tv.data.LocalLibrary.startedEpisode(resumeKey, nextKey, next.season, next.episode, next.title, localActivityScope,
            showImdb = item.imdbId, fallback = app.ember.tv.data.Meta(id = item.imdbId ?: resumeKey, type = "series", name = seriesName.ifBlank { item.title },
                poster = item.poster, imdbId = item.imdbId, tmdbId = item.tmdbId))
        upNextStarted = true
        resumeKey = nextKey
        resumeFraction = -1f
        resumed = false
        ended = false
        val title = "$seriesName S${next.season}E${next.episode}"
        item = item.copy(key = next.id, title = title, season = next.season, episode = next.episode)
        baseSubCfg?.let { base -> if (this@playNext.subsInitialized) this@playNext.subs.config = subConfigFor(base) }
        subsTouched = false

        upNext.visibility = View.GONE
        upNextUi.visible = false; upNextUi.finding = false
        view.useController = !advanced
        controls.details = controls.details?.copy(episodeTitle = next.title.takeIf { it.isNotBlank() }, synopsis = null)
        refreshControlsTitle()
        nextEpisodeJob = null
        endVideoOnly()
        start(stream.url!!, title, stream.subtitles, stream.info?.filename ?: stream.title.lineSequence().firstOrNull())
        val startedVisit = playbackVisit
        supplementarySubtitles = lifecycleScope.launch {
            val extra = found.subtitles()
            ensureActive()
            if (playbackVisit == startedVisit && resumeKey == nextKey && subsInitialized) subs.addOptions(extra)
        }
        findNextServerEpisode()
        view.requestFocus()
      } finally {
        if (revision == nextEpisodeRevision) { nextEpisodeJob = null; upNextUi.finding = false }
      }
    }.also { it.start() }
}

/** The Up next countdown starts looking for the next episode's source this many seconds before it ends. */
internal const val NEXT_SOURCE_LEAD_SECONDS = 10

/** Starts the next episode's source search early, so it is ready when the countdown ends. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.prefetchNextSource() {
    if (fileQueue != null) return
    val next = nextEpisodes.firstOrNull() ?: return
    if (nextSourcePrefetch?.first == next) return
    nextSourcePrefetch?.second?.cancel()
    val quality = serverPlayback?.quality ?: app.ember.tv.mediaserver.ServerQuality.ORIGINAL
    nextSourcePrefetch = next to lifecycleScope.async {
        runCatching { NextEpisodeLoader(this@prefetchNextSource, servers).select(next, prevAddon, prevQuality, quality, prevBingeGroup) }.getOrNull()
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.cancelNextEpisodeLookup() {
    nextSourcePrefetch?.second?.cancel()
    nextSourcePrefetch = null
    nextEpisodeRevision++
    nextEpisodeJob?.cancel()
    nextEpisodeJob = null
    upNextUi.finding = false
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.serverReport(state: ReportState) {
    val ref = serverRef ?: return
    val s = servers ?: return
    val p = player ?: return
    val transport = serverPlayback
    val actual = serverLifecycle.event(state)
    val cleanup = state == ReportState.STOP && transport?.method == "Transcode" && !transcodeStopQueued
    if (actual == null && !cleanup) return
    if (cleanup) transcodeStopQueued = true
    val duration = playbackDuration(p)
    val position = if (ended) duration else p.currentPosition
    val previous = serverReportTail
    serverReportTail = PlayerActivity.background.launch {
        previous?.join()
        try { if (actual != null) s.report(ref, actual, position, duration, transport) }
        catch (_: Exception) { /* Reporting failure cannot retain a transcode session. */ }
        finally { if (cleanup && transport != null) runCatching { s.stopTranscode(transport) } }
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.showServerRecovery() {
    if (serverRecoveryShowing || isFinishing) return
    val transport = serverPlayback ?: return
    serverRecoveryShowing = true
    val choices = buildList {
        add("Retry connection")
        if (transport.quality != app.ember.tv.mediaserver.ServerQuality.ORIGINAL) add("Play Original")
        add("Back to versions")
    }
    showPlayerActions("Server playback unavailable", choices.map { choice ->
        PlayerDialogAction(choice, if (choice == "Retry connection") Icons.Outlined.Refresh else if (choice == "Play Original") Icons.Outlined.PlayArrow else Icons.Outlined.VideoLibrary) {
            serverRecoveryShowing = false
            if (choice == "Back to versions") { endPlayback(); return@PlayerDialogAction }
            savePosition(); serverReport(ReportState.STOP)
            lifecycleScope.launch {
                val s = servers ?: return@launch
                s.refreshConnections()
                val quality = if (choice == "Play Original") app.ember.tv.mediaserver.ServerQuality.ORIGINAL else transport.quality
                try {
                    val source = s.playback(transport.ref.value, transport.sourceId, quality)
                    serverPlayback = source.serverPlayback
                    serverLifecycle = app.ember.tv.mediaserver.ServerReportLifecycle()
                    resumed = false; ended = false; reportedPlaying = false
                    start(source.url ?: error("No stream returned."), item.title, source.serverPlayback?.parts?.firstOrNull()?.subtitles.orEmpty(), source.title)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { showServerRecovery() }
            }
        }
    }, cancel = { serverRecoveryShowing = false; endPlayback() })
}

/** Keep server autoplay on this account, including across season boundaries. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.findNextServerEpisode() {
    nextServerJob?.cancel()
    val ref = serverRef ?: return
    val s = servers ?: return
    nextEpisodes.clear()
    platformSession?.nextAvailable(false)
    if (item.kind == Kind.MOVIE) return
    nextServerJob = lifecycleScope.launch {
        try {
            s.nextEpisode(ref)?.let { next ->
                if (serverRef == ref) { nextEpisodes.add(app.ember.tv.mediaserver.ServerMetadata.episode(next)); platformSession?.nextAvailable(true) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { /* A discovery failure must not interrupt the current episode. */ }
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.scrobble(state: ScrobbleState, progress: Float) {
    if (trailer || fileQueue!=null) return
    // Runs outside the activity so a stop still goes out after the screen closes.
    val snapshot = item
    PlayerActivity.background.launch { hub.scrobble(snapshot, state, progress) }
}

/**
 * #594: leaving a show at the credits, at the end, or just after Up next started the next episode
 * keeps the show on In progress with the next episode, instead of dropping it as finished.
 */
internal fun PlayerActivity.keepShowInProgress() {
    if (trailer || live || fileQueue != null) return
    val p = player ?: return
    val duration = p.duration.takeIf { it > 0 } ?: return
    val position = p.currentPosition
    val creditsAt = markers.firstOrNull { it.kind == "credits" }?.startMs
    val done = ended || position >= duration * app.ember.tv.data.FINISHED_AT || (creditsAt != null && position >= creditsAt)
    val next = nextEpisodes.firstOrNull()
    when {
        done && next != null -> app.ember.tv.data.LocalLibrary.startedEpisode(resumeKey, next.serverRef ?: next.id, next.season, next.episode, next.title, localActivityScope)
        // The next episode Up next just started, left in its first moments: it stays listed.
        upNextStarted && !done && position < duration * 0.01 -> app.ember.tv.data.LocalLibrary.playedElsewhere(resumeKey, localActivityScope)
    }
}
