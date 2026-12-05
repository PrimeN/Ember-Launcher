package app.ember.tv.player

import androidx.core.view.isVisible
import androidx.compose.ui.graphics.toArgb
import app.ember.tv.iptv.*
import app.ember.tv.R
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.common.Tracks
import androidx.media3.common.Format
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import app.ember.tv.data.Episode
import app.ember.tv.data.Prefs
import app.ember.tv.data.SubtitleOption
import app.ember.tv.mediaserver.MediaServers
import app.ember.tv.mediaserver.ReportState
import app.ember.tv.tracker.Kind
import app.ember.tv.tracker.ScrobbleState
import app.ember.tv.tracker.TrackedItem
import app.ember.tv.tracker.TrackerHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.util.Locale

@OptIn(UnstableApi::class)
/**
 * #593: keeps the background download ahead of playback: started once the video is ready and again
 * after each seek, for direct links only.
 */
internal fun PlayerActivity.startPrefetch(p: androidx.media3.common.Player, afterSeek: Boolean) {
    val source = diskSource ?: return
    if (live) return
    val uri = p.currentMediaItem?.localConfiguration?.uri ?: return
    if (uri.scheme !in setOf("http", "https") || PlaybackErrors.mimeHint(uri.toString()) != null) return
    if (!afterSeek && prefetchUri == uri) return
    val duration = p.duration.takeIf { it > 0 } ?: return
    prefetchUri = uri
    val megabytes = prefs.playbackConfig.stream.diskCacheMb
    val fetcher = prefetcher ?: StreamPrefetcher(lifecycleScope, source, megabytes).also { prefetcher = it }
    fetcher.startAt(uri, p.bufferedPosition.coerceAtLeast(p.currentPosition).toFloat() / duration)
}

@OptIn(UnstableApi::class)
/** One retry owner for live streams: Media3 must not add hidden retries ahead of our budget. */
internal fun PlayerActivity.mediaSourceFactory(http: DefaultDataSource.Factory): DefaultMediaSourceFactory {
    val defaults = androidx.media3.extractor.DefaultExtractorsFactory()
        .setTsExtractorFlags(androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
        .setTsExtractorTimestampSearchBytes(1500 * 188)
    // Nuvio's Dolby Vision extractors: DV7 to 8.1 through libdovi on a Dolby Vision screen, the
    // HDR10 base layer (RPU stripped) elsewhere; read again on every prepare, so a DV fallback applies.
    // Nuvio Arc's AVI reader (OpenDML files over 1 GB, frame rate, DivX 3 reported, AC-3/DTS framing), under the DV factory.
    val dv = nuvioDolbyVision(app.ember.tv.player.nuvio.AviTrackFormatExtractorsFactory(defaults))
    // NuvioTV: an HLS playlist whose later segments lack H.264 SPS/PPS gets an init segment, so seeks and resumes start.
    // #547: Plex live TV channels get a current Plex sign-in as they're tuned.
    // #593: through the stream cache on storage when it's on (not for live TV).
    val upstream: androidx.media3.datasource.DataSource.Factory = if (live) http
        else StreamDiskCache.wrap(applicationContext, http, prefs.playbackConfig.stream.diskCacheMb, cacheToken)?.let { cache -> diskSource = cache; InternetOnlyCache(cache, http) } ?: http
    val hls = app.ember.tv.player.nuvio.HlsParameterSetInitDataSource.Factory(app.ember.tv.iptv.PlexLive.resolving(applicationContext, upstream))
    val ass = assHandler
    val factory = if (nativeAssSubtitles && ass != null) {
        // Nuvio's libass path: ASS in Matroska and sidecar files go to libass.
        val parsers = assParsers(ass)
        DefaultMediaSourceFactory(hls, dv.withAssMkvSupport(parsers, ass)).setSubtitleParserFactory(parsers)
    } else DefaultMediaSourceFactory(hls, dv)
    // Nuvio's load-error policy: dead links fail fast, timeouts get a short ladder, 429/503 storms ride out.
    if (!live) factory.setLoadErrorHandlingPolicy(app.ember.tv.player.nuvio.PlayerLoadErrorHandlingPolicy())
    if (live) factory.setLoadErrorHandlingPolicy(object : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(0) {
        override fun getRetryDelayMsFor(info: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
        override fun getFallbackSelectionFor(
            options: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.FallbackOptions,
            info: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo,
        ): androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.FallbackSelection? = null
    })
    return factory
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.retryLive(e: PlaybackException): Boolean {
    val http = generateSequence<Throwable>(e) { it.cause }
        .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    val malformed = PlaybackErrors.malformedContainer(e.errorCode)
    val network = PlaybackErrors.liveNetwork(e.errorCode)
    if ((!network && !malformed) || !LiveRetryPolicy.retryable(http?.responseCode)) return false
    val url = currentUrl ?: return false
    val retryAfter = http?.headerFields?.entries?.firstOrNull { it.key.equals("Retry-After", true) }?.value?.firstOrNull()
    val attempt = liveBudget.next(android.os.SystemClock.elapsedRealtime()) ?: return false
    val pause = LiveRetryPolicy.delayMillis(attempt, LiveRetryPolicy.retryAfterSeconds(retryAfter))
    if (pause > 15_000) return false // Leave long provider cooldowns to a deliberate user retry.
    val retryUrl = if (malformed) PlaybackErrors.alternateLiveUrl(url) ?: return false else url
    val key = sessionChannel?.key
    val name = zapNames.getOrNull(zapIndex).orEmpty()
    lastRetryAt = android.os.SystemClock.elapsedRealtime()
    liveRetryJob?.cancel()
    liveRetryJob = lifecycleScope.launch {
        delay(pause)
        if (currentUrl != url || sessionChannel?.key != key ||
            !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@launch
        if (key != null && liveSession?.channels()?.none { it.key == key } != false) return@launch
        liveRetryJob = null
        start(retryUrl, name, emptyList(), null, playWhenReady = player?.playWhenReady ?: return@launch)
    }
    return true
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.describe(f: androidx.media3.common.Format?) = PlaybackErrors.describe(f)

@OptIn(UnstableApi::class)
/**
 * Decoding failed: try the HDR10 picture of a Dolby Vision file, another sound track, or a
 * software decoder (up to 1080p), resuming where it stopped. False when nothing is left to try.
 */
internal fun PlayerActivity.recover(e: PlaybackException): Boolean {
    if(playbackEngine?.compatibility!=null)return false
    val classified = PlaybackFailureClassifier.classify(e)
    val p = player ?: return false
    val now = android.os.SystemClock.elapsedRealtime()
    if (classified == PlaybackFailure.DECODER_RECLAIMED && (reclaimRetryAt == 0L || now - reclaimRetryAt > RECLAIM_RETRY_WINDOW_MS)) {
        retryReclaimedDecoder(p)
        reclaimRetryAt = now
        return true
    }
    // The retry did not hold: from here it is a decoder failure, as before.
    val failure = PlaybackFailureClassifier.asDecoderFailure(classified,
        (e as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat?.sampleMimeType)
    if (failure == PlaybackFailure.NETWORK && ioRetries < 2) {
        ioRetries++
        lastRetryAt = android.os.SystemClock.elapsedRealtime()
        Toast.makeText(this, getString(R.string.pl_the_connection_dropped_trying_again), Toast.LENGTH_SHORT).show()
        val at = p.currentPosition
        val visit = playbackVisit
        val media = p.currentMediaItem
        val key = resumeKey
        cancelRecovery()
        val retry = Runnable {
            pendingRecovery = null
            if (player === p && playbackVisit == visit && resumeKey == key && p.currentMediaItem == media) {
                p.seekTo(at)
                // prepare retains playWhenReady, including a pause made during the retry delay.
                p.prepare()
            }
        }
        pendingRecovery = retry
        handler.postDelayed(retry, 1_500L * ioRetries)
        return true
    }
    val outputFailure = failure == PlaybackFailure.AUDIO_OUTPUT
    if ((!failure.changesDecoder && !outputFailure) || recoveries >= 6) return false
    val format=(e as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat
    val audio=outputFailure || format?.sampleMimeType?.let(MimeTypes::isAudio)==true
    val wanted = p.playWhenReady
    if (!audio && userVideoMode !in setOf(null, DecoderMode.AUTO) ||
        audio && userAudioMode !in setOf(null, DecoderMode.AUTO) && !outputFailure) return false
    val message: String
    if(audio && decoderRecovery.pcmFallback()) {
        notePassthroughFailure()
        codecs.pcm=true
        val was=p.playWhenReady;val at=p.currentPosition
        p.stop();p.seekTo(at);p.playWhenReady=was
        message="Trying PCM audio output"
    } else {
        val height=format?.height?.takeIf { it>0 } ?: p.videoFormat?.height ?: 2160
        val hdr=(format ?: p.videoFormat)?.colorInfo?.colorTransfer.let { it==C.COLOR_TRANSFER_ST2084 || it==C.COLOR_TRANSFER_HLG }
        val next=decoderRecovery.next(audio,if(audio)config.ffmpeg!="off" else config.ffmpegVideo!="off",audio || height<=1080 && !hdr) ?: return false
        val mode=if(next=="ffmpeg")DecoderMode.FFMPEG else DecoderMode.SOFTWARE
        if(audio)decoderManager.selectAudioDecoder(mode) else { decoderManager.selectVideoDecoder(mode);codecs.ffmpegVideo=mode==DecoderMode.FFMPEG }
        message=if(audio)"Trying another audio decoder" else "Trying another video decoder"
    }
    recoveries++
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    val at = p.currentPosition
    p.seekTo(at)
    p.prepare()
    p.playWhenReady = wanted
    return true
}

@OptIn(UnstableApi::class)
/** Software video in Nuvio's engine: the device's software decoders (libgav1 for AV1). */
internal fun PlayerActivity.useFfmpegVideo(p: ExoPlayer) {
    codecs.ffmpegVideo=true
    decoderManager.selectVideoDecoder(DecoderMode.FFMPEG)
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.cancelRecovery() {
    pendingRecovery?.let(handler::removeCallbacks)
    pendingRecovery = null
    reclaimRetryJob?.cancel()
    reclaimRetryJob = null
}

/**
 * #414: another app or picture-in-picture took the hardware decoder. Nothing is forgotten or
 * switched: once the player is on screen again, the same decoder is opened again at the same place.
 */
internal fun PlayerActivity.retryReclaimedDecoder(p: androidx.media3.exoplayer.ExoPlayer) {
    val at = p.currentPosition
    val visit = playbackVisit
    val media = p.currentMediaItem
    val key = resumeKey
    cancelRecovery()
    reclaimRetryJob = lifecycleScope.launch {
        lifecycle.withStarted {}
        kotlinx.coroutines.delay(RECLAIM_RETRY_DELAY_MS)
        if (player === p && playbackVisit == visit && resumeKey == key && p.currentMediaItem == media) {
            p.seekTo(at)
            // prepare keeps playWhenReady, so a pause stays a pause.
            p.prepare()
        }
        reclaimRetryJob = null
    }
}

internal const val RECLAIM_RETRY_WINDOW_MS = 60_000L
private const val RECLAIM_RETRY_DELAY_MS = 300L

/**
 * #422: the format being passed through when the audio output failed counts against it; after
 * two failures on this TV it isn't passed through any more ([PassthroughHealth]).
 */
@OptIn(UnstableApi::class)
internal fun PlayerActivity.notePassthroughFailure() {
    val track = standardAudioTrack ?: return
    if (track.offload || androidx.media3.common.util.Util.isEncodingLinearPcm(track.encoding)) return
    val id = PassthroughHealth.id(track.encoding) ?: return
    if (PassthroughHealth.record(this, id)) {
        codecs.blockedPassthrough = PassthroughHealth.blocked(this)
        Toast.makeText(this, if (id == "dtshd") "DTS-HD keeps failing here: sending DTS instead" else "This format keeps failing here: Ember will decode it", Toast.LENGTH_LONG).show()
    }
}

/**
 * #422: sound that keeps breaking up while passed through (8 underruns in 10 seconds) is treated
 * like an output error: this title switches to decoded sound and the format's failure is counted.
 */
@OptIn(UnstableApi::class)
internal fun PlayerActivity.passthroughBreakingUp() {
    val p = player ?: return
    if (codecs.pcm || playbackEngine?.compatibility != null || !passthrough()) return
    val now = android.os.SystemClock.elapsedRealtime()
    passthroughUnderruns.addLast(now)
    while (passthroughUnderruns.isNotEmpty() && now - passthroughUnderruns.first() > PassthroughHealth.UNDERRUN_WINDOW_MS) passthroughUnderruns.removeFirst()
    if (passthroughUnderruns.size < PassthroughHealth.UNDERRUN_STORM) return
    passthroughUnderruns.clear()
    if (!decoderRecovery.pcmFallback()) return
    notePassthroughFailure()
    codecs.pcm = true
    val was = p.playWhenReady; val at = p.currentPosition
    p.stop(); p.seekTo(at); p.prepare(); p.playWhenReady = was
    Toast.makeText(this, "Sound kept breaking up: decoding it instead", Toast.LENGTH_SHORT).show()
}
