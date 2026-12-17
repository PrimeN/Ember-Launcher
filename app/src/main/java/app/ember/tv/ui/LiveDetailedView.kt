package app.ember.tv.ui

import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import app.ember.tv.R
import app.ember.tv.iptv.Channel
import app.ember.tv.iptv.Programme
import coil.compose.AsyncImage
import androidx.tv.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * #698: the detailed Live TV view. The channel list on the left; the focused channel plays as a muted
 * live preview after a moment (with a small unmute button), and its schedule sits below. OK watches it.
 */
@Composable
internal fun LiveDetailedView(channels: List<Channel>, guideFor: (Channel) -> List<Programme>, favourites: Set<String>, clock: Long,
    onFocus: (Channel) -> Unit, onOptions: (Channel) -> Unit, onPlay: (Int) -> Unit, modifier: Modifier = Modifier,
    onExitSidebar: () -> Boolean = { false },
    entryKey: String? = null, entryVersion: Int = 0, onEntryHandled: () -> Unit = {}) {
    val list = rememberLazyListState()
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val latestHandled by rememberUpdatedState(onEntryHandled)
    // #720: the choice is kept by key and read from the current list, so a refreshed link or header is used.
    var currentKey by remember { mutableStateOf((channels.firstOrNull { it.key == entryKey } ?: channels.firstOrNull())?.key) }
    val current = channels.firstOrNull { it.key == currentKey }
    // #702: keep previewing the focused channel while it's still listed; only fall back when it's gone.
    LaunchedEffect(channels) { if (channels.none { it.key == currentKey }) currentKey = (channels.firstOrNull { it.key == entryKey } ?: channels.firstOrNull())?.key }
    var muted by rememberSaveable { mutableStateOf(true) }
    val ink = AccentInk
    LaunchedEffect(entryVersion) {
        if (entryVersion > 0) {
            val index = channels.indexOfFirst { it.key == entryKey }.coerceAtLeast(0)
            if (channels.isNotEmpty()) {
                list.scrollToItem(index)
                withFrameNanos { }; withFrameNanos { }
                runCatching { requesters[channels[index].key]?.requestFocus() }
            }
            latestHandled()
        }
    }
    Row(modifier.fillMaxSize().testTag("live_detailed"), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        LazyColumn(Modifier.fillMaxWidth(.36f).fillMaxHeight().focusGroup(), state = list,
            verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
            itemsIndexed(channels, key = { _, c -> "detailed:${c.key}" }) { index, channel ->
                val focus = remember(channel.key) { FocusRequester() }
                DisposableEffect(channel.key) { requesters[channel.key] = focus; onDispose { requesters.remove(channel.key) } }
                val chosen = channel.key == current?.key
                val now = remember(channel.key, clock) { guideFor(channel).firstOrNull { clock in it.start until it.stop } }
                // #709: the preview gives up the decoder before the full player asks for it.
                Focusable(onClick = { LivePreviewOwner.releaseCurrent(); onPlay(index) }, onLongClick = { onOptions(channel) }, focusedScale = TvTokens.Focus.None,
                    container = if (chosen) ink.copy(alpha = .16f) else LiveColors.Cell, focusedContainer = ink.copy(alpha = .22f),
                    radius = TvTokens.Shape.Card,
                    modifier = Modifier.fillMaxWidth().height(62.dp).focusRequester(focus)
                        .then(if (chosen) Modifier.border(1.5.dp, ink, RoundedCornerShape(TvTokens.Shape.Card.dp)) else Modifier)
                        .semantics { contentDescription = channel.name + ", " + (now?.title ?: "No programme information") }
                        .onFocusChanged { if (it.isFocused) { currentKey = channel.key; onFocus(channel) } }
                        // #714: Left goes to the sidebar, as in the guide.
                        .onPreviewKeyEvent { e -> if (e.key == androidx.compose.ui.input.key.Key.DirectionLeft) { if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) onExitSidebar() else true } else false }) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // #886: a channel without a number starts with its logo, not an empty column.
                        channel.number?.let { Text(it.toString(), color = if (chosen) ink else LiveColors.Muted, fontSize = 14.sp,
                            modifier = Modifier.widthIn(min = 40.dp)) }
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = .06f)), contentAlignment = Alignment.Center) {
                            if (channel.logo != null) AsyncImage(channel.logo, null, modifier = Modifier.size(34.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(channel.name, color = LiveColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(now?.title ?: "No programme information", color = LiveColors.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (channel.key in favourites) Text("★", color = ink, fontSize = 16.sp)
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val channel = current
            val programmes = remember(channel?.key, clock) { channel?.let(guideFor).orEmpty().filter { it.stop > clock }.sortedBy { it.start }.take(6) }
            val now = programmes.firstOrNull { clock in it.start until it.stop }
            // #887: the preview is as wide as the schedule below it; the picture keeps its shape inside it.
            Box(Modifier.fillMaxWidth().weight(.58f)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
                    channel?.logo?.let { AsyncImage(it, null, modifier = Modifier.align(Alignment.Center).size(96.dp).alpha(.5f)) }
                    LiveChannelPreview(channel, muted, Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.45f)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Scrims.Medium))))
                    Text(androidx.compose.ui.res.stringResource(R.string.tx_live), color = TextBadgeColors.Live.second, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp).clip(RoundedCornerShape(4.dp)).background(TextBadgeColors.Live.first).padding(horizontal = 7.dp, vertical = 2.dp))
                    // Small unmute button; the preview starts muted.
                    ToolbarIcon(if (muted) "Unmute preview" else "Mute preview",
                        if (muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                        Modifier.align(Alignment.TopEnd).padding(8.dp).testTag("live_preview_mute")) { muted = !muted }
                    if (channel != null) Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            channel.number?.let { Text(it.toString(), color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
                            Text(channel.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(now?.title ?: "No programme information", color = Color.White.copy(alpha = .8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        now?.let { p ->
                            val done = ((clock - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .22f), RoundedCornerShape(2.dp))) {
                                Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(ink, RoundedCornerShape(2.dp)))
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().weight(.42f).clip(RoundedCornerShape(14.dp)).background(LiveColors.Cell).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (programmes.isEmpty()) Text(channel?.let { "No schedule for ${it.name}" } ?: "", color = LiveColors.Muted, fontSize = 14.sp)
                programmes.forEachIndexed { i, p ->
                    val isNow = p === now
                    val label = when { isNow -> "Now"; i == programmes.indexOf(now) + 1 && now != null -> "Next"; else -> timeOf(p.start) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = if (isNow) ink else LiveColors.Muted, fontSize = 14.sp, modifier = Modifier.width(80.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.title, color = LiveColors.Text, fontSize = 14.sp, fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (isNow) {
                                val done = ((clock - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                                Box(Modifier.padding(top = 3.dp).fillMaxWidth(.8f).height(2.dp).background(Color.White.copy(alpha = .15f))) {
                                    Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(ink))
                                }
                            }
                        }
                        Text(timeOf(p.start) + " – " + timeOf(p.stop), color = LiveColors.Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

/** #698: one live preview decoder at a time, muted unless asked; it stops when Ember leaves the screen. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun LiveChannelPreview(channel: Channel?, muted: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val low = LocalRenderOptions.current.lowPower
    val play = channel != null && livePreviewActive()
    // #720: a new link or new request headers for the same channel start the preview again.
    val request = channel?.let { listOf(it.key, it.url, it.userAgent, it.referrer) }
    var ready by remember(request, play) { mutableStateOf(false) }
    val player by produceState<ExoPlayer?>(null, request, play, low) {
        value = null
        if (play && channel != null) {
            // Only once focus settles on a channel; #715: sooner for one previewed in the last few minutes.
            delay(if (RecentPreviews.recent(channel.key)) 250 else 900)
            RecentPreviews.mark(channel.key)
            val instance = runCatching {
                val http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(8000).setReadTimeoutMs(8000).setAllowCrossProtocolRedirects(true)
                    // #756: the same cleaned headers as the full player.
                    .setUserAgent(app.ember.tv.iptv.ChannelHeaders.agent(channel))
                    .setDefaultRequestProperties(app.ember.tv.iptv.ChannelHeaders.properties(channel))
                // #711: Plex live channels get a current Plex sign-in, as in the full player.
                ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(app.ember.tv.iptv.PlexLive.resolving(context, http)))
                    .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1500, 6000, 500, 1500)
                        .setTargetBufferBytes(12 * 1024 * 1024).build()).build()
            }.getOrNull() ?: return@produceState
            try {
                instance.volume = 0f
                instance.trackSelectionParameters = instance.trackSelectionParameters.buildUpon()
                    // #704: the window is small; 720p starts sooner and uses less memory.
                    .setMaxVideoSize(1280, 720)
                    .setMaxVideoBitrate(if (low) 2_500_000 else 4_000_000).build()
                instance.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() { ready = true }
                    override fun onPlayerError(error: PlaybackException) { ready = false; instance.stop() }
                })
                LivePreviewOwner.claim(instance)
                // #710: links without a file ending say whether they're HLS or DASH, as for the full player.
                instance.setMediaItem(MediaItem.Builder().setUri(channel.url)
                    .apply { app.ember.tv.player.PlaybackErrors.mimeHint(channel.url)?.let(::setMimeType) }.build())
                instance.prepare(); instance.playWhenReady = true
                value = instance
                awaitDispose { value = null; LivePreviewOwner.drop(instance) }
            } catch (e: CancellationException) { LivePreviewOwner.drop(instance); throw e }
            catch (_: Exception) { ready = false; value = null; LivePreviewOwner.drop(instance) }
        }
    }
    LaunchedEffect(player, muted) { player?.volume = if (muted) 0f else 1f }
    player?.let { instance -> AndroidView(modifier = modifier.alpha(if (ready) 1f else 0f),
        factory = { LayoutInflater.from(it).inflate(R.layout.live_preview_player, android.widget.FrameLayout(it), false) as PlayerView },
        update = { it.player = instance }, onRelease = { it.player = null }) }
}

/** Only while the Live page shows and Ember is on screen and focused, so the full player never shares the decoder with the preview. */
@Composable
private fun livePreviewActive(): Boolean {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> resumed = owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // #896: and only while the Live page is the one showing, not kept ready behind another tab.
    return resumed && !RuntimeBudgets.pressured && LocalSceneInteractive.current && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
}

/** #715: channels previewed lately start without the full settle wait. */
private object RecentPreviews {
    private val seen = LinkedHashMap<String, Long>()
    @Synchronized fun recent(key: String) = seen[key]?.let { System.currentTimeMillis() - it < 5 * 60_000 } == true
    @Synchronized fun mark(key: String) { seen.remove(key); seen[key] = System.currentTimeMillis(); while (seen.size > 3) seen.remove(seen.keys.first()) }
}

private val LivePreviewOwner = app.ember.tv.data.ExclusiveCollectionPreview<ExoPlayer> { runCatching { it.release() } }
